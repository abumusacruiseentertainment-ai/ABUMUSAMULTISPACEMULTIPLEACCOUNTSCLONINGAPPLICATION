package com.abumusa.multispace.data.cloud

import com.abumusa.multispace.domain.UpdateChannel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads an administrator-configured update manifest (plain HTTPS JSON) to tell the user whether a
 * newer published build exists. Multi Space never installs packages silently: it only reports the
 * update, because installing an APK requires the user's confirmation in Android's installer.
 *
 * Manifest shape:
 * {
 *   "channels": { "STABLE": { "versionCode": 2, "versionName": "1.1.0", "minSdk": 29, "url": "https://.../app.apk", "notes": "..." } }
 * }
 */
class UpdateChecker {

    data class UpdateInfo(
        val versionCode: Int,
        val versionName: String,
        val notes: String,
        val url: String
    )

    suspend fun check(manifestUrl: String, sdkInt: Int, channel: UpdateChannel): UpdateInfo? =
        withContext(Dispatchers.IO) {
            val body = fetch(manifestUrl) ?: return@withContext null
            val root = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
            val channels = root.optJSONObject("channels") ?: root
            val entry = channels.optJSONObject(channel.name) ?: return@withContext null
            val minSdk = entry.optInt("minSdk", 1)
            if (sdkInt < minSdk) return@withContext null
            val versionCode = entry.optInt("versionCode", 0)
            if (versionCode <= 0) return@withContext null
            UpdateInfo(
                versionCode = versionCode,
                versionName = entry.optString("versionName", versionCode.toString()),
                notes = entry.optString("notes", ""),
                url = entry.optString("url", "")
            )
        }

    private fun fetch(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            instanceFollowRedirects = true
        }
        try {
            if (connection.responseCode !in 200..299) return null
            val text = connection.inputStream.bufferedReader().use { it.readText() }.take(256 * 1024)
            text.ifBlank { null }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    @Suppress("unused")
    private fun unusedArrayReference(): JSONArray = JSONArray()
}
