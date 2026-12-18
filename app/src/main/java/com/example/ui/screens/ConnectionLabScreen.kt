package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.ConnectionLabDefaults
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.IpRoutingPreference
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.ProtocolType
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import com.example.ui.viewmodel.ConnectionLabViewModel
import com.example.vpn.TunEngineAdapter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionLabScreen(
    labViewModel: ConnectionLabViewModel,
    prefs: UserPreferencesSnapshot,
    telemetry: ConnectionTelemetry,
    selectedProxy: ProxyProfileEntity?,
    activeDns: DnsConfigurationEntity?,
    onSetConnectTimeoutMs: (Int) -> Unit,
    onSetReadTimeoutMs: (Int) -> Unit,
    onSetRetryCount: (Int) -> Unit,
    onSetRetryDelayMs: (Int) -> Unit,
    onSetMtuPreset: (Int) -> Unit,
    onSetIpRoutingPreference: (IpRoutingPreference) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetDnsFallbackChain: (Boolean) -> Unit,
    onRequestVpnPermission: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val labState by labViewModel.uiState.collectAsStateWithLifecycle()
    val vpnSnapshot by labViewModel.vpnDiagnosticState.collectAsStateWithLifecycle()
    val selfCheckResult by labViewModel.protectSelfCheckResult.collectAsStateWithLifecycle()

    LaunchedEffect(prefs.language) {
        labViewModel.recheckSystemState(context, prefs.language)
    }

    val selectedProtocol = enumValues<ProtocolType>().firstOrNull { it.name == selectedProxy?.protocol }
        ?: telemetry.protocol
        ?: ProtocolType.HTTPS
    val capReport = TunEngineAdapter.inspectCapability(selectedProtocol, Build.VERSION.SDK_INT)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("connection_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.labTitle,
                    subtitle = strings.labSubtitle
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.labNetworkStatus, style = MaterialTheme.typography.labelLarge)
                    StatusBadge(text = labState.physicalNetworkLabel, color = CyanElectric)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.labPermissionStatus, style = MaterialTheme.typography.labelLarge)
                    StatusBadge(
                        text = if (labState.vpnPermissionGranted) strings.labPermissionGranted else strings.labPermissionNeeded,
                        color = if (labState.vpnPermissionGranted) EmeraldSafe else AmberWarn
                    )
                }
                if (!labState.vpnPermissionGranted) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onRequestVpnPermission) {
                        Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.labRecheckPermBtn)
                    }
                }
            }
        }

        // Active Engine, Lifecycle Snapshot & Socket Protection Honesty Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.v81.labLiveSnapshotTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = capReport.honestStatusMessage(prefs.language),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "• Lifecycle: ${vpnSnapshot.lifecycleState.name} • TUN Active: ${vpnSnapshot.tunActive}\n" +
                        "• Tunnel State: ${telemetry.state.localized(strings)} • Exit IP Verified: ${telemetry.exitIpVerified}\n" +
                        "• Engine: ${vpnSnapshot.activeEngine} v${vpnSnapshot.activeEngineVersion}\n" +
                        "• Proxy: ${vpnSnapshot.proxyProtocol.ifBlank { selectedProtocol.name }} ${vpnSnapshot.proxyHostPortRedacted.ifBlank { selectedProxy?.let { "${it.host}:${it.port}" } ?: "-" }}\n" +
                        "• Native tun2socks: ${if (TunEngineAdapter.isNativeTun2SocksLoaded) "Loaded" else "Not Linked"}\n" +
                        "• Socket Loop Guard: VpnService.protect() FD-first fail-fast enforced",
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (vpnSnapshot.lastErrorCategory != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${strings.v81.labLastErrorTitle}: ${vpnSnapshot.lastErrorCategory?.name} (${vpnSnapshot.lastErrorCode})",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonAlert
                    )
                    vpnSnapshot.lastProtectFailureContext?.let { ctx ->
                        Text(
                            text = ctx.toRedactedSummary(),
                            style = MonoMetricStyle,
                            color = CrimsonAlert
                        )
                    }
                }
                if (!selfCheckResult.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = selfCheckResult.orEmpty(),
                        style = MonoMetricStyle,
                        color = CyanElectric
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.v81.labUdpForwardingNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
            }
        }

        // Action Test Buttons Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                if (labState.isRunningTest) {
                    Text(labState.activeTestTitle, style = MaterialTheme.typography.labelMedium, color = CyanElectric)
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { labViewModel.runConnectionTest(context, selectedProxy, activeDns, prefs) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_connection_btn")
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.labTestConnectionBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.runDnsTest(activeDns, prefs) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_dns_btn")
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.labTestDnsBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.runProxyHandshakeTest(selectedProxy, prefs) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_proxy_btn")
                    ) {
                        Text(strings.labTestProxyBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.runTunnelTrafficTest(selectedProxy, activeDns, prefs, telemetry) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_tunnel_btn")
                    ) {
                        Text(strings.labTestTunnelBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.runIpFamilyReachabilityCheck(preferIpv6 = false, prefs = prefs) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_ipv4_btn")
                    ) {
                        Text(strings.v81.labIpv4CheckBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.runIpFamilyReachabilityCheck(preferIpv6 = true, prefs = prefs) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_test_ipv6_btn")
                    ) {
                        Text(strings.v81.labIpv6CheckBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.triggerProtectSelfCheck(context) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_protect_self_check_btn")
                    ) {
                        Text(strings.v81.labProtectSelfCheckBtn)
                    }
                    OutlinedButton(
                        onClick = { labViewModel.recheckSystemState(context, prefs.language) },
                        enabled = !labState.isRunningTest,
                        modifier = Modifier.testTag("lab_recheck_perm_btn")
                    ) {
                        Text(strings.labRecheckPermBtn)
                    }
                    OutlinedButton(
                        onClick = {
                            val report = labViewModel.buildRedactedReport(prefs, telemetry, activeDns, selectedProxy)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("GoatXr Diagnostic Report", report))
                            onShowMessage(strings.labReportCopied)
                        },
                        modifier = Modifier.testTag("lab_copy_report_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.labCopyReportBtn)
                    }
                }
            }
        }

        // Structured Failed / Passed Test Output Card
        if (labState.lastTestSucceeded != null) {
            item {
                val diag = labState.lastDiagnostic
                val border = if (labState.lastTestSucceeded == true) EmeraldSafe else CrimsonAlert
                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .testTag("lab_result_card"),
                    highlightBorder = border
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(labState.lastTestTitle, style = MaterialTheme.typography.titleSmall)
                        StatusBadge(
                            text = if (labState.lastTestSucceeded == true) "PASS" else (diag?.category?.name ?: "FAIL"),
                            color = border
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (diag != null) {
                        Text(
                            text = "${strings.labResultWhatFailed}: ${diag.category.localizedTitle(prefs.language)}\n" +
                                "${diag.category.localizedExplanation(prefs.language, diag.detail, diag.isExitCountryRestriction)}\n\n" +
                                "${strings.labResultLayer}: ${diag.category.localizedLayer(prefs.language)}\n" +
                                "${strings.labResultRetryable}: ${if (diag.category.retryable) strings.labYes else strings.labNo}\n" +
                                "${strings.labResultRecommendedAction}: ${diag.category.localizedRecommendedAction(prefs.language)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text(
                            text = labState.lastTestSummary,
                            style = MonoMetricStyle,
                            color = EmeraldSafe
                        )
                    }
                    if (labState.dnsAttempts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        labState.dnsAttempts.forEach { attempt ->
                            Text(
                                text = "• ${attempt.endpointLabel} (${attempt.mode.localized(strings)}): " +
                                    if (attempt.succeeded) "${attempt.latencyMs} ms OK" else attempt.errorDetail,
                                style = MonoMetricStyle,
                                color = if (attempt.succeeded) EmeraldSafe else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Configurable Transport & Circumvention Settings Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = VioletAura)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.labTuningTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(10.dp))

                Text(
                    text = String.format(strings.labConnectTimeoutLabel, prefs.connectTimeoutMs),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = prefs.connectTimeoutMs.toFloat(),
                    onValueChange = { onSetConnectTimeoutMs(((it / 500f).toInt() * 500).coerceIn(2000, 20000)) },
                    valueRange = 2000f..20000f
                )

                Text(
                    text = String.format(strings.labReadTimeoutLabel, prefs.readTimeoutMs),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = prefs.readTimeoutMs.toFloat(),
                    onValueChange = { onSetReadTimeoutMs(((it / 500f).toInt() * 500).coerceIn(2000, 25000)) },
                    valueRange = 2000f..25000f
                )

                Text(
                    text = String.format(strings.labRetryCountLabel, prefs.retryCount),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { count ->
                        FilterChip(
                            selected = prefs.retryCount == count,
                            onClick = { onSetRetryCount(count) },
                            label = { Text(count.toString()) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = String.format(strings.labRetryDelayLabel, prefs.retryDelayMs),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = prefs.retryDelayMs.toFloat(),
                    onValueChange = { onSetRetryDelayMs(((it / 250f).toInt() * 250).coerceIn(250, 5000)) },
                    valueRange = 250f..5000f
                )

                Spacer(Modifier.height(6.dp))
                Text(strings.labMtuPresetLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionLabDefaults.VALID_MTU_PRESETS.forEach { mtu ->
                        FilterChip(
                            selected = prefs.mtuPreset == mtu,
                            onClick = { onSetMtuPreset(mtu) },
                            label = { Text(mtu.toString()) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(strings.labIpRoutingLabel, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IpRoutingPreference.entries.forEach { pref ->
                        val label = when (pref) {
                            IpRoutingPreference.AUTO -> if (prefs.language == AppLanguage.TR) "Otomatik" else "Auto"
                            IpRoutingPreference.IPV4_ONLY -> if (prefs.language == AppLanguage.TR) "Yalnızca IPv4" else "IPv4 Only"
                            IpRoutingPreference.IPV6_PREFERRED -> if (prefs.language == AppLanguage.TR) "IPv6 Öncelikli" else "IPv6 Preferred"
                        }
                        FilterChip(
                            selected = prefs.ipRoutingPreference == pref,
                            onClick = { onSetIpRoutingPreference(pref) },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.labAutoReconnectLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = prefs.autoReconnect, onCheckedChange = onSetAutoReconnect)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.labDnsFallbackLabel, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Switch(checked = prefs.dnsFallbackChainEnabled, onCheckedChange = onSetDnsFallbackChain)
                }
            }
        }

        // Safe Troubleshooting Guide Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BugReport, contentDescription = null, tint = EmeraldSafe)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.labGuideTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.labGuideBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
