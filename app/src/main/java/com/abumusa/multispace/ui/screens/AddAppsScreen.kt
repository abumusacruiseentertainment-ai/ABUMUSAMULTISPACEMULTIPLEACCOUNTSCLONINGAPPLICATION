package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.data.repo.CatalogRepository
import com.abumusa.multispace.data.repo.InstanceRepository
import com.abumusa.multispace.domain.SupportLevel
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.Routes
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.LabeledSwitch
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.SupportBadge
import com.abumusa.multispace.ui.theme.Palette

@Composable
fun AddAppsScreen(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val catalog by vm.catalog.collectAsState()
    val instances by vm.instances.collectAsState()
    val capability by vm.capability.collectAsState()
    val provisioning by vm.provisioningState()
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<CatalogRepository.EffectiveApp?>(null) }

    LaunchedEffect(Unit) {
        vm.refreshCapability()
        if (catalog.isEmpty()) vm.scanApps()
    }

    val shown = catalog.filter {
        query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true)
    }
    val addable = shown.filter { it.level == SupportLevel.FULL || it.level == SupportLevel.PARTIAL }
    val blocked = shown.filter { it.level == SupportLevel.UNSUPPORTED || it.level == SupportLevel.BLOCKED }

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
                label = { Text("Search installed applications") }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.scanApps() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Rescan installed apps") }
                OutlinedButton(
                    onClick = { onNavigate(Routes.PROVISIONING) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Isolation setup") }
            }
        }
        item {
            NoticeCard(
                provisioning.detail +
                    "\n\nSupported = a clone is created in its own Android profile with its own data and login. " +
                    "Needs manual step = Android requires you to confirm the install (Play Store copy) or the app " +
                    "opts out of work profiles. Not clonable / Blocked = Android or the app itself prevents a second " +
                    "isolated copy; the reason is shown on each app.",
                if (provisioning.backend == com.abumusa.multispace.domain.CloneBackend.UNPROVISIONED) NoticeTone.WARN else NoticeTone.INFO
            )
        }
        if (!capability.loaded || capability.existingSlots == 0) {
            item {
                NoticeCard(
                    capability.summary.ifBlank { "Checking how many isolation containers this device provides." },
                    NoticeTone.WARN
                )
            }
        }

        if (catalog.isEmpty()) {
            item {
                EmptyState(
                    "No installed apps scanned yet",
                    "Tap \"Rescan installed apps\" to list launchable applications on this device."
                )
            }
        }

        if (addable.isNotEmpty()) {
            item { SectionTitle("Can be added", "${addable.size} application(s)") }
            items(addable, key = { "ok-${it.packageName}" }) { app ->
                CatalogRow(
                    app = app,
                    existing = instances.count { it.packageName == app.packageName },
                    onAdd = { target = app }
                )
            }
        }
        if (blocked.isNotEmpty()) {
            item { SectionTitle("Cannot be cloned on this device", "Shown for transparency — never faked") }
            items(blocked, key = { "no-${it.packageName}" }) { app ->
                CatalogRow(app = app, existing = instances.count { it.packageName == app.packageName }, onAdd = null)
            }
        }
    }

    val app = target
    if (app != null) {
        val existing = instances.filter { it.packageName == app.packageName }
        AddCloneDialog(
            app = app,
            suggestion = existing.size + 1,
            onDismiss = { target = null },
            onConfirm = { name, account, notifications, private ->
                target = null
                vm.createInstance(
                    InstanceRepository.CreateRequest(
                        packageName = app.packageName,
                        appLabel = app.label,
                        customName = name,
                        accountLabel = account,
                        notificationsEnabled = notifications,
                        isPrivate = private
                    )
                )
            }
        )
    }
}

@Composable
private fun CatalogRow(
    app: CatalogRepository.EffectiveApp,
    existing: Int,
    onAdd: (() -> Unit)?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InstanceAvatar(app.label, "default", Palette.accentChoices[0], 40.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        app.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        app.packageName + (app.versionName?.let { " · v$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SupportBadge(app.level)
            }
            if (!app.reason.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    app.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (existing > 0 || app.maxInstancesOverride != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Instances on this device: $existing" +
                        (app.maxInstancesOverride?.let { " · admin limit $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (onAdd != null) {
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onAdd,
                    enabled = app.cloningEnabledOverride != false,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text(if (existing == 0) "Create isolated clone" else "Add another account") }
            }
        }
    }
}

@Composable
private fun AddCloneDialog(
    app: CatalogRepository.EffectiveApp,
    suggestion: Int,
    onDismiss: () -> Unit,
    onConfirm: (name: String, account: String, notifications: Boolean, private: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("${app.label} Clone $suggestion") }
    var account by remember { mutableStateOf("${app.label} Account $suggestion") }
    var notifications by remember { mutableStateOf(true) }
    var private by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New isolated instance") },
        text = {
            Column {
                Text(
                    "A separate copy of ${app.label} will live in its own Android profile with its own data and login.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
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
                Spacer(Modifier.height(4.dp))
                LabeledSwitch("Notifications", "Show notifications from this account in Multi Space", notifications) {
                    notifications = it
                }
                LabeledSwitch("Private space", "Hide this instance's badge and details", private) {
                    private = it
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        name.trim(),
                        account.trim().ifBlank { "${app.label} Account $suggestion" },
                        notifications,
                        private
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Create clone") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
