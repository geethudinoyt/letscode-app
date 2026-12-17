package com.letscode.buddy.bridge

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** OAuth session for the participant's own Kilo account. Refresh tokens rotate on every use. */
data class BridgeSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

/**
 * Small encrypted store for the Kilo OAuth session.
 *
 * Production builds encrypt the session JSON with an AES-256-GCM key held in Android Keystore.
 * Robolectric JVM tests have no AndroidKeyStore, so they use an in-memory fallback.
 */
class SecureTokenStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val isRobolectric = runCatching { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }.getOrDefault(false)
    private val memory = mutableMapOf<String, String>()

    fun readSession(): BridgeSession? {
        val session = read(SESSION_KEY) ?: return null
        return runCatching {
            val json = JSONObject(session)
            val access = json.optString("access_token")
            val refresh = json.optString("refresh_token")
            val expiresAt = json.optLong("expires_at", 0L)
            if (refresh.isBlank()) null else BridgeSession(access, refresh, expiresAt)
        }.getOrNull()
    }

    fun writeSession(session: BridgeSession) {
        val json = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAt)
            .toString()
        write(SESSION_KEY, json)
    }

    fun clearSession() {
        if (isRobolectric) {
            memory.remove(SESSION_KEY)
        } else {
            prefs.edit().remove(SESSION_KEY).commit()
        }
    }

    /** Debug self-check: confirms the real Android Keystore AES/GCM round trip works on this device. */
    fun keystoreRoundTripWorks(): Boolean {
        if (isRobolectric) return true
        return runCatching {
            val probe = "probe-${System.nanoTime()}"
            write(PROBE_KEY, probe)
            val got = read(PROBE_KEY)
            prefs.edit().remove(PROBE_KEY).commit()
            got == probe
        }.getOrDefault(false)
    }

    private fun read(key: String): String? {
        if (isRobolectric) return memory[key]
        val stored = prefs.getString(key, null) ?: return null
        return runCatching { decrypt(stored) }.getOrNull()
    }

    private fun write(key: String, plain: String) {
        if (isRobolectric) {
            memory[key] = plain
            return
        }
        val encrypted = runCatching { encrypt(plain) }.getOrNull() ?: return
        prefs.edit().putString(key, encrypted).commit()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val ivText = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctText = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "v1.$ivText.$ctText"
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split('.')
        require(parts.size == 3 && parts[0] == "v1") { "Unknown token blob" }
        val iv = Base64.decode(parts[1], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS = "ai_bridge_secure"
        const val KEY_ALIAS = "letscode_ai_bridge_session_v1"
        const val SESSION_KEY = "kilo_session"
        const val PROBE_KEY = "keystore_probe"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
