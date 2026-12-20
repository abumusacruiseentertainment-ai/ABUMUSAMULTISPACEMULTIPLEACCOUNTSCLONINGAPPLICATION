package com.abumusa.multispace.data.repo

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.abumusa.multispace.data.db.MultiSpaceDatabase
import com.abumusa.multispace.data.db.NotificationRecordEntity
import com.abumusa.multispace.data.prefs.SettingsStore
import com.abumusa.multispace.domain.InstanceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Per-account notification management.
 *
 * Records only come from packages that Multi Space actually cloned, and only when the notification was
 * posted from the isolated container that hosts the clone (matched by Android user, not guessed from
 * the app name). When an account's notifications are disabled the notification is removed from the
 * shade and recorded as suppressed.
 *
 * Honest limits shown in the UI: Android does not report which third-party account inside one app
 * produced a notification, so two accounts in the same container cannot be distinguished, and the
 * third-party app keeps control of its own channels and can always re-post.
 */
class NotificationRepository(
    context: Context,
    private val db: MultiSpaceDatabase,
    private val settings: SettingsStore,
    private val policy: PolicyRepository,
    private val admin: AdminRepository
) {
    private val appContext = context.applicationContext
    private val dao = db.notificationDao()

    val feed: Flow<List<NotificationRecordEntity>> = dao.observeRecent(200)
    val count: Flow<Int> = dao.observeCount()

    suspend fun handlePosted(service: NotificationListenerService, sbn: StatusBarNotification) = withContext(Dispatchers.IO) {
        val currentPolicy = policy.current()
        if (!currentPolicy.notificationsCaptureEnabled) return@withContext
        if (!settings.state.value.notificationsFeedEnabled) return@withContext

        val posterUser = runCatching { sbn.user?.hashCode() }.getOrNull() ?: return@withContext
        if (posterUser == Process.myUserHandle().hashCode()) {
            // Posted by the primary (un-cloned) app: not part of the clone feed.
            return@withContext
        }

        val instance = db.instanceDao().forPackage(sbn.packageName)
            .filter { it.state != InstanceState.ARCHIVED && it.userSerial == posterUser }
            .firstOrNull() ?: return@withContext

        val notification = sbn.notification
        val title = notification.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.take(120)
        val text = notification.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.take(300)
        val muted = !instance.notificationsEnabled

        dao.insert(
            NotificationRecordEntity(
                packageName = sbn.packageName,
                instanceId = instance.id,
                accountLabel = instance.accountLabel,
                title = title,
                text = text,
                postedAt = System.currentTimeMillis(),
                isOngoing = runCatching { notification.flags and Notification.FLAG_ONGOING_EVENT != 0 }.getOrDefault(false),
                suppressed = muted
            )
        )
        if (muted) {
            // Real muting: dismiss the posted notification from the shade.
            runCatching { service.cancelNotification(sbn.key) }
                .onFailure { admin.reportError("notifications", "Could not cancel muted notification: ${it.message}") }
        }
        dao.deleteOlderThan(System.currentTimeMillis() - RETENTION_MS)
    }

    suspend fun clearAll() = dao.clear()

    suspend fun deleteForInstance(instanceId: Long) = dao.deleteForInstance(instanceId)

    companion object {
        private const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L

        fun isListenerEnabled(context: Context): Boolean {
            val component = ComponentName(context, com.abumusa.multispace.engine.notif.MultiSpaceNotificationListener::class.java)
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            return flat.split(':').any {
                it == component.flattenToString() || it == component.flattenToShortString()
            }
        }

        fun listenerSettingsIntent(): Intent =
            Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}
