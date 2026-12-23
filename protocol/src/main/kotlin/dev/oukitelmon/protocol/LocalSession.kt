package dev.oukitelmon.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

open class OukitelException(msg: String, cause: Throwable? = null) : Exception(msg, cause)
class OukitelAuthException(msg: String) : OukitelException(msg)

/**
 * One local TCP session with the station (port 6607): handshake, enable high-frequency
 * reporting, keep it alive, deliver decoded reports. [run] returns normally when the session
 * is recycled (every [maxSessionMs]) and throws [OukitelException] on any failure, so the
 * caller simply reconnects.
 */
class LocalSession(
    private val host: String,
    authKeyB64: String,
    private val port: Int = Ports.CONTROL,
    private val readTags: IntArray = Tag.READ_LIST,
    private val rearmIntervalMs: Long = 12_000,
    /** Full snapshot reads are heavy for the station's Wi-Fi module UART, so do them rarely. */
    private val readIntervalMs: Long = 60_000,
    /** Reconnect when no telemetry (cmd 20/17) arrives for this long, even if acks still flow. */
    private val telemetryTimeoutMs: Long = 15_000,
    /**
     * false = eco mode for background monitoring. Keeping high-frequency reporting (tag 100) on
     * keeps the station's display lit, but without it the station answers nothing (verified in
     * the field: 0 reports to plain reads). So eco mode sends a short pulse every
     * [ecoReadIntervalMs]: fast mode on, wait for fresh data, fast mode off again.
     */
    private val live: Boolean = true,
    private val ecoReadIntervalMs: Long = 60_000,
    private val ecoPulseMaxMs: Long = 8_000,
    private val maxSessionMs: Long = 30 * 60_000,
    private val connectTimeoutMs: Int = 5_000,
) {
    private val key = Crypto.authKeyToKey(authKeyB64)
    private var socket: Socket? = null
    private var output: OutputStream? = null
    private var iv: ByteArray? = null
    private var packetId = 1000
    private val writeLock = Mutex()
    private val assembler = FrameAssembler()

    @Volatile var isReady = false
        private set

    suspend fun run(onReport: (Map<Int, Any>) -> Unit) = withContext(Dispatchers.IO) {
        try {
            val s = Socket()
            socket = s
            try {
                s.connect(InetSocketAddress(host, port), connectTimeoutMs)
            } catch (e: IOException) {
                throw OukitelException("Cannot reach $host:$port (${e.message})", e)
            }
            s.tcpNoDelay = true
            output = s.getOutputStream()
            val input = s.getInputStream()
            handshake(input)
            isReady = true
            lastTelemetry = System.currentTimeMillis()
            if (live) rearm(withRead = true)
            coroutineScope {
                val keepalive = launch {
                    var lastRead = System.currentTimeMillis()
                    while (isActive && !live) {
                        ecoPulse()
                        delay(ecoReadIntervalMs)
                    }
                    while (isActive) {
                        delay(rearmIntervalMs)
                        val now = System.currentTimeMillis()
                        // re-read if the last snapshot is old or telemetry went quiet
                        val read = now - lastRead >= readIntervalMs || now - lastTelemetry > rearmIntervalMs
                        rearm(withRead = read)
                        if (read) lastRead = now
                    }
                }
                try {
                    readLoop(input, onReport)
                } finally {
                    keepalive.cancel()
                }
            }
        } finally {
            // let the station go back to normal (screen can sleep) once the session ends
            if (isReady) withContext(NonCancellable) {
                runCatching {
                    withTimeoutOrNull(1_000) {
                        send(Cmd.WRITE, Ttlv.encode(Ttlv.NumField(Tag.HF_REPORTING, 0)), encrypt = true)
                    }
                }
            }
            close()
        }
    }

    /** Eco mode: fast reporting on just long enough to get one fresh snapshot, then off. */
    private suspend fun ecoPulse() {
        val before = lastTelemetry
        rearm(withRead = true)
        withTimeoutOrNull(ecoPulseMaxMs) { while (lastTelemetry == before) delay(200) }
        delay(1_000) // the snapshot can arrive in several report frames
        send(Cmd.WRITE, Ttlv.encode(Ttlv.NumField(Tag.HF_REPORTING, 0)), encrypt = true)
    }

    suspend fun setBool(tag: Int, value: Boolean) = send(Cmd.WRITE, Ttlv.encode(Ttlv.BoolField(tag, value)), encrypt = true)
    suspend fun setNumber(tag: Int, value: Long) = send(Cmd.WRITE, Ttlv.encode(Ttlv.NumField(tag, value)), encrypt = true)

    fun close() {
        isReady = false
        runCatching { socket?.close() }
        socket = null
        output = null
    }

    @Volatile private var lastTelemetry = System.currentTimeMillis()

    private suspend fun rearm(withRead: Boolean) {
        send(Cmd.WRITE, Ttlv.encode(Ttlv.NumField(Tag.HF_REPORTING, Tag.HF_LAN_WIFI.toLong())), encrypt = true)
        if (withRead) send(Cmd.READ, readPayload(readTags), encrypt = true)
        send(Cmd.HEARTBEAT, Ttlv.encode(Ttlv.NumField(1, 30), Ttlv.NumField(2, 1)), encrypt = true)
    }

    private suspend fun readLoop(input: InputStream, onReport: (Map<Int, Any>) -> Unit) {
        val buf = ByteArray(4096)
        val started = System.currentTimeMillis()
        socket?.soTimeout = 1_000
        while (true) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val now = System.currentTimeMillis()
            if (now - started > maxSessionMs) return // planned recycle, frees the Wi-Fi module's buffers
            // The station keeps acking writes even when it stops streaming (e.g. it lost its
            // cloud link), so only real telemetry counts as a sign of life.
            val timeout = if (live) telemetryTimeoutMs else ecoReadIntervalMs * 3 + 5_000
            if (now - lastTelemetry > timeout) throw OukitelException("Станція перестала надсилати дані")
            val n = try {
                input.read(buf)
            } catch (_: SocketTimeoutException) {
                continue
            } catch (e: IOException) {
                throw OukitelException("Read failed: ${e.message}", e)
            }
            if (n < 0) throw OukitelException("Connection closed by station")
            val frames = assembler.feed(buf, n)
            for (f in frames) {
                when (f.cmd) {
                    Cmd.PING -> send(Cmd.PONG)
                    Cmd.REPORT, Cmd.READ -> {
                        val ivv = iv ?: continue
                        if (f.payload.isEmpty()) continue
                        val report = runCatching { Ttlv.decode(Crypto.aesDecrypt(key, ivv, f.payload)) }.getOrNull()
                        if (!report.isNullOrEmpty()) {
                            lastTelemetry = System.currentTimeMillis()
                            onReport(report)
                        }
                    }
                }
            }
        }
    }

    private suspend fun handshake(input: InputStream) {
        socket?.soTimeout = 10_000
        send(Cmd.HELLO)
        val nonce = awaitFrame(input, Cmd.NONCE).let { f ->
            Ttlv.decode(f.payload).values.firstOrNull { it is String } as String?
        } ?: throw OukitelAuthException("Station sent no nonce")
        val token = Crypto.loginToken(key, nonce)
        send(Cmd.LOGIN, Ttlv.encode(Ttlv.BinField(2, token.toByteArray())))
        val result = awaitFrame(input, Cmd.LOGIN_RESULT).let { f ->
            Ttlv.decode(f.payload).values.firstOrNull { it is Number } as Number?
        }
        if (result?.toLong() != 0L) throw OukitelAuthException("Login rejected (result=$result)")
        iv = nonce.toByteArray()
    }

    private fun awaitFrame(input: InputStream, cmd: Int): Frame {
        val buf = ByteArray(4096)
        repeat(50) {
            val n = try {
                input.read(buf)
            } catch (e: IOException) {
                throw OukitelException("Handshake failed: ${e.message}", e)
            }
            if (n < 0) throw OukitelException("Connection closed during handshake")
            assembler.feed(buf, n).firstOrNull { it.cmd == cmd }?.let { return it }
        }
        throw OukitelException("No reply to handshake")
    }

    private suspend fun send(cmd: Int, payload: ByteArray = ByteArray(0), encrypt: Boolean = false) {
        writeLock.withLock {
            val out = output ?: throw OukitelException("Not connected")
            val body = if (encrypt) Crypto.aesEncrypt(key, iv ?: throw OukitelException("Not logged in"), payload) else payload
            packetId = if (packetId >= 65534) 1000 else packetId + 1
            try {
                withContext(Dispatchers.IO) {
                    out.write(Frames.build(packetId, cmd, body))
                    out.flush()
                }
            } catch (e: IOException) {
                throw OukitelException("Send failed: ${e.message}", e)
            }
        }
    }

    companion object {
        fun readPayload(tags: IntArray): ByteArray {
            val out = ByteArray(tags.size * 2)
            tags.forEachIndexed { i, t -> out[i * 2] = (t shr 8).toByte(); out[i * 2 + 1] = t.toByte() }
            return out
        }
    }
}
