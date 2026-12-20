package com.abumusa.multispace.ui

import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import com.abumusa.multispace.MultiSpaceApp
import com.abumusa.multispace.domain.ThemeMode
import com.abumusa.multispace.ui.screens.AccountsScreen
import com.abumusa.multispace.ui.screens.AddAppsScreen
import com.abumusa.multispace.ui.screens.AdminScreen
import com.abumusa.multispace.ui.screens.ClonedAppsScreen
import com.abumusa.multispace.ui.screens.HelpScreen
import com.abumusa.multispace.ui.screens.HomeScreen
import com.abumusa.multispace.ui.screens.LockScreen
import com.abumusa.multispace.ui.screens.NotificationsScreen
import com.abumusa.multispace.ui.screens.PrivacyScreen
import com.abumusa.multispace.ui.screens.ProvisioningScreen
import com.abumusa.multispace.ui.screens.SettingsScreen
import com.abumusa.multispace.ui.screens.StorageScreen
import com.abumusa.multispace.ui.theme.MultiSpaceTheme
import kotlinx.coroutines.launch

/** Resolves the hosting [FragmentActivity] needed by BiometricPrompt. */
internal fun Context.findFragmentActivity(): FragmentActivity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is FragmentActivity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private data class NavEntry(val route: String, val label: String, val glyph: String, val group: String)

private val NAV_ENTRIES = listOf(
    NavEntry(Routes.HOME, "Home", "🏠", "Dashboard"),
    NavEntry(Routes.ADD, "Add Applications", "➕", "Dashboard"),
    NavEntry(Routes.CLONED, "My Cloned Apps", "🧩", "Dashboard"),
    NavEntry(Routes.ACCOUNTS, "Multiple Accounts", "👥", "Dashboard"),
    NavEntry(Routes.NOTIFICATIONS, "Notifications", "🔔", "Dashboard"),
    NavEntry(Routes.STORAGE, "Storage Management", "💾", "Dashboard"),
    NavEntry(Routes.PRIVACY, "Privacy and Security", "🔒", "Management"),
    NavEntry(Routes.SETTINGS, "Settings", "⚙️", "Management"),
    NavEntry(Routes.HELP, "Help and Support", "❓", "Management"),
    NavEntry(Routes.ADMIN, "Administrator Dashboard", "🛡️", "Administration"),
    NavEntry(Routes.PROVISIONING, "Device Setup", "📱", "Administration")
)

class MainActivity : FragmentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = MultiSpaceApp.containerOrNull(applicationContext)
        if (container == null) {
            setContent {
                MaterialTheme {
                    Column(Modifier.fillMaxSize().padding(24.dp)) {
                        Text("ABUMUSA MULTI SPACE could not start its data layer.", fontWeight = FontWeight.Bold)
                        Text("Restart the app. If the problem persists, clear the app data or reinstall.")
                    }
                }
            }
            return
        }
        val factory = remember { AppViewModel.factory(container) }

        setContent {
            val vm: AppViewModel = viewModel(factory = factory)
            val settings by vm.settings.collectAsStateSafe()
            val lock by vm.lock.collectAsStateSafe()
            val messages = remember { mutableStateOf<String?>(null) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) {
                vm.messages.collect { msg ->
                    snackbarHostState.showSnackbar(msg)
                }
            }

            MultiSpaceTheme(mode = settings.themeMode) {
                if (lock.locked) {
                    LockScreen(vm)
                    return@MultiSpaceTheme
                }
                var route by rememberSaveable { mutableStateOf(Routes.HOME) }
                val drawerState = rememberDrawerState(DrawerValue.Closed)
                val scope = rememberCoroutineScope()
                val context = LocalContext.current

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(modifier = Modifier.fillMaxWidth(0.82f)) {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
                                Text(
                                    "ABUMUSA MULTI SPACE",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(8.dp)
                                )
                                Text(
                                    "Multiple accounts, truly isolated",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                NavigationDrawerItem(
                                    label = { Text("Device capability") },
                                    selected = false,
                                    onClick = {
                                        scope.launch { drawerState.close() }
                                        route = Routes.PROVISIONING
                                    },
                                    badge = { CapabilityBadge(vm) },
                                    modifier = Modifier.padding(vertical = 6.dp)
                                )
                                HorizontalDivider()
                                listOf("Dashboard", "Management", "Administration").forEach { group ->
                                    Text(
                                        group.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp)
                                    )
                                    NAV_ENTRIES.filter { it.group == group }.forEach { entry ->
                                        NavigationDrawerItem(
                                            label = { Text("${entry.glyph}  ${entry.label}") },
                                            selected = route == entry.route,
                                            onClick = {
                                                route = entry.route
                                                scope.launch { drawerState.close() }
                                            },
                                            colors = NavigationDrawerItemDefaults.colors()
                                        )
                                    }
                                }
                                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                                TextButton(onClick = {
                                    vm.lockNow()
                                    scope.launch { drawerState.close() }
                                }) { Text("Lock app now") }
                                TextButton(onClick = {
                                    drawerState.close()
                                }) { Text("Close menu") }
                                Text(
                                    "version " + runCatching {
                                        context.packageManager.getPackageInfo(context.packageName, 0).versionName
                                    }.getOrNull().orEmpty(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                    }
                ) {
                    val title = NAV_ENTRIES.firstOrNull { it.route == route }?.label ?: "ABUMUSA MULTI SPACE"
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = { Text(title, maxLines = 1) },
                                navigationIcon = {
                                    TextButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰") }
                                },
                                actions = { CapabilityBadge(vm) },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                )
                            )
                        },
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { padding ->
                        Column(Modifier.fillMaxSize().padding(padding)) {
                            when (route) {
                                Routes.HOME -> HomeScreen(vm) { route = it }
                                Routes.ADD -> AddAppsScreen(vm) { route = it }
                                Routes.CLONED -> ClonedAppsScreen(vm)
                                Routes.ACCOUNTS -> AccountsScreen(vm)
                                Routes.NOTIFICATIONS -> NotificationsScreen(vm)
                                Routes.STORAGE -> StorageScreen(vm)
                                Routes.PRIVACY -> PrivacyScreen(vm)
                                Routes.SETTINGS -> SettingsScreen(vm) { route = it }
                                Routes.HELP -> HelpScreen(vm)
                                Routes.ADMIN -> AdminScreen(vm)
                                Routes.PROVISIONING -> ProvisioningScreen(vm) { route = Routes.ADD }
                                else -> HomeScreen(vm) { route = it }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModelInstance()?.onAppResumed()
    }

    override fun onStop() {
        viewModelInstance()?.onAppBackgrounded()
        super.onStop()
    }

    private fun viewModelInstance(): AppViewModel? = null
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateSafe() =
    androidx.compose.runtime.collectAsState(this)

@Composable
private fun CapabilityBadge(vm: AppViewModel) {
    val capability by vm.capability.collectAsStateSafe()
    val label = when {
        !capability.loaded -> "checking"
        capability.canCreate -> "isolated: ready"
        capability.adminActive -> "admin: needs profile"
        else -> "not provisioned"
    }
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 10.dp)
    )
}
