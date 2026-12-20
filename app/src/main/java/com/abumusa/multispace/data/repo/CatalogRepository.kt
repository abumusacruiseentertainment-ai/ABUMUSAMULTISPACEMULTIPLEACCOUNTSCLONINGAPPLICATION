package com.abumusa.multispace.data.repo

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.Process
import com.abumusa.multispace.data.db.AppCatalogEntity
import com.abumusa.multispace.data.db.CatalogDao
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.domain.SupportLevel
import com.abumusa.multispace.domain.SupportRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Installed-application catalog. The classification comes from [SupportRules] and can be overridden
 * per package by an administrator; the override is preserved across rescans.
 */
class CatalogRepository(
    context: Context,
    private val db: MultiSpaceDatabase
) {
    private val appContext = context.applicationContext
    private val dao: CatalogDao = db.catalogDao()
    private val packageManager = appContext.packageManager
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)

    /** Effective, UI-facing classification after administrator overrides. */
    data class EffectiveApp(
        val packageName: String,
        val label: String,
        val versionName: String?,
        val isSystemApp: Boolean,
        val level: SupportLevel,
        val reason: String?,
        val cloningEnabledOverride: Boolean?,
        val maxInstancesOverride: Int?,
        val curated: Boolean
    )

    val catalog: Flow<List<EffectiveApp>> = dao.observeAll().map { rows -> rows.map { it.toEffective() } }

    suspend fun byPackage(packageName: String): EffectiveApp? = dao.byPackage(packageName)?.toEffective()

    /**
     * Rescans launchable applications of the current user. Real device state only: the list comes from
     * LauncherApps/PackageManager.
     */
    suspend fun scanInstalledApps(): Int = withContext(Dispatchers.IO) {
        val previous = dao.all().associateBy { it.packageName }
        val now = System.currentTimeMillis()
        val activities = runCatching { launcherApps?.getActivityList(null, Process.myUserHandle()) }.getOrNull().orEmpty()
        val byPackage = activities
            .filter { it.componentName.packageName != appContext.packageName }
            .associateBy { it.componentName.packageName }

        val rows = byPackage.map { (pkg, info) ->
            val classification = SupportRules.classify(pkg)
            val version = runCatching { packageManager.getPackageInfo(pkg, 0).versionName }.getOrNull()
            val system = runCatching {
                (packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM) != 0
            }.getOrDefault(false)
            val label = info.applicationLabel?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: pkg
            val old = previous[pkg]
            AppCatalogEntity(
                packageName = pkg,
                label = label,
                versionName = version,
                isSystemApp = system,
                level = classification.level,
                reason = classification.reason,
                cloningEnabledOverride = old?.cloningEnabledOverride,
                maxInstancesOverride = old?.maxInstancesOverride,
                lastScannedAt = now
            )
        }

        dao.clear()
        if (rows.isNotEmpty()) dao.upsertAll(rows)
        rows.size
    }

    suspend fun setOverride(packageName: String, cloningEnabled: Boolean?, maxInstances: Int?) {
        val existing = dao.byPackage(packageName) ?: return
        dao.upsert(
            existing.copy(
                cloningEnabledOverride = cloningEnabled,
                maxInstancesOverride = maxInstances?.coerceIn(1, 10)
            )
        )
    }

    private fun AppCatalogEntity.toEffective(): EffectiveApp {
        val override = cloningEnabledOverride
        val level = when (override) {
            false -> SupportLevel.UNSUPPORTED
            true -> if (level == SupportLevel.UNSUPPORTED) SupportLevel.LIMITED else level
            null -> level
        }
        val effectiveReason = when {
            override == false -> "Cloning for this app was disabled by the administrator."
            override == true && level == SupportLevel.UNSUPPORTED ->
                "An administrator allowed this app, but Android may still refuse the second container."
            else -> reason
        }
        return EffectiveApp(
            packageName = packageName,
            label = label,
            versionName = versionName,
            isSystemApp = isSystemApp,
            level = level,
            reason = effectiveReason,
            cloningEnabledOverride = override,
            maxInstancesOverride = maxInstancesOverride,
            curated = SupportRules.displayName(packageName) != null || reason != null
        )
    }
}
