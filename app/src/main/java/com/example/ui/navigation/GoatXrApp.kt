package com.example.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.data.model.ConnectionState
import com.example.data.model.DiagnosticRecoveryAction
import com.example.data.model.GoatStarterProfiles
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.GoatXrPolicyConstants
import com.example.data.remote.PaymentCheckoutResult
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatXrBackdrop
import com.example.ui.components.GoatXrBootSplash
import com.example.ui.components.RestrictedRegionBanner
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DatabaseCenterScreen
import com.example.ui.screens.GoatXrIntroScreen
import com.example.ui.screens.LocationsScreen
import com.example.ui.screens.MarketplaceScreen
import com.example.ui.screens.ProtocolsScreen
import com.example.ui.screens.ProxyHubScreen
import com.example.ui.screens.ProxyHubTab
import com.example.ui.screens.ServerHubScreen
import com.example.ui.screens.SettingsRootScreen
import com.example.ui.screens.SettingsSubRoute
import com.example.ui.screens.WebHostingStudioScreen
import com.example.ui.screens.WebProxyBrowserScreen
import com.example.ui.viewmodel.ConnectionLabViewModel
import com.example.ui.viewmodel.DatabaseCenterViewModel
import com.example.ui.viewmodel.GoatXrViewModel
import com.example.ui.viewmodel.ServerHubViewModel
import com.example.ui.viewmodel.WebHostingViewModel
import kotlinx.coroutines.launch

enum class MainDestination(val icon: ImageVector) {
    HOME(Icons.Rounded.Home),
    LOCATIONS(Icons.Rounded.Public),
    WEB_PROXY(Icons.Rounded.Language),
    PROXY(Icons.Rounded.Hub),
    SERVER_HUB(Icons.Rounded.Dns),
    PROTOCOLS(Icons.Rounded.Security),
    SETTINGS(Icons.Rounded.Settings)
}

@Composable
fun GoatXrApp(
    viewModel: GoatXrViewModel,
    labViewModel: ConnectionLabViewModel = viewModel(),
    serverHubViewModel: ServerHubViewModel = viewModel(),
    dbCenterViewModel: DatabaseCenterViewModel = viewModel(),
    hostingViewModel: WebHostingViewModel = viewModel()
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val strings = LocalGoatStrings.current

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val connectionReport by viewModel.connectionReport.collectAsStateWithLifecycle()
    val proxMintQuery by viewModel.proxMintQuery.collectAsStateWithLifecycle()
    val proxMintResult by viewModel.proxMintResult.collectAsStateWithLifecycle()
    val isProxMintLoading by viewModel.isProxMintLoading.collectAsStateWithLifecycle()
    val baselineIpState by viewModel.baselineIpState.collectAsStateWithLifecycle()
    val baselineIpLoading by viewModel.baselineIpLoading.collectAsStateWithLifecycle()
    val otoPlusScanState by viewModel.otoPlusScanState.collectAsStateWithLifecycle()
    val autoPlusAttemptState by viewModel.autoPlusAttemptState.collectAsStateWithLifecycle()
    val geoDecision by viewModel.geoDecision.collectAsStateWithLifecycle()
    val proxies by viewModel.allProxies.collectAsStateWithLifecycle()
    val vpnProfiles by viewModel.vpnProfiles.collectAsStateWithLifecycle()
    val mtprotos by viewModel.mtProtoProfiles.collectAsStateWithLifecycle()
    val apiSources by viewModel.apiSources.collectAsStateWithLifecycle()
    val webshareAccounts by viewModel.webshareAccounts.collectAsStateWithLifecycle()
    val dnsConfigs by viewModel.dnsConfigs.collectAsStateWithLifecycle()
    val appFilters by viewModel.appFilters.collectAsStateWithLifecycle()
    val connectionHistory by viewModel.connectionHistory.collectAsStateWithLifecycle()
    val importHistory by viewModel.importHistory.collectAsStateWithLifecycle()
    val backupHistory by viewModel.backupHistory.collectAsStateWithLifecycle()
    val importPreview by viewModel.importPreview.collectAsStateWithLifecycle()
    val communityState by viewModel.communityState.collectAsStateWithLifecycle()
    val communityFavorites by viewModel.communityFavoriteIds.collectAsStateWithLifecycle()
    val testingIds by viewModel.testingIds.collectAsStateWithLifecycle()
    val pingingIds by viewModel.pingingIds.collectAsStateWithLifecycle()
    val loadingSourceIds by viewModel.loadingSourceIds.collectAsStateWithLifecycle()
    val sourceFetchStates by viewModel.sourceFetchStates.collectAsStateWithLifecycle()
    val lastMonitorRunAt by viewModel.lastMonitorRunAt.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    // V8.1 File Center, Hall of Fame & Experimental Lab state
    val fileCenterFiles by viewModel.fileCenterFiles.collectAsStateWithLifecycle()
    val fileCenterUploads by viewModel.fileCenterUploads.collectAsStateWithLifecycle()
    val pendingConfigInspection by viewModel.pendingConfigInspection.collectAsStateWithLifecycle()
    val hallOfFameSummary by viewModel.hallOfFameSummary.collectAsStateWithLifecycle()
    val hallOfFameSessions by viewModel.hallOfFameSessions.collectAsStateWithLifecycle()
    val experimentalApps by viewModel.selectedExperimentalApps.collectAsStateWithLifecycle()

    // Marketplace & Admin state
    val publicListings by viewModel.publicListings.collectAsStateWithLifecycle()
    val featuredSellers by viewModel.featuredSellers.collectAsStateWithLifecycle()
    val sellerProfile by viewModel.sellerProfile.collectAsStateWithLifecycle()
    val sellerListings by viewModel.sellerListings.collectAsStateWithLifecycle()
    val buyerPurchases by viewModel.buyerPurchases.collectAsStateWithLifecycle()
    val sellerPurchases by viewModel.sellerPurchases.collectAsStateWithLifecycle()
    val sellerPayouts by viewModel.sellerPayouts.collectAsStateWithLifecycle()
    val buyerInquiries by viewModel.buyerInquiries.collectAsStateWithLifecycle()
    val sellerInquiries by viewModel.sellerInquiries.collectAsStateWithLifecycle()
    val marketplaceFavorites by viewModel.marketplaceFavorites.collectAsStateWithLifecycle()
    val isAdmin by viewModel.isAdmin.collectAsStateWithLifecycle()
    val adminListings by viewModel.adminListings.collectAsStateWithLifecycle()
    val adminReports by viewModel.adminReports.collectAsStateWithLifecycle()
    val auditEvents by viewModel.auditEvents.collectAsStateWithLifecycle()
    val pendingCheckoutRedirect by viewModel.pendingCheckoutRedirect.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var proxyHubTab by rememberSaveable { mutableStateOf(ProxyHubTab.FREE_PROXY) }
    var settingsSubRoute by rememberSaveable { mutableStateOf(SettingsSubRoute.HUB) }
    var showBootSplash by rememberSaveable { mutableStateOf(true) }
    var forceReplayIntro by rememberSaveable { mutableStateOf(false) }
    var starterRiskAcknowledged by rememberSaveable { mutableStateOf(false) }
    var pendingStarterCandidateId by remember { mutableStateOf<String?>(null) }

    var pendingConnectAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            pendingConnectAction?.invoke()
        } else {
            viewModel.showMessage(strings.msgVpnPermDenied)
        }
        pendingConnectAction = null
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun launchWithVpnPermission(action: () -> Unit) {
        requestNotificationsIfNeeded()
        val prepareIntent: Intent? = VpnService.prepare(context)
        if (prepareIntent != null) {
            pendingConnectAction = action
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            action()
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val (envelope, count) = viewModel.buildEncryptedExportEnvelope()
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(envelope.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    viewModel.showMessage(String.format(strings.msgExportedBackupFormat, count))
                }.onFailure { err ->
                    viewModel.showMessage(err.localizedMessage ?: strings.offlineError)
                }
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                if (text.isNullOrBlank()) {
                    viewModel.showMessage(strings.msgBackupEmptyOrUnreadable)
                } else {
                    viewModel.restoreEncryptedBackup(text)
                }
            }
        }
    }

    // V8.1 File Center SAF Document Pickers (zero broad storage permissions)
    val pickFileCenterConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.inspectFileCenterConfig(uri)
        }
    }

    val pickFileCenterAttachmentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFileCenterAttachment(uri)
        }
    }

    var pendingExportFileId by remember { mutableStateOf<String?>(null) }
    val exportFileCenterDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val fileId = pendingExportFileId
        pendingExportFileId = null
        if (uri != null && fileId != null) {
            val os = runCatching { context.contentResolver.openOutputStream(uri) }.getOrNull()
            if (os != null) {
                viewModel.exportFileCenterItem(fileId, os)
            } else {
                viewModel.showMessage(strings.offlineError)
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    // Handle external Stripe/PayPal browser checkout redirect honestly
    LaunchedEffect(pendingCheckoutRedirect) {
        val checkout = pendingCheckoutRedirect
        if (checkout is PaymentCheckoutResult.RedirectRequired && checkout.checkoutUrl.isNotBlank()) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(checkout.checkoutUrl)))
            }.onFailure {
                viewModel.showMessage(strings.msgCheckoutBrowserError)
            }
            viewModel.clearCheckoutRedirect()
        }
    }

    if (pendingCheckoutRedirect is PaymentCheckoutResult.NotConfigured ||
        pendingCheckoutRedirect is PaymentCheckoutResult.Failed
    ) {
        val msg = when (val c = pendingCheckoutRedirect) {
            is PaymentCheckoutResult.NotConfigured -> c.reason
            is PaymentCheckoutResult.Failed -> c.error
            else -> ""
        }
        AlertDialog(
            onDismissRequest = { viewModel.clearCheckoutRedirect() },
            title = { Text(strings.payStripeTitle) },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { viewModel.clearCheckoutRedirect() }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (currentTab != MainDestination.HOME &&
        !(currentTab == MainDestination.SETTINGS && settingsSubRoute != SettingsSubRoute.HUB)
    ) {
        BackHandler { currentTab = MainDestination.HOME }
    }

    val selectedProxy = remember(proxies, prefs.activeProfileId, prefs.activeProfileKind) {
        if (prefs.activeProfileKind != "VPN") proxies.firstOrNull { it.id == prefs.activeProfileId } else null
    }
    val selectedVpn = remember(vpnProfiles, prefs.activeProfileId, prefs.activeProfileKind) {
        if (prefs.activeProfileKind == "VPN") vpnProfiles.firstOrNull { it.id == prefs.activeProfileId } else null
    }

    fun destinationLabel(dest: MainDestination): String = when (dest) {
        MainDestination.HOME -> strings.navHome
        MainDestination.LOCATIONS -> strings.navLocations
        MainDestination.WEB_PROXY -> "Web Proxy"
        MainDestination.PROXY -> strings.navProxy
        MainDestination.SERVER_HUB -> strings.navServers
        MainDestination.PROTOCOLS -> strings.navProtocols
        MainDestination.SETTINGS -> strings.navSettings
    }

    val currentPolicy = when (val g = geoDecision) {
        is GeoPolicyDecision.Allowed -> g.policy
        is GeoPolicyDecision.Blocked -> g.policy
        is GeoPolicyDecision.VerificationError -> g.policy
        GeoPolicyDecision.Checking -> GeoPolicyConfig()
    }

    GoatXrBackdrop {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp
            val compactBottomNav = maxWidth < 460.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                        ) {
                            MainDestination.entries.forEach { dest ->
                                val label = destinationLabel(dest)
                                NavigationBarItem(
                                    selected = currentTab == dest,
                                    onClick = {
                                        if (dest == MainDestination.SETTINGS) settingsSubRoute = SettingsSubRoute.HUB
                                        currentTab = dest
                                    },
                                    alwaysShowLabel = !compactBottomNav || currentTab == dest,
                                    icon = { Icon(dest.icon, contentDescription = label) },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_tab_${dest.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            windowInsets = WindowInsets(0, 0, 0, 0)
                        ) {
                            MainDestination.entries.forEach { dest ->
                                val label = destinationLabel(dest)
                                NavigationRailItem(
                                    selected = currentTab == dest,
                                    onClick = {
                                        if (dest == MainDestination.SETTINGS) settingsSubRoute = SettingsSubRoute.HUB
                                        currentTab = dest
                                    },
                                    icon = { Icon(dest.icon, contentDescription = label) },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("rail_tab_${dest.name.lowercase()}")
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                        RestrictedRegionBanner(
                            decision = geoDecision,
                            language = prefs.language,
                            isSignedIn = currentUser != null,
                            isBusy = isBusy,
                            onRetry = { viewModel.refreshGeoPolicy() },
                            onConfirmLogout = { viewModel.signOut(context) }
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (currentTab) {
                            MainDestination.HOME -> DashboardScreen(
                                telemetry = telemetry,
                                prefs = prefs,
                                currentUser = currentUser,
                                geoDecision = geoDecision,
                                selectedProxy = selectedProxy,
                                selectedVpn = selectedVpn,
                                recentHistory = connectionHistory,
                                connectionReport = connectionReport,
                                onToggleConnect = {
                                    when {
                                        telemetry.state == ConnectionState.CONNECTED ||
                                            telemetry.state.isInProgress -> viewModel.disconnect(context)
                                        geoDecision is GeoPolicyDecision.Blocked -> {
                                            viewModel.showMessage(
                                                if (prefs.language == AppLanguage.TR) {
                                                    GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
                                                } else {
                                                    strings.geoBlockedTitle
                                                }
                                            )
                                        }
                                        prefs.activeProfileId.isNullOrBlank() -> {
                                            val candidate = GoatStarterProfiles.selectBestAutoConnectCandidate(
                                                profiles = proxies.ifEmpty { GoatStarterProfiles.buildDefaults() },
                                                blockedCountries = currentPolicy.blockedExitCountries.toSet()
                                            )
                                            if (candidate != null) {
                                                if (GoatStarterProfiles.isStarterProfile(candidate.id) && !starterRiskAcknowledged) {
                                                    pendingStarterCandidateId = candidate.id
                                                } else {
                                                    viewModel.selectProfile(candidate.id, "PROXY")
                                                    launchWithVpnPermission {
                                                        viewModel.connectProfileDirectly(context, candidate.id, "PROXY")
                                                    }
                                                }
                                            } else {
                                                viewModel.showMessage(GoatStarterProfiles.STARTER_WARNING_TR)
                                                currentTab = MainDestination.PROXY
                                            }
                                        }
                                        GoatStarterProfiles.isStarterProfile(prefs.activeProfileId) && !starterRiskAcknowledged -> {
                                            pendingStarterCandidateId = prefs.activeProfileId
                                        }
                                        else -> launchWithVpnPermission { viewModel.connectSelected(context) }
                                    }
                                },
                                onOpenLocations = { currentTab = MainDestination.LOCATIONS },
                                onOpenMarketplace = {
                                    settingsSubRoute = SettingsSubRoute.MARKETPLACE
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenProxyHub = { currentTab = MainDestination.PROXY },
                                onOpenProtocols = { currentTab = MainDestination.PROTOCOLS },
                                onOpenServers = { currentTab = MainDestination.SERVER_HUB },
                                baselineIpState = baselineIpState,
                                baselineIpLoading = baselineIpLoading,
                                onRefreshBaselineIp = viewModel::refreshBaselineIp,
                                onOpenOtoPlus = {
                                    settingsSubRoute = SettingsSubRoute.OTO_PLUS
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenWebProxy = { currentTab = MainDestination.WEB_PROXY },
                                onOpenAppOnlyTunnel = {
                                    settingsSubRoute = SettingsSubRoute.EXPERIMENTAL_LAB
                                    currentTab = MainDestination.SETTINGS
                                },
                                autoPlusAttemptState = autoPlusAttemptState,
                                onCancelAutoPlus = viewModel::cancelAutoPlusFailover,
                                onOpenConnectionLab = {
                                    settingsSubRoute = SettingsSubRoute.CONNECTION_LAB
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenEngineHealth = {
                                    settingsSubRoute = SettingsSubRoute.ENGINE_HEALTH
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenAiAssistant = {
                                    settingsSubRoute = SettingsSubRoute.AI_ASSISTANT
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenSettings = {
                                    settingsSubRoute = SettingsSubRoute.HUB
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenAccount = {
                                    settingsSubRoute = SettingsSubRoute.ACCOUNT
                                    currentTab = MainDestination.SETTINGS
                                },
                                onOpenVip = {
                                    settingsSubRoute = SettingsSubRoute.VIP
                                    currentTab = MainDestination.SETTINGS
                                },
                                onChangeCityBgMode = { viewModel.setCityBackgroundMode(it) },
                                onDiagnosticRecovery = { action ->
                                    when (action) {
                                        DiagnosticRecoveryAction.RETRY_CONNECTION,
                                        DiagnosticRecoveryAction.REQUEST_VPN_PERMISSION ->
                                            launchWithVpnPermission { viewModel.connectSelected(context) }
                                        DiagnosticRecoveryAction.OPEN_LOCATIONS ->
                                            currentTab = MainDestination.LOCATIONS
                                        DiagnosticRecoveryAction.OPEN_PROXY_SETTINGS -> {
                                            proxyHubTab = ProxyHubTab.MANUAL
                                            currentTab = MainDestination.PROXY
                                        }
                                        DiagnosticRecoveryAction.OPEN_DNS_SETTINGS -> {
                                            settingsSubRoute = SettingsSubRoute.DNS
                                            currentTab = MainDestination.SETTINGS
                                        }
                                        DiagnosticRecoveryAction.OPEN_PROTOCOLS ->
                                            currentTab = MainDestination.PROTOCOLS
                                        DiagnosticRecoveryAction.OPEN_CONNECTION_LAB -> {
                                            settingsSubRoute = SettingsSubRoute.CONNECTION_LAB
                                            currentTab = MainDestination.SETTINGS
                                        }
                                        DiagnosticRecoveryAction.CHECK_NETWORK ->
                                            viewModel.refreshGeoPolicy()
                                        DiagnosticRecoveryAction.NONE -> Unit
                                    }
                                },
                                onReturnHomeFromFailure = {
                                    viewModel.clearFailureToHome()
                                    currentTab = MainDestination.HOME
                                }
                            )

                            MainDestination.LOCATIONS -> LocationsScreen(
                                proxies = proxies,
                                vpns = vpnProfiles,
                                activeProfileId = prefs.activeProfileId,
                                testingIds = testingIds,
                                language = prefs.language,
                                autoMonitorEnabled = prefs.autoMonitorEnabled,
                                monitorIntervalSeconds = prefs.monitorIntervalSeconds,
                                lastMonitorRunAt = lastMonitorRunAt,
                                onSetAutoMonitor = viewModel::setAutoMonitorEnabled,
                                onSetMonitorInterval = viewModel::setMonitorIntervalSeconds,
                                onManualMonitorRefresh = { viewModel.triggerLiveMonitorSweep(forceAll = true) },
                                onSelectAndConnectProxy = { proxy ->
                                    launchWithVpnPermission {
                                        viewModel.connectProfileDirectly(context, proxy.id, "PROXY")
                                    }
                                    currentTab = MainDestination.HOME
                                },
                                onTestProxy = { viewModel.testProxy(it) },
                                onToggleFavoriteProxy = { viewModel.toggleProxyFavorite(it) },
                                onSelectVpn = { vpn ->
                                    viewModel.selectProfile(vpn.id, "VPN")
                                    viewModel.showMessage(String.format(strings.msgSelectedVpnNoticeFormat, vpn.name))
                                    currentTab = MainDestination.HOME
                                },
                                onTestVpn = { viewModel.testVpnEndpoint(it) },
                                onToggleFavoriteVpn = { viewModel.toggleVpnFavorite(it) },
                                onNavigateToProxyHub = {
                                    proxyHubTab = ProxyHubTab.FREE_PROXY
                                    currentTab = MainDestination.PROXY
                                }
                            )

                            MainDestination.WEB_PROXY -> WebProxyBrowserScreen(
                                telemetry = telemetry,
                                reducedDataEnabled = prefs.webProxyReducedData,
                                isTurkish = prefs.language == AppLanguage.TR,
                                onToggleReducedData = viewModel::setWebProxyReducedData,
                                onOpenMarketplace = {
                                    settingsSubRoute = SettingsSubRoute.MARKETPLACE
                                    currentTab = MainDestination.SETTINGS
                                },
                                onShowMessage = viewModel::showMessage
                            )

                            MainDestination.PROXY -> ProxyHubScreen(
                                initialTab = proxyHubTab,
                                proxies = proxies,
                                mtprotos = mtprotos,
                                apiSources = apiSources,
                                webshareAccounts = webshareAccounts,
                                importPreview = importPreview,
                                importHistory = importHistory,
                                communityState = communityState,
                                communityFavoriteIds = communityFavorites,
                                currentUser = currentUser,
                                testingIds = testingIds,
                                pingingIds = pingingIds,
                                loadingSourceIds = loadingSourceIds,
                                sourceFetchStates = sourceFetchStates,
                                blockedExitCountries = currentPolicy.blockedExitCountries,
                                isBusy = isBusy,
                                onTabSelected = { proxyHubTab = it },
                                onConnectProxy = { proxy ->
                                    if (geoDecision is GeoPolicyDecision.Blocked) {
                                        viewModel.showMessage(
                                            if (prefs.language == AppLanguage.TR) {
                                                GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
                                            } else {
                                                strings.geoBlockedTitle
                                            }
                                        )
                                    } else {
                                        launchWithVpnPermission {
                                            viewModel.connectProfileDirectly(context, proxy.id, "PROXY")
                                        }
                                        currentTab = MainDestination.HOME
                                    }
                                },
                                onTestProxy = { viewModel.testProxy(it) },
                                onStartAutoPing = viewModel::startProxyAutoPing,
                                onCancelAutoPing = viewModel::cancelProxyAutoPing,
                                onToggleFavoriteProxy = { viewModel.toggleProxyFavorite(it) },
                                onDuplicateProxy = { viewModel.duplicateProxy(it) },
                                onDeleteProxy = { viewModel.deleteProxy(it) },
                                onSaveManualProxy = viewModel::saveManualProxy,
                                onRefreshAllProviders = { viewModel.refreshAllProxyProviders(forceRefresh = true) },
                                onRefreshApiSource = viewModel::refreshApiSource,
                                onSaveMTProto = viewModel::saveMTProto,
                                onDeleteMTProto = viewModel::deleteMTProto,
                                onToggleMTProtoFavorite = viewModel::toggleMTProtoFavorite,
                                onTestMTProto = viewModel::testMTProto,
                                onSaveWebshare = viewModel::addOrUpdateWebshareAccount,
                                onSyncWebshare = viewModel::syncWebshareAccount,
                                onDeleteWebshare = viewModel::deleteWebshareAccount,
                                onParseRawImport = viewModel::parseRawImportText,
                                onFetchImportUrl = viewModel::fetchAndPreviewImportUrl,
                                onToggleImportCandidate = viewModel::toggleImportCandidate,
                                onSelectAllValidImport = viewModel::selectAllValidImportCandidates,
                                onRemoveDuplicatesImport = viewModel::removeDuplicateCandidatesFromPreview,
                                onCommitImport = viewModel::commitApprovedImports,
                                onClearImportPreview = viewModel::clearImportPreview,
                                onSignInGoogle = {
                                    if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                                        viewModel.signInWithGoogle(context)
                                    } else {
                                        viewModel.showGuestUnavailableMessage()
                                    }
                                },
                                onSubmitCommunity = viewModel::submitCommunityServer,
                                onImportCommunity = viewModel::importCommunityToLocal,
                                onTestCommunity = viewModel::testCommunityServer,
                                onRateCommunity = viewModel::rateCommunityServer,
                                onReportCommunity = viewModel::reportCommunityServer,
                                onToggleCommunityFavorite = viewModel::toggleCommunityFavorite,
                                onShowMessage = viewModel::showMessage,
                                onRetestQuarantined = viewModel::retestQuarantinedProxy,
                                onRestoreQuarantined = viewModel::restoreQuarantinedProxy,
                                onSelectBestVerified = {
                                    val selected = viewModel.selectBestVerifiedServer()
                                    if (selected != null) {
                                        viewModel.selectProfile(selected.id, "PROXY")
                                    }
                                },
                                proxMintQuery = proxMintQuery,
                                proxMintResult = proxMintResult,
                                isProxMintLoading = isProxMintLoading,
                                onProxMintQueryChange = viewModel::updateProxMintQuery,
                                onRefreshProxMint = viewModel::refreshProxMint,
                                onImportProxMint = viewModel::importProxMintCurrentPage,
                                onTestProxMintImported = viewModel::testProxMintImported
                            )

                            MainDestination.SERVER_HUB -> ServerHubScreen(
                                hubViewModel = serverHubViewModel,
                                databaseTabContent = { sshProfiles ->
                                    DatabaseCenterScreen(
                                        dbViewModel = dbCenterViewModel,
                                        sshProfiles = sshProfiles,
                                        onUnknownHostKey = serverHubViewModel::promptUnknownHostKeyBlocking
                                    )
                                },
                                hostingTabContent = { sshProfiles ->
                                    WebHostingStudioScreen(
                                        hostingViewModel = hostingViewModel,
                                        sshProfiles = sshProfiles,
                                        onUnknownHostKey = serverHubViewModel::promptUnknownHostKeyBlocking
                                    )
                                }
                            )

                            MainDestination.PROTOCOLS -> ProtocolsScreen(
                                vpnProfiles = vpnProfiles,
                                testingIds = testingIds,
                                onSaveVpnProfile = viewModel::saveVpnProfile,
                                onDeleteVpnProfile = viewModel::deleteVpnProfile,
                                onToggleVpnFavorite = viewModel::toggleVpnFavorite,
                                onTestVpnEndpoint = viewModel::testVpnEndpoint,
                                onTryConnectVpn = { vpn ->
                                    launchWithVpnPermission {
                                        viewModel.connectProfileDirectly(context, vpn.id, "VPN")
                                    }
                                    currentTab = MainDestination.HOME
                                },
                                onNavigateToManualProxies = {
                                    proxyHubTab = ProxyHubTab.MANUAL
                                    currentTab = MainDestination.PROXY
                                }
                            )

                            MainDestination.SETTINGS -> SettingsRootScreen(
                                subRoute = settingsSubRoute,
                                onNavigateSubRoute = { settingsSubRoute = it },
                                onOpenWebshareHub = {
                                    proxyHubTab = ProxyHubTab.WEBSHARE
                                    currentTab = MainDestination.PROXY
                                },
                                onOpenAdminPanel = {
                                    settingsSubRoute = SettingsSubRoute.MARKETPLACE
                                    currentTab = MainDestination.SETTINGS
                                },
                                isAdmin = isAdmin,
                                currentUser = currentUser,
                                prefs = prefs,
                                telemetry = telemetry,
                                dnsConfigs = dnsConfigs,
                                appFilters = appFilters,
                                apiSources = apiSources,
                                webshareAccounts = webshareAccounts,
                                backupHistory = backupHistory,
                                connectionHistory = connectionHistory,
                                isBusy = isBusy,
                                onSelectLanguage = viewModel::setLanguage,
                                onSignInGoogle = {
                                    if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                                        viewModel.signInWithGoogle(context)
                                    } else {
                                        viewModel.showGuestUnavailableMessage()
                                    }
                                },
                                onMigrateGuest = viewModel::migrateGuestProfiles,
                                onSignOut = { viewModel.signOut(context) },
                                onDeleteAccount = { viewModel.deleteAccount(context) },
                                onSelectDns = viewModel::selectDnsConfig,
                                onSaveCustomDns = viewModel::saveCustomDns,
                                onDeleteCustomDns = viewModel::deleteCustomDns,
                                onValidateDns = viewModel::validateDns,
                                onSetDnsLeakProtection = viewModel::setDnsLeakProtection,
                                onRefreshInstalledApps = viewModel::refreshInstalledApps,
                                onToggleAppFilter = viewModel::toggleAppFilter,
                                onSetAppRoutingMode = viewModel::setAppRoutingMode,
                                onRefreshApiSource = viewModel::refreshApiSource,
                                onSaveApiSource = viewModel::saveApiSource,
                                onDeleteApiSource = viewModel::deleteApiSource,
                                onExportEncryptedFile = {
                                    exportBackupLauncher.launch("goatxr-backup-${System.currentTimeMillis()}.gxbackup")
                                },
                                onImportEncryptedFile = {
                                    importBackupLauncher.launch(arrayOf("*/*"))
                                },
                                onUploadCloudBackup = viewModel::uploadCloudBackup,
                                onRestoreCloudBackup = viewModel::restoreCloudBackup,
                                onSetAutoBackup = viewModel::setAutoBackupEnabled,
                                onUpdateTheme = viewModel::updateThemeConfig,
                                onSwitchLauncherIcon = viewModel::switchLauncherIcon,
                                onClearHistory = viewModel::clearConnectionHistory,
                                onClearFreeProxyCache = viewModel::clearFreeProxyCache,
                                labViewModel = labViewModel,
                                selectedProxy = selectedProxy,
                                onSetConnectTimeoutMs = viewModel::setConnectTimeoutMs,
                                onSetReadTimeoutMs = viewModel::setReadTimeoutMs,
                                onSetRetryCount = viewModel::setRetryCount,
                                onSetRetryDelayMs = viewModel::setRetryDelayMs,
                                onSetMtuPreset = viewModel::setMtuPreset,
                                onSetIpRoutingPreference = viewModel::setIpRoutingPreference,
                                onSetAutoReconnect = viewModel::setAutoReconnect,
                                onSetDnsFallbackChain = viewModel::setDnsFallbackChainEnabled,
                                onRequestVpnPermission = { launchWithVpnPermission { } },
                                onShowMessage = viewModel::showMessage,
                                fileCenterFiles = fileCenterFiles,
                                fileCenterUploads = fileCenterUploads,
                                pendingConfigInspection = pendingConfigInspection,
                                onToggleCloudAttachment = viewModel::setFileCenterCloudAttachmentEnabled,
                                onPickFileCenterConfig = {
                                    pickFileCenterConfigLauncher.launch(arrayOf("text/*", "application/json", "application/x-openvpn-profile", "*/*"))
                                },
                                onPickFileCenterAttachment = {
                                    pickFileCenterAttachmentLauncher.launch(
                                        arrayOf("application/pdf", "image/*", "text/plain", "text/csv", "application/zip", "*/*")
                                    )
                                },
                                onConfirmSaveFileCenterConfig = viewModel::confirmSaveFileCenterConfig,
                                onDismissFileCenterConfig = viewModel::dismissFileCenterConfig,
                                onRenameFileCenterItem = viewModel::renameFileCenterItem,
                                onDeleteFileCenterItem = viewModel::deleteFileCenterItem,
                                onExportFileCenterItem = { item ->
                                    pendingExportFileId = item.id
                                    exportFileCenterDocLauncher.launch(item.displayName)
                                },
                                hallOfFameSummary = hallOfFameSummary,
                                hallOfFameSessions = hallOfFameSessions,
                                onToggleHallOfFameNeutral = viewModel::setHallOfFameNeutralLabels,
                                onChangeHallOfFameNickname = viewModel::setHallOfFameNickname,
                                onShareHallOfFameCard = { aspect -> viewModel.shareHallOfFameCard(context, aspect) },
                                experimentalApps = experimentalApps,
                                onRefreshExperimentalApps = viewModel::refreshExperimentalApps,
                                onToggleExperimentalApp = viewModel::toggleExperimentalApp,
                                onSetExperimentalRoutingMode = viewModel::setExperimentalRoutingMode,
                                onSetExperimentalModeEnabled = viewModel::setExperimentalModeEnabled,
                                onAcceptExperimentalDisclosure = viewModel::acceptExperimentalDisclosureAndEnable,
                                onUseStandardProxyMode = viewModel::useStandardProxyMode,
                                onSetSmartFailoverMode = viewModel::setSmartFailoverMode,
                                onSetSmartFailoverMaxAttempts = viewModel::setSmartFailoverMaxAttempts,
                                onReplayIntro = { forceReplayIntro = true },
                                otoPlusScanState = otoPlusScanState,
                                onAcceptOtoPlusDisclosure = viewModel::acceptOtoPlusDisclosureAndEnable,
                                onSetOtoPlusEnabled = viewModel::setOtoPlusEnabled,
                                onSetOtoPlusAutoScanOnStart = viewModel::setOtoPlusAutoScanOnStart,
                                onSetOtoPlusAutoReconnect = viewModel::setOtoPlusAutoReconnect,
                                onSetOtoPlusScanWifi = viewModel::setOtoPlusScanWifi,
                                onSetOtoPlusScanMobile = viewModel::setOtoPlusScanMobile,
                                onSetOtoPlusScanRoaming = viewModel::setOtoPlusScanRoaming,
                                onSetOtoPlusPrioritizePurchased = viewModel::setOtoPlusPrioritizePurchased,
                                onSetOtoPlusAllowFreeSources = viewModel::setOtoPlusAllowFreeSources,
                                onSetOtoPlusMaxCandidates = viewModel::setOtoPlusMaxCandidates,
                                onSetOtoPlusTimeoutMs = viewModel::setOtoPlusCandidateTimeoutMs,
                                onSetOtoPlusMaxRetries = viewModel::setOtoPlusMaxRetries,
                                onSetOtoPlusDailyBudgetMb = viewModel::setOtoPlusDailyDataBudgetMb,
                                onSetOtoPlusCooldownMinutes = viewModel::setOtoPlusCooldownMinutes,
                                onSetOtoPlusPauseOnLowBattery = viewModel::setOtoPlusPauseOnLowBattery,
                                onStartOtoPlusScan = viewModel::startOtoPlusScan,
                                onPauseOtoPlusScan = viewModel::pauseOtoPlusScan,
                                onStopOtoPlusScan = viewModel::stopOtoPlusScan,
                                onConnectOtoPlusCandidate = { profileId ->
                                    launchWithVpnPermission {
                                        viewModel.connectProfileDirectly(context, profileId, "PROXY")
                                    }
                                    currentTab = MainDestination.HOME
                                },
                                onAddManualAppOnlyPackage = viewModel::addManualAppOnlyPackage,
                                onSetFloatingBubbleEnabled = viewModel::setFloatingBubbleEnabled,
                                onSetCheckIpAutoFetchEnabled = viewModel::setCheckIpAutoFetchEnabled,
                                onSetBootAutoStartEnabled = viewModel::setBootAutoStartEnabled,
                                onClearWebProxySession = { viewModel.clearWebProxySessionData(context) },
                                marketplaceContent = {
                                    MarketplaceScreen(
                                        language = prefs.language,
                                        currentUser = currentUser,
                                        isAdmin = isAdmin,
                                        publicListings = publicListings,
                                        featuredSellers = featuredSellers,
                                        sellerProfile = sellerProfile,
                                        sellerListings = sellerListings,
                                        buyerPurchases = buyerPurchases,
                                        sellerPurchases = sellerPurchases,
                                        sellerPayouts = sellerPayouts,
                                        buyerInquiries = buyerInquiries,
                                        sellerInquiries = sellerInquiries,
                                        favoriteIds = marketplaceFavorites,
                                        adminListings = adminListings,
                                        adminReports = adminReports,
                                        auditEvents = auditEvents,
                                        geoPolicy = currentPolicy,
                                        isPaymentBackendConfigured = viewModel.isPaymentBackendConfigured,
                                        isBusy = isBusy,
                                        onSignInGoogle = {
                                            if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                                                viewModel.signInWithGoogle(context)
                                            } else {
                                                viewModel.showGuestUnavailableMessage()
                                            }
                                        },
                                        onSaveListing = viewModel::saveMarketplaceListing,
                                        onSendInquiry = viewModel::sendMarketplaceInquiry,
                                        onReplyInquiry = viewModel::replyMarketplaceInquiry,
                                        onToggleListingActive = viewModel::toggleListingActive,
                                        onDeleteListing = viewModel::deleteMarketplaceListing,
                                        onToggleFavorite = viewModel::toggleMarketplaceFavorite,
                                        onPurchaseListing = viewModel::purchaseMarketplaceListing,
                                        onDeliverPurchase = viewModel::deliverPurchasedProfile,
                                        onRequestRefundOrDispute = viewModel::requestRefundOrDispute,
                                        onSubmitReview = viewModel::submitMarketplaceReview,
                                        onReportListing = viewModel::reportMarketplaceListing,
                                        onRequestStripeOnboarding = viewModel::requestStripeOnboarding,
                                        onAdminSaveGeoPolicy = viewModel::adminSaveGeoPolicy,
                                        onAdminModerateListing = viewModel::adminModerateListing,
                                        onAdminResolveReport = viewModel::adminResolveReport
                                    )
                                }
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (pendingStarterCandidateId != null) {
        val cid = pendingStarterCandidateId!!
        AlertDialog(
            onDismissRequest = { pendingStarterCandidateId = null },
            title = { Text("Herkese Açık Başlangıç Sunucusu Uyarısı") },
            text = {
                Text(
                    "${GoatStarterProfiles.STARTER_WARNING_TR}\n\n${GoatStarterProfiles.PUBLIC_PROXY_RISK_DISCLOSURE_TR}"
                )
            },
            confirmButton = {
                Button(onClick = {
                    starterRiskAcknowledged = true
                    pendingStarterCandidateId = null
                    viewModel.selectProfile(cid, "PROXY")
                    launchWithVpnPermission {
                        viewModel.connectProfileDirectly(context, cid, "PROXY")
                    }
                }) { Text("Riskleri Kabul Ediyorum") }
            },
            dismissButton = {
                TextButton(onClick = { pendingStarterCandidateId = null }) {
                    Text(strings.cancel)
                }
            }
        )
    }

    if (showBootSplash) {
        GoatXrBootSplash(onFinished = { showBootSplash = false })
    } else if (!prefs.introCompleted || forceReplayIntro) {
        GoatXrIntroScreen(
            onComplete = {
                forceReplayIntro = false
                viewModel.setIntroCompleted(true)
            }
        )
    }
}
