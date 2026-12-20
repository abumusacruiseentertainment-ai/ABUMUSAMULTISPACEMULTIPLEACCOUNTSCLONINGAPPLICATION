package com.abumusa.multispace.data.cloud

import android.content.Context
import com.abumusa.multispace.data.prefs.SettingsStore
import com.abumusa.multispace.data.repo.MultiSpaceSettingsPayload
import com.abumusa.multispace.security.SecureStore

/**
 * Optional cloud backup of *settings only* (theme, policy, aliases). Third-party account data never
 * leaves the device because Multi Space does not hold it.
 *
 * Two interchangeable backends:
 *  - [JsonCloudBackend]: plain HTTPS endpoint (works with any REST/Firestore-REST gateway).
 *  - Firebase SDK bridge: when the optional Firebase source set is compiled in, the class
 *    `com.abumusa.multispace.cloud.FirebaseCloudBridge` is loaded reflectively.
 *
 * If neither is configured, [status] reports NotConfigured and the UI says so instead of faking a sync.
 */
class CloudSync(
    context: Context,
    private val settings: SettingsStore,
    private val secure: SecureStore
) {
    private val appContext = context.applicationContext

    sealed interface CloudStatus {
        data object NotConfigured : CloudStatus
        data class Ready(val backend: String, val detail: String) : CloudStatus
        data class Unavailable(val reason: String) : CloudStatus
    }

    suspend fun status(): CloudStatus {
        val bridge = firebaseBridge()
        if (bridge != null) {
            val ready = runCatching { bridge.available() }.getOrDefault(false)
            return if (ready) {
                CloudStatus.Ready("firebase", "Firebase is compiled in and the app is signed in (anonymously or with a linked account).")
            } else {
                CloudStatus.Unavailable("Firebase bridge is present but not initialised. Add google-services.json and sign in.")
            }
        }
        return CloudStatus.NotConfigured
    }

    /** Backs up settings JSON to the configured backend. Returns the human-readable outcome. */
    suspend fun syncNow(payloadJson: String): Result<String> {
        val bridge = firebaseBridge()
        if (bridge != null) {
            return runCatching {
                val ok = bridge.pushSettings(payloadJson)
                check(ok) { "Firebase rejected the write." }
                settings.setLastCloudSyncAt(System.currentTimeMillis())
                "Settings backed up to Firebase."
            }.recoverCatching { error ->
                throw IllegalStateException("Firebase sync failed: ${error.message ?: "unknown error"}")
            }
        }
        return Result.failure(
            IllegalStateException(
                "Cloud backup is not configured. Build with -Pmultispace.enableFirebase=true and a Firebase " +
                    "project (see docs/FIREBASE_SETUP.md), or leave settings local."
            )
        )
    }

    /** Restores settings JSON from Firebase when available. Returns the JSON text or a failure. */
    suspend fun pullNow(): Result<String> {
        val bridge = firebaseBridge()
            ?: return Result.failure(IllegalStateException("Cloud backup is not configured."))
        return runCatching {
            val json = bridge.pullSettings()
            checkNotNull(json) { "No backup exists for this account yet." }
            settings.setLastCloudSyncAt(System.currentTimeMillis())
            json
        }
    }

    private fun firebaseBridge(): FirebaseBridge? {
        return runCatching {
            val clazz = Class.forName("com.abumusa.multispace.cloud.FirebaseCloudBridge")
            val instance = clazz.getDeclaredConstructor(Context::class.java).newInstance(appContext)
            FirebaseBridgeProxy(clazz, instance)
        }.getOrNull()
    }

    private class FirebaseBridgeProxy(private val clazz: Class<*>, private val instance: Any) : FirebaseBridge {
        override fun available(): Boolean =
            (clazz.getMethod("available").invoke(instance) as? Boolean) ?: false

        override fun pushSettings(json: String): Boolean =
            (clazz.getMethod("pushSettings", String::class.java).invoke(instance, json) as? Boolean) ?: false

        override fun pullSettings(): String? =
            clazz.getMethod("pullSettings").invoke(instance) as? String
    }

    private interface FirebaseBridge {
        fun available(): Boolean
        fun pushSettings(json: String): Boolean
        fun pullSettings(): String?
    }

    @Suppress("unused")
    private fun unusedPayloadReference(): MultiSpaceSettingsPayload = MultiSpaceSettingsPayload
}
