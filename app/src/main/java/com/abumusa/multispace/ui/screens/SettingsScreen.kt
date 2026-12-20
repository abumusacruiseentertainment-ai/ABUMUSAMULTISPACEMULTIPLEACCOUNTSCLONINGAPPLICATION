package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.domain.ThemeMode
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.Routes
import com.abumusa.multispace.ui.components.LabeledSwitch
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle

@Composable
fun SettingsScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val settings by vm.settings.collectAsState()
    val policy by vm.policy.collectAsState()
    val cloudStatus by vm.cloudStatus.collectAsState()
    val capability by vm.capability.collectAsState()

    LaunchedEffect(Unit) {
        vm.refreshCloudStatus()
        vm.refreshCapability()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { SectionTitle("Appearance", "Dark, light or follow the system theme") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.values().forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                label = {
                                    Text(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> "System"
                                            ThemeMode.DARK -> "Dark"
                                            ThemeMode.LIGHT -> "Light"
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        item { SectionTitle("Cloning and notifications", "Limits come from the administrator policy") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    LabeledSwitch(
                        title = "Notification history",
                        subtitle = "Keep a per-account feed of notifications captured by Multi Space's listener (if granted).",
                        checked = settings.notificationsFeedEnabled,
                        onChange = { vm.setNotificationsFeedEnabled(it) }
                    )
                    Divider(Modifier.padding(vertical = 8.dp))
                    LabeledSwitch(
                        title = "Hide private badges",
                        subtitle = "Do not show a 'Private' badge on the dashboard for accounts marked private.",
                        checked = settings.hidePrivateSpaceBadge,
                        onChange = { vm.setHidePrivateSpaceBadge(it) }
                    )
                }
            }
        }

        item { SectionTitle("Device setup", "Isolation engine and permissions") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (capability.loaded) capability.summary else "Checking device capabilities…",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onNavigate(Routes.PROVISIONING) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Open setup") }
                        OutlinedButton(
                            onClick = { onNavigate(Routes.PRIVACY) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Privacy") }
                    }
                }
            }
        }

        item { SectionTitle("Cloud backup", "Optional settings sync (Firebase when configured in the build)") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(cloudStatus, style = MaterialTheme.typography.bodySmall)
                    val last = settings.lastCloudSyncAt
                    if (last != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Last sync: " + android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", last),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { vm.syncSettingsNow() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Back up") }
                        OutlinedButton(
                            onClick = { vm.restoreSettingsNow() },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Restore") }
                        OutlinedButton(
                            onClick = { vm.refreshCloudStatus() },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Refresh") }
                    }
                }
            }
        }

        item { SectionTitle("Updates", "Administrator-configured update manifest") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Channel: " + policy.updateChannel.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        if (policy.updateManifestUrl.isBlank()) "No update manifest URL is configured by the administrator."
                        else "Manifest: ${policy.updateManifestUrl}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { vm.checkForUpdate() },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Check for updates") }
                }
            }
        }

        item { SectionTitle("Administration", "Policy, limits and announcements") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Cloning: " + (if (policy.cloningEnabled) "enabled" else "disabled") +
                            " · Max per app: ${policy.maxInstancesPerApp} · Global max: ${policy.globalMaxInstances} · Max profiles: ${policy.maxProfiles}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onNavigate(Routes.ADMIN) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Administrator dashboard") }
                        OutlinedButton(
                            onClick = { onNavigate(Routes.HELP) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Help & support") }
                    }
                }
            }
        }

        item { SectionTitle("Data and privacy", "What Multi Space stores and never stores") }
        item {
            NoticeCard(
                "Multi Space stores only app metadata: instance names, account labels, per-account settings and success/error " +
                    "results reported by Android. It never asks for third-party passwords, OTPs, message content or payment data, " +
                    "and it does not run background services that could read other apps' data.",
                NoticeTone.OK
            )
        }

        item {
            OutlinedButton(
                onClick = { vm.setOnboardingComplete(false) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Show getting-started again") }
        }

        item {
            Text(
                "ABUMUSA MULTI SPACE · version 1.0 · Multiple-account isolation platform",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
