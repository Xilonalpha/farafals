package com.synthesis

import com.synthesis.data.local.KeyValueCipher
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** Explicit JVM-only dependency for tests that exercise persistence without Android Keystore. */
internal class TestApiKeyCipher : KeyValueCipher {
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    override fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return "enc:v1:" + Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(plaintext.encodeToByteArray()))
    }

    override fun decrypt(ciphertext: String): String? = runCatching {
        require(ciphertext.startsWith("enc:v1:"))
        val raw = Base64.getDecoder().decode(ciphertext.removePrefix("enc:v1:"))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        cipher.doFinal(raw.copyOfRange(12, raw.size)).decodeToString()
    }.getOrNull()
}
