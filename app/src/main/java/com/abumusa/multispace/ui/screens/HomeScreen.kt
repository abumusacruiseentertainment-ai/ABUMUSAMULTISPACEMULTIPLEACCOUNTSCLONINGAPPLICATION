package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.Routes
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.StatCard
import com.abumusa.multispace.ui.components.StateChip
import com.abumusa.multispace.ui.theme.Palette

@Composable
fun HomeScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val instances by vm.instances.collectAsState()
    val recent by vm.recent.collectAsState()
    val frequent by vm.frequent.collectAsState()
    val policy by vm.policy.collectAsState()
    val capability by vm.capability.collectAsState()
    val announcements by vm.announcements.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.refreshCapability() }

    val activeCount = instances.count { it.state == com.abumusa.multispace.domain.InstanceState.ACTIVE }
    val totalBytes = instances.sumOf { it.storageBytes ?: 0L }
    val results = if (query.isBlank()) emptyList() else instances.filter {
        InstanceRules.matchesQuery(it.appLabel, it.instanceName, it.accountLabel, it.packageName, query)
    }
    val banner = announcements.firstOrNull { it.active && it.pinned }?.let { "${it.title} — ${it.body}" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                label = { Text("Search cloned apps and accounts") }
            )
        }

        if (banner != null) {
            item { NoticeCard(banner, NoticeTone.INFO) }
        }
        if (policy.announcementBanner.isNotBlank()) {
            item { NoticeCard(policy.announcementBanner, NoticeTone.INFO) }
        }

        if (capability.loaded && !capability.canCreate) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "Isolation not ready on this device",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(capability.summary, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { onNavigate(Routes.PROVISIONING) }) { Text("Open setup") }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard("${instances.size}", "Cloned apps", Modifier.weight(1f))
                StatCard("$activeCount", "Active accounts", Modifier.weight(1f), Palette.stateActive)
                StatCard(InstanceRules.formatBytes(totalBytes), "Storage used", Modifier.weight(1f), Palette.statePending)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onNavigate(Routes.ADD) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Add New Application") }
                OutlinedButton(
                    onClick = { onNavigate(Routes.ACCOUNTS) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Accounts") }
            }
        }

        if (results.isNotEmpty()) {
            item { SectionTitle("Search results", "${results.size} match(es)") }
            items(results, key = { "res-${it.id}" }) { instance ->
                CompactInstanceCard(instance, onOpen = { vm.launchInstance(instance) })
            }
        } else if (query.isNotBlank()) {
            item { EmptyState("No matches", "No cloned application or account matches \"$query\".") }
        }

        if (instances.isEmpty()) {
            item {
                EmptyState(
                    "No cloned apps yet",
                    "Add an installed application and Multi Space will create its own isolated copy in a separate Android profile."
                )
            }
        } else {
            if (recent.isNotEmpty()) {
                item { SectionTitle("Recently opened") }
                items(recent, key = { "recent-${it.id}" }) { instance ->
                    CompactInstanceCard(instance, onOpen = { vm.launchInstance(instance) })
                }
            }
            if (frequent.isNotEmpty()) {
                item { SectionTitle("Frequently used") }
                items(frequent, key = { "freq-${it.id}" }) { instance ->
                    CompactInstanceCard(instance, onOpen = { vm.launchInstance(instance) })
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SectionTitle("Quick access")
                    TextButton(onClick = { onNavigate(Routes.CLONED) }) { Text("See all") }
                }
            }
            items(instances.take(8), key = { "quick-${it.id}" }) { instance ->
                CompactInstanceCard(instance, onOpen = { vm.launchInstance(instance) })
            }
        }

        item {
            NoticeCard(
                "Stock Android provides one extra isolation container (the work profile). One clone per application is therefore fully automatic; a second clone of the same app needs an additional Android user that you add in system Settings. Distances are reported honestly instead of faked.",
                NoticeTone.INFO
            )
        }
    }
}

@Composable
private fun CompactInstanceCard(instance: CloneInstanceEntity, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstanceAvatar(instance.appLabel, instance.iconKey, instance.accent, 42.dp)
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    instance.instanceName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${instance.accountLabel} · ${instance.appLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StateChip(instance.state)
        }
    }
}

@Suppress("unused")
private fun backendLabel(backend: CloneBackend): String = when (backend) {
    CloneBackend.DEVICE_OWNER -> "Device owner"
    CloneBackend.MANAGED_PROFILE_OWNER -> "Work profile owner"
    CloneBackend.UNPROVISIONED -> "Not provisioned"
}
