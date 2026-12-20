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
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.StatCard
import com.abumusa.multispace.ui.theme.Palette

@Composable
fun StorageScreen(vm: AppViewModel) {
    val instances by vm.instances.collectAsState()
    val capability by vm.capability.collectAsState()
    val context = LocalContext.current
    var usageAccess by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.refreshCapability()
        usageAccess = runCatching { vm.usageAccessIntent() != null }.getOrDefault(false) && capability.storageAvailable
    }

    val measured = instances.count { it.storageBytes != null }
    val total = instances.sumOf { it.storageBytes ?: 0L }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            NoticeCard(
                if (capability.storageAvailable) {
                    "Usage access is granted, so storage figures come from Android's StorageStatsManager for each " +
                        "clone's own package in its container."
                } else {
                    "Usage access is not granted, so per-clone storage cannot be measured. Grant it in Android's " +
                        "usage access settings; until then storage shows as \u201Cnot measured\u201D instead of a guessed number."
                },
                if (capability.storageAvailable) NoticeTone.OK else NoticeTone.WARN
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        vm.usageAccessIntent()?.let { intent -> runCatching { context.startActivity(intent) } }
                        vm.refreshCapability()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Usage access") }
                OutlinedButton(
                    onClick = { vm.refreshStorage() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Measure now") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(InstanceRules.formatBytes(total), "Measured storage", Modifier.weight(1f))
                StatCard("$measured/${instances.size}", "Instances measured", Modifier.weight(1f), Palette.statePending)
            }
        }

        item {
            SectionTitle(
                "Per-instance storage",
                "Cache clearing is done through the clone's own Android app settings, which never deletes its account"
            )
        }
        if (instances.isEmpty()) {
            item { EmptyState("No cloned apps", "Storage appears per clone once you create instances.") }
        }
        items(instances, key = { it.id }) { instance ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InstanceAvatar(instance.appLabel, instance.iconKey, instance.accent, 40.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                instance.instanceName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                instance.accountLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            instance.storageBytes?.let { InstanceRules.formatBytes(it) } ?: "not measured",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    instance.storageQueriedAt?.let { at ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Measured " + android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", at),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { vm.openAppDetails(instance) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Storage & cache settings") }
                    }
                }
            }
        }
        item {
            NoticeCard(
                "Multi Space keeps no background services of its own: cloning uses Android profiles, so there is no " +
                    "always-on process consuming RAM or battery. Each clone's memory and battery behaviour is managed " +
                    "by Android's own per-profile controls.",
                NoticeTone.INFO
            )
        }
    }
}
