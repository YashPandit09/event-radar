package com.yashpandit.eventradar.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * P0 #4: Encrypts Supabase access/refresh tokens using a non-exportable
 * AES-256-GCM key stored in AndroidKeyStore (no deprecated security-crypto dependency).
 * On decryption failure, clears persisted tokens so the user cleanly signs in again.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var memAccessToken: String? = null

    @Volatile
    private var memRefreshToken: String? = null

    var rememberDevice: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER, true)
        set(value) = prefs.edit().putBoolean(KEY_REMEMBER, value).apply()

    var savedEmail: String
        get() = prefs.getString(KEY_EMAIL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_EMAIL, value).apply()

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plain: String): Pair<String, String> {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) to
            Base64.encodeToString(ct, Base64.NO_WRAP)
    }

    private fun decrypt(ivB64: String, ctB64: String): String {
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val ct = Base64.decode(ctB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun readEncrypted(keyPrefix: String): String? {
        val iv = prefs.getString("${keyPrefix}_iv", null) ?: return null
        val ct = prefs.getString("${keyPrefix}_ct", null) ?: return null
        return runCatching { decrypt(iv, ct) }.getOrElse {
            // Corrupted / invalidated key: wipe persisted ciphertext and force clean sign-in.
            clearPersistedTokens()
            null
        }
    }

    fun getAccessToken(): String? = memAccessToken ?: if (rememberDevice) readEncrypted(KEY_AT)?.also { memAccessToken = it } else null

    fun getRefreshToken(): String? = memRefreshToken ?: if (rememberDevice) readEncrypted(KEY_RT)?.also { memRefreshToken = it } else null

    fun hasSession(): Boolean = !getAccessToken().isNullOrBlank() || !getRefreshToken().isNullOrBlank()

    fun saveTokens(accessToken: String?, refreshToken: String?, email: String?, persist: Boolean) {
        rememberDevice = persist
        if (!accessToken.isNullOrBlank()) memAccessToken = accessToken
        if (!refreshToken.isNullOrBlank()) memRefreshToken = refreshToken
        val ed = prefs.edit()
        if (!email.isNullOrBlank()) ed.putString(KEY_EMAIL, email)
        if (persist) {
            runCatching {
                memAccessToken?.let {
                    val (iv, ct) = encrypt(it)
                    ed.putString("${KEY_AT}_iv", iv).putString("${KEY_AT}_ct", ct)
                }
                memRefreshToken?.let {
                    val (iv, ct) = encrypt(it)
                    ed.putString("${KEY_RT}_iv", iv).putString("${KEY_RT}_ct", ct)
                }
            }.onFailure {
                // If keystore encryption fails, keep session in RAM only.
                ed.remove("${KEY_AT}_iv").remove("${KEY_AT}_ct")
                    .remove("${KEY_RT}_iv").remove("${KEY_RT}_ct")
            }
        } else {
            ed.remove("${KEY_AT}_iv").remove("${KEY_AT}_ct")
                .remove("${KEY_RT}_iv").remove("${KEY_RT}_ct")
        }
        // Clean up any legacy plaintext tokens written by earlier app versions.
        ed.remove("access_token").remove("refresh_token")
        ed.apply()
    }

    private fun clearPersistedTokens() {
        prefs.edit()
            .remove("${KEY_AT}_iv").remove("${KEY_AT}_ct")
            .remove("${KEY_RT}_iv").remove("${KEY_RT}_ct")
            .remove("access_token").remove("refresh_token")
            .apply()
    }

    fun clearAll() {
        memAccessToken = null
        memRefreshToken = null
        clearPersistedTokens()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "event_radar_token_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFS_NAME = "event_radar_auth"
        private const val KEY_REMEMBER = "remember_device"
        private const val KEY_EMAIL = "email"
        private const val KEY_AT = "enc_at"
        private const val KEY_RT = "enc_rt"
    }
}
