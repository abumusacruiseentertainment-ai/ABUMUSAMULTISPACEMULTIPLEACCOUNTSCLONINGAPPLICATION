package com.abumusa.multispace.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.util.concurrent.ConcurrentHashMap

/**
 * Keystore-backed storage for the few sensitive values this app owns: the app-lock PIN hash, the
 * admin PIN hash, per-instance private notes and the optional cloud refresh token.
 *
 * If the Android keystore is unusable (for example a corrupted keystore after a device restore) the
 * store degrades to an in-memory map and reports [Status.encrypted] == false so the UI can warn the
 * user instead of silently pretending secrets are protected. Secrets are never written in plaintext.
 */
class SecureStore(context: Context) {

    data class Status(val encrypted: Boolean, val detail: String)

    private val appContext = context.applicationContext
    private val memoryFallback = ConcurrentHashMap<String, String>()

    private val prefs: SharedPreferences? = runCatching {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrNull()

    val status: Status = if (prefs != null) {
        Status(true, "Secrets are encrypted with an AES-256-GCM key held in the Android keystore.")
    } else {
        Status(false, "Android keystore unavailable: secrets are kept in memory only for this session.")
    }

    private fun read(key: String): String? = runCatching { prefs?.getString(key, null) }.getOrNull() ?: memoryFallback[key]

    private fun write(key: String, value: String?) {
        val stored = runCatching {
            if (value == null) prefs?.edit()?.remove(key)?.apply() else prefs?.edit()?.putString(key, value)?.apply()
            prefs != null
        }.getOrDefault(false)
        if (!stored) {
            if (value == null) memoryFallback.remove(key) else memoryFallback[key] = value
        }
    }

    fun pinHash(): String? = read(KEY_PIN_HASH)
    fun setPinHash(hash: String?) = write(KEY_PIN_HASH, hash)

    fun adminPinHash(): String? = read(KEY_ADMIN_PIN)
    fun setAdminPinHash(hash: String?) = write(KEY_ADMIN_PIN, hash)

    fun instanceNote(instanceId: Long): String? = read("$KEY_NOTE_PREFIX$instanceId")
    fun setInstanceNote(instanceId: Long, note: String?) = write("$KEY_NOTE_PREFIX$instanceId", note)

    fun cloudRefreshToken(): String? = read(KEY_CLOUD_TOKEN)
    fun setCloudRefreshToken(token: String?) = write(KEY_CLOUD_TOKEN, token)

    fun cloudAccountEmail(): String? = read(KEY_CLOUD_EMAIL)
    fun setCloudAccountEmail(email: String?) = write(KEY_CLOUD_EMAIL, email)

    /** Called when an instance is deleted: its private note must not survive the instance. */
    fun clearInstanceSecrets(instanceId: Long) {
        write("$KEY_NOTE_PREFIX$instanceId", null)
    }

    fun clearAll() {
        val keys = runCatching { prefs?.all?.keys?.toList() }.getOrNull().orEmpty()
        keys.forEach { key -> runCatching { prefs?.edit()?.remove(key)?.apply() } }
        memoryFallback.clear()
    }

    private companion object {
        const val FILE_NAME = "multispace_secure"
        const val KEY_PIN_HASH = "app_lock_pin_hash"
        const val KEY_ADMIN_PIN = "admin_gate_pin_hash"
        const val KEY_NOTE_PREFIX = "instance_note_"
        const val KEY_CLOUD_TOKEN = "cloud_refresh_token"
        const val KEY_CLOUD_EMAIL = "cloud_account_email"
    }
}
