package com.abumusa.multispace.engine

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.abumusa.multispace.data.db.DeviceProfileEntity
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.domain.ProfileKind
import com.abumusa.multispace.domain.ProfileState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Real Android isolation engine.
 *
 * Containers are actual Android users / profiles. Nothing here simulates success:
 *  - a slot only exists if Android reports the profile and Multi Space owns it;
 *  - an install only counts when Android confirms the package is enabled in the target user;
 *  - a launch only reports Started after Android accepted the activity start.
 *
 * Android grants a normal phone at most one extra container (the work profile). A second copy of the
 * SAME application needs a second container, so when only one exists the engine returns
 * [SlotResult.LimitReached] with the technical explanation rather than pretending it cloned.
 */
class AndroidCloningEngine(
    context: Context,
    private val provisioning: ProvisioningManager,
    private val storage: StorageInspector,
    database: MultiSpaceDatabase
) : CloningEngine {

    private val appContext: Context = context.applicationContext
    private val launcherApps = appContext.getSystemService(android.content.pm.LauncherApps::class.java)
    private val userManager = appContext.getSystemService(UserManager::class.java)
    private val crossProfileApps = appContext.getSystemService(android.content.pm.CrossProfileApps::class.java)
    private val profileDao = database.profileDao()
    private val instanceDao = database.instanceDao()

    override fun provisioningState(): ProvisioningState = provisioning.state()

    override suspend fun capability(maxSlots: Int): EngineCapability = withContext(Dispatchers.IO) {
        val state = provisioning.state()
        val slots = discoverSlots()
        syncProfiles(slots)
        val effectiveMax = effectiveMaxSlots(state.backend, maxSlots)
        val summary = when {
            state.backend == CloneBackend.UNPROVISIONED ->
                "Isolation is not available yet: Multi Space has no device-owner or profile-owner privilege, " +
                    "so Android will not create an isolated container for cloned accounts."
            slots.isEmpty() ->
                "${state.detail} No isolated container exists yet; the first clone creates one."
            else ->
                "${state.detail} ${slots.size} isolated container(s) exist; Android allows at most " +
                    "$effectiveMax on this device, and each container can host only one copy of a given app."
        }
        EngineCapability(
            backend = state.backend,
            adminActive = state.adminActive,
            existingSlots = slots.size,
            maxSlots = effectiveMax,
            storageInspectionAvailable = storage.hasUsageAccess(),
            summary = summary,
            requiredSteps = requiredSteps(state.backend, slots.size)
        )
    }

    override suspend fun prepareSlot(packageName: String, maxSlots: Int): SlotResult = withContext(Dispatchers.IO) {
        val state = provisioning.state()
        if (state.backend == CloneBackend.UNPROVISIONED) {
            return@withContext SlotResult.NeedsProvisioning(
                steps = requiredSteps(state.backend, 0),
                detail = state.detail
            )
        }

        val slots = discoverSlots()
        syncProfiles(slots)
        val limit = effectiveMaxSlots(state.backend, maxSlots)
        val takenSerials = instanceDao.forPackage(packageName)
            .filter { it.state != com.abumusa.multispace.domain.InstanceState.ARCHIVED }
            .mapNotNull { it.userSerial }
            .toSet()

        // A container that does not already host this package can be used directly (including ones the
        // user created in Android Settings).
        val reusable = slots.firstOrNull { slot ->
            slot.userSerial !in takenSerials && !isInstalledIn(packageName, handleOf(slot.userSerial))
        }
        if (reusable != null) {
            return@withContext SlotResult.Ready(reusable.toSlot())
        }

        // No free container: device owners may be able to add a secondary user on platforms that allow it.
        if (state.backend == CloneBackend.DEVICE_OWNER && slots.size < limit) {
            val created = tryCreateSecondaryUser(slots.size + 1)
            if (created != null) return@withContext SlotResult.Ready(created)
        }

        val detail = when {
            slots.isEmpty() && state.backend == CloneBackend.MANAGED_PROFILE_OWNER ->
                "Android has no work profile on this device yet. Creating it is a one-time consent step."
            slots.isEmpty() ->
                "No isolated container exists yet and Android refused to add one programmatically. " +
                    "Configure the work profile or add a user, then try again."
            slots.size >= limit ->
                "All $limit isolated container(s) Android allows on this device are already in use. " +
                    "The existing container already holds a copy of $packageName and Android does not permit " +
                    "a second copy of the same app inside one container."
            else ->
                "Every existing container already holds a copy of $packageName. One Android user can host " +
                    "only one installation of a package (that is what isolates its data), so an additional " +
                    "clone needs an additional Android user/profile. Device owner mode is what lets Multi Space " +
                    "add more of them on supported builds."
        }
        if (slots.isEmpty() && state.backend == CloneBackend.MANAGED_PROFILE_OWNER) {
            SlotResult.NeedsProvisioning(steps = requiredSteps(state.backend, 0), detail = detail)
        } else {
            SlotResult.LimitReached(detail)
        }
    }

    override suspend fun installIntoSlot(packageName: String, userSerial: Int): InstallOutcome =
        withContext(Dispatchers.IO) {
            val handle = handleOf(userSerial)
                ?: return@withContext InstallOutcome.Failed(
                    "The isolated container bound to this instance no longer exists on the device."
                )
            if (isInstalledIn(packageName, handle)) {
                return@withContext InstallOutcome.Installed(
                    method = "verified",
                    detail = "Android already had $packageName enabled in this container."
                )
            }

            // Route 1: ask Android to install an existing package into the target user (needs device
            // owner / cross-user install rights).
            val crossUser = tryInstallExisting(packageName, handle)
            if (crossUser.first && isInstalledIn(packageName, handle)) {
                return@withContext InstallOutcome.Installed(
                    method = "cross_user_install",
                    detail = "Android installed the existing package into the container."
                )
            }

            // Route 2: open the store INSIDE the container through our trampoline activity, then let the
            // user install there. Inside the profile the install targets the profile's own user.
            val store = openStoreInSlot(packageName, userSerial)
            val storeLaunched = store is LaunchOutcome.Started
            val extra = if (crossUser.second.isNotBlank()) " (${crossUser.second})" else ""
            InstallOutcome.NeedsUserInstall(
                instruction = if (storeLaunched) {
                    "The store was opened inside this cloned container. Install $packageName there and sign in " +
                        "with the additional account, then tap Verify installation.$extra"
                } else {
                    "Open the app drawer for the Multi Space container (work profile tab or the isolated user), " +
                        "install $packageName from the store in that container, sign in with the additional " +
                        "account, then tap Verify installation.$extra"
                },
                storeLaunched = storeLaunched
            )
        }

    override suspend fun verifyInstalled(packageName: String, userSerial: Int): Boolean =
        withContext(Dispatchers.IO) {
            val handle = handleOf(userSerial) ?: return@withContext false
            isInstalledIn(packageName, handle)
        }

    override suspend fun launch(packageName: String, userSerial: Int): LaunchOutcome =
        withContext(Dispatchers.IO) {
            val slot = discoverSlots().firstOrNull { it.userSerial == userSerial }
                ?: return@withContext LaunchOutcome.Blocked(
                    "This instance is not bound to an existing Android container any more. Delete the " +
                        "instance and create it again so Android can bind it to a container."
                )
            val handle = handleOf(userSerial)
                ?: return@withContext LaunchOutcome.Blocked("The container for this instance cannot be resolved.")

            if (!isInstalledIn(packageName, handle)) {
                return@withContext LaunchOutcome.NotInstalled(
                    "$packageName is not installed in ${slot.label}, so there is nothing to launch yet."
                )
            }

            // Route 1: our own trampoline activity running inside the container starts the clone locally.
            // This is how a work-profile clone is launched without privileged cross-user permissions.
            val trampoline = startTrampoline(packageName, CloneTrampolineActivity.ACTION_LAUNCH, handle)
            if (trampoline.first) {
                return@withContext LaunchOutcome.Started("in_profile_trampoline")
            }

            // Route 2: start the activity directly from a context bound to the target user. Only works
            // when the platform grants cross-user start rights (device-owner builds).
            val direct = startDirectlyInUser(packageName, handle)
            if (direct.first) {
                return@withContext LaunchOutcome.Started("cross_user_start")
            }

            LaunchOutcome.Blocked(
                "${slot.label} is isolated, so only Android can start its apps. Multi Space could not " +
                    "start $packageName there: ${trampoline.second.ifBlank { direct.second }}. " +
                    "Grant cross-profile access for Multi Space, or open the app from that container's own " +
                    "app drawer (the work profile tab)."
            )
        }

    override suspend fun openStoreInSlot(packageName: String, userSerial: Int): LaunchOutcome =
        withContext(Dispatchers.IO) {
            val handle = handleOf(userSerial)
                ?: return@withContext LaunchOutcome.Blocked("The container for this instance no longer exists.")
            val trampoline = startTrampoline(packageName, CloneTrampolineActivity.ACTION_STORE, handle)
            if (trampoline.first) return@withContext LaunchOutcome.Started("in_profile_trampoline")

            val direct = startStoreDirectly(packageName, handle)
            if (direct.first) return@withContext LaunchOutcome.Started("cross_user_start")

            LaunchOutcome.Blocked(
                "Could not open the store inside the container: ${trampoline.second.ifBlank { direct.second }}"
            )
        }

    override suspend fun openAppDetailsInSlot(packageName: String, userSerial: Int): LaunchOutcome =
        withContext(Dispatchers.IO) {
            val handle = handleOf(userSerial)
                ?: return@withContext LaunchOutcome.Blocked("The container for this instance no longer exists.")
            val trampoline = startTrampoline(packageName, CloneTrampolineActivity.ACTION_APP_DETAILS, handle)
            if (trampoline.first) return@withContext LaunchOutcome.Started("in_profile_trampoline")
            LaunchOutcome.Blocked("Could not open the app's system settings inside the container: ${trampoline.second}")
        }

    override suspend fun removeSlot(userSerial: Int): RemoveSlotOutcome = withContext(Dispatchers.IO) {
        val slot = discoverSlots().firstOrNull { it.userSerial == userSerial }
            ?: return@withContext RemoveSlotOutcome.Blocked("The container is already gone from the device.")
        val handle = handleOf(userSerial)
            ?: return@withContext RemoveSlotOutcome.Blocked("The container cannot be resolved.")

        when (slot.kind) {
            ProfileKind.MANAGED_PROFILE -> {
                // wipeData is only permitted from a DevicePolicyManager bound to the profile itself; a
                // manager obtained from the primary user fails safely with SecurityException.
                val wiped = runCatching {
                    val profileContext = appContext.createPackageContextAsUser(appContext.packageName, 0, handle)
                    val profileDpm = profileContext.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                    profileDpm?.wipeData(0)
                    true
                }
                if (wiped.getOrDefault(false)) {
                    profileDao.delete("slot-$userSerial")
                    RemoveSlotOutcome.Removed(
                        "The work profile and everything inside it (all cloned app data and sessions) was wiped."
                    )
                } else {
                    RemoveSlotOutcome.Blocked(
                        "Android only lets the profile owner wipe its own profile from inside it. Remove the " +
                            "work profile from Settings → Accounts/Work profile instead. Reason: " +
                            (wiped.exceptionOrNull()?.let { describe(it) } ?: "wipeData refused")
                    )
                }
            }
            ProfileKind.SECONDARY_USER -> RemoveSlotOutcome.Blocked(
                "Android does not expose user deletion to third-party apps. Remove this user from " +
                    "Settings → System → Multiple users. Reason: ${describe(SecurityException("MANAGE_USERS not granted"))}"
            )
        }
    }

    override suspend fun queryInstanceStorage(packageName: String, userSerial: Int): Long? =
        withContext(Dispatchers.IO) {
            val serial = storageSerialOf(userSerial) ?: return@withContext null
            storage.instanceBytes(packageName, serial)
        }

    override suspend fun querySlotStorage(userSerial: Int): Long? = withContext(Dispatchers.IO) {
        val serial = storageSerialOf(userSerial) ?: return@withContext null
        storage.slotBytes(serial)
    }

    // ---------------------------------------------------------------- slots

    private fun effectiveMaxSlots(backend: CloneBackend, requested: Int): Int = when (backend) {
        CloneBackend.DEVICE_OWNER -> requested.coerceAtLeast(1)
        // The platform exposes exactly one work profile to a profile owner.
        CloneBackend.MANAGED_PROFILE_OWNER -> 1
        CloneBackend.UNPROVISIONED -> 0
    }

    private fun requiredSteps(backend: CloneBackend, slotCount: Int): List<String> = when (backend) {
        CloneBackend.UNPROVISIONED -> listOf(
            "Step 1: enable the Multi Space device admin so Android accepts it as an administrator.",
            "Step 2a (no computer): create a work profile. This gives one isolated container for cloned accounts.",
            "Step 2b (multi-container): set Multi Space as device owner on a fresh device with: " +
                provisioning.deviceOwnerCommand(),
            "Step 3: return here and create the clone."
        )
        CloneBackend.MANAGED_PROFILE_OWNER -> if (slotCount == 0) listOf(
            "Create the work profile through the consent dialog; it becomes the isolated container."
        ) else emptyList()
        CloneBackend.DEVICE_OWNER -> emptyList()
    }

    private suspend fun discoverSlots(): List<IsolationSlot> {
        val self = Process.myUserHandle()
        val profiles = runCatching { launcherApps?.profiles }.getOrNull().orEmpty()
        val deviceOwner = provisioning.isDeviceOwner()
        return profiles.filter { it != self }.mapNotNull { handle ->
            val managed = provisioning.isProfileOwnerOf(handle)
            if (!managed && !deviceOwner) return@mapNotNull null
            val serial = runCatching { userManager?.getSerialNumberForUser(handle) }.getOrNull() ?: -1L
            IsolationSlot(
                userSerial = handle.hashCode(),
                storageSerial = serial,
                kind = if (managed) ProfileKind.MANAGED_PROFILE else ProfileKind.SECONDARY_USER,
                label = if (managed) "Work profile" else "Isolated user #${handle.hashCode()}"
            )
        }
    }

    private suspend fun syncProfiles(slots: List<IsolationSlot>) {
        val existing = profileDao.all().associateBy { it.userSerial }
        slots.forEach { slot ->
            val id = "slot-${slot.userSerial}"
            val previous = existing[slot.userSerial]
            val row = DeviceProfileEntity(
                id = id,
                userSerial = slot.userSerial,
                storageSerial = slot.storageSerial,
                displayName = previous?.displayName ?: slot.label,
                kind = slot.kind,
                state = ProfileState.ACTIVE,
                createdAt = previous?.createdAt ?: System.currentTimeMillis()
            )
            if (previous == null || previous != row) profileDao.upsert(row)
        }
        existing.values
            .filter { row -> slots.none { it.userSerial == row.userSerial } }
            .forEach { row -> profileDao.delete(row.id) }
    }

    private suspend fun tryCreateSecondaryUser(index: Int): IsolationSlot? {
        val manager = userManager ?: return null
        return runCatching {
            val handle = manager.createUser("Multi Space $index", 0)
            val serial = manager.getSerialNumberForUser(handle)
            IsolationSlot(
                userSerial = handle.hashCode(),
                storageSerial = serial,
                kind = ProfileKind.SECONDARY_USER,
                label = "Isolated user $index"
            )
        }.getOrNull()
    }

    private suspend fun handleOf(userSerial: Int): UserHandle? =
        discoverSlots().firstOrNull { it.userSerial == userSerial }?.let { slot ->
            runCatching { launcherApps?.profiles?.firstOrNull { it.hashCode() == slot.userSerial } }.getOrNull()
        }

    private suspend fun storageSerialOf(userSerial: Int): Long? =
        discoverSlots().firstOrNull { it.userSerial == userSerial }?.storageSerial?.takeIf { it >= 0L }

    private fun IsolationSlot.toSlot(): IsolationSlot = this

    // ---------------------------------------------------------------- install / launch primitives

    private fun isInstalledIn(packageName: String, handle: UserHandle): Boolean {
        val launcher = launcherApps
        if (launcher != null) {
            val viaLauncher = runCatching { launcher.isPackageEnabled(packageName, handle) }.getOrNull()
            if (viaLauncher == true) return true
        }
        // Fallback for packages without a launcher entry, or when LauncherApps is restricted.
        return runCatching {
            val userContext = appContext.createPackageContextAsUser(packageName, 0, handle)
            @Suppress("DEPRECATION")
            val info = userContext.packageManager.getPackageInfo(packageName, 0)
            info != null
        }.getOrDefault(false)
    }

    private suspend fun tryInstallExisting(packageName: String, handle: UserHandle): Pair<Boolean, String> {
        val userId = handle.hashCode()
        val installer = appContext.packageManager.packageInstaller
        val result = CompletableDeferred<Pair<Int, String>>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent == null) return
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                if (!result.isCompleted) result.complete(status to message)
            }
        }

        val registered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(ACTION_INSTALL_STATUS),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.isSuccess
        if (!registered) {
            return false to "Android did not accept the install callback receiver."
        }

        return try {
            val pending = PendingIntent.getBroadcast(
                appContext,
                REQUEST_INSTALL,
                Intent(ACTION_INSTALL_STATUS).setPackage(appContext.packageName),
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_MUTABLE
            )
            @Suppress("DEPRECATION")
            installer.installExistingPackage(pending.intentSender, packageName, 0, userId)
            val outcome = withTimeoutOrNull(20_000L) { result.await() }
            if (outcome == null) {
                false to "Android did not answer the cross-user install request in time."
            } else if (outcome.first == PackageInstaller.STATUS_SUCCESS) {
                true to ""
            } else {
                false to "${outcome.second.ifBlank { "status ${outcome.first}" }}"
            }
        } catch (se: SecurityException) {
            false to "Android refused the cross-user install (${describe(se)}). Device owner plus the " +
                "INTERACT_ACROSS_USERS permission is what unlocks automatic installation."
        } catch (t: Throwable) {
            false to describe(t)
        } finally {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    private suspend fun startTrampoline(
        packageName: String,
        action: String,
        handle: UserHandle
    ): Pair<Boolean, String> {
        val cross = crossProfileApps
            ?: return false to "Android reports no cross-profile channel on this device."
        if (!runCatching { cross.canInteractAcrossProfiles() }.getOrDefault(false)) {
            return false to "Multi Space is not allowed to interact across profiles yet (approve the " +
                "cross-profile prompt in Settings → Multi Space)."
        }
        if (!isInstalledIn(appContext.packageName, handle)) {
            return false to "Multi Space itself is not installed inside that container, so it cannot start " +
                "apps there."
        }
        val intent = Intent(appContext, CloneTrampolineActivity::class.java).apply {
            putExtra(CloneTrampolineActivity.EXTRA_PACKAGE, packageName)
            putExtra(CloneTrampolineActivity.EXTRA_ACTION, action)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            cross.startActivity(intent, handle)
            true to ""
        }.getOrElse { error -> false to describe(error) }
    }

    private suspend fun startDirectlyInUser(packageName: String, handle: UserHandle): Pair<Boolean, String> {
        val launchIntent = firstLaunchIntent(packageName, handle) ?: return false to
            "$packageName exposes no launchable activity in that container."
        return runCatching {
            val userContext = appContext.createPackageContextAsUser(packageName, 0, handle)
            userContext.startActivity(launchIntent)
            true to ""
        }.getOrElse { error -> false to describe(error) }
    }

    private suspend fun startStoreDirectly(packageName: String, handle: UserHandle): Pair<Boolean, String> {
        val market = Intent(Intent.ACTION_VIEW).apply {
            setData(android.net.Uri.parse("market://details?id=$packageName"))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        return runCatching {
            val storeContext = appContext.createPackageContextAsUser("com.android.vending", 0, handle)
            storeContext.startActivity(market)
            true to ""
        }.getOrElse { error -> false to describe(error) }
    }

    private fun firstLaunchIntent(packageName: String, handle: UserHandle): Intent? {
        val launcher = launcherApps ?: return null
        val info = runCatching { launcher.getActivityList(packageName, handle) }.getOrNull()?.firstOrNull()
        val component = info?.componentName?.let { android.content.ComponentName(it.packageName, it.className) }
            ?: return null
        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setComponent(component)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
    }

    private fun describe(error: Throwable): String =
        "${error::class.java.simpleName}: ${error.message ?: "no details"}"

    private companion object {
        const val ACTION_INSTALL_STATUS = "com.abumusa.multispace.INSTALL_STATUS"
        const val REQUEST_INSTALL = 4201
    }
}
