package dev.oukitelmon.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.oukitelmon.protocol.Region
import dev.oukitelmon.protocol.StationConfig
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.dataStore by preferencesDataStore("station")

/** Persists the station config (incl. cloud password and authKey) encrypted with an Android Keystore key. */
class SecureStore(private val context: Context) {
    private val prefKey = stringPreferencesKey("config")

    suspend fun load(): StationConfig? {
        val blob = context.dataStore.data.first()[prefKey] ?: return null
        return runCatching { fromJson(JSONObject(decrypt(blob))) }.getOrNull()
    }

    suspend fun save(c: StationConfig) {
        val blob = encrypt(toJson(c).toString())
        context.dataStore.edit { it[prefKey] = blob }
    }

    suspend fun clear() {
        context.dataStore.edit { it.remove(prefKey) }
    }

    private fun toJson(c: StationConfig) = JSONObject().apply {
        put("region", c.region.name); put("email", c.email); put("password", c.password)
        put("pk", c.productKey); put("dk", c.deviceKey); put("authKey", c.authKey)
        put("name", c.name); c.lastIp?.let { put("lastIp", it) }
    }

    private fun fromJson(o: JSONObject) = StationConfig(
        region = Region.valueOf(o.getString("region")),
        email = o.getString("email"),
        password = o.getString("password"),
        productKey = o.getString("pk"),
        deviceKey = o.getString("dk"),
        authKey = o.getString("authKey"),
        name = o.optString("name", "Oukitel"),
        lastIp = o.optString("lastIp").ifEmpty { null },
    )

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = c.iv + c.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(blob: String): String {
        val raw = Base64.decode(blob, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }

    private companion object {
        const val ALIAS = "oukitel_station_config"
    }
}
