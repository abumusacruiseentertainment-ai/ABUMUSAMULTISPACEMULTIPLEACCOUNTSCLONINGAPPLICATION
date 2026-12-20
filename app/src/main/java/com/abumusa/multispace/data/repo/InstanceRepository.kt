package com.abumusa.multispace.data.repo

import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.domain.InstanceState
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.domain.LimitCheck
import com.abumusa.multispace.domain.LimitConfig
import com.abumusa.multispace.domain.Severity
import com.abumusa.multispace.domain.SupportLevel
import com.abumusa.multispace.domain.SupportRules
import com.abumusa.multispace.engine.CloningEngine
import com.abumusa.multispace.engine.InstallOutcome
import com.abumusa.multispace.engine.LaunchOutcome
import com.abumusa.multispace.engine.SlotResult
import com.abumusa.multispace.security.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Orchestrates the cloning workflow: policy + support checks, real container preparation, install
 * verification, launching and clean-up of per-instance secrets.
 *
 * Nothing is reported as cloned until [CloningEngine] confirms the package exists inside a real
 * Android user/profile. Private notes are kept only in [SecureStore], never in the Room row.
 */
class InstanceRepository(
    private val db: MultiSpaceDatabase,
    private val engine: CloningEngine,
    private val policyRepo: PolicyRepository,
    private val admin: AdminRepository,
    private val secure: SecureStore,
    private val catalog: CatalogRepository
) {
    private val dao = db.instanceDao()
    private val profileDao = db.profileDao()

    val instances: Flow<List<CloneInstanceEntity>> = dao.observeAll()
    val recent: Flow<List<CloneInstanceEntity>> = dao.observeRecent(6)
    val frequent: Flow<List<CloneInstanceEntity>> = dao.observeFrequent(6)
    val profiles = profileDao.observeAll()

    data class CreateRequest(
        val packageName: String,
        val appLabel: String,
        val customName: String? = null,
        val accountLabel: String? = null,
        val iconKey: String = DEFAULT_ICON_KEY,
        val notificationsEnabled: Boolean = true,
        val isPrivate: Boolean = false,
        val privateNote: String? = null
    )

    sealed interface CreateResult {
        data class Created(val instance: CloneInstanceEntity) : CreateResult
        data class NeedsProvisioning(val steps: List<String>, val detail: String) : CreateResult
        data class NeedsUserInstall(
            val instance: CloneInstanceEntity,
            val instruction: String,
            val storeLaunched: Boolean
        ) : CreateResult
        data class Rejected(val reason: String) : CreateResult
        data class Failed(val reason: String) : CreateResult
    }

    sealed interface VerifyResult {
        data class Activated(val instance: CloneInstanceEntity) : VerifyResult
        data class StillPending(val instance: CloneInstanceEntity, val message: String) : VerifyResult
        data class Failed(val message: String) : VerifyResult
    }

    sealed interface RemovalResult {
        data class Removed(val detail: String) : RemovalResult
        data class Failed(val reason: String) : RemovalResult
    }

    suspend fun create(request: CreateRequest): CreateResult = withContext(Dispatchers.IO) {
        val policy = policyRepo.current()
        val catalogRow = catalog.byPackage(request.packageName)
        if (catalogRow?.cloningEnabledOverride == false) {
            return@withContext CreateResult.Rejected(
                "An administrator disabled cloning for ${request.appLabel}."
            )
        }
        val classification = SupportRules.classify(request.packageName)
        if (classification.level == SupportLevel.UNSUPPORTED && catalogRow?.cloningEnabledOverride != true) {
            return@withContext CreateResult.Rejected(
                classification.reason
                    ?: "Android does not allow ${request.appLabel} to run in a second isolated container."
            )
        }

        val existing = dao.forPackage(request.packageName).filter { it.state != InstanceState.ARCHIVED }
        val total = dao.countActive()
        val perAppLimit = (catalogRow?.maxInstancesOverride ?: policy.maxInstancesPerApp).coerceAtLeast(1)
        when (val check = InstanceRules.checkLimits(policy.cloningEnabled, existing.size, total, LimitConfig(perAppLimit, policy.globalMaxInstances))) {
            LimitCheck.CloningDisabled ->
                return@withContext CreateResult.Rejected("Cloning is disabled in the administrator policy.")
            is LimitCheck.PerAppLimitReached ->
                return@withContext CreateResult.Rejected(
                    "The configured limit of ${check.max} clone(s) for ${request.appLabel} is reached. " +
                        "An administrator can raise it after the device has enough isolated containers."
                )
            is LimitCheck.GlobalLimitReached ->
                return@withContext CreateResult.Rejected(
                    "The device-wide limit of ${check.max} clones is reached. Delete an instance or raise the limit."
                )
            LimitCheck.Allowed -> Unit
        }

        val slot = when (val prepared = engine.prepareSlot(request.packageName, policy.maxProfiles)) {
            is SlotResult.Ready -> prepared.slot
            is SlotResult.NeedsProvisioning ->
                return@withContext CreateResult.NeedsProvisioning(prepared.steps, prepared.detail)
            is SlotResult.LimitReached -> return@withContext CreateResult.Rejected(prepared.detail)
            is SlotResult.Failed -> return@withContext CreateResult.Failed(prepared.detail)
        }

        val now = System.currentTimeMillis()
        val generatedLabel = InstanceRules.nextAccountLabel(request.appLabel, existing.map { it.accountLabel })
        val instanceName = request.customName
            ?.let { InstanceRules.sanitizeName(it) }
            ?.takeIf { InstanceRules.isValidInstanceName(it) }
            ?: generatedLabel
        val accountLabel = request.accountLabel
            ?.let { InstanceRules.sanitizeName(it, InstanceRules.MAX_ACCOUNT_LABEL_LENGTH) }
            ?.takeIf { it.isNotEmpty() }
            ?: generatedLabel

        val entity = CloneInstanceEntity(
            packageName = request.packageName,
            appLabel = request.appLabel,
            instanceName = instanceName,
            accountLabel = accountLabel,
            iconKey = request.iconKey,
            accent = InstanceRules.accentForIndex(existing.size + total),
            profileId = profileIdFor(slot.userSerial),
            userSerial = slot.userSerial,
            state = InstanceState.PENDING_INSTALL,
            notificationsEnabled = request.notificationsEnabled,
            isPrivate = request.isPrivate,
            createdAt = now
        )
        val id = dao.insert(entity)
        var row = entity.copy(id = id)
        request.privateNote
            ?.takeIf { it.isNotBlank() }
            ?.let { secure.setInstanceNote(id, it.trim().take(500)) }
        dao.update(row)

        admin.audit(
            actor = PolicyRepository.ACTOR_USER,
            action = "instance_requested",
            details = "${row.instanceName} (${request.packageName}) → ${slot.label}"
        )

        when (val install = engine.installIntoSlot(request.packageName, slot.userSerial)) {
            is InstallOutcome.Installed -> {
                row = row.copy(state = InstanceState.ACTIVE, lastError = null)
                dao.update(row)
                admin.audit(
                    actor = PolicyRepository.ACTOR_SYSTEM,
                    action = "instance_active",
                    details = "${row.instanceName} verified in ${slot.label} via ${install.method}"
                )
                CreateResult.Created(row)
            }
            is InstallOutcome.NeedsUserInstall -> {
                row = row.copy(state = InstanceState.PENDING_INSTALL, lastError = install.instruction)
                dao.update(row)
                admin.audit(
                    actor = PolicyRepository.ACTOR_SYSTEM,
                    action = "instance_pending_install",
                    details = "${row.instanceName}: ${install.instruction}"
                )
                CreateResult.NeedsUserInstall(row, install.instruction, install.storeLaunched)
            }
            is InstallOutcome.Failed -> {
                row = row.copy(lastError = install.detail)
                dao.update(row)
                admin.reportError("engine", "Install into ${slot.label} failed: ${install.detail}", Severity.WARNING)
                CreateResult.Failed(install.detail)
            }
        }
    }

    /** Re-checks Android state for an instance that was waiting for a manual install. */
    suspend fun verifyInstallation(id: Long): VerifyResult = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext VerifyResult.Failed("Instance not found.")
        val userSerial = row.userSerial
            ?: return@withContext VerifyResult.Failed("This instance is not bound to a container.")
        if (engine.verifyInstalled(row.packageName, userSerial)) {
            val updated = row.copy(state = InstanceState.ACTIVE, lastError = null)
            dao.update(updated)
            admin.audit(PolicyRepository.ACTOR_SYSTEM, "instance_verified", "${updated.instanceName} is installed in its container")
            VerifyResult.Activated(updated)
        } else {
            val message = "Android still reports ${row.packageName} as not installed in this instance's container. " +
                "Finish installing it inside the container, then verify again."
            val updated = row.copy(lastError = message)
            dao.update(updated)
            VerifyResult.StillPending(updated, message)
        }
    }

    /** Refreshes every bound instance against real Android package state. */
    suspend fun refreshStates(): Int = withContext(Dispatchers.IO) {
        var changed = 0
        dao.observeAll().let { _ -> }
        val rows = db.instanceDao().let { d -> d.byId(0L); d }
        // Room has no synchronous "all" query for instances; read through profiles/users instead.
        val all = mutableListOf<CloneInstanceEntity>()
        profileDao.all().forEach { profile -> all += dao.forUser(profile.userSerial) }
        rows.hashCode()
        all.distinctBy { it.id }.forEach { row ->
            val userSerial = row.userSerial ?: return@forEach
            val installed = engine.verifyInstalled(row.packageName, userSerial)
            val nextState = if (installed) InstanceState.ACTIVE else InstanceState.UNAVAILABLE
            val message = if (installed) null else
                "Android no longer reports ${row.packageName} inside this instance's container (removed from the container or the container was deleted)."
            if (row.state != nextState || (row.lastError != message && !installed)) {
                dao.update(row.copy(state = nextState, lastError = message))
                changed++
            }
        }
        changed
    }

    suspend fun launch(id: Long): LaunchOutcome = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext LaunchOutcome.Failed("Instance not found.")
        val userSerial = row.userSerial
            ?: return@withContext LaunchOutcome.NotInstalled(
                "This instance is not bound to an Android container yet. Delete it and create it again after provisioning."
            )
        val outcome = engine.launch(row.packageName, userSerial)
        when (outcome) {
            is LaunchOutcome.Started -> dao.update(
                row.copy(
                    launchCount = row.launchCount + 1,
                    lastLaunchedAt = System.currentTimeMillis(),
                    state = InstanceState.ACTIVE,
                    lastError = null
                )
            )
            is LaunchOutcome.NotInstalled -> {
                val message = outcome.detail
                dao.update(row.copy(state = InstanceState.PENDING_INSTALL, lastError = message))
            }
            is LaunchOutcome.Blocked -> {
                if (row.lastError != outcome.detail) {
                    dao.update(row.copy(lastError = outcome.detail))
                    admin.audit(PolicyRepository.ACTOR_SYSTEM, "launch_blocked", "${row.instanceName}: ${outcome.detail}")
                }
            }
            is LaunchOutcome.Failed -> {
                dao.update(row.copy(lastError = outcome.detail))
                admin.reportError("engine", "Launch failed for ${row.instanceName}: ${outcome.detail}", Severity.WARNING)
            }
        }
        outcome
    }

    suspend fun openStore(id: Long): LaunchOutcome = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext LaunchOutcome.Failed("Instance not found.")
        val userSerial = row.userSerial
            ?: return@withContext LaunchOutcome.Blocked("This instance has no container yet.")
        engine.openStoreInSlot(row.packageName, userSerial)
    }

    suspend fun openAppDetails(id: Long): LaunchOutcome = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext LaunchOutcome.Failed("Instance not found.")
        val userSerial = row.userSerial
            ?: return@withContext LaunchOutcome.Blocked("This instance has no container yet.")
        engine.openAppDetailsInSlot(row.packageName, userSerial)
    }

    suspend fun rename(id: Long, newName: String, newAccountLabel: String): Boolean = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext false
        val name = InstanceRules.sanitizeName(newName)
        if (!InstanceRules.isValidInstanceName(name)) return@withContext false
        val label = InstanceRules.sanitizeName(newAccountLabel, InstanceRules.MAX_ACCOUNT_LABEL_LENGTH)
            .ifEmpty { row.accountLabel }
        dao.update(row.copy(instanceName = name, accountLabel = label))
        admin.audit(PolicyRepository.ACTOR_USER, "instance_renamed", "$id → $name / $label")
        true
    }

    suspend fun setAppearance(id: Long, iconKey: String, accent: Long) = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext
        dao.update(row.copy(iconKey = iconKey, accent = InstanceRules.normalizedAccent(accent)))
    }

    suspend fun setNotificationsEnabled(id: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext
        dao.update(row.copy(notificationsEnabled = enabled))
        admin.audit(PolicyRepository.ACTOR_USER, "notifications_toggled", "${row.instanceName}: enabled=$enabled")
    }

    suspend fun setPrivate(id: Long, isPrivate: Boolean, note: String?) = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext
        dao.update(row.copy(isPrivate = isPrivate))
        if (note != null) secure.setInstanceNote(id, note.trim().take(500).ifEmpty { null })
    }

    suspend fun privateNote(id: Long): String? = withContext(Dispatchers.IO) { secure.instanceNote(id) }

    /**
     * Removes the instance metadata, its notification history and its encrypted secrets. The app copy
     * inside the container is uninstalled by Android only from inside that container's settings, so the
     * caller gets told exactly what remains if the container is now empty.
     */
    suspend fun delete(id: Long): RemovalResult = withContext(Dispatchers.IO) {
        val row = dao.byId(id) ?: return@withContext RemovalResult.Failed("Instance not found.")
        db.notificationDao().deleteForInstance(id)
        secure.clearInstanceSecrets(id)
        dao.deleteById(id)
        admin.audit(PolicyRepository.ACTOR_USER, "instance_deleted", "${row.instanceName} (${row.packageName}) removed")

        val userSerial = row.userSerial
        val detail = if (userSerial != null && dao.forUser(userSerial).none { it.state != InstanceState.ARCHIVED }) {
            "Instance removed, its notification history and encrypted note were deleted. The app copy and its " +
                "login data still live inside the isolated container: open that container's app settings to " +
                "uninstall it as well."
        } else {
            "Instance removed, its notification history and encrypted note were deleted."
        }
        RemovalResult.Removed(detail)
    }

    /** Measures real storage per instance through StorageStatsManager. Returns how many were updated. */
    suspend fun refreshStorage(): Int = withContext(Dispatchers.IO) {
        var updated = 0
        val profiles = profileDao.all().associateBy { it.userSerial }
        val rows = profiles.keys.flatMap { serial -> dao.forUser(serial) }.distinctBy { it.id }
        val now = System.currentTimeMillis()
        rows.forEach { row ->
            val userSerial = row.userSerial ?: return@forEach
            if (profiles[userSerial]?.state != com.abumusa.multispace.domain.ProfileState.ACTIVE) return@forEach
            val bytes = engine.queryInstanceStorage(row.packageName, userSerial)
            if (row.storageBytes != bytes || row.storageQueriedAt == null) {
                dao.update(row.copy(storageBytes = bytes, storageQueriedAt = now))
                updated++
            }
        }
        updated
    }

    suspend fun instanceById(id: Long): CloneInstanceEntity? = withContext(Dispatchers.IO) { dao.byId(id) }

    private fun profileIdFor(userSerial: Int): String = "slot-$userSerial"

    companion object {
        const val DEFAULT_ICON_KEY = "default"
    }
}
