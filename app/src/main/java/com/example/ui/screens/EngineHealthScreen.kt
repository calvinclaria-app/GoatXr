package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ProtocolType
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.vpn.AppLevelProxyClient
import com.example.vpn.AppLevelProxyTestResult
import com.example.vpn.ConnectionEngineMode
import com.example.vpn.EndpointCompatibilityReport
import com.example.vpn.EngineHealthManager
import com.example.vpn.EngineHealthState
import com.example.vpn.NativeCoreManager
import com.example.vpn.NativeCoreStatus
import com.example.vpn.V17AdaptiveConnectionEngine
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EngineHealthScreen(
    initialHost: String = "",
    initialPort: String = "4145",
    initialProtocol: ProtocolType = ProtocolType.SOCKS5,
    onShowMessage: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val healthSnapshot = remember { EngineHealthManager.inspectAll() }
    val nativeCores = remember { NativeCoreManager.registry() }

    var selectedMode by remember { mutableStateOf(ConnectionEngineMode.FULL_DEVICE_VPN) }
    var testHost by remember { mutableStateOf(initialHost) }
    var testPort by remember { mutableStateOf(initialPort) }
    var testProtocol by remember { mutableStateOf(initialProtocol) }
    var testUsername by remember { mutableStateOf("") }
    var testPassword by remember { mutableStateOf("") }
    var isTestingEndpoint by remember { mutableStateOf(false) }
    var endpointReport by remember { mutableStateOf<EndpointCompatibilityReport?>(null) }

    var isTestingAppProxy by remember { mutableStateOf(false) }
    var appProxyResult by remember { mutableStateOf<AppLevelProxyTestResult?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Root cause & overall summary
        item {
            val overallColor = when (healthSnapshot.overallState) {
                EngineHealthState.ENGINE_READY -> EmeraldSafe
                EngineHealthState.PARTIAL_READY, EngineHealthState.ENGINE_MISSING -> AmberWarn
                EngineHealthState.ENGINE_INITIALIZING -> CyanElectric
                EngineHealthState.ENGINE_FAILED, EngineHealthState.ENGINE_UNSUPPORTED -> CrimsonAlert
            }
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = overallColor.copy(alpha = 0.6f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = overallColor
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Çekirdek Sağlığı & ABI Raporu",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadge(
                        text = healthSnapshot.overallState.badgeText,
                        color = overallColor
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = healthSnapshot.coreNotFoundRootCauseTr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Geçerli NDK ABI: ${healthSnapshot.deviceAbis.ifEmpty { listOf("bilinmiyor") }.joinToString(", ")}",
                    style = MonoMetricStyle,
                    color = CyanElectric
                )
            }
        }

        // V24/V25 Per-Protocol Readiness Matrix
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Protokol Hazırlık Matrisi", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                healthSnapshot.protocolMatrix.forEach { row ->
                    val badgeColor = when (row.statusBadge) {
                        "TUN READY" -> EmeraldSafe
                        "TCP BRIDGE" -> CyanElectric
                        "CORE_MISSING" -> AmberWarn
                        else -> CrimsonAlert
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${row.protocol.displayName} → ${row.selectedEngineName}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "Kurulu=${if (row.installed) "E" else "H"} • ABI=${if (row.abiCompatible) "OK" else "X"} • " +
                                    "TCP=${if (row.tcpSupported) "E" else "H"} • UDP=${if (row.udpSupported) "E" else "H"} • " +
                                    "DNS=${if (row.dnsSupported) "E" else "H"} • TUN=${if (row.fullDeviceTun) "E" else "H"}",
                                style = MonoMetricStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        StatusBadge(text = row.statusBadge, color = badgeColor)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        // V18 Native Core Manager & GOAT AUTO ENGINE Registry
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("GOAT AUTO ENGINE • Yerel Çekirdek Kayıt Defteri", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                nativeCores.forEach { core ->
                    val statusColor = when (core.status) {
                        NativeCoreStatus.CORE_READY -> EmeraldSafe
                        NativeCoreStatus.CORE_MISSING -> AmberWarn
                        else -> CrimsonAlert
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${core.displayName} (${core.version})",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = "${core.detailTr} • Lisans: ${core.licenseName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(text = core.status.labelTr, color = statusColor)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        // Mode A vs Mode B explicit selector
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text("Bağlantı Motoru Modları", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ConnectionEngineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            label = { Text(mode.labelTr) },
                            modifier = Modifier.testTag("engine_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = selectedMode.noticeTr,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selectedMode == ConnectionEngineMode.APP_LEVEL_PROXY) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Controlled Endpoint Compatibility Test (declared protocol only)
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = CyanElectric)
                    Spacer(Modifier.width(8.dp))
                    Text("Uç Nokta Uyumluluk Testi", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Yalnızca girilen adres, port ve bildirilen protokol test edilir. Port taraması yapılmaz; açık port çalışan VPN kanıtı değildir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = testHost,
                    onValueChange = { testHost = it },
                    label = { Text("IP veya Alan Adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("compat_host_input")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = testPort,
                    onValueChange = { testPort = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port (1–65535)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("compat_port_input")
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP, ProtocolType.HTTPS).forEach { p ->
                        FilterChip(
                            selected = testProtocol == p,
                            onClick = { testProtocol = p },
                            label = { Text(p.displayName) },
                            modifier = Modifier.testTag("compat_proto_${p.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = testUsername,
                        onValueChange = { testUsername = it },
                        label = { Text("Kullanıcı (ops.)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = testPassword,
                        onValueChange = { testPassword = it },
                        label = { Text("Parola (ops.)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        enabled = !isTestingEndpoint,
                        onClick = {
                            val portNum = testPort.toIntOrNull() ?: 0
                            if (testHost.isBlank() || portNum !in 1..65535) {
                                onShowMessage("Geçerli adres ve port (1–65535) girin.")
                                return@Button
                            }
                            isTestingEndpoint = true
                            scope.launch {
                                endpointReport = V17AdaptiveConnectionEngine.runEndpointCompatibilityTest(
                                    hostRaw = testHost,
                                    port = portNum,
                                    protocol = testProtocol,
                                    username = testUsername,
                                    password = testPassword,
                                    engineSnapshot = healthSnapshot
                                )
                                isTestingEndpoint = false
                            }
                        },
                        modifier = Modifier.testTag("compat_run_test_button")
                    ) {
                        if (isTestingEndpoint) {
                            CircularProgressIndicator(strokeWidth = 2.dp)
                        } else {
                            Text("Uyumluluk Testini Çalıştır")
                        }
                    }

                    OutlinedButton(
                        enabled = !isTestingAppProxy,
                        onClick = {
                            val portNum = testPort.toIntOrNull() ?: 0
                            if (testHost.isBlank() || portNum !in 1..65535) {
                                onShowMessage("Geçerli adres ve port (1–65535) girin.")
                                return@OutlinedButton
                            }
                            isTestingAppProxy = true
                            scope.launch {
                                appProxyResult = AppLevelProxyClient.testHttpsRequestViaProxy(
                                    host = testHost,
                                    port = portNum,
                                    protocol = testProtocol
                                )
                                isTestingAppProxy = false
                            }
                        },
                        modifier = Modifier.testTag("app_proxy_test_button")
                    ) {
                        Text(if (isTestingAppProxy) "Deneniyor..." else "Uygulama İçi Proxy Testi")
                    }
                }

                endpointReport?.let { rep ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "PROXY UÇ NOKTA TANILAMASI",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = CyanElectric
                    )
                    Spacer(Modifier.height(4.dp))
                    CompatCheckRow("Adres Ayrıştırıldı", rep.addressValid)
                    CompatCheckRow("DNS Çözümlendi", rep.dnsResolved)
                    CompatCheckRow("TCP Ulaşılabilir${rep.tcpLatencyMs?.let { " ($it ms)" } ?: ""}", rep.tcpReachable)
                    CompatCheckRow("Protokol El Sıkışması", rep.protocolRecognized)
                    CompatCheckRow("Kimlik Doğrulama", rep.authAccepted)
                    CompatCheckRow("Tam TUN Motoru Yüklü", rep.tunnelSupported)
                    CompatCheckRow("Rotalar / Uçtan Uca Tünel", rep.tunnelEstablished)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = rep.detailTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (rep.errorCode != null) AmberWarn else EmeraldSafe
                    )
                }

                appProxyResult?.let { res ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = res.summaryTr,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (res.success) EmeraldSafe else CrimsonAlert
                    )
                    Text(
                        text = res.limitationNoticeTr,
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberWarn
                    )
                }
            }
        }

        // Individual Engine Health Cards
        items(healthSnapshot.reports, key = { it.engineId }) { r ->
            val color = when (r.healthState) {
                EngineHealthState.ENGINE_READY -> EmeraldSafe
                EngineHealthState.PARTIAL_READY, EngineHealthState.ENGINE_MISSING -> AmberWarn
                EngineHealthState.ENGINE_INITIALIZING -> CyanElectric
                EngineHealthState.ENGINE_FAILED, EngineHealthState.ENGINE_UNSUPPORTED -> CrimsonAlert
            }
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(r.engineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        Text(
                            text = "Sürüm: ${r.version} • TUN: ${if (r.tunCapable) "Var" else "Yok"} • TCP: ${if (r.tcpSupported) "Var" else "Yok"} • UDP: ${if (r.udpSupported) "Var" else "Yok"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusBadge(text = r.healthState.badgeText, color = color)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = r.startupResult,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Protocol Compatibility Matrix
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Protokol Uyumluluk Matrisi", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                V17AdaptiveConnectionEngine.protocolCompatibilityMatrix.forEach { rule ->
                    Text(
                        text = "• ${rule.label}: TCP=${if (rule.tcpSupported) "Var" else "Yok"} | UDP=${rule.udpSupportedNote} | Yerel Çekirdek=${if (rule.requiresNativeEngine) "Gerekli" else "Opsiyonel"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

@Composable
private fun CompatCheckRow(label: String, passed: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall)
        Icon(
            imageVector = if (passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = if (passed) "OK" else "Failed",
            tint = if (passed) EmeraldSafe else CrimsonAlert
        )
    }
}
