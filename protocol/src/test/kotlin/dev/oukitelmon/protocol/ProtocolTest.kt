package dev.oukitelmon.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Vectors ported from bordeux/ha-oukitel-powerstation tests (synthetic key, not a real device). */
class ProtocolTest {
    private val authKey = "MDEyMzQ1Njc4OWFiY2RlZg==" // base64("0123456789abcdef")
    private val key = Crypto.authKeyToKey(authKey)
    private val nonce = "EXAMPLENONCE0001"

    @Test fun loginToken() {
        assertEquals(16, key.size)
        assertEquals("e7657a24b4b4473d5abe6358bfa6764a0789568342187e8b7fe8cc2c75adc5c5", Crypto.loginToken(key, nonce))
    }

    @Test fun decryptKnownTelemetry() {
        val pt = Crypto.aesDecrypt(key, nonce.toByteArray(), Crypto.unhex("586e62aac1aab8c7336a1daf71c4d618"))
        assertEquals(mapOf(1 to 97L, 43 to false), Ttlv.decode(pt))
    }

    @Test fun aesRoundTrip() {
        val blob = "hello-oukitel-123".toByteArray()
        assertArrayEquals(blob, Crypto.aesDecrypt(key, nonce.toByteArray(), Crypto.aesEncrypt(key, nonce.toByteArray(), blob)))
    }

    @Test fun stuffingRoundTrip() {
        val raw = byteArrayOf(0xAA.toByte(), 0xAA.toByte(), 1, 0xAA.toByte(), 0x55, 0xAA.toByte(), 0xAA.toByte(), 2, 0x55)
        assertArrayEquals(raw, Destuffer().feed(Frames.stuff(raw)))
    }

    @Test fun frameRoundTripAndSplit() {
        val payload = byteArrayOf(0, 0x0a, 0, 0x1e)
        val frame = Frames.build(1234, Cmd.WRITE, payload)
        val f = FrameAssembler().feed(frame).single()
        assertEquals(1234, f.packetId); assertEquals(Cmd.WRITE, f.cmd); assertArrayEquals(payload, f.payload)

        val asm = FrameAssembler()
        assertTrue(asm.feed(frame.copyOfRange(0, frame.size / 2)).isEmpty())
        assertEquals(Cmd.WRITE, asm.feed(frame.copyOfRange(frame.size / 2, frame.size)).single().cmd)
    }

    @Test fun frameWithStuffedBytesInPayload() {
        val payload = byteArrayOf(0xAA.toByte(), 0xAA.toByte(), 0xAA.toByte(), 0x55, 0x10)
        val f = FrameAssembler().feed(Frames.build(4000, Cmd.REPORT, payload)).single()
        assertArrayEquals(payload, f.payload)
    }

    @Test fun readPayloadMatchesCapture() {
        assertEquals(
            "0002000800090006001f0007001c001b000e000c000b0005000400030001002200140064002b002c002e",
            Crypto.hex(LocalSession.readPayload(Tag.READ_LIST)),
        )
    }

    @Test fun loginPayloadShape() {
        val p = Ttlv.encode(Ttlv.BinField(2, Crypto.loginToken(key, nonce).toByteArray()))
        assertEquals("00130040", Crypto.hex(p.copyOfRange(0, 4)))
    }

    @Test fun ttlvRoundTrip() {
        val d = Ttlv.decode(Ttlv.encode(Ttlv.BoolField(43, true), Ttlv.NumField(20, 73), Ttlv.NumField(28, 230), Ttlv.NumField(5, -7)))
        assertEquals(mapOf(43 to true, 20 to 73L, 28 to 230L, 5 to -7L), d)
    }

    @Test fun ttlvStructAndFixedPoint() {
        // tag 8 struct with sub 2 = 5, sub 7 = 20; tag 14 = 25.3 (1 decimal)
        val blob = Crypto.unhex("0044" + "0002" + "0012" + "0005" + "003a" + "0014") +
            Crypto.unhex("0072" + "09" + "00fd")
        val d = Ttlv.decode(blob)
        assertEquals(mapOf(2 to 5L, 7 to 20L), d[8])
        assertEquals(25.3, d[14] as Double, 1e-9)
    }

    @Test fun cloudLoginFields() {
        val f = CloudClient.buildLoginFields("user@example.com", "s3cret-pass", Region.EU.appSecret, Region.EU.userDomain, random = "ABCDEFGHIJKLMNOP")
        val md5u = Crypto.md5Hex("ABCDEFGHIJKLMNOP").uppercase()
        val k = md5u.substring(8, 24)
        val iv = k.substring(8, 16) + k.substring(0, 8)
        val expectPwd = java.util.Base64.getEncoder().encodeToString(Crypto.aesEncrypt(k.toByteArray(), iv.toByteArray(), "s3cret-pass".toByteArray())) + "\n"
        assertEquals(expectPwd, f["pwd"])
        assertEquals(Crypto.sha256Hex("user@example.com" + expectPwd + "ABCDEFGHIJKLMNOP" + Region.EU.appSecret), f["signature"])
        assertEquals(setOf("pwd", "email", "random", "userDomain", "signature"), f.keys)
    }

    @Test fun discoveryReplyParse() {
        val p = Ttlv.encode(Ttlv.BinField(1, "p1".toByteArray()), Ttlv.BinField(3, "AABBCCDDEEFF".toByteArray()), Ttlv.BinField(4, "192.168.1.50".toByteArray()))
        assertEquals(DiscoveredStation("192.168.1.50", "aabbccddeeff"), Discovery.parseReply(p, "10.0.0.1"))
    }

    @Test fun shareCodeRoundTrip() {
        val c = ShareCode("p11wN7", "aabbccddeeff", authKey, "Станція дача")
        val text = "Тримай доступ: " + c.encode() + " \n"
        assertEquals(c, ShareCode.parse(text))
        assertEquals(null, ShareCode.parse("oukitel://station?v=1&pk=p&dk=short&k=$authKey"))
        assertEquals(null, ShareCode.parse("random text"))
    }
}
