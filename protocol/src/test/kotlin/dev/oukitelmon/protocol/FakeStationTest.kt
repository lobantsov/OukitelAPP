package dev.oukitelmon.protocol

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** End-to-end LocalSession test against an in-process fake station on localhost. */
class FakeStationTest {
    private val authKey = "MDEyMzQ1Njc4OWFiY2RlZg=="
    private val key = Crypto.authKeyToKey(authKey)
    private val nonce = "EXAMPLENONCE0001"

    private fun startFake(acceptToken: Boolean, received: MutableList<Pair<Int, Map<Int, Any>>>, reports: Boolean = true, hfOnly: Boolean = false): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { s ->
                    val inp = s.getInputStream(); val out = s.getOutputStream()
                    val asm = FrameAssembler(); val buf = ByteArray(4096)
                    var pid = 5000
                    var hf = 0L // like the real station: plain reads get no answer while fast mode is off
                    fun send(cmd: Int, payload: ByteArray) { out.write(Frames.build(pid++, cmd, payload)); out.flush() }
                    while (true) {
                        val n = inp.read(buf); if (n < 0) break
                        for (f in asm.feed(buf, n)) when (f.cmd) {
                            Cmd.HELLO -> send(Cmd.NONCE, Ttlv.encode(Ttlv.BinField(1, nonce.toByteArray())))
                            Cmd.LOGIN -> {
                                val token = Ttlv.decode(f.payload)[2]
                                val ok = acceptToken && token == Crypto.loginToken(key, nonce)
                                send(Cmd.LOGIN_RESULT, Ttlv.encode(Ttlv.NumField(1, if (ok) 0 else -1)))
                            }
                            Cmd.WRITE, Cmd.HEARTBEAT -> {
                                val fields = Ttlv.decode(Crypto.aesDecrypt(key, nonce.toByteArray(), f.payload))
                                received += f.cmd to fields
                                if (f.cmd == Cmd.WRITE) (fields[100] as? Long)?.let { hf = it }
                                send(Cmd.WRITE_ACK, Ttlv.encode(Ttlv.NumField(1, 0)))
                            }
                            Cmd.READ -> {
                                received += f.cmd to emptyMap()
                                if (!reports || (hfOnly && hf == 0L)) continue
                                val report = Ttlv.encode(Ttlv.NumField(1, 87), Ttlv.NumField(5, 120), Ttlv.BoolField(43, true))
                                send(Cmd.REPORT, Crypto.aesEncrypt(key, nonce.toByteArray(), report))
                            }
                        }
                    }
                }
            }
        }
        return server
    }

    @Test fun handshakeReportAndWrite() = runBlocking {
        val received = CopyOnWriteArrayList<Pair<Int, Map<Int, Any>>>()
        val server = startFake(true, received)
        val session = LocalSession("127.0.0.1", authKey, port = server.localPort)
        val firstReport = CompletableDeferred<Map<Int, Any>>()
        val job = async { runCatching { session.run { firstReport.complete(it) } } }
        val report = withTimeout(5_000) { firstReport.await() }
        assertEquals(87L, report[1]); assertEquals(120L, report[5]); assertEquals(true, report[43])

        session.setBool(Tag.USB_OUTPUT, true)
        withTimeout(5_000) { while (received.none { it.first == Cmd.WRITE && it.second[44] == true }) kotlinx.coroutines.delay(20) }
        assertTrue("HF reporting armed", received.any { it.first == Cmd.WRITE && it.second[100] == 3L })
        assertTrue("heartbeat sent", received.any { it.first == Cmd.HEARTBEAT && it.second[1] == 30L })
        job.cancel(); session.close(); server.close()
    }

    @Test fun rejectedLoginIsAuthError() = runBlocking {
        val server = startFake(false, CopyOnWriteArrayList())
        val result = withTimeout(5_000) { runCatching { LocalSession("127.0.0.1", authKey, port = server.localPort).run { } } }
        assertTrue(result.exceptionOrNull() is OukitelAuthException)
        server.close()
    }

    @Test fun unreachableIsOukitelError() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val result = runCatching { LocalSession("127.0.0.1", authKey, port = port).run { } }
        assertTrue(result.exceptionOrNull() is OukitelException)
    }

    @Test fun silentStationTriggersReconnect() = runBlocking {
        // acks writes but never sends telemetry, like a station that lost its cloud link
        val server = startFake(true, CopyOnWriteArrayList(), reports = false)
        val session = LocalSession("127.0.0.1", authKey, port = server.localPort, rearmIntervalMs = 200, telemetryTimeoutMs = 1_000)
        val result = withTimeout(5_000) { runCatching { session.run { } } }
        assertTrue(result.exceptionOrNull()?.message, result.exceptionOrNull() is OukitelException)
        server.close()
    }

    @Test fun ecoPulseGetsDataAndSwitchesFastModeOff() = runBlocking {
        val received = CopyOnWriteArrayList<Pair<Int, Map<Int, Any>>>()
        val server = startFake(true, received, hfOnly = true)
        val session = LocalSession("127.0.0.1", authKey, port = server.localPort, live = false, ecoReadIntervalMs = 300, ecoPulseMaxMs = 2_000)
        var reports = 0
        val job = async { runCatching { session.run { reports++ } } }
        withTimeout(10_000) { while (reports < 2) kotlinx.coroutines.delay(20) }
        withTimeout(5_000) { while (received.filter { it.first == Cmd.WRITE && it.second.containsKey(100) }.lastOrNull()?.second?.get(100) != 0L) kotlinx.coroutines.delay(20) }
        job.cancel(); job.join(); server.close()
        val hfWrites = received.filter { it.first == Cmd.WRITE && it.second.containsKey(100) }.map { it.second[100] }
        // every pulse turns fast mode on and then off again
        assertTrue(hfWrites.toString(), hfWrites.count { it == 3L } >= 2 && hfWrites.count { it == 0L } >= 2)
    }

    @Test fun liveModeTurnsHighFrequencyOffOnClose() = runBlocking {
        val received = CopyOnWriteArrayList<Pair<Int, Map<Int, Any>>>()
        val server = startFake(true, received)
        val session = LocalSession("127.0.0.1", authKey, port = server.localPort)
        val first = CompletableDeferred<Unit>()
        val job = async { runCatching { session.run { first.complete(Unit) } } }
        withTimeout(5_000) { first.await() }
        job.cancel(); job.join()
        withTimeout(5_000) { while (received.none { it.first == Cmd.WRITE && it.second[100] == 0L }) kotlinx.coroutines.delay(20) }
        server.close()
    }
}
