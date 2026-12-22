package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.ProxyInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.ConnectionLabDefaults
import com.example.data.local.GoatXrDatabase
import com.example.data.local.IpRoutingPreference
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppRoutingMode
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionErrorClassifier
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DnsMode
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtectFailureContext
import com.example.data.model.ProtocolType
import com.example.data.model.ServerSourceType
import com.example.data.model.SocketProtectionException
import com.example.data.model.VerificationStatus
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.IpCheckService
import com.example.data.remote.ProxyTester
import com.example.data.repository.HallOfFameRepository
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStrings
import com.example.i18n.GoatStringsRegistry
import com.example.util.DevicePackageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

enum class VpnServiceLifecycleState {
    IDLE,
    CREATED,
    CONNECTING,
    TUN_ESTABLISHED,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    REVOKED,
    DESTROYED
}

data class VpnDiagnosticSnapshot(
    val lifecycleState: VpnServiceLifecycleState = VpnServiceLifecycleState.IDLE,
    val tunActive: Boolean = false,
    val activeEngine: String = "SCOPED_HTTP_PROXY_PLUS_PROTECTED_DNS",
    val activeEngineVersion: String = BuildConfig.VERSION_NAME,
    val proxyProtocol: String = "",
    val proxyHostPortRedacted: String = "",
    val exitIpVerified: Boolean = false,
    val lastErrorCategory: ConnectionErrorCategory? = null,
    val lastErrorCode: String = "",
    val lastErrorAtMs: Long? = null,
    val lastSuccessfulProtectAtMs: Long? = null,
    val lastProtectFailureContext: ProtectFailureContext? = null,
    val selfCheckSummary: String = ""
)

/**
 * Pure helper rules for GoatXr VPN engine capabilities, DNS literal validation, MTU checks, and IP routing.
 */
object VpnEngineCapabilities {
    private val ipv4Regex = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")

    fun supportsSystemTunRelay(protocol: ProtocolType, sdkInt: Int): Boolean {
        return (protocol == ProtocolType.HTTP || protocol == ProtocolType.HTTPS) &&
            sdkInt >= Build.VERSION_CODES.Q
    }

    fun isValidDnsIpLiteral(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return false
        if (ipv4Regex.matches(trimmed)) return true
        if (!trimmed.contains(':')) return false
        return runCatching { InetAddress.getByName(trimmed) is Inet6Address }.getOrDefault(false)
    }

    fun isIpv6Literal(raw: String): Boolean {
        val trimmed = raw.trim()
        return trimmed.contains(':') &&
            runCatching { InetAddress.getByName(trimmed) is Inet6Address }.getOrDefault(false)
    }

    fun isValidMtuPreset(mtu: Int): Boolean = mtu in ConnectionLabDefaults.VALID_MTU_PRESETS
}

/**
 * Android VpnService managing TUN establishment, DNS UDP/53 protected relay, HTTP/HTTPS ProxyInfo routing (Android Q+),
 * strict single-mode per-app routing, fail-fast socket protection (TUN established before upstream protected connect),
 * verified session tracking for Hall of Fame, and honest "Connected — exit IP not verified" fallback when the
 * tunnel & handshake succeed but external IP-echo lookup fails.
 */
class GoatXrVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()
    private val connectionGeneration = AtomicLong(0L)

    @Volatile
    private var lifecycleState: VpnServiceLifecycleState = VpnServiceLifecycleState.IDLE
    private var tunInterface: ParcelFileDescriptor? = null
    private var packetProcessor: TunPacketProcessor? = null
    private var socksBridge: LocalSocksHttpBridge? = null
    private var lastMeasuredLatencyMs: Int? = null
    private var monitorJob: Job? = null
    private var heartbeatJob: Job? = null
    private var connectJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeProfileId: String? = null
    private var activeKind: String = "PROXY"
    private var sessionStartMs: Long = 0L
    private var activeSessionToken: String? = null
    private var cachedStrings: GoatStrings = GoatStringsRegistry.resolve(AppLanguage.TR)
    private val activeUpstreamSockets = Collections.synchronizedSet(mutableSetOf<Socket>())

    override fun onCreate() {
        super.onCreate()
        lifecycleState = VpnServiceLifecycleState.CREATED
        updateDiagnosticSnapshot()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PROTECT_SELF_CHECK -> {
                serviceScope.launch {
                    val result = runSocketProtectSelfCheck()
                    _selfCheckResult.value = result
                    updateDiagnosticSnapshot(selfCheckSummary = result)
                    if (_telemetryState.value.state == ConnectionState.DISCONNECTED && tunInterface == null) {
                        stopSelf()
                    }
                }
            }
            ACTION_DISCONNECT -> {
                val gen = connectionGeneration.incrementAndGet()
                connectJob?.cancel()
                serviceScope.launch {
                    val strings = resolveCurrentStrings()
                    if (gen == connectionGeneration.get()) {
                        disconnectGracefully(strings.stateDisconnected, strings)
                    }
                }
            }
            ACTION_REBUILD_ROUTING -> {
                val id = activeProfileId
                if (id != null && _telemetryState.value.state == ConnectionState.CONNECTED) {
                    val gen = connectionGeneration.incrementAndGet()
                    connectJob?.cancel()
                    connectJob = serviceScope.launch {
                        establishAndVerifyTunnel(id, activeKind, isReconnect = true, generation = gen)
                    }
                }
            }
            ACTION_CONNECT -> {
                val profileId = intent.getStringExtra(EXTRA_PROFILE_ID)
                val kind = intent.getStringExtra(EXTRA_PROFILE_KIND) ?: "PROXY"
                val gen = connectionGeneration.incrementAndGet()
                connectJob?.cancel()
                if (profileId.isNullOrBlank()) {
                    serviceScope.launch {
                        val strings = resolveCurrentStrings()
                        emitError(
                            profileId = null,
                            profileName = strings.noServerSelected,
                            protocol = null,
                            host = "",
                            port = 0,
                            category = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                            language = AppLanguage.fromCode(strings.languageCode) ?: AppLanguage.TR,
                            detail = strings.msgSelectProfileFirst
                        )
                        stopSelf()
                    }
                } else {
                    lifecycleState = VpnServiceLifecycleState.CONNECTING
                    updateDiagnosticSnapshot()
                    runCatching {
                        startForeground(NOTIFICATION_ID, buildNotification(cachedStrings.vpnNotifConnecting, cachedStrings))
                    }.onFailure { err ->
                        serviceScope.launch {
                            val strings = resolveCurrentStrings()
                            emitError(
                                profileId = profileId,
                                profileName = strings.noServerSelected,
                                protocol = null,
                                host = "",
                                port = 0,
                                category = ConnectionErrorCategory.VPN_SERVICE_STARTUP_FAILURE,
                                language = AppLanguage.fromCode(strings.languageCode) ?: AppLanguage.TR,
                                detail = err.localizedMessage.orEmpty()
                            )
                            stopSelf()
                        }
                        return START_NOT_STICKY
                    }
                    connectJob = serviceScope.launch {
                        establishAndVerifyTunnel(profileId, kind, isReconnect = false, generation = gen)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun resolveCurrentStrings(): GoatStrings {
        val prefs = runCatching { PreferencesRepository(applicationContext).preferencesFlow.first() }.getOrNull()
        val resolved = GoatStringsRegistry.resolve(prefs?.language ?: AppLanguage.TR)
        cachedStrings = resolved
        return resolved
    }

    /**
     * P0 Fix: Guarantees TCP FD allocation BEFORE calling VpnService.protect(socket), never protects
     * an already-connected socket, refuses protection when TUN/lifecycle is invalid, and records
     * structured diagnostic context on false without ever falling back to unprotected traffic.
     */
    private fun protectTracked(socket: Socket, stage: String): Boolean {
        val preparePending = prepare(applicationContext) != null
        val tunOk = tunInterface != null
        if (lifecycleState == VpnServiceLifecycleState.REVOKED ||
            lifecycleState == VpnServiceLifecycleState.DESTROYED ||
            socket.isClosed ||
            !tunOk ||
            preparePending
        ) {
            val ctx = ProtectFailureContext(
                stage = stage,
                apiLevel = Build.VERSION.SDK_INT,
                serviceLifecycleState = lifecycleState.name,
                preparePending = preparePending,
                tunEstablished = tunOk,
                fdAllocated = false,
                socketConnectedBeforeProtect = socket.isConnected,
                socketClosed = socket.isClosed
            )
            _diagnosticState.value = _diagnosticState.value.copy(
                lastProtectFailureContext = ctx,
                lastErrorCategory = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE,
                lastErrorCode = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE.v8DiagnosticCode,
                lastErrorAtMs = System.currentTimeMillis()
            )
            runCatching { socket.close() }
            return false
        }

        val fdAllocated = runCatching {
            SocketFdInitializer.ensureTcpFd(socket, 5000)
        }.getOrDefault(false)

        if (!fdAllocated || socket.isConnected) {
            val ctx = ProtectFailureContext(
                stage = stage,
                apiLevel = Build.VERSION.SDK_INT,
                serviceLifecycleState = lifecycleState.name,
                preparePending = false,
                tunEstablished = true,
                fdAllocated = fdAllocated,
                socketConnectedBeforeProtect = socket.isConnected,
                socketClosed = socket.isClosed
            )
            _diagnosticState.value = _diagnosticState.value.copy(lastProtectFailureContext = ctx)
            runCatching { socket.close() }
            return false
        }

        val protected = runCatching { protect(socket) }.getOrDefault(false)
        if (!protected) {
            val ctx = ProtectFailureContext(
                stage = stage,
                apiLevel = Build.VERSION.SDK_INT,
                serviceLifecycleState = lifecycleState.name,
                preparePending = prepare(applicationContext) != null,
                tunEstablished = tunInterface != null,
                fdAllocated = true,
                socketConnectedBeforeProtect = socket.isConnected,
                socketClosed = socket.isClosed
            )
            _diagnosticState.value = _diagnosticState.value.copy(
                lastProtectFailureContext = ctx,
                lastErrorCategory = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE,
                lastErrorCode = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE.v8DiagnosticCode,
                lastErrorAtMs = System.currentTimeMillis()
            )
            runCatching { socket.close() }
            return false
        }

        activeUpstreamSockets.add(socket)
        _diagnosticState.value = _diagnosticState.value.copy(
            lastSuccessfulProtectAtMs = System.currentTimeMillis()
        )
        return true
    }

    private fun runSocketProtectSelfCheck(): String {
        val preparePending = prepare(applicationContext) != null
        val tunActive = tunInterface != null
        val socket = Socket()
        return try {
            val fdReady = runCatching { SocketFdInitializer.ensureTcpFd(socket, 1500) }.getOrDefault(false)
            val protected = if (fdReady && !preparePending) {
                runCatching { protect(socket) }.getOrDefault(false)
            } else {
                false
            }
            "selfCheck(api=${Build.VERSION.SDK_INT}, lifecycle=${lifecycleState.name}, " +
                "preparePending=$preparePending, tunActive=$tunActive, fdReady=$fdReady, " +
                "connectedBeforeProtect=${socket.isConnected}, protect=$protected)"
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun establishAndVerifyTunnel(
        profileId: String,
        kind: String,
        isReconnect: Boolean,
        generation: Long
    ) {
        finishActiveVerifiedSession("REPLACED")
        activeProfileId = profileId
        activeKind = kind
        lifecycleState = if (isReconnect) VpnServiceLifecycleState.RECONNECTING else VpnServiceLifecycleState.CONNECTING

        val db = GoatXrDatabase.getInstance(applicationContext)
        val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()
        val lang = prefs.language
        val strings = GoatStringsRegistry.resolve(lang)
        cachedStrings = strings

        if (!coroutineContext.isActive || generation != connectionGeneration.get()) return

        if (!hasInternetConnectivity()) {
            emitError(
                profileId = profileId,
                profileName = strings.noServerSelected,
                protocol = null,
                host = "",
                port = 0,
                category = ConnectionErrorCategory.NETWORK_UNAVAILABLE,
                language = lang
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        if (prepare(applicationContext) != null) {
            emitError(
                profileId = profileId,
                profileName = strings.noServerSelected,
                protocol = null,
                host = "",
                port = 0,
                category = ConnectionErrorCategory.VPN_PERMISSION_DENIED,
                language = lang,
                detail = strings.msgVpnPermDenied
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        if (kind == "VPN") {
            val vpn = db.vpnProfileDao().getById(profileId)
            val proto = enumValues<ProtocolType>().firstOrNull { it.name == vpn?.protocol }
            val detail = when {
                vpn == null -> strings.msgSelectProfileFirst
                proto == ProtocolType.PPTP -> strings.detailPptpDisabled
                else -> "${proto?.displayName ?: vpn.protocol}: ${strings.protoHonestBody}"
            }
            emitError(
                profileId = profileId,
                profileName = vpn?.name ?: strings.noServerSelected,
                protocol = proto,
                host = vpn?.host.orEmpty(),
                port = vpn?.port ?: 0,
                category = if (vpn == null) ConnectionErrorCategory.INVALID_PROXY_CONFIG else ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
                language = lang,
                detail = detail
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        val proxy = db.proxyProfileDao().getById(profileId)
        if (proxy == null) {
            emitError(
                profileId = profileId,
                profileName = strings.noServerSelected,
                protocol = null,
                host = "",
                port = 0,
                category = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                language = lang,
                detail = strings.msgSelectProfileFirst
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        val proto = enumValues<ProtocolType>().firstOrNull { it.name == proxy.protocol } ?: ProtocolType.SOCKS5
        val source = enumValues<ServerSourceType>().firstOrNull { it.name == proxy.sourceType }
            ?: ServerSourceType.USER_OWNED

        if (proxy.host.isBlank() || proxy.port !in 1..65535) {
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                language = lang,
                detail = "${proxy.host}:${proxy.port}"
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        // Enforce backend geo-access policy before connecting
        val geoService = GeoAccessService(applicationContext)
        when (val geoDecision = geoService.verifyAccessPolicy()) {
            is GeoPolicyDecision.Blocked -> {
                emitError(
                    profileId = proxy.id,
                    profileName = proxy.name,
                    protocol = proto,
                    host = proxy.host,
                    port = proxy.port,
                    category = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                    language = lang,
                    detail = geoDecision.detectedCountryCode,
                    isExitRestriction = false
                )
                tearDownUnderLock()
                stopSelf()
                return
            }
            is GeoPolicyDecision.VerificationError -> {
                val diag = ConnectionErrorClassifier.classify(detail = geoDecision.reason)
                emitError(
                    profileId = proxy.id,
                    profileName = proxy.name,
                    protocol = proto,
                    host = proxy.host,
                    port = proxy.port,
                    category = diag.category,
                    language = lang,
                    detail = geoDecision.reason
                )
                tearDownUnderLock()
                stopSelf()
                return
            }
            is GeoPolicyDecision.Allowed -> {
                if (geoDecision.policy.isEnforcementActive() &&
                    GeoAccessService.isCountryBlocked(proxy.countryCode, geoDecision.policy.blockedExitCountries)
                ) {
                    emitError(
                        profileId = proxy.id,
                        profileName = proxy.name,
                        protocol = proto,
                        host = proxy.host,
                        port = proxy.port,
                        category = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                        language = lang,
                        detail = proxy.countryCode,
                        isExitRestriction = true
                    )
                    tearDownUnderLock()
                    stopSelf()
                    return
                }
            }
            GeoPolicyDecision.Checking -> Unit
        }

        val isLocalBridgeEligible = (
            proto == ProtocolType.SOCKS5 ||
                proto == ProtocolType.SOCKS4 ||
                proto == ProtocolType.HTTPS ||
                (proto == ProtocolType.HTTP && (proxy.username.isNotBlank() || proxy.encryptedPassword.isNotBlank()))
            ) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (!VpnEngineCapabilities.supportsSystemTunRelay(proto, Build.VERSION.SDK_INT) && !isLocalBridgeEligible) {
            val cap = TunEngineAdapter.inspectCapability(proto, Build.VERSION.SDK_INT)
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
                language = lang,
                detail = cap.honestStatusMessage(lang)
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        // Validate DNS, MTU, IPv4/IPv6 preference, and App Filter settings BEFORE establish()
        val activeDns = db.dnsConfigurationDao().getActiveOnce()
        val activeDnsMode = enumValues<DnsMode>().firstOrNull { it.name == activeDns?.dnsMode } ?: DnsMode.STANDARD_DNS
        val primaryDns = (proxy.customDns.takeIf { it.isNotBlank() } ?: activeDns?.primaryDns ?: "1.1.1.1").trim()
        val secondaryDns = (activeDns?.secondaryDns?.takeIf { it.isNotBlank() } ?: "1.0.0.1").trim()

        if (!VpnEngineCapabilities.isValidDnsIpLiteral(primaryDns)) {
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                language = lang,
                detail = "DNS: $primaryDns"
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        if (prefs.ipRoutingPreference == IpRoutingPreference.IPV4_ONLY && VpnEngineCapabilities.isIpv6Literal(primaryDns)) {
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE,
                language = lang,
                detail = "IPv4-only routing selected while primary DNS is IPv6 ($primaryDns)"
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        val effectiveMtu = ConnectionLabDefaults.sanitizeMtu(prefs.mtuPreset)
        val validSecondaryDns = if (VpnEngineCapabilities.isValidDnsIpLiteral(secondaryDns) &&
            !(prefs.ipRoutingPreference == IpRoutingPreference.IPV4_ONLY && VpnEngineCapabilities.isIpv6Literal(secondaryDns))
        ) {
            secondaryDns
        } else {
            ""
        }

        val useExperimentalRouting = prefs.experimentalModeEnabled && prefs.experimentalDisclosureAccepted
        val effectiveRoutingMode = if (useExperimentalRouting) prefs.experimentalAppRoutingMode else prefs.appRoutingMode
        val candidateSelectedApps = if (useExperimentalRouting) {
            db.selectedApplicationDao().getSelectedOnce().map { it.packageName }
        } else {
            db.applicationFilterDao().getSelectedOnce().map { it.packageName }
        }
        val validSelectedApps = DevicePackageHelper.filterInstalledPackages(
            context = applicationContext,
            candidatePackages = candidateSelectedApps,
            excludeSelf = true
        )

        if (!coroutineContext.isActive || generation != connectionGeneration.get()) return

        val engineCap = TunEngineAdapter.inspectCapability(proto, Build.VERSION.SDK_INT)
        val engineLabel = if (isLocalBridgeEligible) {
            "LOCAL_PROTECTED_PROXY_BRIDGE:${proto.name} (${BuildConfig.VERSION_NAME})"
        } else {
            "${engineCap.engineKind.name} (${BuildConfig.VERSION_NAME})"
        }

        _telemetryState.value = ConnectionTelemetry(
            state = if (isReconnect) ConnectionState.RECONNECTING else ConnectionState.CONNECTING,
            activeProfileId = proxy.id,
            activeProfileName = proxy.name,
            protocol = proto,
            sourceType = source,
            serverHost = proxy.host,
            serverPort = proxy.port,
            statusDetail = "${strings.vpnNotifConnecting} (${proxy.host}:${proxy.port})",
            activeEngineLabel = engineLabel
        )
        updateDiagnosticSnapshot(proxyProtocol = proto.name, hostPort = "${proxy.host}:${proxy.port}", activeEngine = engineCap.engineKind.name)
        updateNotification("${strings.vpnNotifConnecting} ${proxy.name}", strings)

        // Step 1 (P0 Root Fix): Establish TUN interface FIRST so Android VpnService binds an active VPN
        // session before any protected upstream sockets are opened via VpnService.protect().
        var established: ParcelFileDescriptor? = null
        tunnelMutex.withLock {
            if (!coroutineContext.isActive || generation != connectionGeneration.get()) return
            tearDownTunOnly()

            val builder = Builder()
                .setSession("GoatXr • ${proxy.name}")
                .addAddress("10.88.0.2", 24)
                .addDnsServer(primaryDns)

            val mtuOk = runCatching { builder.setMtu(effectiveMtu); true }.getOrDefault(false)
            if (!mtuOk) {
                emitError(
                    profileId = proxy.id,
                    profileName = proxy.name,
                    protocol = proto,
                    host = proxy.host,
                    port = proxy.port,
                    category = ConnectionErrorCategory.MTU_PACKET_SIZE_ISSUE,
                    language = lang,
                    detail = "MTU $effectiveMtu rejected"
                )
                stopSelf()
                return
            }

            var addedIpv6Address = false
            if (prefs.ipRoutingPreference == IpRoutingPreference.IPV6_PREFERRED) {
                addedIpv6Address = runCatching {
                    builder.addAddress("fd88::2", 64)
                    true
                }.getOrDefault(false)
            }

            if (VpnEngineCapabilities.isIpv6Literal(primaryDns)) {
                val ok = runCatching {
                    if (!addedIpv6Address) {
                        builder.addAddress("fd88::2", 64)
                        addedIpv6Address = true
                    }
                    builder.addRoute(primaryDns, 128)
                    true
                }.getOrDefault(false)
                if (!ok) {
                    emitError(
                        profileId = proxy.id,
                        profileName = proxy.name,
                        protocol = proto,
                        host = proxy.host,
                        port = proxy.port,
                        category = ConnectionErrorCategory.IPV4_IPV6_ROUTING_FAILURE,
                        language = lang,
                        detail = "IPv6 DNS route failed ($primaryDns)"
                    )
                    stopSelf()
                    return
                }
            } else {
                runCatching { builder.addRoute(primaryDns, 32) }
            }

            if (validSecondaryDns.isNotBlank()) {
                runCatching {
                    builder.addDnsServer(validSecondaryDns)
                    if (VpnEngineCapabilities.isIpv6Literal(validSecondaryDns)) {
                        if (!addedIpv6Address) {
                            builder.addAddress("fd88::2", 64)
                            addedIpv6Address = true
                        }
                        builder.addRoute(validSecondaryDns, 128)
                    } else {
                        builder.addRoute(validSecondaryDns, 32)
                    }
                }
            }

            // Safe Android 13+ LAN exclusion hook (only activates when catch-all routes are present; never uses allowBypass()).
            VpnLanRouteHelper.applyLanExclusionsIfSupported(
                builder = builder,
                sdkInt = Build.VERSION.SDK_INT,
                hasCatchAllIpv4Route = false,
                hasCatchAllIpv6Route = false
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bypassList = listOf("localhost", "127.0.0.1", "::1")
                if (isLocalBridgeEligible) {
                    val decryptedPass = com.example.security.KeystoreCryptoManager.decrypt(proxy.encryptedPassword)
                    val variant = when (proto) {
                        ProtocolType.SOCKS4 -> UpstreamProxyVariant.SOCKS4A
                        ProtocolType.SOCKS5 -> UpstreamProxyVariant.SOCKS5
                        ProtocolType.HTTPS -> UpstreamProxyVariant.HTTPS
                        else -> UpstreamProxyVariant.HTTP
                    }
                    val bridge = LocalSocksHttpBridge(
                        upstreamHost = proxy.host,
                        upstreamPort = proxy.port,
                        variant = variant,
                        username = proxy.username,
                        password = decryptedPass,
                        sock4UserId = proxy.sock4UserId,
                        connectTimeoutMs = prefs.connectTimeoutMs,
                        readTimeoutMs = prefs.readTimeoutMs,
                        socketProtector = { s -> protectTracked(s, stage = "PROXY_BRIDGE_UPSTREAM") }
                    )
                    val localPort = runCatching { bridge.start() }.getOrElse {
                        runCatching { bridge.close() }
                        -1
                    }
                    if (localPort !in 1..65535) {
                        emitError(
                            profileId = proxy.id,
                            profileName = proxy.name,
                            protocol = proto,
                            host = proxy.host,
                            port = proxy.port,
                            category = ConnectionErrorCategory.TUN_INTERFACE_FAILURE,
                            language = lang,
                            detail = "Local proxy bridge failed to bind on 127.0.0.1"
                        )
                        stopSelf()
                        return
                    }
                    socksBridge = bridge
                    runCatching {
                        builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", localPort, bypassList))
                    }
                } else {
                    runCatching {
                        builder.setHttpProxy(ProxyInfo.buildDirectProxy(proxy.host, proxy.port, bypassList))
                    }
                }
            }

            // Strict single-mode application filter (never mix allowed and disallowed)
            if (effectiveRoutingMode == AppRoutingMode.INCLUDE_SELECTED && validSelectedApps.isNotEmpty()) {
                validSelectedApps.forEach { pkg ->
                    runCatching { builder.addAllowedApplication(pkg) }
                }
            } else {
                runCatching { builder.addDisallowedApplication(packageName) }
                validSelectedApps.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }

            established = runCatching { builder.establish() }.getOrNull()
            if (established == null) {
                emitError(
                    profileId = proxy.id,
                    profileName = proxy.name,
                    protocol = proto,
                    host = proxy.host,
                    port = proxy.port,
                    category = ConnectionErrorCategory.TUN_INTERFACE_FAILURE,
                    language = lang
                )
                stopSelf()
                return
            }
            tunInterface = established
            lifecycleState = VpnServiceLifecycleState.TUN_ESTABLISHED
            updateDiagnosticSnapshot(proxyProtocol = proto.name, hostPort = "${proxy.host}:${proxy.port}", activeEngine = engineCap.engineKind.name)

            val processor = TunPacketProcessor(
                vpnService = this@GoatXrVpnService,
                tunFd = established!!,
                primaryDns = primaryDns,
                secondaryDns = validSecondaryDns,
                dnsMode = activeDnsMode,
                dohUrl = activeDns?.dohUrl.orEmpty(),
                dnsFallbackChainEnabled = prefs.dnsFallbackChainEnabled,
                connectTimeoutMs = prefs.connectTimeoutMs,
                readTimeoutMs = prefs.readTimeoutMs,
                onSocketProtectionFailure = { reason ->
                    serviceScope.launch {
                        emitError(
                            profileId = proxy.id,
                            profileName = proxy.name,
                            protocol = proto,
                            host = proxy.host,
                            port = proxy.port,
                            category = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE,
                            language = lang,
                            detail = reason
                        )
                        tearDownUnderLock()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            )
            packetProcessor = processor
            processor.start(serviceScope)
        }

        // Step 2: Protected remote proxy authentication / handshake verification runs AFTER TUN establishment
        _telemetryState.value = _telemetryState.value.copy(
            state = if (proxy.username.isNotBlank() || proxy.sock4UserId.isNotBlank()) {
                ConnectionState.AUTHENTICATING
            } else {
                ConnectionState.HANDSHAKE_VERIFICATION
            },
            tunnelVerificationStage = "UPSTREAM_PROXY_HANDSHAKE",
            statusDetail = if (lang == AppLanguage.TR) {
                "Uzak sunucu el sıkışması doğrulanıyor (${proxy.host}:${proxy.port})"
            } else {
                "Verifying upstream proxy handshake (${proxy.host}:${proxy.port})"
            }
        )
        val tunnelStartWallMs = System.currentTimeMillis()
        val probe = ProxyTester.testProxy(
            profile = proxy,
            socketProtector = { socket -> protectTracked(socket, stage = "UPSTREAM_PROXY_HANDSHAKE") },
            connectTimeoutMs = prefs.connectTimeoutMs,
            readTimeoutMs = prefs.readTimeoutMs,
            retryCount = prefs.retryCount,
            retryDelayMs = prefs.retryDelayMs
        )
        val probeEval = com.example.data.model.QuarantinePolicy.evaluateProbe(
            current = proxy,
            verificationStatus = probe.status,
            errorCategory = probe.errorCategory,
            latencyMs = probe.latencyMs,
            detail = probe.detail,
            tcpOnlyProbe = false,
            nowMs = System.currentTimeMillis()
        )
        db.proxyProfileDao().upsert(
            proxy.copy(
                verificationStatus = probe.status.name,
                networkStatus = probe.networkStatus.name,
                latencyMs = probe.latencyMs,
                tcpLatencyMs = probe.tcpLatencyMs ?: proxy.tcpLatencyMs,
                handshakeDurationMs = probe.handshakeDurationMs ?: proxy.handshakeDurationMs,
                endToEndResponseMs = probe.endToEndResponseMs ?: proxy.endToEndResponseMs,
                healthStatus = probeEval.nextHealthStatus.name,
                isQuarantined = probeEval.shouldQuarantine,
                quarantineCategory = probeEval.quarantineCategory?.name.orEmpty(),
                quarantineReason = probeEval.quarantineReason,
                failureCount = probeEval.nextFailureCount,
                lastFailureAt = probeEval.lastFailureAt,
                lastSuccessAt = probeEval.lastSuccessAt,
                lastTestedAt = System.currentTimeMillis()
            )
        )
        if (!coroutineContext.isActive || generation != connectionGeneration.get()) {
            tearDownUnderLock()
            return
        }

        if (probe.status == VerificationStatus.UNAVAILABLE || probe.errorCategory != null) {
            val category = probe.errorCategory ?: ConnectionErrorClassifier.classify(detail = probe.detail).category
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = category,
                language = lang,
                detail = probe.detail
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        // Step 3: Verify exit IP & exit country through protected socket proxy path.
        _telemetryState.value = _telemetryState.value.copy(
            state = ConnectionState.HANDSHAKE_VERIFICATION,
            tunnelVerificationStage = "EXIT_IP_CHECK",
            statusDetail = if (lang == AppLanguage.TR) {
                "Çıkış IP adresi ve ülke politikası doğrulanıyor..."
            } else {
                "Verifying exit IP and country policy..."
            }
        )
        // If socket protection fails or exit country is restricted, fail hard;
        // if external echo endpoints are merely unreachable after handshake succeeded, enter honest CONNECTED (exit IP unverified).
        val ipCheck = IpCheckService.fetchExitIpViaProxy(
            proxy = proxy,
            connectTimeoutMs = prefs.connectTimeoutMs,
            readTimeoutMs = prefs.readTimeoutMs
        ) { socket -> protectTracked(socket, stage = "EXIT_IP_CHECK") }

        if (!coroutineContext.isActive || generation != connectionGeneration.get()) {
            tearDownUnderLock()
            return
        }

        val ipCheckErr = ipCheck.exceptionOrNull()
        val protectFailureInChain = ipCheckErr != null &&
            generateSequence(ipCheckErr) { it.cause }.any { it is SocketProtectionException }
        if (protectFailureInChain) {
            val spEx = generateSequence(ipCheckErr) { it.cause }
                .filterIsInstance<SocketProtectionException>()
                .firstOrNull()
            emitError(
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto,
                host = proxy.host,
                port = proxy.port,
                category = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE,
                language = lang,
                detail = spEx?.protectContext?.toRedactedSummary() ?: ipCheckErr?.localizedMessage.orEmpty()
            )
            tearDownUnderLock()
            stopSelf()
            return
        }

        val exitInfo = ipCheck.getOrNull()
        if (exitInfo != null) {
            val currentPolicy = geoService.fetchPolicyFromBackend()
            if (currentPolicy.isEnforcementActive() &&
                GeoAccessService.isCountryBlocked(exitInfo.countryCode, currentPolicy.blockedExitCountries)
            ) {
                emitError(
                    profileId = proxy.id,
                    profileName = proxy.name,
                    protocol = proto,
                    host = proxy.host,
                    port = proxy.port,
                    category = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                    language = lang,
                    detail = exitInfo.countryCode,
                    isExitRestriction = true
                )
                tearDownUnderLock()
                stopSelf()
                return
            }
        }

        // Step 4: Tunnel is genuinely active!
        sessionStartMs = System.currentTimeMillis()
        lifecycleState = VpnServiceLifecycleState.CONNECTED

        val exitVerified = exitInfo != null
        val resolvedIp = exitInfo?.ip.orEmpty()
        val resolvedCountryCode = exitInfo?.countryCode?.ifBlank { proxy.countryCode } ?: proxy.countryCode
        val resolvedCountryName = exitInfo?.countryName?.ifBlank { proxy.countryName } ?: proxy.countryName
        val resolvedCity = exitInfo?.city?.ifBlank { proxy.city } ?: proxy.city

        val tunnelEstablishElapsed = (System.currentTimeMillis() - tunnelStartWallMs).toInt().coerceAtLeast(1)
        val tunnelEval = com.example.data.model.QuarantinePolicy.evaluateTunnelVerified(
            current = proxy,
            nowMs = sessionStartMs
        )
        db.proxyProfileDao().upsert(
            proxy.copy(
                verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
                networkStatus = NetworkStatus.ONLINE.name,
                countryCode = resolvedCountryCode,
                countryName = resolvedCountryName,
                city = resolvedCity,
                tcpLatencyMs = probe.tcpLatencyMs ?: proxy.tcpLatencyMs,
                handshakeDurationMs = probe.handshakeDurationMs ?: proxy.handshakeDurationMs,
                tunnelEstablishMs = tunnelEstablishElapsed,
                endToEndResponseMs = probe.endToEndResponseMs ?: tunnelEstablishElapsed,
                healthStatus = tunnelEval.nextHealthStatus.name,
                isQuarantined = false,
                quarantineCategory = "",
                quarantineReason = "",
                failureCount = 0,
                lastSuccessAt = sessionStartMs,
                lastUsedAt = sessionStartMs,
                lastTestedAt = sessionStartMs
            )
        )
        db.connectionHistoryDao().insert(
            ConnectionHistoryEntity(
                profileName = proxy.name,
                protocol = proto.displayName,
                serverHost = proxy.host,
                serverPort = proxy.port,
                publicIp = if (exitVerified) resolvedIp else strings.connectedExitIpUnverified,
                countryName = resolvedCountryName.ifBlank { strings.valueUnknown },
                connectedAt = sessionStartMs
            )
        )

        lastMeasuredLatencyMs = probe.latencyMs
        val encryptionLabel = if (lang == AppLanguage.TR) {
            when (proto) {
                ProtocolType.HTTPS -> "TLS Proxy + Korumalı DNS ($primaryDns)"
                ProtocolType.SOCKS5 -> "SOCKS5 Yerel Köprü (TCP) + Korumalı DNS ($primaryDns) • Ham UDP yok"
                ProtocolType.SOCKS4 -> "SOCKS4/4a Yerel Köprü (TCP) + Korumalı DNS ($primaryDns) • Ham UDP yok"
                else -> "Şifresiz HTTP Proxy + Korumalı DNS ($primaryDns)"
            }
        } else {
            when (proto) {
                ProtocolType.HTTPS -> "TLS Proxy + Protected DNS ($primaryDns)"
                ProtocolType.SOCKS5 -> "SOCKS5 Local Bridge (TCP) + Protected DNS ($primaryDns) • No raw UDP"
                ProtocolType.SOCKS4 -> "SOCKS4/4a Local Bridge (TCP) + Protected DNS ($primaryDns) • No raw UDP"
                else -> "Unencrypted HTTP Proxy + Protected DNS ($primaryDns)"
            }
        }
        val guardText = if (prefs.dnsLeakProtection) {
            if (lang == AppLanguage.TR) "Sızıntı Koruması Açık" else "Leak Guard On"
        } else {
            if (lang == AppLanguage.TR) "Standart" else "Standard"
        }
        val dnsName = activeDns?.name ?: if (lang == AppLanguage.TR) "Özel" else "Custom"
        val verifiedPrefix = if (lang == AppLanguage.TR) "Doğrulanmış çıkış" else "Verified exit"
        val statusText = if (exitVerified) {
            "$verifiedPrefix: $resolvedIp (${probe.latencyMs ?: 0} ms)"
        } else {
            "${strings.connectedExitIpUnverified} (${probe.latencyMs ?: 0} ms)"
        }

        _telemetryState.value = ConnectionTelemetry(
            state = ConnectionState.CONNECTED,
            activeProfileId = proxy.id,
            activeProfileName = proxy.name,
            protocol = proto,
            sourceType = source,
            serverHost = proxy.host,
            serverPort = proxy.port,
            publicIp = resolvedIp,
            countryCode = resolvedCountryCode,
            countryName = resolvedCountryName,
            cityName = resolvedCity,
            connectedSinceEpochMs = sessionStartMs,
            dnsSummary = "$dnsName ($primaryDns) • $guardText",
            encryptionSummary = encryptionLabel,
            statusDetail = statusText,
            errorCategory = null,
            isPartialRelay = true,
            relayScopeSummary = strings.diagHonestRelayBadge,
            exitIpVerified = exitVerified,
            activeEngineLabel = engineLabel
        )
        updateDiagnosticSnapshot(
            proxyProtocol = proto.name,
            hostPort = "${proxy.host}:${proxy.port}",
            activeEngine = engineCap.engineKind.name,
            exitIpVerified = exitVerified,
            clearError = true
        )

        val notifSummary = if (exitVerified) {
            val displayCity = resolvedCity.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: strings.valueUnknown
            val displayCountry = resolvedCountryName.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: strings.valueUnknown
            "${strings.vpnNotifConnectedPrefix} • $displayCity, $displayCountry ($resolvedIp)"
        } else {
            strings.connectedExitIpUnverified
        }
        updateNotification(notifSummary, strings)

        // Start verified Hall of Fame active session tracking
        val token = UUID.randomUUID().toString()
        activeSessionToken = token
        val hofRepo = HallOfFameRepository(db)
        runCatching {
            hofRepo.beginVerifiedSession(
                sessionToken = token,
                profileId = proxy.id,
                profileName = proxy.name,
                protocol = proto.displayName,
                startedAtMs = sessionStartMs
            )
        }
        startSessionHeartbeat(token, hofRepo)
        registerNetworkChangeMonitor()
        startThroughputMonitor()
    }

    private fun startSessionHeartbeat(token: String, hofRepo: HallOfFameRepository) {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive && _telemetryState.value.state == ConnectionState.CONNECTED && activeSessionToken == token) {
                delay(30_000L)
                if (_telemetryState.value.state == ConnectionState.CONNECTED && activeSessionToken == token) {
                    runCatching { hofRepo.recordSessionHeartbeat(token) }
                }
            }
        }
    }

    private suspend fun finishActiveVerifiedSession(status: String) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        val token = activeSessionToken ?: return
        activeSessionToken = null
        runCatching {
            HallOfFameRepository(GoatXrDatabase.getInstance(applicationContext))
                .finishVerifiedSession(token, System.currentTimeMillis(), status = status)
        }
    }

    private fun finishActiveVerifiedSessionAsync(status: String) {
        heartbeatJob?.cancel()
        heartbeatJob = null
        val token = activeSessionToken ?: return
        activeSessionToken = null
        val appCtx = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                HallOfFameRepository(GoatXrDatabase.getInstance(appCtx))
                    .finishVerifiedSession(token, System.currentTimeMillis(), status = status)
            }
        }
    }

    private fun emitError(
        profileId: String?,
        profileName: String,
        protocol: ProtocolType?,
        host: String,
        port: Int,
        category: ConnectionErrorCategory,
        language: AppLanguage,
        detail: String = "",
        isExitRestriction: Boolean = false
    ) {
        finishActiveVerifiedSessionAsync("INTERRUPTED")
        if (lifecycleState != VpnServiceLifecycleState.REVOKED && lifecycleState != VpnServiceLifecycleState.DESTROYED) {
            lifecycleState = VpnServiceLifecycleState.IDLE
        }
        val resolvedFailureState = when {
            isExitRestriction -> ConnectionState.PROFILE_BLOCKED
            category == ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION -> ConnectionState.REGION_RESTRICTED
            else -> ConnectionState.CONNECTION_FAILED
        }
        _telemetryState.value = ConnectionTelemetry(
            state = resolvedFailureState,
            activeProfileId = profileId,
            activeProfileName = profileName,
            protocol = protocol,
            serverHost = host,
            serverPort = port,
            countryCode = if (isExitRestriction && detail.length == 2) detail.uppercase() else "",
            statusDetail = category.localizedExplanation(language, detail, isExitRestriction),
            errorCategory = category,
            isExitCountryRestriction = isExitRestriction,
            selectedServerBlocked = isExitRestriction,
            isPartialRelay = false,
            exitIpVerified = false
        )
        _diagnosticState.value = _diagnosticState.value.copy(
            lifecycleState = lifecycleState,
            tunActive = tunInterface != null,
            proxyProtocol = protocol?.name ?: _diagnosticState.value.proxyProtocol,
            proxyHostPortRedacted = if (host.isNotBlank()) "$host:$port" else "",
            exitIpVerified = false,
            lastErrorCategory = category,
            lastErrorCode = category.v8DiagnosticCode,
            lastErrorAtMs = System.currentTimeMillis()
        )
    }

    private fun updateDiagnosticSnapshot(
        proxyProtocol: String = _diagnosticState.value.proxyProtocol,
        hostPort: String = _diagnosticState.value.proxyHostPortRedacted,
        activeEngine: String = _diagnosticState.value.activeEngine,
        exitIpVerified: Boolean = _diagnosticState.value.exitIpVerified,
        clearError: Boolean = false,
        selfCheckSummary: String = _diagnosticState.value.selfCheckSummary
    ) {
        val current = _diagnosticState.value
        _diagnosticState.value = current.copy(
            lifecycleState = lifecycleState,
            tunActive = tunInterface != null,
            activeEngine = activeEngine,
            activeEngineVersion = BuildConfig.VERSION_NAME,
            proxyProtocol = proxyProtocol,
            proxyHostPortRedacted = hostPort,
            exitIpVerified = exitIpVerified,
            lastErrorCategory = if (clearError) null else current.lastErrorCategory,
            lastErrorCode = if (clearError) "" else current.lastErrorCode,
            selfCheckSummary = selfCheckSummary
        )
    }

    private fun hasInternetConnectivity(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun startThroughputMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val uid = Process.myUid()
            var lastRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            var lastTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var lastTunDown = packetProcessor?.totalDown?.get() ?: 0L
            var lastTunUp = packetProcessor?.totalUp?.get() ?: 0L
            var accumDown = 0L
            var accumUp = 0L

            while (isActive && _telemetryState.value.state == ConnectionState.CONNECTED) {
                delay(1000L)
                val nowRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                val nowTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                val nowTunDown = packetProcessor?.totalDown?.get() ?: lastTunDown
                val nowTunUp = packetProcessor?.totalUp?.get() ?: lastTunUp

                val rxDelta = (nowRx - lastRx).coerceAtLeast(0L) + (nowTunDown - lastTunDown).coerceAtLeast(0L)
                val txDelta = (nowTx - lastTx).coerceAtLeast(0L) + (nowTunUp - lastTunUp).coerceAtLeast(0L)
                lastRx = nowRx
                lastTx = nowTx
                lastTunDown = nowTunDown
                lastTunUp = nowTunUp
                accumDown += rxDelta
                accumUp += txDelta

                _telemetryState.value = _telemetryState.value.copy(
                    downloadBytesPerSec = rxDelta,
                    uploadBytesPerSec = txDelta,
                    totalDownBytes = accumDown,
                    totalUpBytes = accumUp
                )
                if ((accumDown + accumUp) >= 0L && (System.currentTimeMillis() / 1000L) % 2L == 0L) {
                    val t = _telemetryState.value
                    if (t.state == ConnectionState.CONNECTED) {
                        val s = cachedStrings
                        updateNotification(
                            if (t.exitIpVerified) s.vpnNotifConnectedPrefix else s.connectedExitIpUnverified,
                            s
                        )
                    }
                }
            }
        }
    }

    private fun registerNetworkChangeMonitor() {
        unregisterNetworkMonitor()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        var firstCallback = true
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (firstCallback) {
                    firstCallback = false
                    return
                }
                val id = activeProfileId ?: return
                val current = _telemetryState.value.state
                if (current == ConnectionState.CONNECTED || current == ConnectionState.RECONNECTING) {
                    val gen = connectionGeneration.incrementAndGet()
                    connectJob?.cancel()
                    connectJob = serviceScope.launch {
                        val latestPrefs = runCatching { PreferencesRepository(applicationContext).preferencesFlow.first() }.getOrNull()
                        if (latestPrefs?.autoReconnect == false) {
                            emitError(
                                profileId = id,
                                profileName = _telemetryState.value.activeProfileName,
                                protocol = _telemetryState.value.protocol,
                                host = _telemetryState.value.serverHost,
                                port = _telemetryState.value.serverPort,
                                category = ConnectionErrorCategory.NETWORK_CHANGED_OR_DISCONNECTED,
                                language = latestPrefs.language
                            )
                            tearDownUnderLock()
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        } else {
                            establishAndVerifyTunnel(id, activeKind, isReconnect = true, generation = gen)
                        }
                    }
                }
            }

            override fun onLost(network: Network) {
                if (_telemetryState.value.state == ConnectionState.CONNECTED) {
                    lifecycleState = VpnServiceLifecycleState.RECONNECTING
                    _telemetryState.value = _telemetryState.value.copy(
                        state = ConnectionState.RECONNECTING,
                        statusDetail = cachedStrings.stateReconnecting
                    )
                    updateDiagnosticSnapshot()
                }
            }
        }
        networkCallback = cb
        runCatching { cm.registerNetworkCallback(req, cb) }
    }

    private fun unregisterNetworkMonitor() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        networkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        networkCallback = null
    }

    private suspend fun tearDownUnderLock() {
        tunnelMutex.withLock {
            tearDownTunOnly()
        }
    }

    private fun tearDownTunOnly() {
        monitorJob?.cancel()
        monitorJob = null
        synchronized(activeUpstreamSockets) {
            activeUpstreamSockets.forEach { runCatching { it.close() } }
            activeUpstreamSockets.clear()
        }
        runCatching { socksBridge?.close() }
        socksBridge = null
        lastMeasuredLatencyMs = null
        packetProcessor?.stop()
        packetProcessor = null
        runCatching { tunInterface?.close() }
        tunInterface = null
        updateDiagnosticSnapshot()
    }

    private suspend fun disconnectGracefully(reason: String, strings: GoatStrings) {
        lifecycleState = VpnServiceLifecycleState.DISCONNECTING
        _telemetryState.value = _telemetryState.value.copy(
            state = ConnectionState.DISCONNECTING,
            statusDetail = reason
        )
        updateDiagnosticSnapshot()
        connectJob?.cancel()
        finishActiveVerifiedSession("CLOSED")
        unregisterNetworkMonitor()
        tearDownUnderLock()
        activeProfileId = null
        lifecycleState = VpnServiceLifecycleState.IDLE
        _telemetryState.value = ConnectionTelemetry(
            state = ConnectionState.DISCONNECTED,
            statusDetail = strings.statusDefaultSelectPrompt
        )
        updateDiagnosticSnapshot(exitIpVerified = false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        val gen = connectionGeneration.incrementAndGet()
        lifecycleState = VpnServiceLifecycleState.REVOKED
        connectJob?.cancel()
        finishActiveVerifiedSessionAsync("REVOKED")
        unregisterNetworkMonitor()
        tearDownTunOnly()
        activeProfileId = null
        val lang = AppLanguage.fromCode(cachedStrings.languageCode) ?: AppLanguage.TR
        emitError(
            profileId = null,
            profileName = cachedStrings.noServerSelected,
            protocol = null,
            host = "",
            port = 0,
            category = ConnectionErrorCategory.VPN_PERMISSION_REVOKED,
            language = lang
        )
        if (gen >= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        connectionGeneration.incrementAndGet()
        lifecycleState = VpnServiceLifecycleState.DESTROYED
        connectJob?.cancel()
        finishActiveVerifiedSessionAsync("ORPHAN_RECOVERED")
        unregisterNetworkMonitor()
        tearDownTunOnly()
        updateDiagnosticSnapshot()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(text: String, strings: GoatStrings): Notification {
        val t = _telemetryState.value
        val snapshot = VpnNotificationSnapshot(
            title = strings.vpnNotifTitle,
            stateLabel = text,
            countryCode = t.countryCode,
            countryName = t.countryName,
            cityName = t.cityName,
            exitIp = if (t.exitIpVerified) t.publicIp else "",
            protocolLabel = t.protocol?.displayName.orEmpty(),
            connectedSinceMs = t.connectedSinceEpochMs,
            downloadBytesPerSec = t.downloadBytesPerSec,
            uploadBytesPerSec = t.uploadBytesPerSec,
            latencyMs = lastMeasuredLatencyMs,
            isConnected = t.state == ConnectionState.CONNECTED
        )
        return VpnNotificationBuilder.build(
            context = this,
            snapshot = snapshot,
            strings = strings,
            disconnectAction = ACTION_DISCONNECT
        )
    }

    private fun updateNotification(text: String, strings: GoatStrings) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(VpnNotificationBuilder.NOTIFICATION_ID, buildNotification(text, strings))
    }

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.DISCONNECT"
        const val ACTION_REBUILD_ROUTING = "com.example.vpn.REBUILD_ROUTING"
        const val ACTION_PROTECT_SELF_CHECK = "com.example.vpn.PROTECT_SELF_CHECK"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_PROFILE_KIND = "extra_profile_kind"

        private const val CHANNEL_ID = "goatxr_vpn_channel"
        private const val NOTIFICATION_ID = 4102

        private val _telemetryState = MutableStateFlow(ConnectionTelemetry())
        val telemetryState: StateFlow<ConnectionTelemetry> = _telemetryState.asStateFlow()

        private val _diagnosticState = MutableStateFlow(VpnDiagnosticSnapshot())
        val diagnosticState: StateFlow<VpnDiagnosticSnapshot> = _diagnosticState.asStateFlow()

        private val _selfCheckResult = MutableStateFlow<String?>(null)
        val selfCheckResult: StateFlow<String?> = _selfCheckResult.asStateFlow()

        fun startConnection(context: Context, profileId: String, kind: String) {
            val intent = Intent(context, GoatXrVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_PROFILE_ID, profileId)
                putExtra(EXTRA_PROFILE_KIND, kind)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopConnection(context: Context) {
            val intent = Intent(context, GoatXrVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
        }

        fun rebuildRoutingIfConnected(context: Context) {
            if (_telemetryState.value.state == ConnectionState.CONNECTED) {
                val intent = Intent(context, GoatXrVpnService::class.java).apply {
                    action = ACTION_REBUILD_ROUTING
                }
                context.startService(intent)
            }
        }

        fun runProtectSelfCheck(context: Context) {
            val intent = Intent(context, GoatXrVpnService::class.java).apply {
                action = ACTION_PROTECT_SELF_CHECK
            }
            context.startService(intent)
        }

        fun publishUiState(telemetry: ConnectionTelemetry) {
            if (_telemetryState.value.state != ConnectionState.CONNECTED) {
                _telemetryState.value = telemetry
            }
        }

        fun resetFailureState(hasSelectedServer: Boolean) {
            val current = _telemetryState.value
            if (current.state.isFailure || current.state == ConnectionState.SCANNING) {
                _telemetryState.value = ConnectionTelemetry(
                    state = if (hasSelectedServer) ConnectionState.SERVER_SELECTED else ConnectionState.DISCONNECTED,
                    activeProfileId = if (hasSelectedServer) current.activeProfileId else null,
                    activeProfileName = if (hasSelectedServer) current.activeProfileName else "No Server Selected"
                )
            }
        }
    }
}
