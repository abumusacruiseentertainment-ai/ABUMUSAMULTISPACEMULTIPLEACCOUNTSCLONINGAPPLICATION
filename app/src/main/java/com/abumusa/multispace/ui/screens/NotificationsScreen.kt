package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.data.db.NotificationRecordEntity
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.LabeledSwitch
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle

@Composable
fun NotificationsScreen(vm: AppViewModel) {
    val policy by vm.policy.collectAsState()
    val instances by vm.instances.collectAsState()
    val feed by vm.feed.collectAsState()
    val context = LocalContext.current
    var listenerEnabled by remember { mutableStateOf(vm.notificationListenerEnabled()) }

    LaunchedEffect(Unit) { listenerEnabled = vm.notificationListenerEnabled() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            NoticeCard(
                if (listenerEnabled) {
                    "Notification access is granted. Multi Space receives posted notifications and labels each one with " +
                        "the account that generated it, when Android reports the originating profile/user."
                } else {
                    "Notification access is not granted yet, so no notifications can be captured. Grant it in Android " +
                        "notification access settings — Multi Space never fakes notification results."
                },
                if (listenerEnabled) NoticeTone.OK else NoticeTone.WARN
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        vm.notificationListenerSettingsIntent()?.let { intent ->
                            runCatching { context.startActivity(intent) }
                        }
                        listenerEnabled = vm.notificationListenerEnabled()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text(if (listenerEnabled) "Listener settings" else "Grant notification access") }
                OutlinedButton(
                    onClick = { listenerEnabled = vm.notificationListenerEnabled() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Re-check access") }
            }
        }

        item {
            SectionTitle("Capture controls")
        }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    LabeledSwitch(
                        "Capture notifications",
                        "Administrator switch for the notification feed and per-account muting",
                        policy.notificationsCaptureEnabled
                    ) { enabled ->
                        vm.updatePolicy("notifications") { it.copy(notificationsCaptureEnabled = enabled) }
                    }
                }
            }
        }

        item { SectionTitle("Per-account notification control", "${instances.size} account(s)") }
        if (instances.isEmpty()) {
            item { EmptyState("No accounts", "Per-account notification controls appear once you create clones.") }
        }
        items(instances, key = { "n-${it.id}" }) { instance ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        "${instance.accountLabel} · ${instance.appLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LabeledSwitch(
                        "Allow notifications",
                        if (instance.notificationsEnabled) {
                            "Shown in the feed for this account"
                        } else {
                            "Muted in the feed (Android may still show system notifications)"
                        },
                        instance.notificationsEnabled
                    ) { enabled -> vm.toggleNotifications(instance, enabled) }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionTitle("Notification feed", "${feed.size} record(s)")
                TextButton(onClick = { vm.clearFeed() }) { Text("Clear") }
            }
        }
        if (feed.isEmpty()) {
            item {
                EmptyState(
                    "No notifications captured",
                    "Records appear here when the listener is active and a cloned or original app posts a notification."
                )
            }
        }
        items(feed, key = { it.id }) { record ->
            NotificationRow(record)
        }
        item {
            NoticeCard(
                "Not every third-party app exposes independent per-account notifications. Multi Space can only label " +
                    "notifications Android actually hands to the listener, and it reports the source it received. " +
                    "Muting inside Multi Space hides the record from this feed; suppressing a system notification for a " +
                    "cloned profile is controlled by Android's own per-profile notification settings.",
                NoticeTone.INFO
            )
        }
    }
}

@Composable
private fun NotificationRow(record: NotificationRecordEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    record.accountLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    android.text.format.DateFormat.format("HH:mm", record.postedAt).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!record.title.isNullOrBlank()) {
                Text(record.title!!, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!record.text.isNullOrBlank()) {
                Text(
                    record.text!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                record.packageName + if (record.suppressed) " · muted" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
