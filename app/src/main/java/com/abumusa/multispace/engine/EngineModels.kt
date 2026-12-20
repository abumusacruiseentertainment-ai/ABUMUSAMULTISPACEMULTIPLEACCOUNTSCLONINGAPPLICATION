package com.abumusa.multispace.engine

import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.domain.ProfileKind

/** A real Android user/profile that can host cloned instances. */
data class IsolationSlot(
    val userSerial: Int,
    val storageSerial: Long,
    val kind: ProfileKind,
    val label: String
)

/**
 * What the device currently allows. This is measured, never assumed: [backend] comes from
 * DevicePolicyManager, [existingSlots] from LauncherApps' profile list.
 */
data class EngineCapability(
    val backend: CloneBackend,
    val adminActive: Boolean,
    val existingSlots: Int,
    val maxSlots: Int,
    val storageInspectionAvailable: Boolean,
    val summary: String,
    val requiredSteps: List<String>
) {
    val canCreateInstances: Boolean
        get() = backend != CloneBackend.UNPROVISIONED && maxSlots > 0
}

data class ProvisioningState(
    val backend: CloneBackend,
    val adminActive: Boolean,
    val managedProfiles: Int,
    val secondaryUsers: Int,
    val detail: String
)

sealed interface SlotResult {
    data class Ready(val slot: IsolationSlot) : SlotResult
    data class NeedsProvisioning(val steps: List<String>, val detail: String) : SlotResult
    data class LimitReached(val detail: String) : SlotResult
    data class Failed(val detail: String) : SlotResult
}

sealed interface InstallOutcome {
    /** Android confirmed the package exists in the slot. */
    data class Installed(val method: String, val detail: String) : InstallOutcome
    /** The copy needs one manual step from the user before it exists. */
    data class NeedsUserInstall(val instruction: String, val storeLaunched: Boolean) : InstallOutcome
    data class Failed(val detail: String) : InstallOutcome
}

sealed interface LaunchOutcome {
    data class Started(val method: String) : LaunchOutcome
    data class NotInstalled(val detail: String) : LaunchOutcome
    /** Launch is technically blocked; the reason explains exactly what is missing. */
    data class Blocked(val detail: String) : LaunchOutcome
    data class Failed(val detail: String) : LaunchOutcome
}

sealed interface RemoveSlotOutcome {
    data class Removed(val detail: String) : RemoveSlotOutcome
    data class Blocked(val detail: String) : RemoveSlotOutcome
}

sealed interface LaunchRequest {
    data class Launch(val packageName: String) : LaunchRequest
    data class OpenStore(val packageName: String) : LaunchRequest
    data class OpenAppDetails(val packageName: String) : LaunchRequest
}

/**
 * The isolation engine contract. Implementations must never fabricate success: every positive result
 * has been verified against Android package state in the target user.
 */
interface CloningEngine {
    fun provisioningState(): ProvisioningState
    suspend fun capability(maxSlots: Int): EngineCapability
    suspend fun prepareSlot(packageName: String, maxSlots: Int): SlotResult
    suspend fun installIntoSlot(packageName: String, userSerial: Int): InstallOutcome
    suspend fun verifyInstalled(packageName: String, userSerial: Int): Boolean
    suspend fun launch(packageName: String, userSerial: Int): LaunchOutcome
    suspend fun openStoreInSlot(packageName: String, userSerial: Int): LaunchOutcome
    suspend fun openAppDetailsInSlot(packageName: String, userSerial: Int): LaunchOutcome
    suspend fun removeSlot(userSerial: Int): RemoveSlotOutcome
    suspend fun queryInstanceStorage(packageName: String, userSerial: Int): Long?
    suspend fun querySlotStorage(userSerial: Int): Long?
}
