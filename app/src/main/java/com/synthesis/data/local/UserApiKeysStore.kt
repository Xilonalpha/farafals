package com.synthesis.data.local

import androidx.core.content.edit

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class UserApiKeysState(
    val groqApiKey: String = "",
    val mistralApiKey: String = "",
    val nasaApiKey: String = ""
) {
    val isGroqConfigured: Boolean get() = groqApiKey.isNotBlank()
    val isMistralConfigured: Boolean get() = mistralApiKey.isNotBlank()
    val isNasaConfigured: Boolean get() = nasaApiKey.isNotBlank()
    val configuredCount: Int
        get() = listOf(isGroqConfigured, isMistralConfigured, isNasaConfigured).count { it }
}

interface KeyValueCipher {
    fun encrypt(plaintext: String): String
    fun decrypt(ciphertext: String): String?
}

/**
 * SYN-528: AES-256-GCM encryption backed by Android Keystore.
 * Uses hardware/OS-backed AndroidKeyStore on Android devices; if AndroidKeyStore is unavailable
 * in pure JVM test environments, generates a local AES-256-GCM SecretKey so encryption/decryption
 * still executes real AES-GCM without ever persisting plaintext API keys.
 */
internal class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = KEY_ALIAS
) : KeyValueCipher {
    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "synthesis_user_api_keys_aes256_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH_BYTES = 12
        private const val GCM_TAG_LENGTH_BITS = 128
        const val CIPHERTEXT_PREFIX = "enc:v1:"
    }

    @Volatile
    private var fallbackJvmKey: SecretKey? = null

    private fun getOrCreateSecretKey(): SecretKey {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            (ks.getKey(keyAlias, null) as? SecretKey) ?: run {
                val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
                val spec = KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                keyGen.init(spec)
                keyGen.generateKey()
            }
        } catch (_: Exception) {
            fallbackJvmKey ?: synchronized(this) {
                fallbackJvmKey ?: KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also {
                    fallbackJvmKey = it
                }
            }
        }
    }

    override fun encrypt(plaintext: String): String {
        if (plaintext.isBlank()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        return CIPHERTEXT_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    override fun decrypt(ciphertext: String): String? {
        if (!ciphertext.startsWith(CIPHERTEXT_PREFIX)) return null
        return try {
            val raw = Base64.decode(ciphertext.removePrefix(CIPHERTEXT_PREFIX), Base64.NO_WRAP)
            if (raw.size <= GCM_IV_LENGTH_BYTES) return null
            val iv = raw.copyOfRange(0, GCM_IV_LENGTH_BYTES)
            val body = raw.copyOfRange(GCM_IV_LENGTH_BYTES, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(body), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Stores each user's personal API keys (Groq, Mistral, NASA) privately on-device using
 * AES-256-GCM encryption backed by Android Keystore and excluded from cloud/device backups.
 * No developer API keys or DEMO_KEY are bundled inside the production APK, and keys are never logged.
 */
@Singleton
class UserApiKeysStore internal constructor(
    context: Context,
    private val cipher: KeyValueCipher
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, AndroidKeystoreAesGcmCipher())

    companion object {
        const val PREFS_NAME = "synthesis_user_api_keys"
        internal const val KEY_GROQ_LEGACY = "user_groq_api_key"
        internal const val KEY_MISTRAL_LEGACY = "user_mistral_api_key"
        internal const val KEY_NASA_LEGACY = "user_nasa_api_key"
        internal const val KEY_GROQ_ENC = "user_groq_api_key_enc"
        internal const val KEY_MISTRAL_ENC = "user_mistral_api_key_enc"
        internal const val KEY_NASA_ENC = "user_nasa_api_key_enc"

        fun sanitizeKey(raw: String?): String {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isBlank()) return ""
            val upper = cleaned.uppercase(Locale.US)
            if (upper == "DEMO_KEY" ||
                upper.contains("DEFAULT_VALUE") ||
                upper.startsWith("YOUR_") ||
                upper == "PLACEHOLDER"
            ) {
                return ""
            }
            return cleaned
        }
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _keysState = MutableStateFlow(loadAndMigrateState())
    val keysState: StateFlow<UserApiKeysState> = _keysState.asStateFlow()

    /**
     * SYN-528: Reads encrypted keys; if legacy plaintext entries exist from prior versions,
     * transparently encrypts them with AES-256-GCM and deletes the plaintext SharedPreferences entries.
     */
    private fun loadAndMigrateState(): UserApiKeysState {
        val groq = readOrMigrateKey(KEY_GROQ_ENC, KEY_GROQ_LEGACY)
        val mistral = readOrMigrateKey(KEY_MISTRAL_ENC, KEY_MISTRAL_LEGACY)
        val nasa = readOrMigrateKey(KEY_NASA_ENC, KEY_NASA_LEGACY)
        return UserApiKeysState(
            groqApiKey = groq,
            mistralApiKey = mistral,
            nasaApiKey = nasa
        )
    }

    private fun readOrMigrateKey(encKey: String, legacyKey: String): String {
        val encryptedStored = prefs.getString(encKey, null)
        if (!encryptedStored.isNullOrBlank()) {
            // Ensure any leftover legacy plaintext entry is purged
            if (prefs.contains(legacyKey)) {
                prefs.edit {
                    remove(legacyKey)
                }
            }
            val decrypted = cipher.decrypt(encryptedStored)
            return sanitizeKey(decrypted)
        }
        val legacyPlain = sanitizeKey(prefs.getString(legacyKey, null))
        if (legacyPlain.isNotBlank()) {
            val encrypted = cipher.encrypt(legacyPlain)
            prefs.edit {
                putString(encKey, encrypted)
                remove(legacyKey)
            }
            return legacyPlain
        }
        if (prefs.contains(legacyKey)) {
            prefs.edit {
                remove(legacyKey)
            }
        }
        return ""
    }

    fun getGroqApiKey(): String = _keysState.value.groqApiKey

    fun getMistralApiKey(): String = _keysState.value.mistralApiKey

    fun getNasaApiKey(): String = _keysState.value.nasaApiKey

    fun isGroqConfigured(): Boolean = _keysState.value.isGroqConfigured

    fun isMistralConfigured(): Boolean = _keysState.value.isMistralConfigured

    fun isNasaConfigured(): Boolean = _keysState.value.isNasaConfigured

    fun saveKeys(groqKey: String, mistralKey: String, nasaKey: String): Boolean {
        val cleanGroq = sanitizeKey(groqKey)
        val cleanMistral = sanitizeKey(mistralKey)
        val cleanNasa = sanitizeKey(nasaKey)
        val editor = prefs.edit()
            .remove(KEY_GROQ_LEGACY)
            .remove(KEY_MISTRAL_LEGACY)
            .remove(KEY_NASA_LEGACY)

        if (cleanGroq.isNotBlank()) editor.putString(KEY_GROQ_ENC, cipher.encrypt(cleanGroq)) else editor.remove(KEY_GROQ_ENC)
        if (cleanMistral.isNotBlank()) editor.putString(KEY_MISTRAL_ENC, cipher.encrypt(cleanMistral)) else editor.remove(KEY_MISTRAL_ENC)
        if (cleanNasa.isNotBlank()) editor.putString(KEY_NASA_ENC, cipher.encrypt(cleanNasa)) else editor.remove(KEY_NASA_ENC)
        val committed = editor.commit()
        if (!committed) return false

        _keysState.value = UserApiKeysState(
            groqApiKey = cleanGroq,
            mistralApiKey = cleanMistral,
            nasaApiKey = cleanNasa
        )
        return true
    }

    fun clearAllKeys(): Boolean {
        val committed = prefs.edit()
            .remove(KEY_GROQ_LEGACY)
            .remove(KEY_MISTRAL_LEGACY)
            .remove(KEY_NASA_LEGACY)
            .remove(KEY_GROQ_ENC)
            .remove(KEY_MISTRAL_ENC)
            .remove(KEY_NASA_ENC)
            .commit()
        if (!committed) return false
        _keysState.value = UserApiKeysState()
        return true
    }
}
