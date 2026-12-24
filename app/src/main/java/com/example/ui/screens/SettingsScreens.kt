package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WifiTethering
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
import com.example.BuildConfig
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ApplicationFilterEntity
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.FileUploadMetadataEntity
import com.example.data.local.IpRoutingPreference
import com.example.data.local.LocalFileMetadataEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.SelectedApplicationEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.local.VerifiedConnectionSessionEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.ApiResponseFormat
import com.example.data.model.AppCategoryGroup
import com.example.data.model.AppRoutingMode
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DnsMode
import com.example.data.model.LauncherIconOption
import com.example.data.model.SmartFailoverMode
import com.example.data.repository.FileConfigInspectionResult
import com.example.data.repository.HallOfFameSummary
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStrings
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
import com.example.i18n.localizedDesc
import com.example.i18n.localizedLabel
import com.example.i18n.localizedSubtitle
import com.example.i18n.localizedTitle
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult
import com.example.util.GuestModeUiCopy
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
import com.example.ui.viewmodel.ConnectionLabViewModel
import com.example.util.DevicePackageHelper
import com.example.util.ShareCardAspect
import com.google.firebase.auth.FirebaseUser

enum class SettingsSubRoute(val title: String, val subtitle: String, val icon: ImageVector) {
    HUB("Settings", "Account, DNS, app routing, backup & themes", Icons.Rounded.Tune),
    LANGUAGE("Language / Dil", "11 languages with automatic RTL for Arabic", Icons.Rounded.Language),
    ACCOUNT("Account & Sync", "Guest Mode or Google Sign-In via Credential Manager", Icons.Rounded.AccountCircle),
    VIP("VIP Membership", "Ad-free core promise & supporter status", Icons.Rounded.Star),
    DNS("DNS Management", "Cloudflare, Google, OpenDNS, DoH/DoT & leak guard", Icons.Rounded.Dns),
    CONNECTION_LAB("Connection Lab", "Socket protection, DoH/DoT, MTU, timeouts & diagnostics", Icons.Rounded.BugReport),
    APP_FILTER("Smart App Filter", "Per-app VPN bypass or include routing", Icons.Rounded.Apps),
    EXPERIMENTAL_LAB("App-only Tunnel", "Route only selected apps via VpnService (no APK patching)", Icons.Rounded.Science),
    OTO_PLUS("Oto Plus", "Bounded automatic proxy scanning & explainable scoring", Icons.Rounded.AutoMode),
    MARKETPLACE("Marketplace", "Listings, seller/buyer orders & moderation (secondary)", Icons.Rounded.Storefront),
    API_MANAGER("Custom API Manager", "Configure external proxy API feeds & refresh rules", Icons.Rounded.SettingsApplications),
    WEBSHARE("Webshare Provider", "Manage Keystore-encrypted Webshare API tokens", Icons.Rounded.CloudQueue),
    FILE_CENTER("GoatXr File Center", "Safe SAF config, ZIP & document inspection", Icons.Rounded.FolderOpen),
    HALL_OF_FAME("Hall of Fame", "Verified tunnel uptime tiers & share cards", Icons.Rounded.EmojiEvents),
    BACKEND_STATUS("Backend & Sync Status", "Firebase Auth, Firestore & optional API status", Icons.Rounded.CloudSync),
    BACKUP_SYNC("Backup & Sync", "Encrypted .gxbackup local/Drive & Firestore sync", Icons.Rounded.Backup),
    APPEARANCE("Appearance", "System/Dark/Light/Colored Cards, 8 card colors & styles", Icons.Rounded.Palette),
    APP_ICON("App Icon", "Switch between 5 custom GoatXr launcher icons", Icons.Rounded.Star),
    SECURITY("Security & Privacy", "Keystore encryption status, history & cache cleanup", Icons.Rounded.Security),
    ADMIN("Admin Moderation", "Geo access/exit policies, listings & reports", Icons.Rounded.AdminPanelSettings),
    ABOUT("About GoatXr", "Your Network. Your Rules.", Icons.Rounded.Info),
    ROADMAP_V122("V12.2 Feature Roadmap", "Planned & experimental modules (not yet operational)", Icons.Rounded.Science),
    ADVANCED_PING("Advanced Ping Lab", "Real TCP, HTTP/HTTPS, ICMP & SOCKS probes + CSV/JSON", Icons.Rounded.Speed),
    GAMING_MESH("Goat Gaming Mesh", "Private virtual gaming rooms for authorized peers", Icons.Rounded.SportsEsports),
    GOAT_HOST("Goat Host Mode", "Authenticated private local proxy/relay server", Icons.Rounded.WifiTethering),
    LAN_PORT_SERVER("LAN Port Server", "Private mesh host/join for Minecraft & compatible games", Icons.Rounded.Lan),
    ENGINE_HEALTH("Engine Health & Test", "CORE_NOT_FOUND diagnosis, ABIs, modes & endpoint test", Icons.Rounded.Memory),
    AI_ASSISTANT("AI Network Assistant", "Gemini-powered redacted network diagnostics assistant", Icons.Rounded.AutoAwesome),
    OPEN_SOURCE("Open Source & Licenses", "Repository license status, release notes & notices", Icons.Rounded.Gavel)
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
    onClearFreeProxyCache: () -> Unit,
    labViewModel: ConnectionLabViewModel,
    selectedProxy: ProxyProfileEntity?,
    onSetConnectTimeoutMs: (Int) -> Unit,
    onSetReadTimeoutMs: (Int) -> Unit,
    onSetRetryCount: (Int) -> Unit,
    onSetRetryDelayMs: (Int) -> Unit,
    onSetMtuPreset: (Int) -> Unit,
    onSetIpRoutingPreference: (IpRoutingPreference) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetDnsFallbackChain: (Boolean) -> Unit,
    onRequestVpnPermission: () -> Unit,
    onShowMessage: (String) -> Unit,
    // V8.1 File Center, Hall of Fame & Experimental App Convert parameters
    fileCenterFiles: List<LocalFileMetadataEntity>,
    fileCenterUploads: List<FileUploadMetadataEntity>,
    pendingConfigInspection: FileConfigInspectionResult?,
    onToggleCloudAttachment: (Boolean) -> Unit,
    onPickFileCenterConfig: () -> Unit,
    onPickFileCenterAttachment: () -> Unit,
    onConfirmSaveFileCenterConfig: (FileConfigInspectionResult) -> Unit,
    onDismissFileCenterConfig: () -> Unit,
    onRenameFileCenterItem: (String, String) -> Unit,
    onDeleteFileCenterItem: (String) -> Unit,
    onExportFileCenterItem: (LocalFileMetadataEntity) -> Unit,
    hallOfFameSummary: HallOfFameSummary,
    hallOfFameSessions: List<VerifiedConnectionSessionEntity>,
    onToggleHallOfFameNeutral: (Boolean) -> Unit,
    onChangeHallOfFameNickname: (String) -> Unit,
    onShareHallOfFameCard: (ShareCardAspect) -> Unit,
    experimentalApps: List<SelectedApplicationEntity>,
    onRefreshExperimentalApps: () -> Unit,
    onToggleExperimentalApp: (SelectedApplicationEntity) -> Unit,
    onSetExperimentalRoutingMode: (AppRoutingMode) -> Unit,
    onSetExperimentalModeEnabled: (Boolean) -> Unit,
    onAcceptExperimentalDisclosure: () -> Unit,
    onUseStandardProxyMode: () -> Unit,
    onSetSmartFailoverMode: (SmartFailoverMode) -> Unit = {},
    onSetSmartFailoverMaxAttempts: (Int) -> Unit = {},
    onReplayIntro: () -> Unit = {},
    // V32 GoatXR Melissa parameters
    otoPlusScanState: com.example.vpn.OtoPlusEngine.OtoPlusScanState = com.example.vpn.OtoPlusEngine.OtoPlusScanState(),
    onAcceptOtoPlusDisclosure: () -> Unit = {},
    onSetOtoPlusEnabled: (Boolean) -> Unit = {},
    onSetOtoPlusAutoScanOnStart: (Boolean) -> Unit = {},
    onSetOtoPlusAutoReconnect: (Boolean) -> Unit = {},
    onSetOtoPlusScanWifi: (Boolean) -> Unit = {},
    onSetOtoPlusScanMobile: (Boolean) -> Unit = {},
    onSetOtoPlusScanRoaming: (Boolean) -> Unit = {},
    onSetOtoPlusPrioritizePurchased: (Boolean) -> Unit = {},
    onSetOtoPlusAllowFreeSources: (Boolean) -> Unit = {},
    onSetOtoPlusMaxCandidates: (Int) -> Unit = {},
    onSetOtoPlusTimeoutMs: (Int) -> Unit = {},
    onSetOtoPlusMaxRetries: (Int) -> Unit = {},
    onSetOtoPlusDailyBudgetMb: (Int) -> Unit = {},
    onSetOtoPlusCooldownMinutes: (Int) -> Unit = {},
    onSetOtoPlusPauseOnLowBattery: (Boolean) -> Unit = {},
    onStartOtoPlusScan: () -> Unit = {},
    onPauseOtoPlusScan: () -> Unit = {},
    onStopOtoPlusScan: () -> Unit = {},
    onConnectOtoPlusCandidate: (String) -> Unit = {},
    onAddManualAppOnlyPackage: (String) -> Unit = {},
    onSetFloatingBubbleEnabled: (Boolean) -> Unit = {},
    onSetCheckIpAutoFetchEnabled: (Boolean) -> Unit = {},
    onSetBootAutoStartEnabled: (Boolean) -> Unit = {},
    onClearWebProxySession: () -> Unit = {},
    marketplaceContent: @Composable () -> Unit = {}
) {
    val strings = LocalGoatStrings.current

    if (subRoute != SettingsSubRoute.HUB) {
        BackHandler { onNavigateSubRoute(SettingsSubRoute.HUB) }
    }

    val localizedTitle = subRoute.localizedTitle(strings)
    val localizedSubtitle = subRoute.localizedSubtitle(strings)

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
                        text = localizedSubtitle,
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
                language = prefs.language,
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
            SettingsSubRoute.CONNECTION_LAB -> ConnectionLabScreen(
                labViewModel = labViewModel,
                prefs = prefs,
                telemetry = telemetry,
                selectedProxy = selectedProxy,
                activeDns = dnsConfigs.firstOrNull { it.active },
                onSetConnectTimeoutMs = onSetConnectTimeoutMs,
                onSetReadTimeoutMs = onSetReadTimeoutMs,
                onSetRetryCount = onSetRetryCount,
                onSetRetryDelayMs = onSetRetryDelayMs,
                onSetMtuPreset = onSetMtuPreset,
                onSetIpRoutingPreference = onSetIpRoutingPreference,
                onSetAutoReconnect = onSetAutoReconnect,
                onSetDnsFallbackChain = onSetDnsFallbackChain,
                onRequestVpnPermission = onRequestVpnPermission,
                onShowMessage = onShowMessage
            )
            SettingsSubRoute.APP_FILTER -> AppFilterSubScreen(
                apps = appFilters,
                routingMode = prefs.appRoutingMode,
                onRefreshApps = onRefreshInstalledApps,
                onToggleApp = onToggleAppFilter,
                onSetRoutingMode = onSetAppRoutingMode
            )
            SettingsSubRoute.EXPERIMENTAL_LAB -> AppConvertScreen(
                prefs = prefs,
                selectedApps = experimentalApps,
                onRefreshApps = onRefreshExperimentalApps,
                onToggleApp = onToggleExperimentalApp,
                onSetRoutingMode = onSetExperimentalRoutingMode,
                onSetExperimentalModeEnabled = onSetExperimentalModeEnabled,
                onAcceptDisclosureAndEnable = onAcceptExperimentalDisclosure,
                onUseStandardProxyInstead = onUseStandardProxyMode,
                onAddManualPackage = onAddManualAppOnlyPackage,
                onSetFloatingBubbleEnabled = onSetFloatingBubbleEnabled
            )
            SettingsSubRoute.OTO_PLUS -> OtoPlusScreen(
                prefs = prefs,
                scanState = otoPlusScanState,
                isTurkish = prefs.language == AppLanguage.TR,
                onAcceptDisclosureAndEnable = onAcceptOtoPlusDisclosure,
                onSetEnabled = onSetOtoPlusEnabled,
                onSetAutoScanOnStart = onSetOtoPlusAutoScanOnStart,
                onSetAutoReconnect = onSetOtoPlusAutoReconnect,
                onSetScanWifi = onSetOtoPlusScanWifi,
                onSetScanMobile = onSetOtoPlusScanMobile,
                onSetScanRoaming = onSetOtoPlusScanRoaming,
                onSetPrioritizePurchased = onSetOtoPlusPrioritizePurchased,
                onSetAllowFreeSources = onSetOtoPlusAllowFreeSources,
                onSetMaxCandidates = onSetOtoPlusMaxCandidates,
                onSetTimeoutMs = onSetOtoPlusTimeoutMs,
                onSetMaxRetries = onSetOtoPlusMaxRetries,
                onSetDailyBudgetMb = onSetOtoPlusDailyBudgetMb,
                onSetCooldownMinutes = onSetOtoPlusCooldownMinutes,
                onSetPauseOnLowBattery = onSetOtoPlusPauseOnLowBattery,
                onStartScan = onStartOtoPlusScan,
                onPauseScan = onPauseOtoPlusScan,
                onStopScan = onStopOtoPlusScan,
                onConnectCandidate = onConnectOtoPlusCandidate
            )
            SettingsSubRoute.MARKETPLACE -> marketplaceContent()
            SettingsSubRoute.API_MANAGER -> ApiManagerSubScreen(
                sources = apiSources,
                isBusy = isBusy,
                onRefresh = onRefreshApiSource,
                onSave = onSaveApiSource,
                onDelete = onDeleteApiSource
            )
            SettingsSubRoute.WEBSHARE -> onOpenWebshareHub()
            SettingsSubRoute.FILE_CENTER -> FileCenterScreen(
                files = fileCenterFiles,
                uploadMetadata = fileCenterUploads,
                cloudAttachmentEnabled = prefs.fileCenterCloudAttachmentEnabled,
                pendingConfigInspection = pendingConfigInspection,
                onToggleCloudAttachment = onToggleCloudAttachment,
                onPickConfigFile = onPickFileCenterConfig,
                onPickAttachmentFile = onPickFileCenterAttachment,
                onConfirmSaveConfig = onConfirmSaveFileCenterConfig,
                onDismissConfigInspection = onDismissFileCenterConfig,
                onRenameFile = onRenameFileCenterItem,
                onDeleteFile = onDeleteFileCenterItem,
                onExportFile = onExportFileCenterItem
            )
            SettingsSubRoute.HALL_OF_FAME -> HallOfFameScreen(
                summary = hallOfFameSummary,
                sessions = hallOfFameSessions,
                language = prefs.language,
                useNeutralLabels = prefs.hallOfFameNeutralLabels,
                nickname = prefs.hallOfFameShareNickname,
                onToggleNeutralLabels = onToggleHallOfFameNeutral,
                onNicknameChange = onChangeHallOfFameNickname,
                onShareCard = onShareHallOfFameCard
            )
            SettingsSubRoute.BACKEND_STATUS -> BackendStatusScreen(
                currentUser = currentUser,
                language = prefs.language,
                backupCount = backupHistory.size
            )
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
                isSignedIn = currentUser != null,
                smartFailoverMode = prefs.smartFailoverMode,
                smartFailoverMaxAttempts = prefs.smartFailoverMaxAttempts,
                onSetSmartFailoverMode = onSetSmartFailoverMode,
                onSetSmartFailoverMaxAttempts = onSetSmartFailoverMaxAttempts,
                checkIpAutoFetchEnabled = prefs.checkIpAutoFetchEnabled,
                onSetCheckIpAutoFetchEnabled = onSetCheckIpAutoFetchEnabled,
                bootAutoStartEnabled = prefs.bootAutoStartEnabled,
                onSetBootAutoStartEnabled = onSetBootAutoStartEnabled,
                onClearWebProxySession = onClearWebProxySession
            )
            SettingsSubRoute.ADMIN -> onOpenAdminPanel()
            SettingsSubRoute.ABOUT -> AboutGoatXrSubScreen(
                onOpenOpenSource = { onNavigateSubRoute(SettingsSubRoute.OPEN_SOURCE) },
                onReplayIntro = onReplayIntro
            )
            SettingsSubRoute.ROADMAP_V122 -> V122RoadmapSubScreen(language = prefs.language)
            SettingsSubRoute.ADVANCED_PING -> AdvancedPingLabScreen(onShowMessage = onShowMessage)
            SettingsSubRoute.GAMING_MESH -> GoatGamingMeshScreen(onShowMessage = onShowMessage)
            SettingsSubRoute.GOAT_HOST -> GoatHostScreen(onShowMessage = onShowMessage)
            SettingsSubRoute.LAN_PORT_SERVER -> LanPortServerScreen(onShowMessage = onShowMessage)
            SettingsSubRoute.ENGINE_HEALTH -> EngineHealthScreen(
                initialHost = selectedProxy?.host.orEmpty().ifBlank { telemetry.serverHost },
                initialPort = (selectedProxy?.port ?: telemetry.serverPort.takeIf { it > 0 } ?: 4145).toString(),
                initialProtocol = com.example.data.model.ProtocolType.entries
                    .firstOrNull { it.name.equals(selectedProxy?.protocol, ignoreCase = true) }
                    ?: telemetry.protocol
                    ?: com.example.data.model.ProtocolType.SOCKS5,
                onShowMessage = onShowMessage
            )
            SettingsSubRoute.AI_ASSISTANT -> GoatXrAiAssistantScreen(
                redactedDiagnosticContext = buildString {
                    append("State=${telemetry.state.name}")
                    append(", Protocol=${telemetry.protocol?.name ?: selectedProxy?.protocol ?: "UNKNOWN"}")
                    append(", Engine=${telemetry.activeEngineLabel}")
                    if (telemetry.errorCategory != null) append(", Error=${telemetry.errorCategory.name}")
                    if (telemetry.statusDetail.isNotBlank()) append(", Detail=${telemetry.statusDetail}")
                }
            )
            SettingsSubRoute.OPEN_SOURCE -> OpenSourceLicensesScreen()
        }
    }
}

enum class SettingsCategory(
    val titleTr: String,
    val titleEn: String,
    val routes: List<SettingsSubRoute>
) {
    ACCOUNT_PERSONALIZATION(
        titleTr = "Hesap ve Kişiselleştirme",
        titleEn = "Account & Personalization",
        routes = listOf(
            SettingsSubRoute.ACCOUNT,
            SettingsSubRoute.LANGUAGE,
            SettingsSubRoute.APPEARANCE,
            SettingsSubRoute.APP_ICON,
            SettingsSubRoute.VIP
        )
    ),
    CONNECTION_PROTOCOLS(
        titleTr = "Bağlantı ve Protokoller",
        titleEn = "Connection & Protocols",
        routes = listOf(
            SettingsSubRoute.ENGINE_HEALTH,
            SettingsSubRoute.CONNECTION_LAB,
            SettingsSubRoute.DNS,
            SettingsSubRoute.APP_FILTER,
            SettingsSubRoute.EXPERIMENTAL_LAB,
            SettingsSubRoute.OTO_PLUS
        )
    ),
    PRIVACY_SECURITY(
        titleTr = "Gizlilik ve Güvenlik",
        titleEn = "Privacy & Security",
        routes = listOf(
            SettingsSubRoute.SECURITY,
            SettingsSubRoute.OPEN_SOURCE,
            SettingsSubRoute.BACKUP_SYNC
        )
    ),
    NETWORK_TOOLS(
        titleTr = "Ağ Araçları ve Modüller",
        titleEn = "Network Tools & Modules",
        routes = listOf(
            SettingsSubRoute.ADVANCED_PING,
            SettingsSubRoute.API_MANAGER,
            SettingsSubRoute.WEBSHARE,
            SettingsSubRoute.GAMING_MESH,
            SettingsSubRoute.LAN_PORT_SERVER,
            SettingsSubRoute.GOAT_HOST,
            SettingsSubRoute.FILE_CENTER,
            SettingsSubRoute.MARKETPLACE,
            SettingsSubRoute.HALL_OF_FAME
        )
    ),
    DEVELOPER_SYSTEM(
        titleTr = "Geliştirici ve Sistem",
        titleEn = "Developer & System",
        routes = listOf(
            SettingsSubRoute.BACKEND_STATUS,
            SettingsSubRoute.ADMIN,
            SettingsSubRoute.ABOUT,
            SettingsSubRoute.ROADMAP_V122,
            SettingsSubRoute.AI_ASSISTANT
        )
    )
}

object SettingsCategoryRegistry {
    val allCategorizedRoutes: List<SettingsSubRoute>
        get() = SettingsCategory.entries.flatMap { it.routes }

    fun routesFor(category: SettingsCategory, isAdmin: Boolean): List<SettingsSubRoute> =
        category.routes.filter { it != SettingsSubRoute.ADMIN || isAdmin }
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
    val isTr = strings.languageCode == AppLanguage.TR.code
    var query by remember { mutableStateOf("") }

    val groupedCategories = remember(isAdmin, query, strings) {
        val q = query.trim().lowercase()
        SettingsCategory.entries.mapNotNull { category ->
            val filtered = SettingsCategoryRegistry.routesFor(category, isAdmin).filter { entry ->
                if (q.isEmpty()) true
                else {
                    entry.localizedTitle(strings).lowercase().contains(q) ||
                        entry.localizedSubtitle(strings).lowercase().contains(q) ||
                        entry.name.lowercase().contains(q)
                }
            }
            if (filtered.isEmpty()) null else category to filtered
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_categorized_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(
                    title = strings.settingsTitle,
                    subtitle = if (currentUser != null) {
                        "${strings.settingsGoogleLinked}: ${currentUser.displayName ?: currentUser.email}"
                    } else {
                        "${strings.settingsGuestLabel} • ${strings.settingsSubtitle}"
                    }
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = {
                        Text(if (isTr) "Ayarlarda ara…" else "Search settings…")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_search_input"),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
                )
            }
        }

        items(groupedCategories, key = { it.first.name }) { (category, entries) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .testTag("settings_category_${category.name.lowercase()}"),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isTr) category.titleTr else category.titleEn,
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanElectric,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
                GoatGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        entries.forEachIndexed { index, entry ->
                            val title = entry.localizedTitle(strings)
                            val subtitle = entry.localizedSubtitle(strings)
                            val extra = when (entry) {
                                SettingsSubRoute.LANGUAGE -> prefs.language.nativeName
                                SettingsSubRoute.APPEARANCE -> "${prefs.themeConfig.themeMode.localized(strings)} • ${prefs.themeConfig.themeStyle.displayName}"
                                SettingsSubRoute.APP_ICON -> prefs.launcherIcon.localizedLabel(strings)
                                SettingsSubRoute.ACCOUNT -> if (currentUser != null) strings.settingsGoogleLinked else strings.settingsGuestLabel
                                SettingsSubRoute.EXPERIMENTAL_LAB -> if (prefs.experimentalModeEnabled && prefs.experimentalDisclosureAccepted) "ACTIVE" else "STANDARD"
                                SettingsSubRoute.OTO_PLUS -> if (prefs.otoPlusEnabled && prefs.otoPlusDisclosureAccepted) "ON" else "OFF"
                                SettingsSubRoute.ROADMAP_V122 -> "PLANNED"
                                SettingsSubRoute.AI_ASSISTANT -> "AI"
                                SettingsSubRoute.ADMIN -> strings.marketTabAdmin
                                else -> null
                            }
                            val badgeColor = when (entry) {
                                SettingsSubRoute.ROADMAP_V122 -> AmberWarn
                                SettingsSubRoute.ACCOUNT -> if (currentUser != null) EmeraldSafe else AmberWarn
                                else -> TurquoiseVivid
                            }

                            androidx.compose.material3.Surface(
                                onClick = { onSelectRoute(entry) },
                                color = androidx.compose.ui.graphics.Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_item_${entry.name.lowercase()}")
                            ) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp)
                                ) {
                                    val stackBadgeBelow = maxWidth < 360.dp || (extra?.length ?: 0) > 14
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.size(32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                entry.icon,
                                                contentDescription = title,
                                                tint = CyanElectric,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = tokens.cardContentColor
                                            )
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.cardSecondaryContentColor
                                            )
                                            if (extra != null && stackBadgeBelow) {
                                                Spacer(Modifier.height(2.dp))
                                                StatusBadge(text = extra, color = badgeColor)
                                            }
                                        }
                                        if (extra != null && !stackBadgeBelow) {
                                            Spacer(Modifier.width(8.dp))
                                            StatusBadge(text = extra, color = badgeColor)
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = tokens.cardSecondaryContentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            if (index < entries.lastIndex) {
                                androidx.compose.material3.HorizontalDivider(
                                    color = tokens.cardBorder.copy(alpha = 0.35f),
                                    thickness = 0.75.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun V122RoadmapSubScreen(language: AppLanguage) {
    val tokens = LocalGoatTokens.current
    val isTr = language == AppLanguage.TR
    val modules = remember { com.example.features.V122FeatureRoadmap.modules }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Text(
                    text = if (isTr) "V12.2 Özellik Uyumluluk Yol Haritası" else "V12.2 Feature Compatibility Roadmap",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.cardContentColor
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isTr) {
                        "Aşağıdaki modüller mimari sözleşme ve özellik bayrağı olarak hazırlanmıştır. Henüz tamamlanmayan özellikler aktif olarak gösterilmez ve mutlak anonimlik/güvenlik garantisi verilmez."
                    } else {
                        "These modules are prepared as architectural contracts and feature flags. Incomplete features are never shown as operational and no absolute anonymity/security guarantee is claimed."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardSecondaryContentColor
                )
            }
        }
        items(modules, key = { it.id }) { module ->
            val badgeColor = when (module.status) {
                com.example.features.FeatureAvailabilityStatus.AVAILABLE -> EmeraldSafe
                com.example.features.FeatureAvailabilityStatus.PARTIAL -> CyanElectric
                com.example.features.FeatureAvailabilityStatus.PLANNED -> AmberWarn
            }
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("roadmap_module_${module.id}")
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = module.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.cardContentColor
                    )
                    StatusBadge(
                        text = if (isTr) module.status.badgeTr else module.status.badgeEn,
                        color = badgeColor
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isTr) module.descriptionTr else module.descriptionEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardContentColor
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isTr) module.limitationNoteTr else module.limitationNoteEn,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.cardSecondaryContentColor
                )
            }
        }
    }
}

@Composable
private fun AccountSubScreen(
    language: AppLanguage,
    currentUser: FirebaseUser?,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onMigrateGuest: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val strings = LocalGoatStrings.current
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
                    StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                    Spacer(Modifier.height(8.dp))
                    Text(strings.accGuestSessionTitle, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                            strings.accGuestSessionBody
                        } else {
                            GuestModeUiCopy.accountDisabledNote(language)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = onSignInGoogle,
                            enabled = !isBusy,
                            modifier = Modifier.testTag("google_signin_button")
                        ) {
                            Text(strings.settingsSignInGoogle)
                        }
                    }
                } else {
                    StatusBadge(text = strings.settingsGoogleLinked, color = EmeraldSafe)
                    Spacer(Modifier.height(8.dp))
                    Text(currentUser.displayName ?: strings.settingsGoogleLinked, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = currentUser.email ?: currentUser.uid,
                        style = MonoMetricStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onMigrateGuest, enabled = !isBusy) {
                            Text(strings.accSyncGuestBtn)
                        }
                        OutlinedButton(onClick = onSignOut, enabled = !isBusy) {
                            Text(strings.settingsSignOut)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        enabled = !isBusy
                    ) {
                        Text(strings.accDeleteAccountBtn)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(strings.accDeleteConfirmTitle) },
            text = { Text(strings.accDeleteConfirmBody) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                ) { Text(strings.delete) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
private fun VipMembershipSubScreen() {
    val strings = LocalGoatStrings.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                StatusBadge(text = strings.vipAlwaysFreeBadge, color = EmeraldSafe)
                Spacer(Modifier.height(8.dp))
                Text(strings.vipFreeTierTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.vipFreeTierBullets,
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
                StatusBadge(text = strings.vipSupporterBadge, color = AmberWarn)
                Spacer(Modifier.height(8.dp))
                Text(strings.vipInactiveTitle, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.vipInactiveBody,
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
    val strings = LocalGoatStrings.current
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
                        Text(strings.dnsLeakGuardTitle, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = strings.dnsLeakGuardBody,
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
                    Text(strings.dnsAddCustom)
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
                    if (dns.active) StatusBadge(text = strings.dnsActiveBadge, color = EmeraldSafe)
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val modeLabel = enumValues<DnsMode>().firstOrNull { it.name == dns.dnsMode }?.localized(strings) ?: dns.dnsMode
                    StatusBadge(text = modeLabel, color = VioletAura)
                    if (dns.lastLatencyMs != null) {
                        StatusBadge(text = "${dns.lastLatencyMs} ms", color = CyanElectric)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onValidateDns(dns) }) { Text(strings.dnsTestBtn) }
                    if (!dns.isPreset) {
                        IconButton(onClick = { onDeleteCustomDns(dns.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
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
            title = { Text(strings.dnsCustomDialogTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.manualProfileName) }, singleLine = true)
                    OutlinedTextField(value = primary, onValueChange = { primary = it }, label = { Text(strings.dnsPrimaryIp) }, singleLine = true)
                    OutlinedTextField(value = secondary, onValueChange = { secondary = it }, label = { Text(strings.dnsSecondaryIpOpt) }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(DnsMode.entries) { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.localized(strings)) })
                        }
                    }
                    if (mode != DnsMode.STANDARD_DNS) {
                        OutlinedTextField(
                            value = dohUrl,
                            onValueChange = { dohUrl = it },
                            label = { Text("DoH HTTPS URL / DoT") },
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
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) } }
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
    val strings = LocalGoatStrings.current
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
                    title = strings.appFilterModeTitle,
                    subtitle = routingMode.localizedDesc(strings),
                    trailing = {
                        IconButton(onClick = onRefreshApps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = strings.refresh)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppRoutingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = routingMode == mode,
                            onClick = { onSetRoutingMode(mode) },
                            label = { Text(mode.localizedLabel(strings)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(strings.appFilterSearchHint) },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("${strings.locFilterAll} (${apps.size})") }
                        )
                    }
                    items(AppCategoryGroup.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.localized(strings)) }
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
    val strings = LocalGoatStrings.current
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
                    title = strings.apiManagerTitle,
                    subtitle = strings.apiManagerSubtitle,
                    trailing = {
                        Button(onClick = {
                            editing = null
                            showDialog = true
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.apiAddBtn)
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
                    text = "${src.lastEntryCount} ${strings.webshareProxiesSuffix} • ${src.lastStatusMessage}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onRefresh(src) }, enabled = !isBusy) {
                        Text(strings.apiTestFetch)
                    }
                    OutlinedButton(onClick = {
                        editing = src
                        showDialog = true
                    }) { Text(strings.edit) }
                    if (!src.isBuiltInDefault) {
                        IconButton(onClick = { onDelete(src.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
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
            title = { Text(if (editing == null) strings.apiAddBtn else "${strings.edit}: ${editing?.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(strings.manualProfileName) }, singleLine = true)
                    OutlinedTextField(value = url, onValueChange = { url = it; errorText = null }, label = { Text("HTTPS URL") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ApiResponseFormat.entries) { f ->
                            FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.localized(strings)) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = hostField,
                            onValueChange = { hostField = it },
                            label = { Text(strings.manualHostIp) },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = portField,
                            onValueChange = { portField = it },
                            label = { Text(strings.manualPort) },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    if (url.trim().lowercase().startsWith("http://")) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowHttp, onCheckedChange = { allowHttp = it })
                            Text(
                                text = strings.importAllowHttpConsent,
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
                        errorText = strings.manualProfileName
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
                            errorText = strings.importAllowHttpConsent
                        }
                        is UrlValidationResult.Invalid -> {
                            errorText = validation.reason
                        }
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text(strings.cancel) } }
        )
    }
}
