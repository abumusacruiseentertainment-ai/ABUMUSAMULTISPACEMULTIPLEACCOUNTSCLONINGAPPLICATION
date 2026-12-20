package com.abumusa.multispace.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.abumusa.multispace.domain.SupportLevel
import com.abumusa.multispace.domain.SupportRules
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.SupportBadge

@Composable
fun HelpScreen(vm: AppViewModel) {
    val capability by vm.capability.collectAsState()
    val catalog by vm.catalog.collectAsState()

    LaunchedEffect(Unit) { vm.refreshCapability() }

    val curated = SupportRules.curatedPackageNames()
    val installedCurated = catalog.filter { it.packageName in curated }
    val entries: List<Pair<String, SupportRules.Classification>> =
        if (installedCurated.isNotEmpty()) {
            installedCurated.map { it.label to SupportRules.classify(it.packageName) }
        } else {
            curated.map { SupportRules.classify(it).let { c -> (SupportRules.displayName(it) ?: it) to c } }
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            NoticeCard(
                "ABUMUSA MULTI SPACE runs each extra account inside a real Android user container " +
                    "(a managed work profile or a secondary Android user). It does not fake success: if the device " +
                    "is not provisioned yet, Multi Space tells you exactly which step is missing.",
                NoticeTone.INFO
            )
        }

        item { SectionTitle("Getting started", "Five steps to your first cloned account") }
        item { HelpStep(1, "Open Device setup", "Grant the admin privilege Multi Space needs to create an isolated profile or user.") }
        item { HelpStep(2, "Add Applications", "Multi Space scans installed apps and marks known-supported ones (WhatsApp, Facebook, Instagram, TikTok, Telegram, Gmail, X, Snapchat, browsers and more).") }
        item { HelpStep(3, "Create the clone", "Pick an app, name the account and choose an icon colour. Android installs a fresh copy into the isolated container.") }
        item { HelpStep(4, "Sign in", "Launch the clone from the dashboard and sign into another account. Sessions persist across restarts because each container is a separate Android profile.") }
        item { HelpStep(5, "Switch accounts", "Use My Cloned Apps or Multiple Accounts to launch, rename, mute notifications or delete any account individually.") }

        item { SectionTitle("Why provisioning is required", "Android's own rules, not Multi Space's choice") }
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        capability.summary.ifBlank { "Checking device capabilities…" },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (capability.steps.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        capability.steps.forEachIndexed { index, step ->
                            Text(
                                "${index + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
        item {
            NoticeCard(
                "Provisioning options: (A) Device owner — run the adb command shown in Device setup once on a new or factory-reset " +
                    "phone; creates several isolated Android users, so you can add multiple clones of the same app. " +
                    "(B) Work profile — an organisation/MDM flow grants Multi Space profile owner; one isolated container. " +
                    "(C) Without any admin privilege, Android forbids a third-party app from creating containers, so cloning is not possible and Multi Space says so.",
                NoticeTone.WARN
            )
        }

        item { SectionTitle("Supported applications", "Known behaviour of a second copy") }
        items(entries, key = { it.first }) { (label, classification) ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        SupportBadge(classification.level)
                    }
                    if (classification.reason != null) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            classification.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            NoticeCard(
                "Apps can still reject a cloned copy for their own reasons (banking, DRM video, payments or SMS-bound apps). " +
                    "If a clone fails to install or sign in, Multi Space reports the exact Android error instead of pretending it worked. " +
                    "Check the Not clonable apps list in Add Applications before cloning.",
                NoticeTone.INFO
            )
        }

        item { SectionTitle("Notifications", "Per-account notification control") }
        item {
            NoticeCard(
                "Individually mute each clone's notifications from My Cloned Apps. To capture which account received a notification, " +
                    "grant Notification access in Device setup; Android 11+ only lets a profile owner read its managed profile's notifications, " +
                    "and apps that hide notification content from listeners may show only their title. Multi Space does not claim " +
                    "independent notifications where the third-party app or Android does not support them.",
                NoticeTone.INFO
            )
        }

        item { SectionTitle("Troubleshooting", "Common issues and fixes") }
        item { FaqRow("Clone creation says provisioning required", "Open Device setup and complete the shown steps: install the admin, create a work profile, or apply the device-owner command with adb, then tap Refresh.") }
        item { FaqRow("Clone installed but launch is blocked", "Android requires cross-profile interaction consent for managed profiles. Open the clone once from inside the profile, or grant consent when Android asks; Multi Space will otherwise show the exact blocking reason.") }
        item { FaqRow("Storage shows 'not measured'", "Grant usage access in Device setup; storage comes from StorageStatsManager per cloned package and is never guessed.") }
        item { FaqRow("App launch fails after uninstall", "Delete the clone then recreate it; Multi Space marks a clone Unavailable if Android confirms the package no longer exists in its container.") }
        item { FaqRow("Forgot app PIN", "Uninstalling and reinstalling Multi Space clears the encrypted PIN store, but also clears app metadata. Cloned Android profiles must be removed separately from Android settings.") }
    }
}

@Composable
private fun HelpStep(number: Int, title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text("Step $number · $title", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FaqRow(question: String, answer: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
