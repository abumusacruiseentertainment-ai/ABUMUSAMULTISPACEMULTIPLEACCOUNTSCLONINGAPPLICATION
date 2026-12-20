package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.abumusa.multispace.ui.AppViewModel

/** Full-screen gate shown while the app lock is engaged. */
@Composable
fun LockScreen(vm: AppViewModel) {
    val lock by vm.lock.collectAsState()
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current

    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var remainingSeconds by remember { mutableStateOf(vm.secondsUntilUnlock()) }

    LaunchedEffect(lock.lockedUntil) {
        remainingSeconds = vm.secondsUntilUnlock()
        while (remainingSeconds > 0L) {
            kotlinx.coroutines.delay(1000L)
            remainingSeconds = vm.secondsUntilUnlock()
        }
    }

    val lockedOut = remainingSeconds > 0L

    fun attemptBiometric() {
        val activity = context.findFragmentActivity() ?: return
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.unlockWithBiometric()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    error = "Fingerprint: $errString"
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock ABUMUSA MULTI SPACE")
                .setSubtitle("Use fingerprint or cancel and enter your PIN")
                .setNegativeButtonText("Use PIN")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                .build()
        )
    }

    LaunchedEffect(Unit) {
        if (settings.biometricEnabled && vm.canUseBiometric()) {
            attemptBiometric()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("ABUMUSA MULTI SPACE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                "Locked to protect your account metadata",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(21.dp))

            OutlinedTextField(
                value = pin,
                onValueChange = { input ->
                    pin = input.filter { it.isDigit() }.take(8)
                    error = null
                },
                label = { Text("App PIN") },
                singleLine = true,
                enabled = !lockedOut,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else if (lockedOut) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Too many attempts. Try again in ${remainingSeconds}s.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (lock.attemptsLeft < 5) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "${lock.attemptsLeft} attempt(s) left before a short cooldown.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    if (vm.unlockWithPin(pin)) {
                        pin = ""
                        error = null
                    } else {
                        error = if (lockedOut) "Too many attempts." else "Incorrect PIN."
                    }
                },
                enabled = !lockedOut && pin.length >= 4,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Unlock") }

            if (settings.biometricEnabled && vm.canUseBiometric()) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { attemptBiometric() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Unlock with fingerprint") }
            }
        }
    }
}
