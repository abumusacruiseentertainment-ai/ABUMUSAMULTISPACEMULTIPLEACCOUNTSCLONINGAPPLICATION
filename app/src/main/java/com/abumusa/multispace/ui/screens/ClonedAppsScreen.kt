package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.domain.InstanceState
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.LabeledSwitch
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.StateChip
import com.abumusa.multispace.ui.theme.Palette

@Composable
fun ClonedAppsScreen(vm: AppViewModel) {
    val instances by vm.instances.collectAsState()
    var query by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<CloneInstanceEntity?>(null) }
    var appearance by remember { mutableStateOf<CloneInstanceEntity?>(null) }
    var privacy by remember { mutableStateOf<CloneInstanceEntity?>(null) }
    var deleting by remember { mutableStateOf<CloneInstanceEntity?>(null) }

    LaunchedEffect(Unit) { vm.refreshStates() }

    val shown = instances.filter {
        query.isBlank() || InstanceRules.matchesQuery(it.appLabel, it.instanceName, it.accountLabel, it.packageName, query)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                label = { Text("Search cloned applications") }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { vm.refreshStates() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Verify state") }
                OutlinedButton(
                    onClick = { vm.refreshStorage() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Measure storage") }
            }
        }
        if (instances.isEmpty()) {
            item {
                EmptyState(
                    "Nothing cloned yet",
                    "Use Add Applications to create your first isolated instance."
                )
            }
        } else if (shown.isEmpty()) {
            item { EmptyState("No matches", "No cloned application matches \"$query\".") }
        }

        items(shown, key = { it.id }) { instance ->
            InstanceCard(
                instance = instance,
                onLaunch = { vm.launchInstance(instance) },
                onStore = { vm.openStore(instance) },
                onDetails = { vm.openAppDetails(instance) },
                onVerify = { vm.verifyInstall(instance) },
                onRename = { renaming = instance },
                onAppearance = { appearance = instance },
                onPrivacy = { privacy = instance },
                onDelete = { deleting = instance },
                onToggleNotifications = { enabled -> vm.toggleNotifications(instance, enabled) }
            )
        }
        item {
            NoticeCard2(
                "Every state shown here was verified against Android's package state in the instance's own container. " +
                    "If an app is missing there, the card says Unavailable instead of pretending it still works."
            )
        }
    }

    renaming?.let { instance ->
        RenameDialog(instance, vm, onDismiss = { renaming = null })
    }
    appearance?.let { instance ->
        AppearanceDialog(instance, vm, onDismiss = { appearance = null })
    }
    privacy?.let { instance ->
        PrivacyDialog(instance, vm, onDismiss = { privacy = null })
    }
    deleting?.let { instance ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Remove ${instance.instanceName}?") },
            text = {
                Text(
                    "This removes the clone from its Android container and deletes its local metadata. " +
                        (instance.note?.let { "\n\nPrivate note: $it" } ?: "") +
                        "\n\nThe app's own account data inside that container is cleared by Android when the clone is removed."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleting = null
                        vm.deleteInstance(instance)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.stateUnavailable)
                ) { Text("Remove account") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NoticeCard2(text: String) {
    com.abumusa.multispace.ui.components.NoticeCard(text)
}

@Composable
private fun InstanceCard(
    instance: CloneInstanceEntity,
    onLaunch: () -> Unit,
    onStore: () -> Unit,
    onDetails: () -> Unit,
    onVerify: () -> Unit,
    onRename: () -> Unit,
    onAppearance: () -> Unit,
    onPrivacy: () -> Unit,
    onDelete: () -> Unit,
    onToggleNotifications: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InstanceAvatar(instance.appLabel, instance.iconKey, instance.accent, 46.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        instance.instanceName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${instance.accountLabel} · ${instance.packageName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StateChip(instance.state)
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Storage: " + (instance.storageBytes?.let { InstanceRules.formatBytes(it) } ?: "not measured") +
                    " · Launches: ${instance.launchCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            instance.lastLaunchedAt?.let {
                Text(
                    "Last opened: " + android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", it).toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!instance.lastError.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    instance.lastError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.stateUnavailable
                )
            }
            LabeledSwitch("Notifications for this account", null, instance.notificationsEnabled, onToggleNotifications)

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onLaunch,
                    enabled = instance.state == InstanceState.ACTIVE,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Open") }
                OutlinedButton(
                    onClick = onStore,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Store") }
                OutlinedButton(
                    onClick = onDetails,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Settings") }
            }
            if (instance.state == InstanceState.PENDING_INSTALL) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onVerify,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("I finished installing — verify now") }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onRename) { Text("Rename") }
                TextButton(onClick = onAppearance) { Text("Icon & name") }
                TextButton(onClick = onPrivacy) { Text("Private") }
                TextButton(onClick = onDelete) {
                    Text("Delete", color = Palette.stateUnavailable)
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(instance: CloneInstanceEntity, vm: AppViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(instance.instanceName) }
    var account by remember { mutableStateOf(instance.accountLabel) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename instance") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Instance name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it },
                    label = { Text("Account label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    vm.rename(instance, name.trim(), account.trim())
                    onDismiss()
                },
                enabled = name.isNotBlank() && account.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AppearanceDialog(instance: CloneInstanceEntity, vm: AppViewModel, onDismiss: () -> Unit) {
    var accent by remember { mutableStateOf(instance.accent) }
    var iconKey by remember { mutableStateOf(instance.iconKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Icon & accent") },
        text = {
            Column {
                Text("Accent colour", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Palette.accentChoices.forEach { choice ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(choice))
                                .then(if (choice == accent) Modifier.padding(0.dp) else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            TextButton(onClick = { accent = choice }, contentPadding = PaddingValues(0.dp)) {
                                if (choice == accent) Text("✓", color = Color.White) else Text("")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Icon glyph", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Palette.iconKeys.forEach { key ->
                        OutlinedButton(
                            onClick = { iconKey = key },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                com.abumusa.multispace.ui.components.glyphFor(instance.appLabel, key) +
                                    if (key == iconKey) " ✓" else ""
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InstanceAvatar(instance.appLabel, iconKey, accent, 46.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Preview", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.setAppearance(instance, iconKey, accent)
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PrivacyDialog(instance: CloneInstanceEntity, vm: AppViewModel, onDismiss: () -> Unit) {
    var isPrivate by remember { mutableStateOf(instance.isPrivate) }
    var note by remember { mutableStateOf(instance.note.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Private space") },
        text = {
            Column {
                Text(
                    "A private instance hides its details behind the app lock. Notes are stored encrypted in the Android Keystore-backed store.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                LabeledSwitch("Private instance", null, isPrivate) { isPrivate = it }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Private note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                vm.setPrivate(instance, isPrivate, note.trim().ifBlank { null })
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
