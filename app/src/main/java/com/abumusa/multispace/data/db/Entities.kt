package com.abumusa.multispace.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.abumusa.multispace.domain.AppRole
import com.abumusa.multispace.domain.InstanceState
import com.abumusa.multispace.domain.ProfileKind
import com.abumusa.multispace.domain.ProfileState
import com.abumusa.multispace.domain.Severity
import com.abumusa.multispace.domain.SubscriptionTier
import com.abumusa.multispace.domain.SupportLevel
import com.abumusa.multispace.domain.UpdateChannel

/**
 * One cloned application instance. [userSerial] points at the real Android user / profile that hosts
 * the copy; [state] only becomes ACTIVE after Android confirms the package exists in that user.
 */
@Entity(
    tableName = "clone_instances",
    indices = [Index("packageName"), Index("userSerial"), Index("profileId")]
)
data class CloneInstanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val appLabel: String,
    val instanceName: String,
    val accountLabel: String,
    val iconKey: String = "default",
    val accent: Long,
    val profileId: String,
    val userSerial: Int? = null,
    val state: InstanceState = InstanceState.PENDING_INSTALL,
    val notificationsEnabled: Boolean = true,
    val isPrivate: Boolean = false,
    val launchCount: Int = 0,
    val lastLaunchedAt: Long? = null,
    val createdAt: Long,
    val storageBytes: Long? = null,
    val storageQueriedAt: Long? = null,
    val note: String? = null,
    val lastError: String? = null
)

/** An Android isolation container (managed profile or secondary user) owned by Multi Space. */
@Entity(tableName = "device_profiles")
data class DeviceProfileEntity(
    @PrimaryKey val id: String,
    val userSerial: Int,
    val storageSerial: Long,
    val displayName: String,
    val kind: ProfileKind,
    val state: ProfileState = ProfileState.ACTIVE,
    val createdAt: Long
)

/** Snapshot of installed applications plus the effective support classification. */
@Entity(tableName = "app_catalog")
data class AppCatalogEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val versionName: String? = null,
    val isSystemApp: Boolean = false,
    val level: SupportLevel,
    val reason: String? = null,
    val cloningEnabledOverride: Boolean? = null,
    val maxInstancesOverride: Int? = null,
    val lastScannedAt: Long
)

/** Single-row administrator policy. */
@Entity(tableName = "policy")
data class PolicyEntity(
    @PrimaryKey val id: Int = 1,
    val cloningEnabled: Boolean = true,
    val maxInstancesPerApp: Int = 4,
    val globalMaxInstances: Int = 20,
    val maxProfiles: Int = 3,
    val notificationsCaptureEnabled: Boolean = true,
    val privateSpaceEnabled: Boolean = true,
    val requireAuthForDelete: Boolean = true,
    val adminGateRequired: Boolean = true,
    val subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val updateManifestUrl: String = "",
    val announcementBanner: String = "",
    val updatedAt: Long = 0L
)

/** Notification captured from a cloned account, tagged with the account that produced it. */
@Entity(tableName = "notification_records", indices = [Index("postedAt"), Index("instanceId")])
data class NotificationRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val instanceId: Long? = null,
    val accountLabel: String,
    val title: String? = null,
    val text: String? = null,
    val postedAt: Long,
    val isOngoing: Boolean = false,
    val suppressed: Boolean = false
)

@Entity(tableName = "audit_log")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val actor: String,
    val action: String,
    val details: String
)

@Entity(tableName = "error_reports")
data class ErrorReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long,
    val severity: Severity,
    val source: String,
    val message: String,
    val stackTrace: String? = null
)

@Entity(tableName = "announcements")
data class AnnouncementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val body: String,
    val publishedAt: Long,
    val active: Boolean = true,
    val pinned: Boolean = false
)

/** Local operator accounts for this app. No third-party passwords are ever stored here. */
@Entity(tableName = "local_accounts")
data class LocalAccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val displayName: String,
    val email: String? = null,
    val role: AppRole = AppRole.OWNER,
    val createdAt: Long,
    val isActive: Boolean = true,
    val cloudLinked: Boolean = false
)
