package dev.oukitelmon.protocol

import java.io.ByteArrayOutputStream

/**
 * Frame: AA AA | len(2,BE) | checksum(1) | packetId(2,BE) | cmd(2,BE) | payload
 * len counts checksum + packetId + cmd + payload; checksum = sum(packetId..end) & 0xFF.
 * Any AA followed by AA or 55 inside the body gets a stuffed 55 after it.
 */
data class Frame(val packetId: Int, val cmd: Int, val payload: ByteArray)

object Frames {
    fun build(packetId: Int, cmd: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val body = ByteArray(4 + payload.size)
        body[0] = (packetId shr 8).toByte(); body[1] = packetId.toByte()
        body[2] = (cmd shr 8).toByte(); body[3] = cmd.toByte()
        payload.copyInto(body, 4)
        val len = body.size + 1
        val chk = body.sumOf { it.toInt() and 0xFF } and 0xFF
        val raw = byteArrayOf(0xAA.toByte(), 0xAA.toByte(), (len shr 8).toByte(), len.toByte(), chk.toByte()) + body
        return stuff(raw)
    }

    /** Stuffs everything after the leading AA AA magic. */
    fun stuff(frame: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(frame.size + 8)
        out.write(frame, 0, 2)
        for (j in 2 until frame.size) {
            val b = frame[j].toInt() and 0xFF
            out.write(b)
            if (b == 0xAA && j + 1 < frame.size) {
                val next = frame[j + 1].toInt() and 0xFF
                if (next == 0x55 || next == 0xAA) out.write(0x55)
            }
        }
        return out.toByteArray()
    }
}

/** Streaming de-stuffer: drops a 0x55 that directly follows 0xAA. */
class Destuffer {
    private var prevAa = false
    fun feed(data: ByteArray, len: Int = data.size): ByteArray {
        val out = ByteArrayOutputStream(len)
        for (k in 0 until len) {
            val b = data[k].toInt() and 0xFF
            if (prevAa && b == 0x55) { prevAa = false; continue }
            out.write(b)
            prevAa = b == 0xAA
        }
        return out.toByteArray()
    }
}

/** Feed raw socket bytes, get complete, checksum-verified frames. */
class FrameAssembler {
    private val destuffer = Destuffer()
    private var buf = ByteArray(0)

    fun feed(data: ByteArray, len: Int = data.size): List<Frame> {
        buf += destuffer.feed(data, len)
        val frames = ArrayList<Frame>()
        while (true) {
            val k = indexOfMagic()
            if (k < 0) {
                if (buf.size > 1) buf = buf.copyOfRange(buf.size - 1, buf.size)
                break
            }
            if (k > 0) buf = buf.copyOfRange(k, buf.size)
            if (buf.size < 9) break
            val length = ((buf[2].toInt() and 0xFF) shl 8) or (buf[3].toInt() and 0xFF)
            val total = 4 + length
            if (buf.size < total) break
            val frame = buf.copyOfRange(0, total)
            buf = buf.copyOfRange(total, buf.size)
            val sum = (5 until frame.size).sumOf { frame[it].toInt() and 0xFF } and 0xFF
            if (sum != (frame[4].toInt() and 0xFF)) continue
            val pid = ((frame[5].toInt() and 0xFF) shl 8) or (frame[6].toInt() and 0xFF)
            val cmd = ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
            frames += Frame(pid, cmd, frame.copyOfRange(9, frame.size))
        }
        return frames
    }

    private fun indexOfMagic(): Int {
        for (i in 0 until buf.size - 1) if (buf[i] == 0xAA.toByte() && buf[i + 1] == 0xAA.toByte()) return i
        return -1
    }
}
