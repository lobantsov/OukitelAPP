package dev.oukitelmon.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * A published version of this app, read from GitHub's "latest release" answer.
 * The release tag is v<major>.<minor>.<versionCode>, see .github/workflows/release.yml.
 */
data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val size: Long,
    /** Lowercase hex, or null when GitHub did not report a digest. */
    val sha256: String?,
) {
    companion object {
        private val TAG = Regex("""v(\d+\.\d+\.(\d+))""")

        /** Null when the answer is not a release this app can install. */
        fun parse(json: String): AppRelease? {
            val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
            val tag = TAG.matchEntire(root.str("tag_name") ?: return null) ?: return null
            val apk = (root["assets"] as? JsonArray)?.filterIsInstance<JsonObject>()
                ?.firstOrNull { it.str("name")?.endsWith(".apk") == true } ?: return null
            return AppRelease(
                versionCode = tag.groupValues[2].toIntOrNull() ?: return null,
                versionName = tag.groupValues[1],
                notes = root.str("body").orEmpty().trim(),
                apkUrl = apk.str("browser_download_url")?.takeIf { it.startsWith("https://") } ?: return null,
                size = apk["size"]?.jsonPrimitive?.longOrNull ?: return null,
                sha256 = apk.str("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase(),
            )
        }

        private fun JsonObject.str(key: String): String? = get(key)?.jsonPrimitive?.contentOrNull
    }
}
