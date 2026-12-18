package com.example.ui.viewmodel

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ConnectionDiagnostic
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionErrorClassifier
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.DnsMode
import com.example.data.model.ProtocolType
import com.example.data.remote.IpCheckService
import com.example.data.remote.ProxyTester
import com.example.i18n.AppLanguage
import com.example.vpn.DnsCircumventionResolver
import com.example.vpn.DnsResolutionAttempt
import com.example.vpn.GoatXrVpnService
import com.example.vpn.TunEngineAdapter
import com.example.vpn.VpnDiagnosticSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

data class ConnectionLabUiState(
    val isRunningTest: Boolean = false,
    val activeTestTitle: String = "",
    val lastTestTitle: String = "",
    val lastTestSucceeded: Boolean? = null,
    val lastTestSummary: String = "",
    val lastDiagnostic: ConnectionDiagnostic? = null,
    val dnsAttempts: List<DnsResolutionAttempt> = emptyList(),
    val diagnosticLog: List<String> = emptyList(),
    val physicalNetworkLabel: String = "Unknown",
    val vpnPermissionGranted: Boolean = false
)

class ConnectionLabViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ConnectionLabUiState())
    val uiState: StateFlow<ConnectionLabUiState> = _uiState.asStateFlow()

    val vpnDiagnosticState: StateFlow<VpnDiagnosticSnapshot> = GoatXrVpnService.diagnosticState
    val protectSelfCheckResult: StateFlow<String?> = GoatXrVpnService.selfCheckResult

    fun triggerProtectSelfCheck(context: Context) {
        GoatXrVpnService.runProtectSelfCheck(context)
        appendLog("Requested VpnService.protect() socket FD self-check")
    }

    fun runIpFamilyReachabilityCheck(preferIpv6: Boolean, prefs: UserPreferencesSnapshot) {
        viewModelScope.launch {
            val label = if (preferIpv6) "IPv6 Reachability" else "IPv4 Reachability"
            _uiState.value = _uiState.value.copy(isRunningTest = true, activeTestTitle = label)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val targetIp = if (preferIpv6) "2606:4700:4700::1111" else "1.1.1.1"
                    val addr = InetAddress.getByName(targetIp)
                    val correctFamily = if (preferIpv6) addr is Inet6Address else addr is Inet4Address
                    if (!correctFamily) error("Unexpected IP family returned for $targetIp")
                    val start = System.currentTimeMillis()
                    Socket().use { sock ->
                        sock.connect(InetSocketAddress(addr, 443), prefs.connectTimeoutMs.coerceIn(2000, 15000))
                    }
                    val ms = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    "$targetIp:443 reachable in ${ms} ms"
                }
            }
            result.onSuccess { summary ->
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = label,
                    lastTestSucceeded = true,
                    lastTestSummary = summary,
                    lastDiagnostic = null
                )
                appendLog("$label PASS: $summary")
            }.onFailure { err ->
                val diag = ConnectionErrorClassifier.classify(
                    throwable = err,
                    isIpRoutingIssue = preferIpv6,
                    detail = err.localizedMessage ?: "$label failed"
                )
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = label,
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("$label FAIL [${diag.category.v8DiagnosticCode}]: ${diag.detail}")
            }
        }
    }

    fun recheckSystemState(context: Context, language: AppLanguage) {
        val permGranted = runCatching { VpnService.prepare(context) == null }.getOrDefault(false)
        val netLabel = describePhysicalNetwork(context, language)
        _uiState.value = _uiState.value.copy(
            physicalNetworkLabel = netLabel,
            vpnPermissionGranted = permGranted
        )
        appendLog("System check: network=$netLabel, vpnPermission=${if (permGranted) "GRANTED" else "NEEDS_APPROVAL"}")
    }

    fun runDnsTest(activeDns: DnsConfigurationEntity?, prefs: UserPreferencesSnapshot) {
        val primaryIp = activeDns?.primaryDns?.ifBlank { "1.1.1.1" } ?: "1.1.1.1"
        val secondaryIp = activeDns?.secondaryDns.orEmpty()
        val mode = enumValues<DnsMode>().firstOrNull { it.name == activeDns?.dnsMode } ?: DnsMode.STANDARD_DNS
        val dohUrl = activeDns?.dohUrl.orEmpty()

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isRunningTest = true,
                activeTestTitle = "DNS (DoH/DoT/UDP)"
            )
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val wire = DnsCircumventionResolver.buildDnsQueryPacket("example.com", recordType = 1)
                    val chain = DnsCircumventionResolver.buildResolutionChain(
                        primaryDnsIp = primaryIp,
                        secondaryDnsIp = secondaryIp,
                        preferredMode = mode,
                        dohUrl = dohUrl,
                        fallbackChainEnabled = prefs.dnsFallbackChainEnabled
                    )
                    DnsCircumventionResolver.resolveWireQuery(
                        dnsPayload = wire,
                        chain = chain,
                        connectTimeoutMs = prefs.connectTimeoutMs,
                        readTimeoutMs = prefs.readTimeoutMs
                    )
                }
            }
            result.onSuccess { res ->
                val answers = DnsCircumventionResolver.extractAnswerCount(res.rawResponse)
                val rcode = DnsCircumventionResolver.extractResponseCode(res.rawResponse)
                val summary = "${res.resolvedEndpoint.label} • ${res.latencyMs} ms • rcode=$rcode • answers=$answers"
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "DNS Test",
                    lastTestSucceeded = true,
                    lastTestSummary = summary,
                    lastDiagnostic = null,
                    dnsAttempts = res.attempts
                )
                appendLog("DNS PASS: $summary")
            }.onFailure { err ->
                val diag = ConnectionErrorClassifier.classify(
                    throwable = err,
                    detail = err.localizedMessage.orEmpty()
                ).let { d ->
                    if (d.category == ConnectionErrorCategory.UNKNOWN) {
                        d.copy(category = ConnectionErrorCategory.DNS_RESOLUTION_FAILURE)
                    } else d
                }
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "DNS Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag,
                    dnsAttempts = emptyList()
                )
                appendLog("DNS FAIL [${diag.category.name}]: ${diag.detail}")
            }
        }
    }

    fun runProxyHandshakeTest(selectedProxy: ProxyProfileEntity?, prefs: UserPreferencesSnapshot) {
        viewModelScope.launch {
            if (selectedProxy == null) {
                val diag = ConnectionErrorClassifier.classify(isInvalidConfig = true, detail = "No proxy profile selected")
                _uiState.value = _uiState.value.copy(
                    lastTestTitle = "Proxy Handshake",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(isRunningTest = true, activeTestTitle = "Proxy Handshake")
            val probe = ProxyTester.testProxy(
                profile = selectedProxy,
                socketProtector = null,
                connectTimeoutMs = prefs.connectTimeoutMs,
                readTimeoutMs = prefs.readTimeoutMs,
                retryCount = prefs.retryCount,
                retryDelayMs = prefs.retryDelayMs
            )
            if (probe.errorCategory == null) {
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Proxy Handshake",
                    lastTestSucceeded = true,
                    lastTestSummary = probe.detail,
                    lastDiagnostic = null
                )
                appendLog("PROXY PASS (${selectedProxy.protocol} ${selectedProxy.host}:${selectedProxy.port}): ${probe.detail}")
            } else {
                val diag = ConnectionDiagnostic(probe.errorCategory, DiagnosticRedactor.redact(probe.detail))
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Proxy Handshake",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("PROXY FAIL [${diag.category.name}]: ${diag.detail}")
            }
        }
    }

    fun runConnectionTest(
        context: Context,
        selectedProxy: ProxyProfileEntity?,
        activeDns: DnsConfigurationEntity?,
        prefs: UserPreferencesSnapshot
    ) {
        viewModelScope.launch {
            recheckSystemState(context, prefs.language)
            _uiState.value = _uiState.value.copy(isRunningTest = true, activeTestTitle = "Full Connection Diagnostic")

            if (!hasInternet(context)) {
                val diag = ConnectionDiagnostic(ConnectionErrorCategory.NETWORK_UNAVAILABLE, "No active Wi-Fi/mobile capability")
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Connection Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("CONN FAIL [NETWORK_UNAVAILABLE]")
                return@launch
            }

            if (VpnService.prepare(context) != null) {
                val diag = ConnectionDiagnostic(ConnectionErrorCategory.VPN_PERMISSION_DENIED, "VpnService.prepare() requires system approval")
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Connection Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("CONN FAIL [VPN_PERMISSION_DENIED]")
                return@launch
            }

            if (selectedProxy == null) {
                val diag = ConnectionDiagnostic(ConnectionErrorCategory.INVALID_PROXY_CONFIG, "Select an active proxy profile first")
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Connection Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                return@launch
            }

            val probe = ProxyTester.testProxy(
                profile = selectedProxy,
                connectTimeoutMs = prefs.connectTimeoutMs,
                readTimeoutMs = prefs.readTimeoutMs,
                retryCount = prefs.retryCount,
                retryDelayMs = prefs.retryDelayMs
            )
            if (probe.errorCategory != null) {
                val diag = ConnectionDiagnostic(probe.errorCategory, DiagnosticRedactor.redact(probe.detail))
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Connection Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("CONN FAIL [${diag.category.name}]: ${diag.detail}")
                return@launch
            }

            val proto = enumValues<ProtocolType>().firstOrNull { it.name == selectedProxy.protocol } ?: ProtocolType.SOCKS5
            val cap = TunEngineAdapter.inspectCapability(proto, Build.VERSION.SDK_INT)
            val dnsName = activeDns?.name ?: "Cloudflare"
            val summary = "${probe.detail} • DNS: $dnsName • ${cap.honestStatusMessage(prefs.language)}"
            val isEngineMissing = !cap.isNativeEngineInstalled && !cap.supportsScopedHttpProxy
            val diag = if (isEngineMissing) {
                ConnectionDiagnostic(ConnectionErrorCategory.UNSUPPORTED_PROTOCOL, cap.honestStatusMessage(prefs.language))
            } else null

            _uiState.value = _uiState.value.copy(
                isRunningTest = false,
                lastTestTitle = "Connection Test",
                lastTestSucceeded = !isEngineMissing,
                lastTestSummary = summary,
                lastDiagnostic = diag
            )
            appendLog(if (isEngineMissing) "CONN WARN [UNSUPPORTED_PROTOCOL]: $summary" else "CONN PASS: $summary")
        }
    }

    fun runTunnelTrafficTest(
        selectedProxy: ProxyProfileEntity?,
        activeDns: DnsConfigurationEntity?,
        prefs: UserPreferencesSnapshot,
        telemetry: ConnectionTelemetry
    ) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRunningTest = true, activeTestTitle = "Tunnel Traffic & Leak Check")
            if (telemetry.state != ConnectionState.CONNECTED || selectedProxy == null) {
                val diag = ConnectionDiagnostic(
                    category = ConnectionErrorCategory.TUN_INTERFACE_FAILURE,
                    detail = if (prefs.language == AppLanguage.TR) {
                        "Aktif bağlı HTTP/HTTPS VPN tüneli yok. Önce bağlanın, ardından tünel trafiğini test edin."
                    } else {
                        "No active CONNECTED HTTP/HTTPS VPN tunnel. Connect first to verify live tunnel traffic and leaks."
                    }
                )
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Tunnel Traffic Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("TUNNEL TEST SKIPPED: tunnel not connected")
                return@launch
            }

            val exitRes = IpCheckService.fetchExitIpViaProxy(
                proxy = selectedProxy,
                connectTimeoutMs = prefs.connectTimeoutMs,
                readTimeoutMs = prefs.readTimeoutMs
            )
            val dnsWire = DnsCircumventionResolver.buildDnsQueryPacket("cloudflare.com", 1)
            val dnsChain = DnsCircumventionResolver.buildResolutionChain(
                primaryDnsIp = activeDns?.primaryDns ?: "1.1.1.1",
                secondaryDnsIp = activeDns?.secondaryDns.orEmpty(),
                preferredMode = enumValues<DnsMode>().firstOrNull { it.name == activeDns?.dnsMode } ?: DnsMode.STANDARD_DNS,
                dohUrl = activeDns?.dohUrl.orEmpty(),
                fallbackChainEnabled = prefs.dnsFallbackChainEnabled
            )
            val dnsCheck = withContext(Dispatchers.IO) {
                runCatching {
                    DnsCircumventionResolver.resolveWireQuery(
                        dnsPayload = dnsWire,
                        chain = dnsChain,
                        connectTimeoutMs = prefs.connectTimeoutMs,
                        readTimeoutMs = prefs.readTimeoutMs
                    )
                }
            }

            val exit = exitRes.getOrNull()
            val dnsOk = dnsCheck.getOrNull()
            if (exit != null && dnsOk != null) {
                val summary = "Exit IP=${exit.ip} (${exit.countryCode}) • DNS=${dnsOk.resolvedEndpoint.label} (${dnsOk.latencyMs} ms) • LeakGuard=${prefs.dnsLeakProtection}"
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Tunnel Traffic Test",
                    lastTestSucceeded = true,
                    lastTestSummary = summary,
                    lastDiagnostic = null,
                    dnsAttempts = dnsOk.attempts
                )
                appendLog("TUNNEL PASS: $summary")
            } else {
                val err = exitRes.exceptionOrNull() ?: dnsCheck.exceptionOrNull()
                val diag = ConnectionErrorClassifier.classify(throwable = err, detail = err?.localizedMessage.orEmpty())
                _uiState.value = _uiState.value.copy(
                    isRunningTest = false,
                    lastTestTitle = "Tunnel Traffic Test",
                    lastTestSucceeded = false,
                    lastTestSummary = diag.detail,
                    lastDiagnostic = diag
                )
                appendLog("TUNNEL FAIL [${diag.category.name}]: ${diag.detail}")
            }
        }
    }

    fun buildRedactedReport(
        prefs: UserPreferencesSnapshot,
        telemetry: ConnectionTelemetry,
        activeDns: DnsConfigurationEntity?,
        selectedProxy: ProxyProfileEntity?
    ): String {
        val state = _uiState.value
        val snap = vpnDiagnosticState.value
        val raw = buildString {
            appendLine("=== GoatXr Diagnostic Report (Redacted) ===")
            appendLine("App: ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}), Android API ${Build.VERSION.SDK_INT}")
            appendLine("Physical Network: ${state.physicalNetworkLabel}")
            appendLine("VPN Permission: ${if (state.vpnPermissionGranted) "GRANTED" else "NOT_GRANTED"}")
            appendLine("Service Lifecycle: ${snap.lifecycleState.name} • TUN Active: ${snap.tunActive}")
            appendLine("Engine: ${snap.activeEngine} v${snap.activeEngineVersion}")
            appendLine("Tunnel State: ${telemetry.state.name} • ExitIPVerified: ${telemetry.exitIpVerified}")
            appendLine("Selected Profile: ${selectedProxy?.protocol ?: "NONE"} ${selectedProxy?.host ?: "-"}:${selectedProxy?.port ?: 0}")
            appendLine("Active DNS: ${activeDns?.name ?: "Default"} (${activeDns?.dnsMode ?: "STANDARD_DNS"}, ${activeDns?.primaryDns ?: "1.1.1.1"})")
            appendLine("Tuning: connectTimeout=${prefs.connectTimeoutMs}ms, readTimeout=${prefs.readTimeoutMs}ms, retries=${prefs.retryCount}, backoff=${prefs.retryDelayMs}ms")
            appendLine("MTU=${prefs.mtuPreset}, IP=${prefs.ipRoutingPreference.name}, AutoReconnect=${prefs.autoReconnect}, DnsFallback=${prefs.dnsFallbackChainEnabled}, LeakGuard=${prefs.dnsLeakProtection}")
            appendLine("Last VPN Error: ${snap.lastErrorCategory?.name ?: "NONE"} (${snap.lastErrorCode}) @ ${snap.lastErrorAtMs ?: 0L}")
            snap.lastProtectFailureContext?.let {
                appendLine("Protect Failure Context: ${it.toRedactedSummary()}")
            }
            if (snap.selfCheckSummary.isNotBlank()) {
                appendLine("Protect Self-Check: ${snap.selfCheckSummary}")
            }
            appendLine("Last Diagnostic: ${state.lastDiagnostic?.category?.name ?: "NONE"} | ${state.lastTestSummary}")
            appendLine("--- Recent Events ---")
            state.diagnosticLog.takeLast(20).forEach { appendLine(it) }
        }
        return DiagnosticRedactor.redact(raw)
    }

    private fun appendLog(entry: String) {
        val safe = DiagnosticRedactor.redact(entry)
        _uiState.value = _uiState.value.copy(
            diagnosticLog = (_uiState.value.diagnosticLog + safe).takeLast(40)
        )
    }

    private fun hasInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun describePhysicalNetwork(context: Context, language: AppLanguage): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return if (language == AppLanguage.TR) "Bilinmiyor" else "Unknown"
        val net = cm.activeNetwork
            ?: return if (language == AppLanguage.TR) "Çevrimdışı (Ağ yok)" else "Offline (No active network)"
        val caps = cm.getNetworkCapabilities(net)
            ?: return if (language == AppLanguage.TR) "Bilinmiyor" else "Unknown"
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> if (language == AppLanguage.TR) "Mobil Veri" else "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> if (language == AppLanguage.TR) "Diğer" else "Other"
        }
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        return "$transport (${if (validated) "Validated" else "Unvalidated"})"
    }
}
