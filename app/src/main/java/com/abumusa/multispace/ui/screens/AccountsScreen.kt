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
import com.abumusa.multispace.data.db.CloneInstanceEntity
import com.abumusa.multispace.domain.InstanceRules
import com.abumusa.multispace.domain.InstanceState
import com.abumusa.multispace.ui.AppViewModel
import com.abumusa.multispace.ui.components.EmptyState
import com.abumusa.multispace.ui.components.InstanceAvatar
import com.abumusa.multispace.ui.components.NoticeCard
import com.abumusa.multispace.ui.components.NoticeTone
import com.abumusa.multispace.ui.components.SectionTitle
import com.abumusa.multispace.ui.components.StateChip
import com.abumusa.multispace.ui.components.StatCard
import com.abumusa.multispace.ui.theme.Palette

/**
 * Multiple Accounts section: every cloned instance is one account you can switch to without
 * logging out, because the login session lives on in its own container.
 */
@Composable
fun AccountsScreen(vm: AppViewModel) {
    val instances by vm.instances.collectAsState()
    var query by remember { mutableStateOf("") }

    val filtered = if (query.isBlank()) instances else instances.filter {
        InstanceRules.matchesQuery(it.appLabel, it.instanceName, it.accountLabel, it.packageName, query)
    }
    val groups = filtered.groupBy { it.packageName }
        .entries
        .sortedBy { entries -> entries.value.firstOrNull()?.appLabel.orEmpty().lowercase() }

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
                label = { Text("Search an account or application") }
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard("${instances.size}", "Accounts", Modifier.weight(1f))
                StatCard(
                    "${groups.count { it.value.size > 1 }}",
                    "Apps with multiple accounts",
                    Modifier.weight(1f),
                    Palette.statePending
                )
            }
        }
        if (instances.isEmpty()) {
            item {
                EmptyState(
                    "No accounts yet",
                    "Add an application first; each clone you create becomes an account you can switch to here."
                )
            }
        } else if (groups.isEmpty()) {
            item { EmptyState("No matches", "No account or application matches \"$query\".") }
        } else {
            groups.forEach { (packageName, accounts) ->
                item(key = "header-$packageName") {
                    AppGroupHeader(packageName, accounts)
                }
                items(accounts, key = { "acc-${it.id}" }) { account ->
                    AccountRow(
                        account = account,
                        onSwitch = { vm.launchInstance(account) },
                        onRemove = { vm.deleteInstance(account) }
                    )
                }
            }
        }
        item {
            NoticeCard(
                "Accounts shown here are the isolated copies on this device. Multi Space never stores third-party " +
                    "passwords or OTPs; each account keeps its own session inside its Android container, so switching " +
                    "is simply opening that clone.",
                NoticeTone.INFO
            )
        }
    }
}

@Composable
private fun AppGroupHeader(packageName: String, accounts: List<CloneInstanceEntity>) {
    val first = accounts.first()
    Column {
        SectionTitle(
            first.appLabel,
            "${accounts.size} account(s) · $packageName"
        )
    }
}

@Composable
private fun AccountRow(
    account: CloneInstanceEntity,
    onSwitch: () -> Unit,
    onRemove: () -> Unit
) {
    var confirming by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            InstanceAvatar(account.appLabel, account.iconKey, account.accent, 42.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    account.accountLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    account.instanceName + " · launched ${account.launchCount}x",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!account.lastError.isNullOrBlank()) {
                    Text(
                        account.lastError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.stateUnavailable,
                        maxLines = 2
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                StateChip(account.state)
                Spacer(Modifier.height(4.dp))
                Row {
                    TextButton(
                        onClick = onSwitch,
                        enabled = account.state == InstanceState.ACTIVE,
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Switch") }
                    TextButton(
                        onClick = { confirming = true },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("Remove", color = Palette.stateUnavailable) }
                }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Remove ${account.accountLabel}?") },
            text = {
                Text("Only this account is removed; the other accounts of ${account.appLabel} stay untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirming = false
                        onRemove()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.stateUnavailable)
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } }
        )
    }
}
