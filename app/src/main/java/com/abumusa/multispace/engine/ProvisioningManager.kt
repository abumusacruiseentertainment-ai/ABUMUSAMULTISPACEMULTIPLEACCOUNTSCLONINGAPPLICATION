package com.abumusa.multispace.engine

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.UserHandle
import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.engine.admin.MultiSpaceDeviceAdminReceiver

/**
 * Reads and requests the Android admin privileges that make real isolation possible.
 *
 * Two legitimate routes exist:
 *  1. Device owner (set once with `adb shell dpm set-device-owner ...` or QR provisioning): allows
 *     several secondary users, so several copies of the same app can live side by side.
 *  2. Profile owner of a work profile (consent flow via ACTION_PROVISION_MANAGED_PROFILE): one extra
 *     isolated container, no adb needed.
 */
class ProvisioningManager(context: Context) {

    private val appContext = context.applicationContext
    private val dpm: DevicePolicyManager? = appContext.getSystemService(DevicePolicyManager::class.java)
    val adminComponent = ComponentName(appContext, MultiSpaceDeviceAdminReceiver::class.java)

    fun backend(): CloneBackend {
        val manager = dpm ?: return CloneBackend.UNPROVISIONED
        return when {
            manager.isDeviceOwnerApp(appContext.packageName) -> CloneBackend.DEVICE_OWNER
            manager.isProfileOwnerApp(appContext.packageName) -> CloneBackend.MANAGED_PROFILE_OWNER
            else -> CloneBackend.UNPROVISIONED
        }
    }

    fun isAdminActive(): Boolean = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)

    fun isDeviceOwner(): Boolean = runCatching { dpm?.isDeviceOwnerApp(appContext.packageName) == true }.getOrDefault(false)

    fun isProfileOwner(): Boolean = runCatching { dpm?.isProfileOwnerApp(appContext.packageName) == true }.getOrDefault(false)

    fun isProfileOwnerOf(user: UserHandle): Boolean = runCatching {
        dpm?.getProfileOwnerAsUser(user) == adminComponent
    }.getOrDefault(false)

    fun hasProfileOwner(user: UserHandle): Boolean = runCatching {
        dpm?.getProfileOwnerAsUser(user) != null
    }.getOrDefault(false)

    fun state(): ProvisioningState {
        val backend = backend()
        val profiles = runCatching { appContext.getSystemService(android.os.UserManager::class.java)?.userProfiles }
            .getOrNull()
            .orEmpty()
        val self = Process.myUserHandle()
        var managed = 0
        var secondary = 0
        profiles.filter { it != self }.forEach { handle ->
            if (hasProfileOwner(handle)) managed++ else secondary++
        }
        val detail = when (backend) {
            CloneBackend.DEVICE_OWNER ->
                "Device owner active: Multi Space can create several isolated Android users and install apps into them."
            CloneBackend.MANAGED_PROFILE_OWNER ->
                "Work profile owner active: one extra isolated container is available for cloned accounts."
            CloneBackend.UNPROVISIONED ->
                "No admin privilege yet. Android cannot create an isolated container for a cloned account without it."
        }
        return ProvisioningState(backend, isAdminActive(), managed, secondary, detail)
    }

    /**
     * Lets Multi Space's own notification listener also receive notifications posted inside the
     * managed profile. This is the documented Android 11+ profile-owner mechanism for listening to
     * the work profile's notifications. Safe to call repeatedly; a no-op when Multi Space is not the
     * profile owner.
     */
    fun allowOwnNotificationListener(): Boolean {
        val manager = dpm ?: return false
        if (!isProfileOwner() && !isDeviceOwner()) return false
        return runCatching {
            manager.setPermittedCrossProfileNotificationListeners(adminComponent, listOf(appContext.packageName))
            true
        }.getOrDefault(false)
    }

    /** Cross-profile interaction consent state for this app (needed to launch clones from here). */
    fun canInteractAcrossProfiles(): Boolean = runCatching {
        appContext.getSystemService(android.content.pm.CrossProfileApps::class.java)
            ?.canInteractAcrossProfiles() == true
    }.getOrDefault(false)

    /** Consent flow for a managed (work) profile. Launch from an Activity. */
    fun managedProfileIntent(profileName: String = "Multi Space"): Intent =
        Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).apply {
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_PROVISIONING_PROFILE_NAME, profileName)
        }

    fun addAdminIntent(): Intent =
        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Multi Space needs this admin to create the isolated profiles that host cloned accounts."
            )
        }

    /** Exact adb command a user or MDM runs once on a new device to grant device-owner mode. */
    fun deviceOwnerCommand(): String =
        "adb shell dpm set-device-owner ${appContext.packageName}/.engine.admin.MultiSpaceDeviceAdminReceiver"
}
