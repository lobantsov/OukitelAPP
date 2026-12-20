package dev.oukitelmon.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

data class DiscoveredStation(val ip: String, val mac: String?)

/** UDP 6606 broadcast discovery. On Android hold a WifiManager.MulticastLock while it runs. */
object Discovery {
    suspend fun discover(targetMac: String? = null, timeoutMs: Long = 4_000): List<DiscoveredStation> =
        withContext(Dispatchers.IO) {
            val found = LinkedHashMap<String, DiscoveredStation>()
            DatagramSocket().use { sock ->
                sock.broadcast = true
                sock.soTimeout = 300
                val probe = Frames.build(1000, Cmd.DISCOVERY_PROBE)
                val targets = broadcastAddresses()
                val deadline = System.currentTimeMillis() + timeoutMs
                var nextSend = 0L
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    if (System.currentTimeMillis() >= nextSend) {
                        for (t in targets) runCatching { sock.send(DatagramPacket(probe, probe.size, t, Ports.DISCOVERY)) }
                        nextSend = System.currentTimeMillis() + timeoutMs / 3
                    }
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                    for (f in FrameAssembler().feed(pkt.data, pkt.length)) {
                        if (f.cmd != Cmd.DISCOVERY_REPLY) continue
                        val st = parseReply(f.payload, pkt.address.hostAddress ?: continue)
                        found[st.ip] = st
                        if (targetMac != null && st.mac.equals(targetMac, ignoreCase = true)) return@withContext listOf(st)
                    }
                }
            }
            if (targetMac != null) emptyList() else found.values.toList()
        }

    fun parseReply(payload: ByteArray, fallbackIp: String): DiscoveredStation {
        var ip: String? = null
        var mac: String? = null
        for (v in Ttlv.decode(payload).values) {
            if (v !is String) continue
            if (Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(v)) ip = v
            else if (Regex("[0-9a-fA-F]{12}").matches(v)) mac = v.lowercase()
        }
        return DiscoveredStation(ip ?: fallbackIp, mac)
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val out = mutableListOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
        runCatching {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    if (ia.address is Inet4Address) ia.broadcast?.let { out += it }
                }
            }
        }
        return out.distinct()
    }
}
