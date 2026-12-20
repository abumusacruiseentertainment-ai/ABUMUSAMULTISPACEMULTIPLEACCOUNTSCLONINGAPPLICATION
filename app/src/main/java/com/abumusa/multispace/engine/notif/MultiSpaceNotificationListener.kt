package com.abumusa.multispace.engine.notif

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.abumusa.multispace.MultiSpaceApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Per-account notification management.
 *
 * Only notifications produced by packages that Multi Space actually cloned are recorded, and each
 * record is tagged with the cloned account (derived from the profile/user that posted it). Muting is
 * real: when an account has notifications disabled, the posted notification is cancelled from the
 * shade while the record is kept as "suppressed" so the user can see what was muted.
 *
 * What this cannot do is stated plainly in the UI: Android does not tell us which third-party account
 * (for example which WhatsApp number) posted a notification, only which app and which Android profile.
 * So accounts sharing one Android container cannot be told apart, and third-party apps keep full
 * control over their own notification channels.
 */
class MultiSpaceNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        isConnected = false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val container = MultiSpaceApp.containerOrNull(applicationContext) ?: return
        scope.launch {
            runCatching { container.notifications.handlePosted(this@MultiSpaceNotificationListener, sbn) }
        }
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        fun isEnabled(context: Context): Boolean {
            val component = ComponentName(context, MultiSpaceNotificationListener::class.java)
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            return flat.split(':').any { it == component.flattenToString() || it == component.flattenToShortString() }
        }

        fun extractText(notification: Notification, key: String): String? =
            notification.extras?.getCharSequence(key)?.toString()?.takeIf { it.isNotBlank() }
    }
}
