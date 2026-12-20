package com.abumusa.multispace.engine

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings

/**
 * Real per-instance storage measurement. Android only exposes another package's storage figures to
 * callers holding usage access, so when that access is missing the result is null ("Not available")
 * instead of a made-up number.
 */
class StorageInspector(context: Context) {

    private val appContext = context.applicationContext
    private val appOps = appContext.getSystemService(AppOpsManager::class.java)
    private val storageStats = appContext.getSystemService(StorageStatsManager::class.java)

    fun hasUsageAccess(): Boolean {
        val ops = appOps ?: return false
        val mode = runCatching {
            ops.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun instanceBytes(packageName: String, storageSerial: Long): Long? {
        if (!hasUsageAccess()) return null
        val manager = storageStats ?: return null
        return runCatching {
            val stats = manager.queryStatsForUser(storageSerial.toInt(), packageName)
            stats.dataBytes + stats.cacheBytes
        }.getOrNull()
    }

    fun slotBytes(storageSerial: Long): Long? {
        if (!hasUsageAccess()) return null
        val manager = storageStats ?: return null
        return runCatching {
            val stats = manager.queryStatsForUser(storageSerial.toInt(), Process.myUid().toString())
            stats.totalBytes
        }.getOrNull() ?: runCatching {
            manager.queryStatsForUser(storageSerial.toInt(), appContext.packageName).totalBytes
        }.getOrNull()
    }

    fun usageAccessIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
