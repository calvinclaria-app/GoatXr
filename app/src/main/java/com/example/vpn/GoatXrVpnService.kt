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
import com.example.MainActivity
import com.example.R
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.AppRoutingMode
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtocolType
import com.example.data.model.ServerSourceType
import com.example.data.model.VerificationStatus
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.IpCheckService
import com.example.data.remote.ProxyTester
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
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

/**
 * Real Android VpnService managing TUN establishment, DNS integration, per-app routing,
 * socket protection, physical network change recovery, foreground notification, and verified exit IP checks.
 */
class GoatXrVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunInterface: ParcelFileDescriptor? = null
    private var packetProcessor: TunPacketProcessor? = null
    private var monitorJob: Job? = null
    private var connectJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeProfileId: String? = null
    private var activeKind: String = "PROXY"
    private var sessionStartMs: Long = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                disconnectGracefully("Disconnected by user")
            }
            ACTION_REBUILD_ROUTING -> {
                val id = activeProfileId
                if (id != null && telemetryState.value.state == ConnectionState.CONNECTED) {
                    connectJob?.cancel()
                    connectJob = serviceScope.launch {
                        establishAndVerifyTunnel(id, activeKind, isReconnect = true)
                    }
                }
            }
            ACTION_CONNECT -> {
                val profileId = intent.getStringExtra(EXTRA_PROFILE_ID)
                val kind = intent.getStringExtra(EXTRA_PROFILE_KIND) ?: "PROXY"
                if (profileId.isNullOrBlank()) {
                    _telemetryState.value = _telemetryState.value.copy(
                        state = ConnectionState.CONNECTION_ERROR,
                        statusDetail = "No server or proxy profile selected."
                    )
                    stopSelf()
                } else {
                    startForeground(NOTIFICATION_ID, buildNotification("Connecting…"))
                    connectJob?.cancel()
                    connectJob = serviceScope.launch {
                        establishAndVerifyTunnel(profileId, kind, isReconnect = false)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun establishAndVerifyTunnel(
        profileId: String,
        kind: String,
        isReconnect: Boolean
    ) {
        activeProfileId = profileId
        activeKind = kind
        val db = GoatXrDatabase.getInstance(applicationContext)
        val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()

        // If a non-integrated VPN engine profile was chosen, refuse to fake CONNECTED
        if (kind == "VPN") {
            val vpn = db.vpnProfileDao().getById(profileId)
            val proto = enumValues<ProtocolType>().firstOrNull { it.name == vpn?.protocol }
            val reason = when {
                vpn == null -> "Selected VPN profile no longer exists."
                proto == ProtocolType.PPTP -> "PPTP is LEGACY / UNSAFE and disabled by default."
                else -> "${proto?.displayName ?: vpn.protocol} configuration is saved and validated, " +
                    "but full kernel/JNI tunnel execution requires bundling the native ${proto?.displayName ?: vpn.protocol} engine library."
            }
            _telemetryState.value = ConnectionTelemetry(
                state = ConnectionState.CONNECTION_ERROR,
                activeProfileId = profileId,
                activeProfileName = vpn?.name ?: "VPN Profile",
                protocol = proto,
                serverHost = vpn?.host.orEmpty(),
                serverPort = vpn?.port ?: 0,
                statusDetail = reason
            )
            stopSelf()
            return
        }

        val proxy = db.proxyProfileDao().getById(profileId)
        if (proxy == null) {
            _telemetryState.value = _telemetryState.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "Selected proxy profile not found."
            )
            stopSelf()
            return
        }

        val proto = enumValues<ProtocolType>().firstOrNull { it.name == proxy.protocol } ?: ProtocolType.SOCKS5
        val source = enumValues<ServerSourceType>().firstOrNull { it.name == proxy.sourceType }
            ?: ServerSourceType.USER_OWNED

        val strings = GoatStringsRegistry.resolve(prefs.language)

        // Step 0: Enforce backend geo-access policy before connecting
        val geoService = GeoAccessService(applicationContext)
        when (val geoDecision = geoService.verifyAccessPolicy()) {
            is GeoPolicyDecision.Blocked -> {
                _telemetryState.value = ConnectionTelemetry(
                    state = ConnectionState.CONNECTION_ERROR,
                    activeProfileId = proxy.id,
                    activeProfileName = proxy.name,
                    statusDetail = strings.geoBlockedMessage
                )
                stopSelf()
                return
            }
            is GeoPolicyDecision.VerificationError -> {
                _telemetryState.value = ConnectionTelemetry(
                    state = ConnectionState.CONNECTION_ERROR,
                    activeProfileId = proxy.id,
                    activeProfileName = proxy.name,
                    statusDetail = strings.geoErrorMessage
                )
                stopSelf()
                return
            }
            is GeoPolicyDecision.Allowed -> {
                if (GeoAccessService.isCountryBlocked(proxy.countryCode, geoDecision.policy.blockedExitCountries)) {
                    _telemetryState.value = ConnectionTelemetry(
                        state = ConnectionState.CONNECTION_ERROR,
                        activeProfileId = proxy.id,
                        activeProfileName = proxy.name,
                        statusDetail = strings.geoExitBlockedError
                    )
                    stopSelf()
                    return
                }
            }
            GeoPolicyDecision.Checking -> Unit
        }

        _telemetryState.value = ConnectionTelemetry(
            state = if (isReconnect) ConnectionState.RECONNECTING else ConnectionState.CONNECTING,
            activeProfileId = proxy.id,
            activeProfileName = proxy.name,
            protocol = proto,
            sourceType = source,
            serverHost = proxy.host,
            serverPort = proxy.port,
            statusDetail = "${strings.vpnNotifConnecting} (${proxy.host}:${proxy.port})"
        )
        updateNotification("${strings.vpnNotifConnecting} ${proxy.name}")

        // Step 1: Real remote proxy handshake verification before marking connected
        val probe = ProxyTester.testProxy(proxy) { socket -> protect(socket) }
        db.proxyProfileDao().upsert(
            proxy.copy(
                verificationStatus = probe.status.name,
                networkStatus = probe.networkStatus.name,
                latencyMs = probe.latencyMs,
                lastTestedAt = System.currentTimeMillis()
            )
        )
        if (probe.status == VerificationStatus.UNAVAILABLE) {
            _telemetryState.value = _telemetryState.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "Remote proxy unreachable: ${probe.detail}"
            )
            tearDownTunOnly()
            stopSelf()
            return
        }

        // Step 2: Resolve DNS and App Filter settings
        val activeDns = db.dnsConfigurationDao().getActiveOnce()
        val primaryDns = proxy.customDns.takeIf { it.isNotBlank() } ?: activeDns?.primaryDns ?: "1.1.1.1"
        val secondaryDns = activeDns?.secondaryDns?.takeIf { it.isNotBlank() } ?: "1.0.0.1"
        val selectedApps = db.applicationFilterDao().getSelectedOnce().map { it.packageName }

        // Step 3: Build Android VpnService TUN interface
        tearDownTunOnly()
        val builder = Builder()
            .setSession("GoatXr • ${proxy.name}")
            .setMtu(1500)
            .addAddress("10.88.0.2", 24)
            .addAddress("fd88::2", 64)
            .addRoute("0.0.0.0", 0)
            .addRoute("::", 0)
            .addDnsServer(primaryDns)

        runCatching { builder.addDnsServer(secondaryDns) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            (proto == ProtocolType.HTTP || proto == ProtocolType.HTTPS)
        ) {
            runCatching {
                builder.setHttpProxy(ProxyInfo.buildDirectProxy(proxy.host, proxy.port))
            }
        }

        // Per-app routing rules
        if (prefs.appRoutingMode == AppRoutingMode.INCLUDE_SELECTED && selectedApps.isNotEmpty()) {
            selectedApps.filter { it != packageName }.forEach { pkg ->
                runCatching { builder.addAllowedApplication(pkg) }
            }
        } else {
            // Always disallow self to prevent routing loops when using protected sockets
            runCatching { builder.addDisallowedApplication(packageName) }
            selectedApps.forEach { pkg ->
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        val established = runCatching { builder.establish() }.getOrNull()
        if (established == null) {
            _telemetryState.value = _telemetryState.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "Android VPN permission was revoked or TUN creation failed."
            )
            stopSelf()
            return
        }
        tunInterface = established

        // Start TUN DNS/packet processor
        val processor = TunPacketProcessor(
            vpnService = this,
            tunFd = established,
            primaryDns = primaryDns,
            onBytesTransferred = { _, _ -> }
        )
        packetProcessor = processor
        processor.start(serviceScope)

        // Step 4: Verify real usable connectivity & exit IP through the proxy
        _telemetryState.value = _telemetryState.value.copy(
            statusDetail = "Verifying exit IP and tunnel reachability…"
        )
        val ipCheck = IpCheckService.fetchExitIpViaProxy(proxy) { socket -> protect(socket) }
        val exitInfo = ipCheck.getOrNull()
        if (exitInfo == null) {
            val errMsg = ipCheck.exceptionOrNull()?.localizedMessage ?: "Exit IP check failed"
            _telemetryState.value = _telemetryState.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "TUN opened, but remote tunnel verification failed: $errMsg"
            )
            tearDownTunOnly()
            stopSelf()
            return
        }

        val currentPolicy = geoService.fetchPolicyFromBackend()
        if (GeoAccessService.isCountryBlocked(exitInfo.countryCode, currentPolicy.blockedExitCountries)) {
            _telemetryState.value = _telemetryState.value.copy(
                state = ConnectionState.CONNECTION_ERROR,
                statusDetail = "${strings.geoExitBlockedError} (${exitInfo.countryCode})"
            )
            tearDownTunOnly()
            stopSelf()
            return
        }

        // Step 5: Connected & Verified!
        sessionStartMs = System.currentTimeMillis()
        db.proxyProfileDao().upsert(
            proxy.copy(
                verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
                networkStatus = NetworkStatus.ONLINE.name,
                countryCode = exitInfo.countryCode.ifBlank { proxy.countryCode },
                countryName = exitInfo.countryName.ifBlank { proxy.countryName },
                city = exitInfo.city.ifBlank { proxy.city },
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
                publicIp = exitInfo.ip,
                countryName = exitInfo.countryName,
                connectedAt = sessionStartMs
            )
        )

        val encryptionLabel = when (proto) {
            ProtocolType.HTTPS -> "TLS Proxy + Protected DNS ($primaryDns)"
            ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP ->
                "Unencrypted Proxy Transport + Protected DNS ($primaryDns)"
            else -> "Protected Tunnel"
        }

        _telemetryState.value = ConnectionTelemetry(
            state = ConnectionState.CONNECTED,
            activeProfileId = proxy.id,
            activeProfileName = proxy.name,
            protocol = proto,
            sourceType = source,
            serverHost = proxy.host,
            serverPort = proxy.port,
            publicIp = exitInfo.ip,
            countryCode = exitInfo.countryCode,
            countryName = exitInfo.countryName,
            cityName = exitInfo.city,
            connectedSinceEpochMs = sessionStartMs,
            dnsSummary = "${activeDns?.name ?: "Custom"} ($primaryDns) • ${if (prefs.dnsLeakProtection) "Leak Guard On" else "Standard"}",
            encryptionSummary = encryptionLabel,
            statusDetail = "Verified exit via ${exitInfo.ip} (${probe.latencyMs ?: 0} ms)"
        )
        updateNotification("${strings.vpnNotifConnectedPrefix} • ${exitInfo.city}, ${exitInfo.countryName} (${exitInfo.ip})")
        registerNetworkChangeMonitor()
        startThroughputMonitor()
    }

    private fun startThroughputMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            val uid = Process.myUid()
            var lastRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            var lastTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var accumDown = 0L
            var accumUp = 0L

            while (isActive && _telemetryState.value.state == ConnectionState.CONNECTED) {
                delay(1000L)
                val nowRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                val nowTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                val tunDown = packetProcessor?.totalDown?.get() ?: 0L
                val tunUp = packetProcessor?.totalUp?.get() ?: 0L
                val rxDelta = (nowRx - lastRx).coerceAtLeast(0L) + (tunDown / 8L)
                val txDelta = (nowTx - lastTx).coerceAtLeast(0L) + (tunUp / 8L)
                lastRx = nowRx
                lastTx = nowTx
                accumDown += rxDelta
                accumUp += txDelta

                _telemetryState.value = _telemetryState.value.copy(
                    downloadBytesPerSec = rxDelta,
                    uploadBytesPerSec = txDelta,
                    totalDownBytes = accumDown,
                    totalUpBytes = accumUp
                )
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
                if (_telemetryState.value.state == ConnectionState.CONNECTED) {
                    connectJob?.cancel()
                    connectJob = serviceScope.launch {
                        establishAndVerifyTunnel(id, activeKind, isReconnect = true)
                    }
                }
            }

            override fun onLost(network: Network) {
                if (_telemetryState.value.state == ConnectionState.CONNECTED) {
                    _telemetryState.value = _telemetryState.value.copy(
                        state = ConnectionState.RECONNECTING,
                        statusDetail = "Underlying network lost. Waiting to reconnect…"
                    )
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

    private fun tearDownTunOnly() {
        monitorJob?.cancel()
        monitorJob = null
        packetProcessor?.stop()
        packetProcessor = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun disconnectGracefully(reason: String) {
        _telemetryState.value = _telemetryState.value.copy(
            state = ConnectionState.DISCONNECTING,
            statusDetail = reason
        )
        connectJob?.cancel()
        unregisterNetworkMonitor()
        tearDownTunOnly()
        activeProfileId = null
        _telemetryState.value = ConnectionTelemetry(
            state = ConnectionState.DISCONNECTED,
            statusDetail = reason
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        disconnectGracefully("VPN permission revoked by Android system")
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterNetworkMonitor()
        tearDownTunOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildNotification(text: String): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.vpn_notification_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, GoatXrVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GoatXr Tunnel")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    companion object {
        const val ACTION_CONNECT = "com.example.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.DISCONNECT"
        const val ACTION_REBUILD_ROUTING = "com.example.vpn.REBUILD_ROUTING"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_PROFILE_KIND = "extra_profile_kind"

        private const val CHANNEL_ID = "goatxr_vpn_channel"
        private const val NOTIFICATION_ID = 4102

        private val _telemetryState = MutableStateFlow(ConnectionTelemetry())
        val telemetryState: StateFlow<ConnectionTelemetry> = _telemetryState.asStateFlow()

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
    }
}
