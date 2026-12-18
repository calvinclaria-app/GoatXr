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
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.GoatXrLogo
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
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
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenVip: () -> Unit,
    onChangeCityBgMode: (CityBackgroundMode) -> Unit,
    onDiagnosticRecovery: (DiagnosticRecoveryAction) -> Unit = {}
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

    val durationText = if (telemetry.state == ConnectionState.CONNECTED && telemetry.connectedSinceEpochMs > 0L) {
        formatDuration((nowMs - telemetry.connectedSinceEpochMs).coerceAtLeast(0L))
    } else {
        "00:00:00"
    }

    val selectedName = when {
        telemetry.state != ConnectionState.DISCONNECTED -> telemetry.activeProfileName
        selectedProxy != null -> selectedProxy.name
        selectedVpn != null -> selectedVpn.name
        else -> strings.noServerSelected
    }
    val selectedProtocol = when {
        telemetry.protocol != null -> telemetry.protocol.displayName
        selectedProxy != null -> selectedProxy.protocol
        selectedVpn != null -> selectedVpn.protocol
        else -> strings.selectProfilePrompt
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

    val stateLabel = when (telemetry.state) {
        ConnectionState.DISCONNECTED -> strings.stateDisconnected
        ConnectionState.CONNECTING -> strings.stateConnecting
        ConnectionState.CONNECTED -> strings.stateConnected
        ConnectionState.RECONNECTING -> strings.stateReconnecting
        ConnectionState.DISCONNECTING -> strings.stateDisconnecting
        ConnectionState.CONNECTION_ERROR -> strings.stateError
    }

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
                                text = "GoatXr",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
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
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(onClick = onOpenVip)
                                .testTag("vip_badge_button"),
                            color = AmberWarn.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "VIP",
                                    tint = AmberWarn,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = strings.freeTierBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWarn
                                )
                            }
                        }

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

        // Bootstrap Hero Connect Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val stateColor by animateColorAsState(
                        targetValue = when (telemetry.state) {
                            ConnectionState.CONNECTED -> EmeraldSafe
                            ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> CyanElectric
                            ConnectionState.DISCONNECTING -> AmberWarn
                            ConnectionState.CONNECTION_ERROR -> CrimsonAlert
                            ConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.primary
                        },
                        label = "connStateColor"
                    )

                    StatusBadge(
                        text = stateLabel,
                        color = stateColor
                    )

                    Spacer(Modifier.height(14.dp))

                    AnimatedConnectOrb(
                        state = telemetry.state,
                        accentColor = stateColor,
                        animationsEnabled = tokens.config.animationsEnabled,
                        connectLabel = strings.btnConnect,
                        disconnectLabel = strings.btnDisconnect,
                        connectingLabel = strings.btnConnecting,
                        onClick = onToggleConnect
                    )

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = selectedName,
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.cardContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "$selectedProtocol • ${strings.labelDuration} $durationText",
                        style = MonoMetricStyle,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(6.dp))
                    val displayDetail = when {
                        telemetry.statusDetail.isBlank() ||
                            telemetry.statusDetail == "Select a verified profile or configure your own server." ->
                            strings.statusDefaultSelectPrompt
                        else -> telemetry.statusDetail
                    }
                    Text(
                        text = displayDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (telemetry.state == ConnectionState.CONNECTION_ERROR) CrimsonAlert else tokens.cardSecondaryContentColor
                    )
                    if (telemetry.state == ConnectionState.CONNECTED && telemetry.isPartialRelay) {
                        Spacer(Modifier.height(8.dp))
                        StatusBadge(
                            text = telemetry.relayScopeSummary.ifBlank { strings.diagHonestRelayBadge },
                            color = AmberWarn
                        )
                    }
                    if (isTunnelConnected && !isExitVerified) {
                        Spacer(Modifier.height(6.dp))
                        StatusBadge(
                            text = strings.connectedExitIpUnverified,
                            color = CyanElectric
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.connectedExitIpUnverifiedNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                }
            }
        }

        // Structured Connection Diagnostic Card on Error
        if (telemetry.state == ConnectionState.CONNECTION_ERROR && telemetry.errorCategory != null) {
            item {
                val category = telemetry.errorCategory
                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .testTag("connection_diagnostic_card"),
                    highlightBorder = CrimsonAlert.copy(alpha = 0.65f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = category.localizedTitle(prefs.language),
                            tint = CrimsonAlert,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = category.localizedTitle(prefs.language),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = CrimsonAlert
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = telemetry.statusDetail.ifBlank {
                            category.localizedExplanation(
                                language = prefs.language,
                                isExitRestriction = telemetry.isExitCountryRestriction
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardContentColor
                    )
                    if (category.defaultRecoveryAction != DiagnosticRecoveryAction.NONE) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onDiagnosticRecovery(category.defaultRecoveryAction) },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                            modifier = Modifier.testTag("diagnostic_recovery_button")
                        ) {
                            Text("${strings.diagRecoveryActionLabel}: ${category.localizedRecoveryLabel(prefs.language)}")
                        }
                    }
                }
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

        // Honest Real Telemetry Grid
        item {
            Column(
                modifier = Modifier.widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Public,
                        label = strings.labelPublicIp,
                        value = when {
                            isExitVerified -> telemetry.publicIp
                            isTunnelConnected -> strings.connectedExitIpUnverified
                            else -> strings.valueUnknown
                        },
                        tint = CyanElectric
                    )
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Shield,
                        label = strings.labelTunnelSecurity,
                        value = if (isTunnelConnected) telemetry.encryptionSummary else strings.stateDisconnected,
                        tint = TurquoiseVivid
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.ArrowDownward,
                        label = strings.labelDownloadSpeed,
                        value = if (isTunnelConnected) formatRate(telemetry.downloadBytesPerSec) else "0 B/s",
                        tint = EmeraldSafe
                    )
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.ArrowUpward,
                        label = strings.labelUploadSpeed,
                        value = if (isTunnelConnected) formatRate(telemetry.uploadBytesPerSec) else "0 B/s",
                        tint = VioletAura
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Speed,
                        label = strings.labelSessionActivity,
                        value = if (isTunnelConnected) {
                            "↓ ${formatBytes(telemetry.totalDownBytes)} • ↑ ${formatBytes(telemetry.totalUpBytes)}"
                        } else strings.valueIdle,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    val displayDns = if (telemetry.dnsSummary.isBlank() || telemetry.dnsSummary == "System Default") {
                        strings.dnsSystemDefault
                    } else telemetry.dnsSummary
                    TelemetryTile(
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.Timer,
                        label = strings.labelDnsResolver,
                        value = displayDns,
                        tint = AmberWarn
                    )
                }
            }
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
    onClick: () -> Unit
) {
    val tokens = LocalGoatTokens.current
    val infinite = rememberInfiniteTransition(label = "connectPulse")
    val pulse by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = if (animationsEnabled && (state == ConnectionState.CONNECTED || state == ConnectionState.CONNECTING)) 1.12f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    val orbTextColor = tokens.cardContentColor
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(172.dp)
    ) {
        Box(
            modifier = Modifier
                .size(164.dp)
                .scale(pulse)
                .alpha(if (state == ConnectionState.DISCONNECTED) 0.25f else 0.45f)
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
                            accentColor.copy(alpha = 0.28f),
                            VioletAura.copy(alpha = 0.22f)
                        )
                    )
                )
                .border(2.5.dp, accentColor, CircleShape)
                .clickable(onClick = onClick)
                .testTag("main_connect_button"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = when (state) {
                        ConnectionState.CONNECTED -> disconnectLabel
                        ConnectionState.CONNECTING -> connectingLabel
                        else -> connectLabel
                    },
                    tint = orbTextColor,
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when (state) {
                        ConnectionState.CONNECTED -> disconnectLabel
                        ConnectionState.CONNECTING -> connectingLabel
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
