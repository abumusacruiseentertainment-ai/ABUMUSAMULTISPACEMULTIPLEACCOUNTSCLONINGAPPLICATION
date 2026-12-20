package com.abumusa.multispace.data.repo

import com.abumusa.multispace.data.prefs.SettingsStore
import com.abumusa.multispace.domain.SupportLevel
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serialises user preferences + admin policy + per-app overrides to JSON for cloud backup/restore.
 * No secrets, no PIN hashes and no third-party account data are ever included.
 */
object MultiSpaceSettingsPayload {
    const val VERSION = 1

    fun encode(
        settings: SettingsStore.AppSettings,
        policyJson: JSONObject?,
        overrides: List<Pair<String, JSONObject>> = emptyList()
    ): String = JSONObject().apply {
        put("version", VERSION)
        put("exportedAt", System.currentTimeMillis())
        put("themeMode", settings.themeMode.name)
        put("appLockEnabled", settings.appLockEnabled)
        put("biometricEnabled", settings.biometricEnabled)
        put("autoLockSeconds", settings.autoLockSeconds)
        put("notificationsFeedEnabled", settings.notificationsFeedEnabled)
        put("hidePrivateSpaceBadge", settings.hidePrivateSpaceBadge)
        if (policyJson != null) put("policy", policyJson)
        put("overrides", JSONArray().also { array -> overrides.forEach { array.put(it.second) } })
        put("acceptedSupportLevels", JSONArray().apply { SupportLevel.entries.forEach { put(it.name) } })
    }.toString()

    fun decodeThemeMode(json: String): String? = runCatching {
        JSONObject(json).optString("themeMode").takeIf { it.isNotEmpty() }
    }.getOrNull()
}
