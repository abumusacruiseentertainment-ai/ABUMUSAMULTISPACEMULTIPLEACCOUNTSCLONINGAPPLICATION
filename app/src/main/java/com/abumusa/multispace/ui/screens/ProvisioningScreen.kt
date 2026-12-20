package com.abumusa.multispace.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.domain.CloneBackend
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle

@Composable
fun ProvisioningScreen(vm: AppViewModel, onDone: () -> Unit) {
    val capability by vm.capability.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var provision by remember { mutableStateOf(vm.provisioningState()) }
    var usageGranted by remember { mutableStateOf(vm.hasUsageAccessForUi()) }
    var listenerGranted by remember { mutableStateOf(vm.notificationListenerEnabled()) }

    val adminLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        provision = vm.provisioningState()
        vm.refreshCapability()
        // ACTION_ADD_DEVICE_ADMIN reports RESULT_OK once the user activates the admin.
        if (result.resultCode == Activity.RESULT_OK) vm.scanApps()
    }
    val workProfileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        provision = vm.provisioningState()
        vm.refreshCapability()
    }
    val genericLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        provision = vm.provisioningState()
        usageGranted = vm.hasUsageAccessForUi()
        listenerGranted = vm.notificationListenerEnabled()
        vm.refreshCapability()
    }

    LaunchedEffect(Unit) { vm.refreshCapability() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Device setup", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        item {
            NoticeCard(
                "Real isolation on Android requires an admin privilege held by Multi Space: either device owner " +
                    "(multiple isolated users) or profile owner of a work profile (one isolated container). " +
                    "Android does not allow a normal app to create containers, so Multi Space tells you exactly which step is missing instead of faking a clone.",
                NoticeTone.INFO
            )
        }

        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        when (provision.backend) {
                            CloneBackend.DEVICE_OWNER -> "Current mode: Device owner"
                            CloneBackend.MANAGED_PROFILE_OWNER -> "Current mode: Work profile owner"
                            CloneBackend.UNPROVISIONED -> "Current mode: Not provisioned"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(provision.detail, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Admin active: ${if (provision.adminActive) "yes" else "no"} · Managed profiles: ${provision.managedProfiles} · Secondary users: ${provision.secondaryUsers}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { provision = vm.provisioningState(); vm.refreshCapability(); vm.scanApps() },
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Refresh status") }
                        if (capability.canCreate) {
                            OutlinedButton(onClick = onDone, shape = RoundedCornerShape(14.dp)) { Text("Start cloning") }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Step 1 · Device admin", "Both modes start with activating Multi Space's admin") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        if (provision.adminActive) "Multi Space's device admin is active on this device."
                        else "Activate the Multi Space device admin, then choose a mode below.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { adminLauncher.launch(vm.addAdminIntent()) },
                        enabled = !provision.adminActive,
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Activate device admin") }
                }
            }
        }

        item { SectionTitle("Step 2 · Choose an isolation mode", "Device owner gives multiple containers; work profile gives one") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Option A · Work profile (no adb, one isolated container)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Android creates a separate work profile owned by Multi Space. Apps installed there have their own data and login session, fully separated from your personal apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { runCatching { workProfileLauncher.launch(vm.workProfileIntent("Multi Space")) } },
                        enabled = provision.backend == CloneBackend.UNPROVISIONED,
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Create work profile") }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(14.dp))
                    Text("Option B · Device owner (multiple isolated users)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "On a new or factory-reset phone, run this single command via USB (adb) before adding accounts, then reopen Multi Space. This allows several isolated copies of the same app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    val command = remember { vm.deviceOwnerCommand() }
                    Text(
                        command,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { clipboard.setText(AnnotatedString(command)) },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Copy command") }
                }
            }
        }

        item { SectionTitle("Step 3 · Optional permissions", "Storage figures and notification capture") }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Usage access — lets Multi Space measure storage per clone", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (usageGranted) "Granted." else "Not granted. Storage numbers stay 'not measured' until granted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { runCatching { genericLauncher.launch(vm.usageAccessIntent()) } },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(if (usageGranted) "Open usage access" else "Grant usage access") }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))
                    Text("Notification access — lets Multi Space show which account received a notification", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (listenerGranted) "Granted."
                        else "Not granted. Notifications from clones still appear via Android; the per-account feed stays empty.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { runCatching { genericLauncher.launch(vm.notificationListenerSettingsIntent()) } },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(if (listenerGranted) "Open notification access" else "Grant notification access") }
                }
            }
        }

        item {
            NoticeCard(
                "Uninstalling Multi Space or removing the admin can leave cloned containers behind. Remove the work profile or the secondary users in Android Settings → Accounts / Users to reclaim their storage.",
                NoticeTone.WARN
            )
        }
    }
}
