package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ApplicationFilterEntity
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.ApiResponseFormat
import com.example.data.model.AppCategoryGroup
import com.example.data.model.AppRoutingMode
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DnsMode
import com.example.data.model.LauncherIconOption
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.ThemeConfiguration
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import com.example.util.DevicePackageHelper
import com.google.firebase.auth.FirebaseUser

enum class SettingsSubRoute(val title: String, val subtitle: String, val icon: ImageVector) {
    HUB("Settings", "Account, DNS, app routing, backup & themes", Icons.Rounded.Tune),
    LANGUAGE("Language / Dil", "11 languages with automatic RTL for Arabic", Icons.Rounded.Language),
    ACCOUNT("Account & Sync", "Guest Mode or Google Sign-In via Credential Manager", Icons.Rounded.AccountCircle),
    VIP("VIP Membership", "Ad-free core promise & supporter status", Icons.Rounded.Star),
    DNS("DNS Management", "Cloudflare, Google, OpenDNS, DoH/DoT & leak guard", Icons.Rounded.Dns),
    APP_FILTER("Smart App Filter", "Per-app VPN bypass or include routing", Icons.Rounded.Apps),
    API_MANAGER("Custom API Manager", "Configure external proxy API feeds & refresh rules", Icons.Rounded.SettingsApplications),
    WEBSHARE("Webshare Provider", "Manage Keystore-encrypted Webshare API tokens", Icons.Rounded.CloudQueue),
    BACKUP_SYNC("Backup & Sync", "Encrypted .gxbackup local/Drive & Firestore sync", Icons.Rounded.Backup),
    APPEARANCE("Appearance", "System/Dark/Light/Colored Cards, 8 card colors & styles", Icons.Rounded.Palette),
    APP_ICON("App Icon", "Switch between 5 custom GoatXr launcher icons", Icons.Rounded.Star),
    SECURITY("Security & Privacy", "Keystore encryption status, history & cache cleanup", Icons.Rounded.Security),
    ADMIN("Admin Moderation", "Geo access/exit policies, listings & reports", Icons.Rounded.AdminPanelSettings),
    ABOUT("About GoatXr", "Your Network. Your Rules.", Icons.Rounded.Info)
}

@Composable
fun SettingsRootScreen(
    subRoute: SettingsSubRoute,
    onNavigateSubRoute: (SettingsSubRoute) -> Unit,
    onOpenWebshareHub: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    isAdmin: Boolean,
    currentUser: FirebaseUser?,
    prefs: UserPreferencesSnapshot,
    telemetry: ConnectionTelemetry,
    dnsConfigs: List<DnsConfigurationEntity>,
    appFilters: List<ApplicationFilterEntity>,
    apiSources: List<ApiSourceEntity>,
    webshareAccounts: List<WebshareAccountEntity>,
    backupHistory: List<BackupMetadataEntity>,
    connectionHistory: List<ConnectionHistoryEntity>,
    isBusy: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSignInGoogle: () -> Unit,
    onMigrateGuest: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onSelectDns: (String) -> Unit,
    onSaveCustomDns: (String?, String, String, String, String, String) -> Unit,
    onDeleteCustomDns: (String) -> Unit,
    onValidateDns: (DnsConfigurationEntity) -> Unit,
    onSetDnsLeakProtection: (Boolean) -> Unit,
    onRefreshInstalledApps: () -> Unit,
    onToggleAppFilter: (ApplicationFilterEntity) -> Unit,
    onSetAppRoutingMode: (AppRoutingMode) -> Unit,
    onRefreshApiSource: (ApiSourceEntity) -> Unit,
    onSaveApiSource: (ApiSourceEntity) -> Unit,
    onDeleteApiSource: (String) -> Unit,
    onExportEncryptedFile: () -> Unit,
    onImportEncryptedFile: () -> Unit,
    onUploadCloudBackup: () -> Unit,
    onRestoreCloudBackup: () -> Unit,
    onSetAutoBackup: (Boolean) -> Unit,
    onUpdateTheme: (ThemeConfiguration) -> Unit,
    onSwitchLauncherIcon: (LauncherIconOption) -> Unit,
    onClearHistory: () -> Unit,
    onClearFreeProxyCache: () -> Unit
) {
    val strings = LocalGoatStrings.current

    if (subRoute != SettingsSubRoute.HUB) {
        BackHandler { onNavigateSubRoute(SettingsSubRoute.HUB) }
    }

    val localizedTitle = when (subRoute) {
        SettingsSubRoute.HUB -> strings.settingsTitle
        SettingsSubRoute.LANGUAGE -> strings.settingsLanguageTitle
        SettingsSubRoute.APPEARANCE -> strings.settingsAppearanceTitle
        SettingsSubRoute.ADMIN -> strings.adminPanelTitle
        else -> subRoute.title
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (subRoute != SettingsSubRoute.HUB) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onNavigateSubRoute(SettingsSubRoute.HUB) },
                    modifier = Modifier.testTag("settings_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = strings.settingsBack)
                }
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(localizedTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subRoute.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        when (subRoute) {
            SettingsSubRoute.HUB -> SettingsHubList(
                currentUser = currentUser,
                isAdmin = isAdmin,
                prefs = prefs,
                onSelectRoute = { route ->
                    when (route) {
                        SettingsSubRoute.WEBSHARE -> onOpenWebshareHub()
                        SettingsSubRoute.ADMIN -> onOpenAdminPanel()
                        else -> onNavigateSubRoute(route)
                    }
                }
            )
            SettingsSubRoute.LANGUAGE -> LanguageSubScreen(
                selected = prefs.language,
                onSelect = onSelectLanguage
            )
            SettingsSubRoute.ACCOUNT -> AccountSubScreen(
                currentUser = currentUser,
                isBusy = isBusy,
                onSignInGoogle = onSignInGoogle,
                onMigrateGuest = onMigrateGuest,
                onSignOut = onSignOut,
                onDeleteAccount = onDeleteAccount
            )
            SettingsSubRoute.VIP -> VipMembershipSubScreen()
            SettingsSubRoute.DNS -> DnsManagementSubScreen(
                dnsConfigs = dnsConfigs,
                leakProtection = prefs.dnsLeakProtection,
                onSelectDns = onSelectDns,
                onSaveCustomDns = onSaveCustomDns,
                onDeleteCustomDns = onDeleteCustomDns,
                onValidateDns = onValidateDns,
                onToggleLeakProtection = onSetDnsLeakProtection
            )
            SettingsSubRoute.APP_FILTER -> AppFilterSubScreen(
                apps = appFilters,
                routingMode = prefs.appRoutingMode,
                onRefreshApps = onRefreshInstalledApps,
                onToggleApp = onToggleAppFilter,
                onSetRoutingMode = onSetAppRoutingMode
            )
            SettingsSubRoute.API_MANAGER -> ApiManagerSubScreen(
                sources = apiSources,
                isBusy = isBusy,
                onRefresh = onRefreshApiSource,
                onSave = onSaveApiSource,
                onDelete = onDeleteApiSource
            )
            SettingsSubRoute.WEBSHARE -> onOpenWebshareHub()
            SettingsSubRoute.BACKUP_SYNC -> BackupSyncSubScreen(
                currentUser = currentUser,
                prefs = prefs,
                backupHistory = backupHistory,
                isBusy = isBusy,
                onExportFile = onExportEncryptedFile,
                onImportFile = onImportEncryptedFile,
                onUploadCloud = onUploadCloudBackup,
                onRestoreCloud = onRestoreCloudBackup,
                onSetAutoBackup = onSetAutoBackup,
                onSignInGoogle = onSignInGoogle
            )
            SettingsSubRoute.APPEARANCE -> AppearanceSubScreen(
                config = prefs.themeConfig,
                onUpdate = onUpdateTheme
            )
            SettingsSubRoute.APP_ICON -> AppIconSubScreen(
                selected = prefs.launcherIcon,
                onSelect = onSwitchLauncherIcon
            )
            SettingsSubRoute.SECURITY -> SecurityPrivacySubScreen(
                telemetry = telemetry,
                dnsConfigs = dnsConfigs,
                historyCount = connectionHistory.size,
                onClearHistory = onClearHistory,
                onClearFreeCache = onClearFreeProxyCache,
                onDeleteAccount = onDeleteAccount,
                isSignedIn = currentUser != null
            )
            SettingsSubRoute.ADMIN -> onOpenAdminPanel()
            SettingsSubRoute.ABOUT -> AboutGoatXrSubScreen()
        }
    }
}

@Composable
private fun SettingsHubList(
    currentUser: FirebaseUser?,
    isAdmin: Boolean,
    prefs: UserPreferencesSnapshot,
    onSelectRoute: (SettingsSubRoute) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    val entries = remember(isAdmin) {
        SettingsSubRoute.entries.filter {
            it != SettingsSubRoute.HUB && (it != SettingsSubRoute.ADMIN || isAdmin)
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.settingsTitle,
                    subtitle = if (currentUser != null) {
                        "${strings.settingsGoogleLinked}: ${currentUser.displayName ?: currentUser.email}"
                    } else {
                        "${strings.settingsGuestLabel} • ${strings.settingsSubtitle}"
                    }
                )
            }
        }
        items(entries, key = { it.name }) { entry ->
            val title = when (entry) {
                SettingsSubRoute.LANGUAGE -> strings.settingsLanguageTitle
                SettingsSubRoute.APPEARANCE -> strings.settingsAppearanceTitle
                SettingsSubRoute.ADMIN -> strings.adminPanelTitle
                else -> entry.title
            }
            val extra = when (entry) {
                SettingsSubRoute.LANGUAGE -> prefs.language.nativeName
                SettingsSubRoute.APPEARANCE -> "${prefs.themeConfig.themeMode.name} • ${prefs.themeConfig.cardColor.label.substringBefore(" ")}"
                SettingsSubRoute.APP_ICON -> prefs.launcherIcon.label
                SettingsSubRoute.ACCOUNT -> if (currentUser != null) strings.settingsGoogleLinked else strings.settingsGuestLabel
                SettingsSubRoute.ADMIN -> "ADMIN"
                else -> null
            }
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("settings_item_${entry.name.lowercase()}"),
                onClick = { onSelectRoute(entry) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(entry.icon, contentDescription = title, tint = CyanElectric, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                        Text(
                            text = if (entry == SettingsSubRoute.LANGUAGE) strings.settingsLanguageSubtitle else entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    if (extra != null) {
                        StatusBadge(text = extra, color = TurquoiseVivid)
                        Spacer(Modifier.width(6.dp))
                    }
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = tokens.cardSecondaryContentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountSubScreen(
    currentUser: FirebaseUser?,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onMigrateGuest: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                if (currentUser == null) {
                    StatusBadge(text = "GUEST MODE ACTIVE", color = AmberWarn)
                    Spacer(Modifier.height(8.dp))
                    Text("Local-First Guest Session", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "All manual proxies, VPN configs, MTProto profiles, DNS rules, and themes work locally in Guest Mode. Sign in with Google to unlock GoatXr Community publishing and encrypted cloud backup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onSignInGoogle,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("google_signin_button")
                    ) {
                        Text("Sign in with Google")
                    }
                } else {
                    StatusBadge(text = "GOOGLE ACCOUNT LINKED", color = EmeraldSafe)
                    Spacer(Modifier.height(8.dp))
                    Text(currentUser.displayName ?: "Google User", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = currentUser.email ?: currentUser.uid,
                        style = MonoMetricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onMigrateGuest, enabled = !isBusy) {
                            Text("Sync Guest Data")
                        }
                        OutlinedButton(onClick = onSignOut, enabled = !isBusy) {
                            Text("Sign Out")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        enabled = !isBusy
                    ) {
                        Text("Delete Account & Cloud Data")
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Account Permanently?") },
            text = {
                Text("This permanently deletes your encrypted Firestore cloud backup, community favorites, and Firebase account. Local profiles remain untouched until you remove them.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun VipMembershipSubScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                StatusBadge(text = "AD-FREE ALWAYS", color = EmeraldSafe)
                Spacer(Modifier.height(8.dp))
                Text("Free Tier (Full Core Networking)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "• Zero ads, zero connection timers, zero artificial speed caps\n• Manual SOCKS5, HTTPS, HTTP, SOCKS4 & Telegram MTProto\n• Free Proxy API, Webshare Token Import, GitHub/SAF Import\n• All 5 themes & 5 custom launcher icons included free",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                StatusBadge(text = "SUPPORTER / VIP INFRASTRUCTURE", color = AmberWarn)
                Spacer(Modifier.height(8.dp))
                Text("VIP Membership Status: Not Active", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Optional supporter tiers help fund managed official GoatXr relay nodes and priority encrypted sync without ever restricting free user-configured tunnels. Google Play Billing is not configured in this build, so no simulated purchases or fake entitlements are offered.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DnsManagementSubScreen(
    dnsConfigs: List<DnsConfigurationEntity>,
    leakProtection: Boolean,
    onSelectDns: (String) -> Unit,
    onSaveCustomDns: (String?, String, String, String, String, String) -> Unit,
    onDeleteCustomDns: (String) -> Unit,
    onValidateDns: (DnsConfigurationEntity) -> Unit,
    onToggleLeakProtection: (Boolean) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("TUN DNS Leak Guard", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Intercepts UDP port 53 traffic inside Android TUN and forwards exclusively to your active resolver.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = leakProtection, onCheckedChange = onToggleLeakProtection)
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = { showAddDialog = true }, modifier = Modifier.testTag("add_custom_dns_button")) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Custom DNS")
                }
            }
        }

        items(dnsConfigs, key = { it.id }) { dns ->
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = if (dns.active) CyanElectric else null,
                onClick = { onSelectDns(dns.id) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dns.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${dns.primaryDns}${if (dns.secondaryDns.isNotBlank()) " / ${dns.secondaryDns}" else ""}",
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (dns.active) StatusBadge(text = "ACTIVE", color = EmeraldSafe)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val modeLabel = enumValues<DnsMode>().firstOrNull { it.name == dns.dnsMode }?.label ?: dns.dnsMode
                    StatusBadge(text = modeLabel, color = VioletAura)
                    if (dns.lastLatencyMs != null) {
                        StatusBadge(text = "${dns.lastLatencyMs} ms", color = CyanElectric)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onValidateDns(dns) }) { Text("Test DNS") }
                    if (!dns.isPreset) {
                        IconButton(onClick = { onDeleteCustomDns(dns.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete DNS", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var primary by remember { mutableStateOf("") }
        var secondary by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf(DnsMode.STANDARD_DNS) }
        var dohUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Custom DNS Profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = primary, onValueChange = { primary = it }, label = { Text("Primary DNS IP") }, singleLine = true)
                    OutlinedTextField(value = secondary, onValueChange = { secondary = it }, label = { Text("Secondary DNS IP (optional)") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DnsMode.entries) { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.name) })
                        }
                    }
                    if (mode != DnsMode.STANDARD_DNS) {
                        OutlinedTextField(
                            value = dohUrl,
                            onValueChange = { dohUrl = it },
                            label = { Text("DoH HTTPS URL or DoT Host") },
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && primary.isNotBlank()) {
                        onSaveCustomDns(null, name, primary, secondary, mode.name, dohUrl)
                        showAddDialog = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AppFilterSubScreen(
    apps: List<ApplicationFilterEntity>,
    routingMode: AppRoutingMode,
    onRefreshApps: () -> Unit,
    onToggleApp: (ApplicationFilterEntity) -> Unit,
    onSetRoutingMode: (AppRoutingMode) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<AppCategoryGroup?>(null) }

    LaunchedEffect(Unit) {
        if (apps.isEmpty()) onRefreshApps()
    }

    val filtered = remember(apps, query, selectedCategory) {
        apps.filter { app ->
            val matchesQ = query.isBlank() || app.appName.contains(query, true) || app.packageName.contains(query, true)
            val matchesCat = selectedCategory == null || app.categoryGroup == selectedCategory?.name
            matchesQ && matchesCat
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Per-App Tunnel Mode",
                    subtitle = routingMode.description,
                    trailing = {
                        IconButton(onClick = onRefreshApps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan installed apps")
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppRoutingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = routingMode == mode,
                            onClick = { onSetRoutingMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Search installed apps…") },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("All (${apps.size})") }
                        )
                    }
                    items(AppCategoryGroup.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }
        }

        items(filtered, key = { it.packageName }) { item ->
            val iconDrawable = remember(item.packageName) { DevicePackageHelper.loadAppIcon(context, item.packageName) }
            val bitmap = remember(iconDrawable) { iconDrawable?.toBitmap(72, 72)?.asImageBitmap() }
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                onClick = { onToggleApp(item) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = item.appName,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.appName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = item.packageName,
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Checkbox(checked = item.selected, onCheckedChange = { onToggleApp(item) })
                }
            }
        }
    }
}

@Composable
private fun ApiManagerSubScreen(
    sources: List<ApiSourceEntity>,
    isBusy: Boolean,
    onRefresh: (ApiSourceEntity) -> Unit,
    onSave: (ApiSourceEntity) -> Unit,
    onDelete: (String) -> Unit
) {
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ApiSourceEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Proxy API Endpoints",
                    subtitle = "Default ChillyProxy feed plus custom JSON/Text proxy APIs",
                    trailing = {
                        Button(onClick = {
                            editing = null
                            showDialog = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add API")
                        }
                    }
                )
            }
        }

        items(sources, key = { it.id }) { src ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(src.name, style = MaterialTheme.typography.titleSmall)
                        Text(src.url, style = MonoMetricStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = src.enabled,
                        onCheckedChange = { onSave(src.copy(enabled = it)) }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${src.lastEntryCount} entries • ${src.lastStatusMessage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onRefresh(src) }, enabled = !isBusy) {
                        Text("Test & Fetch")
                    }
                    OutlinedButton(onClick = {
                        editing = src
                        showDialog = true
                    }) { Text("Edit") }
                    if (!src.isBuiltInDefault) {
                        IconButton(onClick = { onDelete(src.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete API source", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var name by remember { mutableStateOf(editing?.name.orEmpty()) }
        var url by remember { mutableStateOf(editing?.url.orEmpty()) }
        var hostField by remember { mutableStateOf(editing?.hostField ?: "ip") }
        var portField by remember { mutableStateOf(editing?.portField ?: "port") }
        var format by remember {
            mutableStateOf(
                enumValues<ApiResponseFormat>().firstOrNull { it.name == editing?.responseFormat }
                    ?: ApiResponseFormat.AUTO
            )
        }
        var allowHttp by remember { mutableStateOf(editing?.allowInsecureHttp ?: false) }
        var errorText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editing == null) "Add Custom Proxy API" else "Edit ${editing?.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Source Name") }, singleLine = true)
                    OutlinedTextField(value = url, onValueChange = { url = it; errorText = null }, label = { Text("HTTPS Endpoint URL") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ApiResponseFormat.entries) { f ->
                            FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hostField,
                            onValueChange = { hostField = it },
                            label = { Text("Host Field") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = portField,
                            onValueChange = { portField = it },
                            label = { Text("Port Field") },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    if (url.trim().lowercase().startsWith("http://")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowHttp, onCheckedChange = { allowHttp = it })
                            Text(
                                text = "I explicitly consent to insecure HTTP (plaintext) for this URL.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWarn
                            )
                        }
                    }
                    if (errorText != null) {
                        Text(errorText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isBlank()) {
                        errorText = "Source name is required."
                        return@Button
                    }
                    when (val validation = UrlSecurityValidator.validateRemoteUrl(url, allowHttp)) {
                        is UrlValidationResult.Valid -> {
                            onSave(
                                (editing ?: ApiSourceEntity(name = name, url = url)).copy(
                                    name = name.trim(),
                                    url = validation.normalizedUrl,
                                    responseFormat = format.name,
                                    hostField = hostField.trim().ifBlank { "ip" },
                                    portField = portField.trim().ifBlank { "port" },
                                    allowInsecureHttp = allowHttp
                                )
                            )
                            showDialog = false
                        }
                        is UrlValidationResult.RequiresHttpConsent -> {
                            errorText = "Check explicit HTTP consent above or switch URL to HTTPS."
                        }
                        is UrlValidationResult.Invalid -> {
                            errorText = validation.reason
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Cancel") } }
        )
    }
}
