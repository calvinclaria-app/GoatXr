package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.local.VpnProfileEntity
import com.example.data.model.CityBackgroundMode
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DiagnosticRecoveryAction
import com.example.data.remote.CityVisualCatalog
import com.example.data.remote.GeoPolicyDecision
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.ConnectionFailureCard
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.GoatXrLogo
import com.example.ui.components.IosConnectionSwitch
import com.example.ui.components.LiveConnectionReportCard
import com.example.ui.components.MelissaConnectionCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.vpn.AutoPlusAttemptState
import com.example.vpn.ConnectionStateMachine
import com.example.vpn.OtoPlusEngine
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import com.example.util.AppVersionInfo
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    telemetry: ConnectionTelemetry,
    prefs: UserPreferencesSnapshot,
    currentUser: FirebaseUser?,
    geoDecision: GeoPolicyDecision,
    selectedProxy: ProxyProfileEntity?,
    selectedVpn: VpnProfileEntity?,
    recentHistory: List<ConnectionHistoryEntity>,
    onToggleConnect: () -> Unit,
    onOpenLocations: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onOpenProxyHub: () -> Unit,
    onOpenProtocols: () -> Unit,
    onOpenServers: () -> Unit = {},
    onOpenConnectionLab: () -> Unit = {},
    onOpenEngineHealth: () -> Unit = {},
    onOpenAiAssistant: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenVip: () -> Unit,
    onChangeCityBgMode: (CityBackgroundMode) -> Unit,
    onDiagnosticRecovery: (DiagnosticRecoveryAction) -> Unit = {},
    onReturnHomeFromFailure: () -> Unit = {},
    connectionReport: com.example.data.model.ConnectionReport = com.example.data.model.ConnectionReport(
        connected = telemetry.state == ConnectionState.CONNECTED,
        protocolLabel = telemetry.protocol?.displayName ?: "—"
    ),
    baselineIpState: com.example.data.remote.GoatIpIntelligence.ExitIpVerificationResult? = null,
    baselineIpLoading: Boolean = false,
    onRefreshBaselineIp: () -> Unit = {},
    onOpenOtoPlus: () -> Unit = {},
    onOpenWebProxy: () -> Unit = {},
    onOpenAppOnlyTunnel: () -> Unit = {},
    autoPlusAttemptState: AutoPlusAttemptState = AutoPlusAttemptState(),
    onCancelAutoPlus: () -> Unit = {}
) {
    val tokens = LocalGoatTokens.current
    val strings = LocalGoatStrings.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(telemetry.state, telemetry.connectedSinceEpochMs) {
        while (telemetry.state == ConnectionState.CONNECTED && telemetry.connectedSinceEpochMs > 0L) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val isTr = prefs.language == com.example.i18n.AppLanguage.TR
    val context = androidx.compose.ui.platform.LocalContext.current

    // Trigger pre-VPN baseline Check IP automatically when disconnected and enabled
    LaunchedEffect(telemetry.state, prefs.checkIpAutoFetchEnabled) {
        if (telemetry.state == ConnectionState.DISCONNECTED &&
            prefs.checkIpAutoFetchEnabled &&
            baselineIpState == null &&
            !baselineIpLoading
        ) {
            onRefreshBaselineIp()
        }
    }
    var showFailureDetails by remember(telemetry.state) {
        androidx.compose.runtime.mutableStateOf(false)
    }

    val networkTypeLabel = remember(telemetry.state, nowMs) {
        runCatching {
            val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> if (isTr) "Çevrimdışı" else "Offline"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> if (isTr) "Mobil Veri" else "Mobile"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> if (isTr) "Diğer" else "Other"
            }
        }.getOrDefault("—")
    }

    val routeModeLabel = when {
        prefs.experimentalModeEnabled && prefs.experimentalDisclosureAccepted &&
            prefs.experimentalAppRoutingMode == com.example.data.model.AppRoutingMode.INCLUDE_SELECTED ->
            if (isTr) "Yalnızca Seçili Uygulama" else "App-only Tunnel"
        else -> if (isTr) "Cihaz Geneli" else "Device-Wide"
    }

    val durationText = if (telemetry.state == ConnectionState.CONNECTED && telemetry.connectedSinceEpochMs > 0L) {
        formatDuration((nowMs - telemetry.connectedSinceEpochMs).coerceAtLeast(0L))
    } else {
        "00:00:00"
    }

    val selectedName = when {
        telemetry.state != ConnectionState.DISCONNECTED -> telemetry.activeProfileName
        selectedProxy != null -> selectedProxy.name
        selectedVpn != null -> selectedVpn.name
        else -> "GOAT AUTO CONNECT"
    }
    val selectedProtocol = when {
        telemetry.protocol != null -> telemetry.protocol.displayName
        selectedProxy != null -> selectedProxy.protocol
        selectedVpn != null -> selectedVpn.protocol
        else -> "GOAT AUTO ENGINE"
    }
    val isTunnelConnected = telemetry.state == ConnectionState.CONNECTED
    val isExitVerified = isTunnelConnected && telemetry.exitIpVerified && telemetry.publicIp.isNotBlank()
    val activeCountryCode = telemetry.countryCode.ifBlank { selectedProxy?.countryCode ?: selectedVpn?.countryCode ?: "UN" }
    val rawCountryName = telemetry.countryName.ifBlank { selectedProxy?.countryName ?: selectedVpn?.countryName.orEmpty() }
    val activeCountryName = if (rawCountryName.isBlank() || rawCountryName.equals("Unknown", ignoreCase = true)) {
        strings.valueUnknown
    } else rawCountryName
    val rawCity = telemetry.cityName.ifBlank { selectedProxy?.city ?: selectedVpn?.city.orEmpty() }
    val activeCity = if (rawCity.isBlank() || rawCity.equals("Unknown", ignoreCase = true)) {
        strings.valueUnknown
    } else rawCity

    val stateLabel = telemetry.state.localized(strings)
    val isRegionBlocked = geoDecision is GeoPolicyDecision.Blocked

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header Bar
        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        GoatXrLogo(size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = AppVersionInfo.headerBrandLabel(),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("dashboard_dynamic_version_title")
                            )
                            Text(
                                text = strings.slogan,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onOpenAccount,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("account_shortcut_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = if (currentUser != null) strings.settingsGoogleLinked else strings.settingsGuestLabel,
                                tint = if (currentUser != null) EmeraldSafe else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_shortcut_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.navSettings,
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }
        }

        // V32.1 Single Unified Melissa Connection Card (no duplicate status pill or avatar inside thumb)
        item {
            val melissaSnapshot = remember(telemetry, autoPlusAttemptState) {
                ConnectionStateMachine.fromLegacyState(
                    state = telemetry.state,
                    tunnelVerificationStage = telemetry.tunnelVerificationStage,
                    errorCategory = telemetry.errorCategory,
                    autoPlusAttempt = if (autoPlusAttemptState.active) autoPlusAttemptState.attemptNumber else 0,
                    autoPlusMaxAttempts = if (autoPlusAttemptState.active) autoPlusAttemptState.maxAttempts else 0,
                    autoPlusCandidateLabel = if (autoPlusAttemptState.active) autoPlusAttemptState.currentCandidateLabel else "",
                    exitIpVerified = isExitVerified
                )
            }
            val conciseReason = when {
                autoPlusAttemptState.active && autoPlusAttemptState.lastReasonTr.isNotBlank() ->
                    autoPlusAttemptState.lastReasonTr
                telemetry.state.isFailure ->
                    telemetry.errorCategory?.localizedTitle(prefs.language)
                        ?: telemetry.statusDetail.takeIf { it.isNotBlank() }.orEmpty()
                isTunnelConnected && telemetry.isPartialRelay ->
                    telemetry.relayScopeSummary.ifBlank { strings.diagHonestRelayBadge }
                isTunnelConnected && !isExitVerified ->
                    strings.connectedExitIpUnverifiedNote
                telemetry.statusDetail.isBlank() ||
                    telemetry.statusDetail == "Select a verified profile or configure your own server." ->
                    strings.statusDefaultSelectPrompt
                else -> telemetry.statusDetail
            }
            MelissaConnectionCard(
                snapshot = melissaSnapshot,
                selectedServerName = selectedName,
                selectedProtocolLabel = selectedProtocol,
                countryLabel = if (activeCountryCode != "UN") activeCountryCode else "",
                durationText = durationText,
                conciseStatusLine = conciseReason,
                isTurkish = isTr,
                enabled = !isRegionBlocked,
                animationsEnabled = prefs.themeConfig.animationsEnabled,
                onPrimaryAction = onToggleConnect,
                onCancelRetry = onCancelAutoPlus,
                onChangeServer = onOpenProxyHub,
                onOpenDiagnostics = {
                    showFailureDetails = !showFailureDetails
                }
            )
        }

        // V28 Compact GOAT IP Intelligence Card (real values only; never fabricates IPs)
        item {
            val verifiedIso = com.example.data.remote.GoatIpIntelligence.sanitizeIso2(activeCountryCode).ifBlank { "—" }
            val ipv4Display = if (isExitVerified && !telemetry.publicIp.contains(':')) telemetry.publicIp else "—"
            val ipv6Display = telemetry.exitIpv6.ifBlank { if (isExitVerified && telemetry.publicIp.contains(':')) telemetry.publicIp else "—" }
            val verificationLabel = when {
                isExitVerified -> "Doğrulandı"
                telemetry.exitIpStatus == "PARTIAL" -> "Kısmi"
                telemetry.exitIpStatus == "MISMATCH" -> "Uyuşmazlık"
                telemetry.exitIpStatus == "ROUTE_BYPASS_SUSPECTED" -> "Tünel Şüphesi"
                telemetry.exitIpStatus == "FAILED" -> "Başarısız"
                else -> "Doğrulanmadı"
            }
            val verificationColor = when {
                isExitVerified -> EmeraldSafe
                telemetry.exitIpStatus == "MISMATCH" || telemetry.exitIpStatus == "ROUTE_BYPASS_SUSPECTED" || telemetry.exitIpStatus == "FAILED" -> CrimsonAlert
                telemetry.exitIpStatus == "PARTIAL" -> AmberWarn
                else -> CyanElectric
            }
            val lastCheckedLabel = if (telemetry.exitIpCheckedAtMs > 0L) {
                java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(telemetry.exitIpCheckedAtMs))
            } else "—"
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("goat_ip_intelligence_card")
            ) {
                SectionHeader(
                    title = "GOAT IP INTELLIGENCE",
                    subtitle = "Amazon Check IP • IPify • Cloudflare Trace",
                    trailing = {
                        StatusBadge(text = verificationLabel, color = verificationColor)
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (isTr) "Mevcut İnternet IP'si (VPN Öncesi)" else "Current Internet IP (Pre-VPN)",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.cardSecondaryContentColor,
                            maxLines = 2
                        )
                        val baseIp = when {
                            baselineIpLoading -> if (isTr) "Kontrol ediliyor…" else "Checking…"
                            baselineIpState?.primaryIp?.isNotBlank() == true -> baselineIpState.primaryIp
                            !prefs.checkIpAutoFetchEnabled -> if (isTr) "Otomatik sorgu kapalı" else "Auto-fetch off"
                            else -> "—"
                        }
                        Text(
                            text = baseIp,
                            style = MonoMetricStyle,
                            color = CyanElectric,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("dashboard_baseline_ip_value")
                        )
                        val baseStatus = when (baselineIpState?.status) {
                            com.example.data.remote.GoatIpIntelligence.ExitIpVerificationStatus.VERIFIED -> "VERIFIED"
                            com.example.data.remote.GoatIpIntelligence.ExitIpVerificationStatus.PARTIAL -> "SINGLE_SOURCE / PARTIAL"
                            com.example.data.remote.GoatIpIntelligence.ExitIpVerificationStatus.MISMATCH -> "DISAGREED"
                            com.example.data.remote.GoatIpIntelligence.ExitIpVerificationStatus.FAILED -> "FAILED"
                            else -> "—"
                        }
                        Text(
                            text = "$baseStatus • ${baselineIpState?.countryIso2?.ifBlank { "—" } ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.cardSecondaryContentColor
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(if (isTr) "VPN Çıkış IP'si (IPv4)" else "VPN Exit IP (IPv4)", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        Text(ipv4Display, style = MonoMetricStyle, color = if (isExitVerified) EmeraldSafe else tokens.cardContentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text(if (isTr) "Ağ / Rota" else "Network / Route", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        Text("$networkTypeLabel • $routeModeLabel", style = MaterialTheme.typography.bodySmall, color = tokens.cardContentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (isTr) "Sunucu (Maskeli)" else "Server (Masked)", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        val rawHost = selectedProxy?.host ?: selectedVpn?.host.orEmpty()
                        Text(OtoPlusEngine.maskHost(rawHost), style = MonoMetricStyle, color = tokens.cardContentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("IPv6", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        Text(ipv6Display, style = MonoMetricStyle, color = tokens.cardContentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("Kill Switch", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        Text(if (isTr) "Aktif Değil" else "Not Active", style = MaterialTheme.typography.bodySmall, color = AmberWarn)
                        Spacer(Modifier.height(4.dp))
                        Text("DNS / Son Test", style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)
                        Text("${telemetry.dnsLeakStatusLabel.ifBlank { "NOT_TESTED" }} • $lastCheckedLabel", style = MaterialTheme.typography.bodySmall, color = tokens.cardSecondaryContentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isTr) {
                        "IP durumu ağ ve bağlantı değişikliğinde otomatik güncellenir; geçmişe yazılmaz."
                    } else {
                        "IP status refreshes automatically on network or connection changes; never saved to history."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.cardSecondaryContentColor
                )
            }
        }

        // Expandable V32.1 Failure Diagnostics (opened via "Tanılamayı Gör" on the single connection card)
        if (telemetry.state.isFailure && showFailureDetails) {
            item {
                ConnectionFailureCard(
                    telemetry = telemetry,
                    language = prefs.language,
                    onRetry = { onDiagnosticRecovery(DiagnosticRecoveryAction.RETRY_CONNECTION) },
                    onChangeServer = { onDiagnosticRecovery(DiagnosticRecoveryAction.OPEN_LOCATIONS) },
                    onOpenDiagnostics = { onDiagnosticRecovery(DiagnosticRecoveryAction.OPEN_CONNECTION_LAB) },
                    onReturnHome = {
                        showFailureDetails = false
                        onReturnHomeFromFailure()
                    },
                    onTestEndpoint = onOpenEngineHealth,
                    onAskAi = onOpenAiAssistant
                )
            }
        }

        // Verified Exit Capital City Photo Card (only displays connected banner when verified exit IP is active)
        item {
            val visual = CityVisualCatalog.resolveForCountry(activeCountryCode)
            val displayPhotoUrl = when (prefs.cityBackgroundMode) {
                CityBackgroundMode.CAPITAL_CITY -> visual?.capitalImageUrl
                CityBackgroundMode.SERVER_CITY -> visual?.serverCityImageUrl ?: visual?.capitalImageUrl
            }
            val capitalName = visual?.capitalCity ?: activeCity.takeIf { it != strings.valueUnknown } ?: strings.valueUnknown
            val headlineText = when {
                isExitVerified -> String.format(strings.connectedToFormat, capitalName, activeCountryName)
                isTunnelConnected -> strings.connectedExitIpUnverified
                else -> "$activeCity, $activeCountryName"
            }
            val subText = when {
                isExitVerified -> "${strings.vpnExitBadge} • ${strings.physicalVsExitNote}"
                isTunnelConnected -> strings.connectedExitIpUnverifiedNote
                else -> {
                    val physicalCountry = (geoDecision as? GeoPolicyDecision.Allowed)?.detectedCountryCode ?: strings.valueUnknown
                    "${strings.labelPublicIp}: ${strings.valueUnknown} ($physicalCountry)"
                }
            }

            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("dashboard_exit_capital_card"),
                onClick = onOpenLocations,
                contentPadding = 0.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                ) {
                    if (displayPhotoUrl != null) {
                        AsyncImage(
                            model = displayPhotoUrl,
                            contentDescription = "$activeCountryName capital backdrop",
                            fallback = painterResource(R.drawable.img_city_fallback_1797297113573),
                            error = painterResource(R.drawable.img_city_fallback_1797297113573),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur((3f * tokens.config.blurIntensity).dp)
                        )
                    } else {
                        Image(
                            painter = painterResource(R.drawable.img_city_fallback_1797297113573),
                            contentDescription = "Fallback skyline illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur((2.5f * tokens.config.blurIntensity).dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x99060B18),
                                        Color(0xD8081124)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                CircularFlagBadge(countryCode = activeCountryCode, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = headlineText,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCBD5E1),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            StatusBadge(text = strings.btnChangeServer, color = CyanElectric)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = prefs.cityBackgroundMode == CityBackgroundMode.CAPITAL_CITY,
                                onClick = { onChangeCityBgMode(CityBackgroundMode.CAPITAL_CITY) },
                                label = { Text(capitalName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                            FilterChip(
                                selected = prefs.cityBackgroundMode == CityBackgroundMode.SERVER_CITY,
                                onClick = { onChangeCityBgMode(CityBackgroundMode.SERVER_CITY) },
                                label = { Text(activeCity, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.LocationCity, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }
        }

        // Unified Smart Live Connection Report Card (replaces the 3 small telemetry tile rows)
        item {
            LiveConnectionReportCard(
                report = connectionReport,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        // Bootstrap Quick Access 2x2 Grid Cards
        item {
            Column(
                modifier = Modifier.widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionHeader(title = strings.quickAccessTitle)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_locations"),
                        icon = Icons.Rounded.Public,
                        title = strings.navLocations,
                        tint = CyanElectric,
                        onClick = onOpenLocations
                    )
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_marketplace"),
                        icon = Icons.Rounded.Storefront,
                        title = strings.navMarketplace,
                        tint = EmeraldSafe,
                        onClick = onOpenMarketplace
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_proxy"),
                        icon = Icons.Rounded.Hub,
                        title = strings.navProxy,
                        tint = TurquoiseVivid,
                        onClick = onOpenProxyHub
                    )
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_protocols"),
                        icon = Icons.Rounded.Security,
                        title = strings.navProtocols,
                        tint = VioletAura,
                        onClick = onOpenProtocols
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_servers"),
                        icon = Icons.Rounded.Dns,
                        title = strings.navServers,
                        tint = CyanElectric,
                        onClick = onOpenServers
                    )
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_connection_lab"),
                        icon = Icons.Rounded.Tune,
                        title = strings.setRouteLabTitle,
                        tint = AmberWarn,
                        onClick = onOpenConnectionLab
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_oto_plus"),
                        icon = Icons.Rounded.Bolt,
                        title = "Oto Plus",
                        tint = EmeraldSafe,
                        onClick = onOpenOtoPlus
                    )
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_web_proxy"),
                        icon = Icons.Rounded.Public,
                        title = "Web Proxy",
                        tint = CyanElectric,
                        onClick = onOpenWebProxy
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAccessTile(
                        modifier = Modifier.weight(1f).testTag("quick_access_app_only_tunnel"),
                        icon = Icons.Rounded.Shield,
                        title = "App-only Tunnel",
                        tint = TurquoiseVivid,
                        onClick = onOpenAppOnlyTunnel
                    )
                }
            }
        }

        // Recent Connection History (Real verified sessions only)
        if (recentHistory.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(
                        text = strings.recentVerifiedSessions,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(8.dp))
                    recentHistory.take(4).forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.profileName} (${entry.protocol})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.cardContentColor
                                )
                                Text(
                                    text = "${entry.publicIp} • ${entry.countryName}",
                                    style = MonoMetricStyle,
                                    color = tokens.cardSecondaryContentColor
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = TurquoiseVivid,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    title: String,
    tint: Color,
    onClick: () -> Unit
) {
    val tokens = LocalGoatTokens.current
    GoatGlassCard(
        modifier = modifier,
        onClick = onClick,
        contentPadding = 14.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.cardContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AnimatedConnectOrb(
    state: ConnectionState,
    accentColor: Color,
    animationsEnabled: Boolean,
    connectLabel: String,
    disconnectLabel: String,
    connectingLabel: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tokens = LocalGoatTokens.current
    val infinite = rememberInfiniteTransition(label = "connectPulse")
    val pulse by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = if (animationsEnabled && (state == ConnectionState.CONNECTED || state.isInProgress)) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val orbTextColor = if (enabled) tokens.cardContentColor else tokens.cardSecondaryContentColor
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(172.dp)
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .scale(pulse)
                .alpha(if (state == ConnectionState.DISCONNECTED || !enabled) 0.22f else 0.45f)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(accentColor.copy(alpha = 0.5f), Color.Transparent)
                    )
                )
        )
        Box(
            modifier = Modifier
                .size(134.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            accentColor.copy(alpha = if (enabled) 0.28f else 0.12f),
                            VioletAura.copy(alpha = if (enabled) 0.22f else 0.10f)
                        )
                    )
                )
                .border(2.5.dp, if (enabled) accentColor else accentColor.copy(alpha = 0.4f), CircleShape)
                .clickable(enabled = enabled, onClick = onClick)
                .testTag("main_connect_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = when {
                        state == ConnectionState.CONNECTED -> disconnectLabel
                        state.isInProgress -> connectingLabel
                        else -> connectLabel
                    },
                    tint = orbTextColor,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        state == ConnectionState.CONNECTED -> disconnectLabel
                        state.isInProgress -> connectingLabel
                        else -> connectLabel
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = orbTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color
) {
    val tokens = LocalGoatTokens.current
    GoatGlassCard(modifier = modifier, contentPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.cardSecondaryContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MonoMetricStyle,
            color = tokens.cardContentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatDuration(ms: Long): String {
    val sec = (ms / 1000L) % 60L
    val min = (ms / 60000L) % 60L
    val hr = ms / 3600000L
    return "%02d:%02d:%02d".format(hr, min, sec)
}

private fun formatRate(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1024 * 1024 -> String.format("%.2f MB/s", bytesPerSec / (1024f * 1024f))
        bytesPerSec >= 1024 -> String.format("%.1f KB/s", bytesPerSec / 1024f)
        else -> "$bytesPerSec B/s"
    }
}

private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes / (1024f * 1024f))
        bytes >= 1024 -> String.format("%.1f KB", bytes / 1024f)
        else -> "$bytes B"
    }
}
