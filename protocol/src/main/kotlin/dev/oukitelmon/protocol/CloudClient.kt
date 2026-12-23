package dev.oukitelmon.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

enum class Region(val base: String, val appSecret: String, val userDomain: String) {
    EU("https://iot-api.quecteleu.com", "3aRNUwWahjyANa7WfBK2wCCkxCexB6nXxKJwXxfePvzf", "E.SP.4294967410"),
    US("https://iot-api.quectelus.com", "pUTp5goB1bLinprRQMmK3EPiiuPiGrJtKUNptWRXVmP", "U.SP.8589934603"),
    CN("https://iot-gateway.quectel.com", "EufftRJSuWuVY7c6txzGifV9bJcfXHAFa7hXY5doXSn7", "C.DM.5903.1"),
}

data class CloudDevice(
    val productKey: String,
    val deviceKey: String,
    val authKey: String,
    val name: String,
    val online: Boolean?,
)

open class CloudException(msg: String, cause: Throwable? = null) : Exception(msg, cause)
class CloudAuthException(msg: String) : CloudException(msg)

/** Minimal client for the Quectel/Acceleronix end-user API used by the WonderFree app. */
class CloudClient(val region: Region) {
    @Volatile var token: String? = null
        private set

    suspend fun login(email: String, password: String): String {
        val fields = buildLoginFields(email, password, region.appSecret, region.userDomain)
        val data = dataObject(request("POST", "/v2/enduser/enduserapi/emailPwdLogin", fields))
        val t = (data["accessToken"] as? JsonObject)?.get("token")?.jsonPrimitive?.contentOrNull
        if (t.isNullOrEmpty()) throw CloudAuthException("Login returned no token")
        token = t
        return t
    }

    suspend fun devices(): List<CloudDevice> {
        val data = dataObject(request("GET", "/v2/binding/enduserapi/userDeviceList", mapOf("pageNumber" to "1", "pageSize" to "50")))
        val list = data["list"] as? JsonArray ?: return emptyList()
        return list.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val pk = o.str("productKey") ?: return@mapNotNull null
            val dk = o.str("deviceKey") ?: return@mapNotNull null
            val ak = o.str("authKey") ?: return@mapNotNull null
            CloudDevice(pk, dk, ak, o.str("deviceName") ?: o.str("productName") ?: dk, o["onlineStatus"]?.jsonPrimitive?.intOrNull?.let { it == 1 })
        }
    }

    /** Returns the device's current authKey (works for shared accounts too). */
    suspend fun regenerateAuthKey(pk: String, dk: String): String {
        val data = dataObject(request("POST", "/v2/binding/enduserapi/regenerateAuthKey", mapOf("pk" to pk, "dk" to dk)))
        return data.str("authKey") ?: throw CloudException("No authKey in response")
    }

    /** Current scalar property values from the cloud device shadow, as {tag: value}. */
    suspend fun businessAttributes(pk: String, dk: String): Map<Int, Any> {
        val data = dataObject(request("GET", "/v2/binding/enduserapi/getDeviceBusinessAttributes", mapOf("pk" to pk, "dk" to dk)))
        val items = data["customizeTslInfo"] as? JsonArray ?: return emptyMap()
        val out = LinkedHashMap<Int, Any>()
        for (el in items) {
            val o = el as? JsonObject ?: continue
            val tag = o.str("abId")?.toIntOrNull() ?: continue
            val raw = o.str("resourceValce") ?: continue
            when (o.str("dataType")) {
                "BOOL" -> out[tag] = raw.equals("true", ignoreCase = true)
                "INT", "ENUM" -> raw.toDoubleOrNull()?.let { out[tag] = it.toLong() }
                "FLOAT", "DOUBLE" -> raw.toDoubleOrNull()?.let { out[tag] = it }
            }
        }
        return out
    }

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun dataObject(body: JsonObject): JsonObject =
        body["data"] as? JsonObject ?: throw CloudException("Unexpected response: missing data")

    private suspend fun request(method: String, path: String, fields: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val query = fields.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        val url = URL(region.base + path + if (method == "GET") "?$query" else "")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("X-Q-Language", "en")
            setRequestProperty("quec-random-url", UUID.randomUUID().toString())
            setRequestProperty("app-info", "[Pixel][Google][raven][33]")
            token?.let { setRequestProperty("Authorization", it) }
        }
        try {
            if (method == "POST") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(query.toByteArray()) }
            }
            val code = conn.responseCode
            if (code == 401) throw CloudAuthException("HTTP 401")
            if (code != 200) throw CloudException("HTTP $code")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val body = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse { throw CloudException("Invalid JSON") }
            val c = (body["code"] as? JsonPrimitive)?.intOrNull
            val msg = (body["msg"] as? JsonPrimitive)?.contentOrNull ?: "code $c"
            if (c in setOf(401, 4001, 1003)) throw CloudAuthException(msg)
            // an expired session comes back as e.g. "Token validation failed" with another code
            if (c != null && c != 200 && c != 0) {
                if (msg.contains("token", ignoreCase = true)) throw CloudAuthException(msg)
                throw CloudException(msg)
            }
            body
        } catch (e: IOException) {
            throw CloudException("Network error: ${e.message}", e)
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val ALPHANUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

        /** emailPwdLogin form body, mirroring the app's password encryption and signature. */
        fun buildLoginFields(
            email: String,
            password: String,
            appSecret: String,
            userDomain: String,
            random: String = SecureRandom().let { r -> (1..16).map { ALPHANUM[r.nextInt(ALPHANUM.length)] }.joinToString("") },
        ): Map<String, String> {
            val md5u = Crypto.md5Hex(random).uppercase()
            val key = md5u.substring(8, 24)
            val iv = key.substring(8, 16) + key.substring(0, 8)
            val enc = Crypto.aesEncrypt(key.toByteArray(), iv.toByteArray(), password.toByteArray())
            // Android Base64.DEFAULT: 76-column lines, each terminated by \n
            val pwd = Base64.getMimeEncoder(76, "\n".toByteArray()).encodeToString(enc) + "\n"
            val signature = Crypto.sha256Hex(email + pwd + random + appSecret)
            return linkedMapOf("pwd" to pwd, "email" to email, "random" to random, "userDomain" to userDomain, "signature" to signature)
        }
    }
}
