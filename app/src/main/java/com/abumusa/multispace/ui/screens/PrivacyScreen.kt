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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.domain.PinHasher
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.LabeledSwitch
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.StatCard
import com.abumusa.multispace.ui.theme.Palette

@Composable
fun PrivacyScreen(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val lock by vm.lock.collectAsState()
    val instances by vm.instances.collectAsState()
    val policy by vm.policy.collectAsState()

    val context = androidx.compose.ui.platform.LocalContext.current
    var biometricAvailable by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pendingEnableLock by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        biometricAvailable = vm.canUseBiometric()
        vm.refreshLockUi()
    }

    val privateCount = instances.count { it.isPrivate }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { NoticeCard(vm.lock.collectAsState().value.storeWarning ?: "Application PIN and private notes are encrypted with the Android Keystore (AES-256-GCM).", if (lock.storeWarning == null) NoticeTone.OK else NoticeTone.WARN) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(if (lock.hasPin) "On" else "Off", "App lock", Modifier.weight(1f), if (lock.hasPin) Palette.stateActive else Palette.stateUnavailable)
                StatCard("$privateCount", "Private accounts", Modifier.weight(1f), Palette.statePrivate)
            }
        }

        item { SectionTitle("App lock", "PIN and biometric gate for opening Multi Space") }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    LabeledSwitch(
                        title = "Require PIN to open Multi Space",
                        subtitle = if (lock.hasPin) "A 4 to 8 digit PIN is stored as a salted hash in encrypted storage."
                        else "Set a PIN first to turn on app lock.",
                        checked = settings.appLockEnabled && lock.hasPin,
                        onChange = { enabled ->
                            when {
                                !enabled -> vm.setAppLockEnabled(false)
                                lock.hasPin -> {
                                    vm.setAppLockEnabled(true)
                                    vm.lockNow()
                                }
                                else -> {
                                    pendingEnableLock = true
                                    showPinDialog = true
                                }
                            }
                        }
                    )
                    Divider(Modifier.padding(vertical = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { pendingEnableLock = false; showPinDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(if (lock.hasPin) "Change PIN" else "Set PIN") }
                        OutlinedButton(
                            onClick = { vm.clearPin() },
                            enabled = lock.hasPin,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Remove PIN") }
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    LabeledSwitch(
                        title = "Fingerprint unlock",
                        subtitle = if (biometricAvailable) "Uses Android's BiometricPrompt; the fingerprint never leaves the system sensor."
                        else "No enrolled fingerprint or biometric hardware was reported by Android on this device.",
                        checked = settings.biometricEnabled && biometricAvailable,
                        onChange = { enabled ->
                            if (enabled && biometricAvailable) vm.setBiometricEnabled(true) else vm.setBiometricEnabled(false)
                        }
                    )
                    Divider(Modifier.padding(vertical = 8.dp))
                    Text("Auto-lock after app goes to background", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 30, 60, 300).forEach { seconds ->
                            val label = when (seconds) {
                                0 -> "Immediately"
                                else -> "${seconds}s"
                            }
                            FilterChip(
                                selected = settings.autoLockSeconds == seconds,
                                onClick = { vm.setAutoLockSeconds(seconds) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        }

        item { SectionTitle("Session management", "Lock, unlock and clean up sensitive state") }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { vm.lockNow() },
                    enabled = settings.appLockEnabled && lock.hasPin,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Lock now") }
                OutlinedButton(
                    onClick = {
                        val activity = context.findFragmentActivity()
                        if (activity != null && biometricAvailable && settings.biometricEnabled) {
                            val prompt = BiometricPrompt(
                                activity,
                                ContextCompat.getMainExecutor(activity),
                                object : BiometricPrompt.AuthenticationCallback() {
                                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                        vm.unlockWithBiometric()
                                    }
                                }
                            )
                            prompt.authenticate(
                                BiometricPrompt.PromptInfo.Builder()
                                    .setTitle("Confirm it's you")
                                    .setSubtitle("Unlocks Multi Space on this device")
                                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                                    .build()
                            )
                        }
                    },
                    enabled = biometricAvailable && settings.biometricEnabled,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Test fingerprint") }
            }
        }

        item {
            NoticeCard(
                "Deleting a cloned account removes its PIN-protected note and cloud link from Multi Space's encrypted store " +
                    "and removes the underlying Android profile/user slot when no other clone uses it. Third-party apps keep " +
                    "their own data until their profile slot is deleted by Android.",
                NoticeTone.INFO
            )
        }

        item { SectionTitle("Private space", "Hide and protect sensitive accounts") }

        if (!policy.privateSpaceEnabled) {
            item { NoticeCard("Private space has been disabled by the administrator in the admin dashboard.", NoticeTone.WARN) }
        } else if (instances.isEmpty()) {
            item { NoticeCard("No cloned accounts yet. Create one from Add Applications first.", NoticeTone.INFO) }
        }

        items(instances, key = { it.id }) { instance ->
            PrivateRow(instance, vm)
        }

        item {
            NoticeCard(
                "Multi Space never asks for your third-party passwords, OTPs or messages. Account sign-in happens inside " +
                    "each cloned app in its own Android profile, and each profile's data is isolated by Android from the others.",
                NoticeTone.OK
            )
        }
    }

    if (showPinDialog) {
        SetPinDialog(
            hasExisting = lock.hasPin,
            onDismiss = { showPinDialog = false; pendingEnableLock = false },
            onSave = { pin ->
                if (vm.setPin(pin)) {
                    if (pendingEnableLock) vm.setAppLockEnabled(true)
                    showPinDialog = false
                    pendingEnableLock = false
                    true
                } else {
                    false
                }
            }
        )
    }
}

@Composable
private fun PrivateRow(instance: CloneInstanceEntity, vm: AppViewModel) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                    instance.accountLabel + if (instance.isPrivate) " · private" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = instance.isPrivate,
                onCheckedChange = { checked -> vm.setPrivate(instance, checked, instance.note) }
            )
        }
    }
}

@Composable
private fun SetPinDialog(
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Boolean
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasExisting) "Change app PIN" else "Set app PIN") },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { input -> pin = input.filter { it.isDigit() }.take(8) },
                    label = { Text("New PIN (4-8 digits)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { input -> confirm = input.filter { it.isDigit() }.take(8) },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !PinHasher.isValidPin(pin) -> error = "PIN must be 4-8 digits."
                    pin != confirm -> error = "PINs do not match."
                    else -> if (!onSave(pin)) error = "Could not save the PIN."
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Walks the context wrapper chain to find the host [FragmentActivity] for BiometricPrompt. */
fun android.content.Context.findFragmentActivity(): FragmentActivity? {
    var ctx: android.content.Context? = this
    while (ctx != null) {
        if (ctx is FragmentActivity) return ctx
        ctx = (ctx as? android.content.ContextWrapper)?.baseContext
    }
    return null
}
