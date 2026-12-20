package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.data.db.AnnouncementEntity
import com.abumusa.multispace.data.db.AuditLogEntity
import com.abumusa.multispace.data.db.ErrorReportEntity
import com.abumusa.multispace.data.db.LocalAccountEntity
import com.abumusa.multispace.data.db.PolicyEntity
import com.abumusa.multispace.domain.AppRole
import com.abumusa.multispace.domain.PinHasher
import com.abumusa.multispace.domain.SubscriptionTier
import com.abumusa.multispace.domain.UpdateChannel
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminScreen(vm: AppViewModel) {
    val policy by vm.policy.collectAsState()
    val catalog by vm.catalog.collectAsState()
    val announcements by vm.announcements.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val errors by vm.errors.collectAsState()
    val audit by vm.audit.collectAsState()
    val unlocked by vm.adminUnlocked.collectAsState()
    val hasPin = remember { vm.hasAdminPin() }

    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    if (policy.adminGateRequired && !unlocked) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Administrator access", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                if (hasPin) "Enter the administrator PIN to manage policy, limits and announcements."
                else "No administrator PIN is set yet. Create a 4-8 digit PIN to protect this dashboard.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it.filter { c -> c.isDigit() }.take(8); pinError = null },
                label = { Text(if (hasPin) "Administrator PIN" else "New administrator PIN") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            if (pinError != null) {
                Spacer(Modifier.height(6.dp))
                Text(pinError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (hasPin) {
                        if (vm.unlockAdmin(pinInput)) {
                            pinInput = ""
                            pinError = null
                        } else {
                            pinError = "Incorrect administrator PIN."
                        }
                    } else {
                        if (!PinHasher.isValidPin(pinInput)) {
                            pinError = "PIN must be 4-8 digits."
                        } else if (vm.setAdminPin(pinInput) && vm.unlockAdmin(pinInput)) {
                            pinInput = ""
                            pinError = null
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) { Text(if (hasPin) "Unlock dashboard" else "Create PIN and unlock") }
            if (hasPin) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { vm.updatePolicy("Administrator gate disabled") { it.copy(adminGateRequired = false) } }) {
                    Text("Turn off administrator gate (owner device only)")
                }
            }
        }
        return
    }

    var announcementTitle by remember { mutableStateOf("") }
    var announcementBody by remember { mutableStateOf("") }
    var announcementPinned by remember { mutableStateOf(false) }
    var newAccountName by remember { mutableStateOf("") }
    var newAccountEmail by remember { mutableStateOf("") }
    var newAccountRole by remember { mutableStateOf(AppRole.OPERATOR) }
    var manifestUrl by remember(policy.updateManifestUrl) { mutableStateOf(policy.updateManifestUrl) }
    var adminPin by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Administrator dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.lockAdmin() }, shape = RoundedCornerShape(14.dp)) { Text("Lock") }
            }
        }
        item {
            NoticeCard(
                "Administrators configure policy, limits, announcements and update channels only. Multi Space never stores " +
                    "or exposes third-party account passwords, OTPs or messages.",
                NoticeTone.INFO
            )
        }

        item { SectionTitle("Cloning policy and limits", "Effective immediately for all new clones") }
        item {
            PolicyCard(policy = policy, onUpdate = { label, transform -> vm.updatePolicy(label, transform) })
        }

        item { SectionTitle("Subscription", "Tier shown to the owner; billing is handled outside the app") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubscriptionTier.values().forEach { tier ->
                        FilterChip(
                            selected = policy.subscriptionTier == tier,
                            onClick = { vm.updatePolicy("Subscription set to ${tier.name}") { it.copy(subscriptionTier = tier) } },
                            label = { Text(tier.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }
        }

        item { SectionTitle("Application configurations", "Per-app cloning overrides") }
        if (catalog.isEmpty()) {
            item { NoticeCard("No apps scanned yet. Ask the user to open Add Applications and scan installed apps.", NoticeTone.WARN) }
        } else {
            items(catalog.filter { it.level != com.abumusa.multispace.domain.SupportLevel.UNSUPPORTED }.take(40), key = { it.packageName }) { app ->
                var expanded by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val overrideText = when {
                                app.cloningEnabledOverride == false -> "Disabled"
                                app.maxInstancesOverride != null -> "Max ${app.maxInstancesOverride}"
                                else -> "Default"
                            }
                            TextButton(onClick = { expanded = !expanded }) { Text(overrideText) }
                        }
                        Text("Support: ${app.level.name.lowercase()} · effective " + (if (app.cloningEnabledOverride == false) "disabled" else "enabled"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (expanded) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = {
                                    vm.setAppOverride(app, false, app.maxInstancesOverride)
                                    expanded = false
                                }, shape = RoundedCornerShape(12.dp)) { Text("Disable") }
                                OutlinedButton(onClick = {
                                    vm.setAppOverride(app, true, app.maxInstancesOverride)
                                    expanded = false
                                }, shape = RoundedCornerShape(12.dp)) { Text("Enable") }
                                OutlinedButton(onClick = {
                                    vm.setAppOverride(app, null, null)
                                    expanded = false
                                }, shape = RoundedCornerShape(12.dp)) { Text("Clear overrides") }
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Per-app max override:", style = MaterialTheme.typography.labelSmall)
                                listOf(1, 2, 3, 4, 6, 10).forEach { n ->
                                    FilterChip(
                                        selected = app.maxInstancesOverride == n,
                                        onClick = { vm.setAppOverride(app, app.cloningEnabledOverride, n); expanded = false },
                                        label = { Text("$n") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Announcements", "Shown on the Home dashboard") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = announcementTitle,
                        onValueChange = { announcementTitle = it.take(80) },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = announcementBody,
                        onValueChange = { announcementBody = it.take(400) },
                        label = { Text("Message") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = announcementPinned, onCheckedChange = { announcementPinned = it })
                            Text("Pin to top", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                if (announcementTitle.isNotBlank() && announcementBody.isNotBlank()) {
                                    vm.addAnnouncement(announcementTitle, announcementBody, announcementPinned)
                                    announcementTitle = ""; announcementBody = ""; announcementPinned = false
                                }
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Publish") }
                    }
                }
            }
        }
        items(announcements, key = { "ann${it.id}" }) { announcement ->
            AnnouncementRow(announcement, vm)
        }

        item { SectionTitle("User accounts", "Local administrators and operators") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = newAccountName,
                        onValueChange = { newAccountName = it.take(60) },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newAccountEmail,
                        onValueChange = { newAccountEmail = it.take(120) },
                        label = { Text("Email (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppRole.values().forEach { role ->
                            FilterChip(selected = newAccountRole == role, onClick = { newAccountRole = role }, label = { Text(role.name.lowercase()) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (newAccountName.isNotBlank()) {
                                vm.addAccount(newAccountName, newAccountEmail.ifBlank { null }, newAccountRole)
                                newAccountName = ""; newAccountEmail = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Add account") }
                }
            }
        }
        items(accounts, key = { "acc${it.id}" }) { account ->
            AccountRow(account, vm)
        }

        item { SectionTitle("Update channel", "Stable or beta manifest") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        UpdateChannel.values().forEach { channel ->
                            FilterChip(
                                selected = policy.updateChannel == channel,
                                onClick = { vm.updatePolicy("Update channel ${channel.name}") { it.copy(updateChannel = channel) } },
                                label = { Text(channel.name.lowercase()) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = manifestUrl,
                        onValueChange = { manifestUrl = it.take(300) },
                        label = { Text("Update manifest URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.updatePolicy("Update manifest saved") { it.copy(updateManifestUrl = manifestUrl.trim()) } },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Save URL") }
                        OutlinedButton(onClick = { vm.checkForUpdate() }, shape = RoundedCornerShape(14.dp)) { Text("Check now") }
                    }
                }
            }
        }

        item { SectionTitle("Technical errors", "${errors.size} recorded locally") }
        if (errors.isEmpty()) {
            item { NoticeCard("No technical errors recorded.", NoticeTone.OK) }
        } else {
            items(errors.take(20), key = { "err${it.id}" }) { error ->
                ErrorRow(error)
            }
            item {
                OutlinedButton(onClick = { vm.clearErrors() }, shape = RoundedCornerShape(14.dp)) { Text("Clear error log") }
            }
        }

        item { SectionTitle("Security", "Administrator PIN") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (vm.hasAdminPin()) "An administrator PIN is set. Changing it keeps the dashboard locked when the app restarts."
                        else "No administrator PIN is set.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adminPin,
                        onValueChange = { adminPin = it.filter { c -> c.isDigit() }.take(8) },
                        label = { Text("New PIN (4-8 digits)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { if (PinHasher.isValidPin(adminPin) && vm.setAdminPin(adminPin)) adminPin = "" },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Set / change PIN") }
                        OutlinedButton(
                            onClick = { vm.clearAdminPin(); adminPin = "" },
                            enabled = vm.hasAdminPin(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Remove PIN") }
                    }
                }
            }
        }

        item { SectionTitle("Audit log", "Recent administrative actions") }
        if (audit.isEmpty()) {
            item { NoticeCard("No audit entries yet.", NoticeTone.INFO) }
        } else {
            items(audit.take(40), key = { "aud${it.id}" }) { entry -> AuditRow(entry) }
        }
    }
}

@Composable
private fun PolicyCard(policy: PolicyEntity, onUpdate: (String, (PolicyEntity) -> PolicyEntity) -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(14.dp)) {
            SwitchRow("Cloning enabled", policy.cloningEnabled) { checked ->
                onUpdate("Cloning " + (if (checked) "enabled" else "disabled")) { it.copy(cloningEnabled = checked) }
            }
            Divider(Modifier.padding(vertical = 4.dp))
            IntStepper("Max instances per app", policy.maxInstancesPerApp, 1, 10) { n ->
                onUpdate("Per-app limit set to $n") { it.copy(maxInstancesPerApp = n) }
            }
            IntStepper("Global max instances", policy.globalMaxInstances, 1, 60) { n ->
                onUpdate("Global limit set to $n") { it.copy(globalMaxInstances = n) }
            }
            IntStepper("Max isolated containers", policy.maxProfiles, 1, 8, "Android limits this per device; devices may allow fewer.") { n ->
                onUpdate("Container limit set to $n") { it.copy(maxProfiles = n) }
            }
            Divider(Modifier.padding(vertical = 4.dp))
            SwitchRow("Notification capture", policy.notificationsCaptureEnabled) { checked ->
                onUpdate("Notification capture " + (if (checked) "enabled" else "disabled")) { it.copy(notificationsCaptureEnabled = checked) }
            }
            SwitchRow("Private space enabled", policy.privateSpaceEnabled) { checked ->
                onUpdate("Private space " + (if (checked) "enabled" else "disabled")) { it.copy(privateSpaceEnabled = checked) }
            }
            SwitchRow("Require authentication for delete", policy.requireAuthForDelete) { checked ->
                onUpdate("Delete authentication " + (if (checked) "required" else "optional")) { it.copy(requireAuthForDelete = checked) }
            }
            SwitchRow("Administrator gate", policy.adminGateRequired) { checked ->
                onUpdate("Administrator gate " + (if (checked) "on" else "off")) { it.copy(adminGateRequired = checked) }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun IntStepper(title: String, value: Int, min: Int, max: Int, hint: String? = null, onSet: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { if (value > min) onSet(value - 1) }, enabled = value > min) {
                Text("−", style = MaterialTheme.typography.titleMedium)
            }
            Text("$value", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { if (value < max) onSet(value + 1) }, enabled = value < max) {
                Text("+", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AnnouncementRow(announcement: AnnouncementEntity, vm: AppViewModel) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (announcement.pinned) "📌 " else "") + announcement.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = announcement.active, onCheckedChange = { vm.toggleAnnouncement(announcement, it) })
            }
            Text(announcement.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(formatTimestamp(announcement.publishedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.deleteAnnouncement(announcement) }) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun AccountRow(account: LocalAccountEntity, vm: AppViewModel) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(account.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        (account.email ?: "no email") + " · " + account.role.name.lowercase() + (if (account.isActive) "" else " · inactive"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = account.isActive, onCheckedChange = { vm.setAccountActive(account, it) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppRole.values().forEach { role ->
                    FilterChip(
                        selected = account.role == role,
                        onClick = { vm.setAccountRole(account, role) },
                        label = { Text(role.name.lowercase()) }
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.deleteAccount(account) }, enabled = account.role != AppRole.OWNER) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun ErrorRow(error: ErrorReportEntity) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Text("${error.severity.name} · ${error.source}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text(error.message, style = MaterialTheme.typography.bodySmall)
            Text(formatTimestamp(error.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AuditRow(entry: AuditLogEntity) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(10.dp)) {
            Text("${entry.action} · ${entry.actor}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            if (entry.details.isNotBlank()) Text(entry.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatTimestamp(entry.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun formatTimestamp(millis: Long): String =
    runCatching { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis)) }
        .getOrDefault(millis.toString())
