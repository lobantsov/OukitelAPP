package dev.oukitelmon.protocol

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object Crypto {
    fun aesEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray =
        cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(plain)

    /** Decrypts AES-CBC. Tolerates bad padding by returning the raw block output. */
    fun aesDecrypt(key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val raw = Cipher.getInstance("AES/CBC/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            doFinal(data)
        }
        if (raw.isEmpty()) return raw
        val n = raw.last().toInt() and 0xFF
        if (n in 1..16 && n <= raw.size && (raw.size - n until raw.size).all { (raw[it].toInt() and 0xFF) == n }) {
            return raw.copyOf(raw.size - n)
        }
        return raw
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) =
        Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        }

    fun sha256Hex(s: String): String = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))
    fun md5Hex(s: String): String = hex(MessageDigest.getInstance("MD5").digest(s.toByteArray()))

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun unhex(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** AES-128 key = Base64.decode(authKey). */
    fun authKeyToKey(authKeyB64: String): ByteArray = Base64.getMimeDecoder().decode(authKeyB64.trim())

    /** p4 login token = SHA256( lowercase-hex(key) + ";" + nonce ). */
    fun loginToken(key: ByteArray, nonce: String): String = sha256Hex(hex(key) + ";" + nonce)
}
