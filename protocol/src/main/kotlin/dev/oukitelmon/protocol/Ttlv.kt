package dev.oukitelmon.protocol

import java.io.ByteArrayOutputStream

/**
 * Quectel TTLV: each field starts with a 2-byte BE header h, tag = h >> 3, type = h & 7.
 * type 0/1 = bool false/true, 2 = number (ctrl byte + N bytes), 3/5 = binary, 4 = struct.
 * Decoded values: Boolean, Long (integers), Double (fixed point), String (ASCII binary),
 * ByteArray (other binary), Map<Int, Any> (struct).
 */
object Ttlv {
    sealed interface Field { val tag: Int }
    data class BoolField(override val tag: Int, val value: Boolean) : Field
    data class NumField(override val tag: Int, val value: Long) : Field
    data class BinField(override val tag: Int, val value: ByteArray) : Field

    fun encode(vararg fields: Field): ByteArray = encode(fields.toList())

    fun encode(fields: List<Field>): ByteArray {
        val out = ByteArrayOutputStream()
        fun header(tag: Int, type: Int) {
            val h = (tag shl 3) or type
            out.write(h shr 8 and 0xFF); out.write(h and 0xFF)
        }
        for (f in fields) when (f) {
            is BoolField -> header(f.tag, if (f.value) 1 else 0)
            is NumField -> {
                header(f.tag, 2)
                val neg = f.value < 0
                var v = kotlin.math.abs(f.value)
                val body = ArrayList<Byte>()
                if (v == 0L) body.add(0) else while (v > 0) { body.add(0, (v and 0xFF).toByte()); v = v shr 8 }
                out.write((if (neg) 0x80 else 0) or ((body.size - 1) and 0x07))
                body.forEach { out.write(it.toInt()) }
            }
            is BinField -> {
                header(f.tag, 3)
                out.write(f.value.size shr 8 and 0xFF); out.write(f.value.size and 0xFF)
                out.write(f.value)
            }
        }
        return out.toByteArray()
    }

    fun decode(buf: ByteArray): Map<Int, Any> = Reader(buf).readFields(Int.MAX_VALUE)

    private class Reader(val b: ByteArray) {
        var i = 0
        fun u8(): Int = b[i++].toInt() and 0xFF
        fun u16(): Int = (u8() shl 8) or u8()
        fun has(n: Int) = i + n <= b.size

        fun readFields(max: Int): Map<Int, Any> {
            val out = LinkedHashMap<Int, Any>()
            var count = 0
            while (count < max && has(2)) {
                val h = u16()
                val tag = (h shr 3) and 0x1FFF
                when (h and 7) {
                    0 -> out[tag] = false
                    1 -> out[tag] = true
                    2 -> { if (!has(1)) break; out[tag] = number() ?: break }
                    3, 5 -> {
                        if (!has(2)) break
                        val len = u16()
                        if (!has(len)) break
                        val v = b.copyOfRange(i, i + len); i += len
                        out[tag] = if (v.all { it in 0x20..0x7E }) String(v, Charsets.US_ASCII) else v
                    }
                    4 -> { if (!has(2)) break; val n = u16(); out[tag] = readFields(n) }
                    else -> return out
                }
                count++
            }
            return out
        }

        fun number(): Any? {
            val c = u8()
            val neg = (c shr 7) and 1 == 1
            val decimals = (c shr 3) and 0x0F
            val n = (c and 7) + 1
            if (!has(n)) return null
            var v = 0L
            repeat(n) { v = (v shl 8) or u8().toLong() }
            if (neg) v = -v
            return if (decimals > 0) v / Math.pow(10.0, decimals.toDouble()) else v
        }
    }
}
