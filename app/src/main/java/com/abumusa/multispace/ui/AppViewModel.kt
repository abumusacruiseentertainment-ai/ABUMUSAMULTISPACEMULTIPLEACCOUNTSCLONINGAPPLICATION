package com.abumusa.multispace.ui

import android.content.Context
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.abumusa.multispace.data.db.AnnouncementEntity
import com.abumusa.multispace.data.db.AppCatalogEntity
import com.abumusa.multispace.data.db.AuditLogEntity
import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.data.db.ErrorReportEntity
import com.abumusa.multispace.data.db.LocalAccountEntity
import com.abumusa.multispace.data.db.NotificationRecordEntity
import com.abumusa.multispace.data.db.PolicyEntity
import com.abumusa.multispace.data.prefs.SettingsStore
import com.abumusa.multispace.data.repo.CatalogRepository
import com.abumusa.multispace.data.repo.InstanceRepository
import com.abumusa.multispace.data.repo.MultiSpaceSettingsPayload
import com.abumusa.multispace.data.repo.PolicyRepository
import com.abumusa.multispace.di.AppContainer
import com.abumusa.multispace.domain.AppRole
import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.domain.PinHasher
import com.abumusa.multispace.domain.Severity
import com.abumusa.multispace.domain.SubscriptionTier
import com.abumusa.multispace.domain.ThemeMode
import com.abumusa.multispace.domain.UpdateChannel
import com.abumusa.multispace.engine.EngineCapability
import com.abumusa.multispace.engine.LaunchOutcome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Everything the UI needs to render the multi-account dashboard. */
class AppViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<SettingsStore.AppSettings> = container.settings.state
    val instances: StateFlow<List<CloneInstanceEntity>> = container.instances.instances
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recent: StateFlow<List<CloneInstanceEntity>> = container.instances.recent
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val frequent: StateFlow<List<CloneInstanceEntity>> = container.instances.frequent
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val policy: StateFlow<PolicyEntity> = container.policy.policy
        .stateIn(viewModelScope, SharingStarted.Eagerly, PolicyEntity())
    val catalog: StateFlow<List<CatalogRepository.EffectiveApp>> = container.catalog.catalog
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val feed: StateFlow<List<NotificationRecordEntity>> = container.notifications.feed
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val announcements: StateFlow<List<AnnouncementEntity>> = container.admin.announcements
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val audit: StateFlow<List<AuditLogEntity>> = container.admin.audit
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val errors: StateFlow<List<ErrorReportEntity>> = container.admin.errors
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val accounts: StateFlow<List<LocalAccountEntity>> = container.admin.accounts
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _capability = MutableStateFlow(CapabilityUi())
    val capability: StateFlow<CapabilityUi> = _capability.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: MutableSharedFlow<String> = _messages

    private val _adminUnlocked = MutableStateFlow(false)
    val adminUnlocked: StateFlow<Boolean> = _adminUnlocked.asStateFlow()

    private val _cloudStatus = MutableStateFlow("Not checked yet")
    val cloudStatus: StateFlow<String> = _cloudStatus.asStateFlow()

    private val _lock = MutableStateFlow(LockUi(
        hasPin = container.secure.pinHash() != null,
        lockEnabled = container.settings.state.value.appLockEnabled,
        biometric = container.settings.state.value.biometricEnabled,
        locked = false,
        lockedUntil = 0L,
        attemptsLeft = InstanceRules.MAX_PIN_ATTEMPTS,
        storeWarning = if (container.secure.status.encrypted) null else container.secure.status.detail
    ))
    val lock: StateFlow<LockUi> = _lock.asStateFlow()

    init {
        // Requirement: locking engages automatically when the app opens with a PIN configured.
        val s = container.settings.state.value
        if (s.appLockEnabled && container.secure.pinHash() != null) {
            _lock.value = _lock.value.copy(locked = true)
        }
        viewModelScope.launch { container.admin.ensureSeed() }
        refreshCapability()
        viewModelScope.launch {
            refreshStates()
            container.policy.current().let { p ->
                if (p.updateManifestUrl.isNotBlank()) checkForUpdate()
            }
            refreshCloudStatus()
        }
    }

    // ---------------------------------------------------------------- messaging / busy

    private fun notify(message: String) {
        _messages.tryEmit(message)
    }

    // ---------------------------------------------------------------- capability / provisioning

    fun refreshCapability() {
        viewModelScope.launch {
            val maxSlots = container.policy.current().maxProfiles
            val cap = runCatching { container.engine.capability(maxSlots) }.getOrNull() ?: return@launch
            _capability.value = CapabilityUi(
                loaded = true,
                backend = cap.backend,
                adminActive = cap.adminActive,
                existingSlots = cap.existingSlots,
                maxSlots = cap.maxSlots,
                storageAvailable = cap.storageInspectionAvailable,
                summary = cap.summary,
                steps = cap.requiredSteps,
                canCreate = cap.canCreateInstances
            )
        }
    }

    fun provisioningState() = container.provisioning.state()

    fun workProfileIntent(name: String) = container.provisioning.managedProfileIntent(name)

    fun addAdminIntent() = container.provisioning.addAdminIntent()

    fun deviceOwnerCommand(): String = container.provisioning.deviceOwnerCommand()

    fun usageAccessIntent() = container.storage.usageAccessIntent()

    fun notificationListenerEnabled(): Boolean =
        com.abumusa.multispace.data.repo.NotificationRepository.isListenerEnabled(appContext())

    fun notificationListenerSettingsIntent() =
        com.abumusa.multispace.data.repo.NotificationRepository.listenerSettingsIntent()

    fun canUseBiometric(): Boolean = runCatching {
        val manager = androidx.biometric.BiometricManager.from(appContext())
        manager.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
    }.getOrDefault(false)

    private fun appContext(): Context = container.appContext

    // ---------------------------------------------------------------- cloning actions

    fun scanApps() {
        viewModelScope.launch {
            _busy.value = "Scanning installed apps"
            val count = runCatching { container.catalog.scanInstalledApps() }
                .onFailure { notify("Scan failed: ${it.message}") }
                .getOrNull()
            _busy.value = null
            if (count != null) notify("$count installed apps scanned.")
        }
    }

    fun createInstance(request: InstanceRepository.CreateRequest) {
        viewModelScope.launch {
            _busy.value = "Cloning ${request.appLabel}"
            when (val result = container.instances.create(request)) {
                is InstanceRepository.CreateResult.Created ->
                    notify("${result.instance.instanceName} is live in its own container. Sign in there with a new account.")
                is InstanceRepository.CreateResult.NeedsUserInstall ->
                    notify(
                        if (result.storeLaunched) {
                            "Android opened Play Store inside the isolated profile so you can install the copy. " +
                                "Then tap \"Verify install\" on the instance."
                        } else {
                            result.instruction
                        }
                    )
                is InstanceRepository.CreateResult.NeedsProvisioning ->
                    notify("Cloning needs an isolated container first. ${result.detail}")
                is InstanceRepository.CreateResult.Rejected -> notify("Cannot clone: ${result.reason}")
                is InstanceRepository.CreateResult.Failed -> notify("Clone failed: ${result.reason}")
            }
            _busy.value = null
            refreshCapability()
        }
    }

    fun launchInstance(instance: CloneInstanceEntity) {
        viewModelScope.launch {
            _busy.value = "Opening ${instance.instanceName}"
            val outcome = container.instances.launch(instance.id)
            _busy.value = null
            when (outcome) {
                is LaunchOutcome.Started -> Unit
                is LaunchOutcome.NotInstalled -> notify(outcome.detail)
                is LaunchOutcome.Blocked -> notify(outcome.detail)
                is LaunchOutcome.Failed -> notify("Could not open ${instance.instanceName}: ${outcome.detail}")
            }
        }
    }

    fun openStore(instance: CloneInstanceEntity) {
        viewModelScope.launch {
            val outcome = container.instances.openStore(instance.id)
            if (outcome !is LaunchOutcome.Started) {
                notify((outcome as? LaunchOutcome.Blocked)?.detail ?: (outcome as? LaunchOutcome.Failed)?.detail
                    ?: (outcome as? LaunchOutcome.NotInstalled)?.detail ?: "Play Store could not be opened in that profile.")
            }
        }
    }

    fun openAppDetails(instance: CloneInstanceEntity) {
        viewModelScope.launch {
            val outcome = container.instances.openAppDetails(instance.id)
            if (outcome !is LaunchOutcome.Started) {
                notify((outcome as? LaunchOutcome.Blocked)?.detail ?: (outcome as? LaunchOutcome.Failed)?.detail
                    ?: "App settings could not be opened in that profile.")
            }
        }
    }

    fun verifyInstall(instance: CloneInstanceEntity) {
        viewModelScope.launch {
            when (val result = container.instances.verifyInstallation(instance.id)) {
                is InstanceRepository.VerifyResult.Activated -> notify("${result.instance.instanceName} verified inside its container.")
                is InstanceRepository.VerifyResult.StillPending -> notify(result.message)
                is InstanceRepository.VerifyResult.Failed -> notify(result.message)
            }
            refreshCapability()
        }
    }

    fun rename(instance: CloneInstanceEntity, name: String, accountLabel: String) {
        viewModelScope.launch {
            val ok = container.instances.rename(instance.id, name, accountLabel)
            notify(if (ok) "Renamed to $name." else "Name must be 1-32 characters.")
        }
    }

    fun setAppearance(instance: CloneInstanceEntity, iconKey: String, accent: Long) {
        viewModelScope.launch {
            container.instances.setAppearance(instance.id, iconKey, accent)
            notify("Icon updated for ${instance.instanceName}.")
        }
    }

    fun toggleNotifications(instance: CloneInstanceEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.instances.setNotificationsEnabled(instance.id, enabled)
            notify(if (enabled) "Notifications enabled for ${instance.instanceName}." else "Notifications muted for ${instance.instanceName}.")
        }
    }

    fun setPrivate(instance: CloneInstanceEntity, isPrivate: Boolean, note: String?) {
        viewModelScope.launch {
            container.instances.setPrivate(instance.id, isPrivate, note)
            notify(if (isPrivate) "${instance.instanceName} moved to the private space." else "${instance.instanceName} is no longer private.")
        }
    }

    fun deleteInstance(instance: CloneInstanceEntity) {
        viewModelScope.launch {
            when (val result = container.instances.delete(instance.id)) {
                is InstanceRepository.RemovalResult.Removed -> notify(result.detail)
                is InstanceRepository.RemovalResult.Failed -> notify("Could not remove instance: ${result.reason}")
            }
            refreshCapability()
        }
    }

    fun refreshStates() {
        viewModelScope.launch {
            runCatching { container.instances.refreshStates() }
            runCatching { container.catalog.scanInstalledApps() }
        }
    }

    fun refreshStorage() {
        viewModelScope.launch {
            _busy.value = "Measuring storage"
            val updated = runCatching { container.instances.refreshStorage() }
                .onFailure { notify("Storage measurement failed: ${it.message}") }
                .getOrNull()
            _busy.value = null
            if (!_capability.value.storageAvailable) {
                notify("Storage figures need usage access. Grant it in Settings › Special access › Usage access.")
            } else if (updated != null) {
                notify("Storage refreshed for $updated instance(s).")
            }
        }
    }

    fun clearFeed() {
        viewModelScope.launch {
            container.notifications.clearAll()
            notify("Notification history cleared.")
        }
    }

    // ---------------------------------------------------------------- admin / policy

    fun unlockAdmin(pin: String): Boolean {
        val ok = container.admin.verifyAdminPin(pin)
        if (ok) {
            _adminUnlocked.value = true
            viewModelScope.launch { container.admin.audit(PolicyRepository.ACTOR_ADMIN, "admin_unlocked", "Administrator dashboard opened") }
        }
        return ok
    }

    fun lockAdmin() {
        _adminUnlocked.value = false
    }

    fun hasAdminPin(): Boolean = container.admin.hasAdminPin()

    fun setAdminPin(pin: String): Boolean {
        val ok = container.admin.setAdminPin(pin)
        if (!ok) notify("PIN must be 4-8 digits.")
        return ok
    }

    fun clearAdminPin() {
        container.admin.clearAdminPin()
        _adminUnlocked.value = false
        notify("Administrator PIN removed.")
    }

    fun updatePolicy(label: String, transform: (PolicyEntity) -> PolicyEntity) {
        viewModelScope.launch {
            container.policy.update(transform)
            notify(label)
            refreshCapability()
        }
    }

    fun setAppOverride(catalogRow: CatalogRepository.EffectiveApp, enabled: Boolean?, maxInstances: Int?) {
        viewModelScope.launch {
            runCatching { container.catalog.setOverride(catalogRow.packageName, enabled, maxInstances) }
                .onFailure { notify("Override failed: ${it.message}") }
                .onSuccess {
                    notify(
                        if (enabled == null && maxInstances == null) "Overrides cleared for ${catalogRow.label}."
                        else "Override saved for ${catalogRow.label}."
                    )
                }
        }
    }

    fun addAnnouncement(title: String, body: String, pinned: Boolean) {
        viewModelScope.launch {
            container.admin.addAnnouncement(title, body, pinned)
            notify("Announcement published.")
        }
    }

    fun toggleAnnouncement(announcement: AnnouncementEntity, active: Boolean) {
        viewModelScope.launch { container.admin.setAnnouncementActive(announcement.id, active) }
    }

    fun deleteAnnouncement(announcement: AnnouncementEntity) {
        viewModelScope.launch { container.admin.deleteAnnouncement(announcement.id) }
    }

    fun addAccount(name: String, email: String?, role: AppRole) {
        viewModelScope.launch {
            container.admin.addAccount(name, email, role)
            notify("Account added.")
        }
    }

    fun setAccountRole(account: LocalAccountEntity, role: AppRole) {
        viewModelScope.launch { container.admin.setAccountRole(account.id, role) }
    }

    fun setAccountActive(account: LocalAccountEntity, active: Boolean) {
        viewModelScope.launch { container.admin.setAccountActive(account.id, active) }
    }

    fun deleteAccount(account: LocalAccountEntity) {
        viewModelScope.launch {
            val removed = container.admin.deleteAccount(account)
            notify(if (removed) "Account removed." else "At least one owner account must remain.")
        }
    }

    fun clearErrors() {
        viewModelScope.launch {
            container.admin.clearErrors()
            notify("Technical error log cleared.")
        }
    }

    fun checkForUpdate() {
        viewModelScope.launch {
            val p = container.policy.current()
            if (p.updateManifestUrl.isBlank()) {
                notify("No update manifest URL is configured.")
                return@launch
            }
            val result = runCatching { container.updates.check(p.updateManifestUrl, Build.VERSION.SDK_INT, p.updateChannel) }
            result.onSuccess { info ->
                if (info == null) {
                    notify("No compatible update published for this Android version on channel ${p.updateChannel}.")
                } else {
                    notify("Update ${info.versionName} (versionCode ${info.versionCode}) is available: ${info.notes.ifBlank { "no release notes" }}")
                }
            }.onFailure { notify("Update check failed: ${it.message}") }
        }
    }

    // ---------------------------------------------------------------- cloud backup

    fun refreshCloudStatus() {
        viewModelScope.launch {
            _cloudStatus.value = when (val status = container.cloud.status()) {
                is com.abumusa.multispace.data.cloud.CloudSync.CloudStatus.NotConfigured ->
                    "Not configured — settings stay on this device."
                is com.abumusa.multispace.data.cloud.CloudSync.CloudStatus.Ready ->
                    "Ready (${status.backend}) — ${status.detail}"
                is com.abumusa.multispace.data.cloud.CloudSync.CloudStatus.Unavailable ->
                    "Unavailable — ${status.reason}"
            }
        }
    }

    fun syncSettingsNow() {
        viewModelScope.launch {
            val p = container.policy.current()
            val payload = MultiSpaceSettingsPayload.encode(
                settings = container.settings.state.value,
                policyJson = JSONObject().apply {
                    put("cloningEnabled", p.cloningEnabled)
                    put("maxInstancesPerApp", p.maxInstancesPerApp)
                    put("globalMaxInstances", p.globalMaxInstances)
                    put("maxProfiles", p.maxProfiles)
                    put("notificationsCaptureEnabled", p.notificationsCaptureEnabled)
                    put("privateSpaceEnabled", p.privateSpaceEnabled)
                    put("requireAuthForDelete", p.requireAuthForDelete)
                }
            )
            val result = container.cloud.syncNow(payload)
            result.onSuccess { notify(it) }.onFailure { notify(it.message ?: "Cloud sync unavailable.") }
            refreshCloudStatus()
        }
    }

    fun restoreSettingsNow() {
        viewModelScope.launch {
            val result = container.cloud.pullNow()
            result.onSuccess { json ->
                val payload = runCatching { JSONObject(json) }.getOrNull()
                if (payload == null) {
                    notify("Backup payload was not valid JSON.")
                    return@onSuccess
                }
                payload.optString("themeMode").takeIf { it.isNotEmpty() }?.let { mode ->
                    runCatching { container.settings.setThemeMode(com.abumusa.multispace.domain.ThemeMode.valueOf(mode)) }
                }
                if (payload.has("biometricEnabled")) container.settings.setBiometricEnabled(payload.optBoolean("biometricEnabled"))
                if (payload.has("autoLockSeconds")) container.settings.setAutoLockSeconds(payload.optInt("autoLockSeconds", 60))
                if (payload.has("notificationsFeedEnabled")) container.settings.setNotificationsFeedEnabled(payload.optBoolean("notificationsFeedEnabled"))
                val policyJson = payload.optJSONObject("policy")
                if (policyJson != null) {
                    container.policy.update { current ->
                        current.copy(
                            cloningEnabled = policyJson.optBoolean("cloningEnabled", current.cloningEnabled),
                            maxInstancesPerApp = policyJson.optInt("maxInstancesPerApp", current.maxInstancesPerApp).coerceIn(1, 50),
                            globalMaxInstances = policyJson.optInt("globalMaxInstances", current.globalMaxInstances).coerceIn(1, 200),
                            maxProfiles = policyJson.optInt("maxProfiles", current.maxProfiles).coerceIn(1, 16),
                            notificationsCaptureEnabled = policyJson.optBoolean("notificationsCaptureEnabled", current.notificationsCaptureEnabled),
                            privateSpaceEnabled = policyJson.optBoolean("privateSpaceEnabled", current.privateSpaceEnabled),
                            requireAuthForDelete = policyJson.optBoolean("requireAuthForDelete", current.requireAuthForDelete)
                        )
                    }
                }
                notify("Settings restored from backup.")
            }.onFailure { notify(it.message ?: "Cloud restore unavailable.") }
            refreshCloudStatus()
        }
    }

    // ---------------------------------------------------------------- user preferences

    fun setThemeMode(mode: ThemeMode) = container.settings.setThemeMode(mode)

    fun setAppLockEnabled(enabled: Boolean) {
        container.settings.setAppLockEnabled(enabled)
        refreshLockUi()
    }

    fun setBiometricEnabled(enabled: Boolean) {
        container.settings.setBiometricEnabled(enabled)
        refreshLockUi()
    }

    fun setAutoLockSeconds(seconds: Int) = container.settings.setAutoLockSeconds(seconds)

    fun setHidePrivateSpaceBadge(hide: Boolean) = container.settings.setHidePrivateSpaceBadge(hide)

    fun setNotificationsFeedEnabled(enabled: Boolean) = container.settings.setNotificationsFeedEnabled(enabled)

    fun setOnboardingComplete(done: Boolean) = container.settings.setOnboardingComplete(done)

    // ---------------------------------------------------------------- app lock

    fun lockNow() {
        val s = container.settings.state.value
        if (s.appLockEnabled && container.secure.pinHash() != null) {
            _lock.value = _lock.value.copy(locked = true)
        }
    }

    fun refreshLockUi() {
        val s = container.settings.state.value
        _lock.value = _lock.value.copy(
            hasPin = container.secure.pinHash() != null,
            lockEnabled = s.appLockEnabled,
            biometric = s.biometricEnabled
        )
    }

    fun setPin(pin: String): Boolean {
        if (!PinHasher.isValidPin(pin)) {
            notify("PIN must be 4-8 digits.")
            return false
        }
        container.secure.setPinHash(PinHasher.hash(pin))
        refreshLockUi()
        notify("App PIN saved in encrypted storage.")
        return true
    }

    fun clearPin() {
        container.secure.setPinHash(null)
        container.settings.setAppLockEnabled(false)
        refreshLockUi()
        notify("App PIN removed and app lock disabled.")
    }

    fun unlockWithBiometric() {
        if (_lock.value.lockEnabled && _lock.value.hasPin) {
            _lock.value = _lock.value.copy(locked = false, attemptsLeft = InstanceRules.MAX_PIN_ATTEMPTS)
        }
    }

    fun unlockWithPin(pin: String): Boolean {
        val now = System.currentTimeMillis()
        val current = _lock.value
        if (current.locked && now < current.lockedUntil) {
            return false
        }
        if (PinHasher.verify(pin, container.secure.pinHash())) {
            _lock.value = current.copy(locked = false, attemptsLeft = InstanceRules.MAX_PIN_ATTEMPTS, lockedUntil = 0L)
            return true
        }
        val remaining = (current.attemptsLeft - 1).coerceAtLeast(0)
        val lockedUntil = if (remaining == 0) now + LOCKOUT_MS else 0L
        _lock.value = current.copy(
            attemptsLeft = if (remaining == 0) InstanceRules.MAX_PIN_ATTEMPTS else remaining,
            lockedUntil = lockedUntil
        )
        return false
    }

    fun secondsUntilUnlock(): Long {
        val until = _lock.value.lockedUntil
        return ((until - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
    }

    /** True when Android's usage-access grant lets [StorageInspector] measure per-clone storage. */
    fun hasUsageAccessForUi(): Boolean = runCatching { container.storage.hasUsageAccess() }.getOrDefault(false)

    /**
     * Called from the activity when it leaves the foreground. Auto-lock re-engages on return once
     * [SettingsStore.AppSettings.autoLockSeconds] has elapsed (0 means lock immediately).
     */
    fun onAppBackgrounded() {
        _backgroundedAt = System.currentTimeMillis()
    }

    /** Called from the activity when it returns to the foreground; re-engages the lock when due. */
    fun onAppResumed() {
        val s = container.settings.state.value
        val since = _backgroundedAt
        _backgroundedAt = 0L
        if (since > 0L && s.appLockEnabled && container.secure.pinHash() != null) {
            val elapsed = System.currentTimeMillis() - since
            if (s.autoLockSeconds == 0 || elapsed >= s.autoLockSeconds * 1000L) {
                _lock.value = _lock.value.copy(locked = true)
            }
        }
        refreshLockUi()
    }

    private var _backgroundedAt: Long = 0L

    data class CapabilityUi(
        val loaded: Boolean = false,
        val backend: CloneBackend = CloneBackend.UNPROVISIONED,
        val adminActive: Boolean = false,
        val existingSlots: Int = 0,
        val maxSlots: Int = 0,
        val storageAvailable: Boolean = false,
        val summary: String = "",
        val steps: List<String> = emptyList(),
        val canCreate: Boolean = false
    )

    data class LockUi(
        val hasPin: Boolean = false,
        val lockEnabled: Boolean = false,
        val biometric: Boolean = false,
        val locked: Boolean = false,
        val lockedUntil: Long = 0L,
        val attemptsLeft: Int = InstanceRules.MAX_PIN_ATTEMPTS,
        val storeWarning: String? = null
    )

    companion object {
        private const val LOCKOUT_MS = 30_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = AppViewModel(container) as T
            }
    }
}
