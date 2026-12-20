package dev.oukitelmon.protocol

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Access code for family members: carries the station identity and its local key, so another
 * phone can control the station over the home Wi-Fi without a cloud account.
 * Format: oukitel://station?v=1&pk=..&dk=..&k=<authKey>&n=<name>
 */
data class ShareCode(val productKey: String, val deviceKey: String, val authKey: String, val name: String) {
    fun encode(): String = "oukitel://station?v=1&pk=${enc(productKey)}&dk=${enc(deviceKey)}&k=${enc(authKey)}&n=${enc(name)}"

    companion object {
        fun parse(text: String): ShareCode? {
            val start = text.indexOf("oukitel://station?")
            if (start < 0) return null
            val query = text.substring(start + "oukitel://station?".length).trim().takeWhile { !it.isWhitespace() }
            val params = query.split("&").mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
            }.toMap()
            val pk = params["pk"] ?: return null
            val dk = params["dk"]?.lowercase()?.takeIf { it.length == 12 } ?: return null
            val k = params["k"]?.takeIf { runCatching { Crypto.authKeyToKey(it).size == 16 }.getOrDefault(false) } ?: return null
            return ShareCode(pk, dk, k, params["n"] ?: "Oukitel")
        }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }
}
