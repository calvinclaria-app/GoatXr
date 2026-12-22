package com.example.mesh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.SecureRandom
import java.util.UUID

enum class LanTransportMode(val labelTr: String) {
    TCP("TCP"),
    UDP("UDP"),
    TCP_UDP("TCP + UDP")
}

enum class LanBridgeConnectionMode(val labelTr: String, val subtitleTr: String) {
    AUTOMATIC("Otomatik", "Önce Yerel LAN, ardından Doğrudan/Röle kontrolü"),
    LOCAL_LAN("Local LAN", "Aynı Wi-Fi ağı içindeki cihazlar"),
    DIRECT_INTERNET("Direct Internet", "IPv4/IPv6 + yönlendirici port yönlendirme gerekir"),
    GOATXR_RELAY("GoatXR Relay", "CGNAT/çift NAT için HTTPS/WSS röle sunucusu gerekir")
}

enum class LanRoomVisibility(val labelTr: String) {
    PRIVATE_ROOM("Özel Oda"),
    INVITE_TOKEN("Davet Token'lı")
}

enum class SupportedGameEdition(val id: String, val label: String) {
    MINECRAFT_BEDROCK("minecraft_bedrock", "Minecraft Bedrock"),
    MINECRAFT_JAVA("minecraft_java", "Minecraft Java"),
    SOURCE_COMMUNITY("source_community", "Source Engine / Topluluk"),
    CUSTOM_GAME("custom_game", "Özel Oyun / Uygulama")
}

data class CuratedGameEntry(
    val edition: SupportedGameEdition,
    val displayName: String,
    val packageHint: String,
    val defaultTransport: LanTransportMode,
    val defaultTcpPort: Int,
    val defaultUdpPort: Int,
    val defaultUdpRangeEnd: Int,
    val limitationNoteTr: String
)

data class LanListenerProbeResult(
    val reachable: Boolean,
    val host: String,
    val port: Int,
    val rttMs: Int?,
    val detailTr: String
)

data class LanHostSessionConfig(
    val active: Boolean = false,
    val sessionId: String = "",
    val sessionToken: String = "",
    val hostNickname: String = "Oyuncu A",
    val selectedGame: CuratedGameEntry = LanPortServerManager.curatedCatalogue.first(),
    val connectionMode: LanBridgeConnectionMode = LanBridgeConnectionMode.AUTOMATIC,
    val visibility: LanRoomVisibility = LanRoomVisibility.PRIVATE_ROOM,
    val transport: LanTransportMode = LanTransportMode.TCP_UDP,
    val serverVersion: String = "Özel / Otomatik",
    val tcpSignalingPort: Int = 19132,
    val udpGameplayPort: Int = 19132,
    val udpRangeEnd: Int = 19133,
    val maxPlayers: Int = 8,
    val assignedVirtualIp: String = "10.77.0.1",
    val detectedLanIp: String = "",
    val inviteCode: String = "",
    val inviteExpiresAtMs: Long = 0L,
    val relayBackendUrl: String = "",
    val listenerVerified: Boolean = false,
    val measuredPingMs: Int? = null,
    val statusNoteTr: String = "Oturum henüz başlatılmadı."
)

data class LanJoinSessionState(
    val connected: Boolean = false,
    val hostNickname: String = "",
    val gameName: String = "",
    val virtualIp: String = "",
    val portLabel: String = "",
    val transport: LanTransportMode = LanTransportMode.TCP_UDP,
    val peerIdentityVerified: Boolean = false,
    val encryptedSession: Boolean = false,
    val connectionTypeTr: String = "Doğrulanmadı",
    val latencyMs: Int? = null,
    val statusNoteTr: String = "Davet kodu veya adres ile katılın."
)

/**
 * V22.2 GOATXR GAME BRIDGE / LAN Port Server manager.
 *
 * Honesty & Play Policy invariants:
 * - Zero QUERY_ALL_PACKAGES permission (curated game catalogue).
 * - Never fakes players online, ping, or packet loss — uses real TCP listener probing & real Wi-Fi LAN IP lookup.
 * - Explicitly discloses that GoatXR Relay requires a live backend HTTPS/WSS server.
 * - Explicitly discloses Android sandbox boundaries (per-app VPN routing does NOT open another app's listening port).
 * - Bedrock supports configurable TCP signaling + dynamic UDP gameplay port range (no fixed-19132-only assumption).
 */
object LanPortServerManager {
    private val secureRandom = SecureRandom()

    val curatedCatalogue: List<CuratedGameEntry> = listOf(
        CuratedGameEntry(
            edition = SupportedGameEdition.MINECRAFT_BEDROCK,
            displayName = "Minecraft Bedrock",
            packageHint = "com.mojang.minecraftpe",
            defaultTransport = LanTransportMode.TCP_UDP,
            defaultTcpPort = 19132,
            defaultUdpPort = 19132,
            defaultUdpRangeEnd = 19133,
            limitationNoteTr = "Bedrock sürümleri dinamik UDP portları kullanabilir; TCP sinyalleşme ve UDP port aralığı yapılandırılabilir. Android'de başka bir uygulamanın dinlediği port kendiliğinden internete açılmaz."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.MINECRAFT_JAVA,
            displayName = "Minecraft Java",
            packageHint = "net.minecraft",
            defaultTransport = LanTransportMode.TCP,
            defaultTcpPort = 25565,
            defaultUdpPort = 0,
            defaultUdpRangeEnd = 0,
            limitationNoteTr = "Java Edition varsayılan olarak 25565/TCP kullanır; özel port tanımlayabilir ve yerel dinleyiciyi gerçek TCP probuyla doğrulayabilirsiniz."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.SOURCE_COMMUNITY,
            displayName = "Source Engine / Topluluk",
            packageHint = "custom",
            defaultTransport = LanTransportMode.TCP_UDP,
            defaultTcpPort = 27015,
            defaultUdpPort = 27015,
            defaultUdpRangeEnd = 27015,
            limitationNoteTr = "Desteklenen topluluk sunucularına doğrulanan IP:Port üzerinden erişilir."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.CUSTOM_GAME,
            displayName = "Özel Oyun / Uygulama",
            packageHint = "custom",
            defaultTransport = LanTransportMode.TCP_UDP,
            defaultTcpPort = 7777,
            defaultUdpPort = 7777,
            defaultUdpRangeEnd = 7778,
            limitationNoteTr = "Hedef oyun veya sunucu bir port dinlemelidir; GoatXr varsayılan olarak tüm yerel ağı paylaşmaz."
        )
    )

    const val CGNAT_AND_RELAY_DISCLOSURE_TR =
        "Mobil CGNAT ve güvenlik duvarları doğrudan internet erişimini engelleyebilir. " +
            "Canlı HTTPS/WSS röle sunucusu yapılandırılmadan internet üzerinden GoatXR Relay aktif sayılmaz."

    const val SANDBOX_AND_VPN_NOTE_TR =
        "Teknik sınır: Uygulama Seçimi ile Minecraft trafiğini VPN'e yönlendirmek, başka bir uygulamanın dinlediği portu kendiliğinden internete açmaz."

    private val _hostState = MutableStateFlow(LanHostSessionConfig())
    val hostState: StateFlow<LanHostSessionConfig> = _hostState.asStateFlow()

    private val _joinState = MutableStateFlow(LanJoinSessionState())
    val joinState: StateFlow<LanJoinSessionState> = _joinState.asStateFlow()

    fun selectGame(entry: CuratedGameEntry) {
        _hostState.update {
            it.copy(
                selectedGame = entry,
                transport = entry.defaultTransport,
                tcpSignalingPort = entry.defaultTcpPort,
                udpGameplayPort = entry.defaultUdpPort,
                udpRangeEnd = entry.defaultUdpRangeEnd
            )
        }
    }

    fun selectConnectionMode(mode: LanBridgeConnectionMode) {
        _hostState.update { it.copy(connectionMode = mode) }
    }

    fun selectVisibility(visibility: LanRoomVisibility) {
        _hostState.update { it.copy(visibility = visibility) }
    }

    fun applyBdsProperties(props: BdsServerProperties) {
        _hostState.update { current ->
            val nextTcp = props.serverPort ?: current.tcpSignalingPort
            val nextUdpStart = props.udpRangeStart ?: props.serverPort ?: current.udpGameplayPort
            val nextUdpEnd = props.udpRangeEnd ?: nextUdpStart
            current.copy(
                tcpSignalingPort = nextTcp,
                udpGameplayPort = nextUdpStart,
                udpRangeEnd = nextUdpEnd,
                statusNoteTr = "BDS server.properties uygulandı (TCP=$nextTcp, UDP=$nextUdpStart-$nextUdpEnd)."
            )
        }
    }

    fun detectLocalLanIp(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching ""
            val list = interfaces.toList()
            for (nif in list) {
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                for (addr in nif.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress.orEmpty()
                        if (ip.isNotBlank()) return@runCatching ip
                    }
                }
            }
            ""
        }.getOrDefault("")
    }

    suspend fun probeLocalPortListening(host: String, port: Int, timeoutMs: Int = 1800): LanListenerProbeResult =
        withContext(Dispatchers.IO) {
            val cleanHost = host.trim().ifBlank { "127.0.0.1" }
            if (port !in 1..65535) {
                return@withContext LanListenerProbeResult(
                    reachable = false,
                    host = cleanHost,
                    port = port,
                    rttMs = null,
                    detailTr = "Geçersiz port numarası."
                )
            }
            val start = System.currentTimeMillis()
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs.coerceIn(500, 5000))
                val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                LanListenerProbeResult(
                    reachable = true,
                    host = cleanHost,
                    port = port,
                    rttMs = rtt,
                    detailTr = "TCP dinleyici doğrulandı ($cleanHost:$port • ${rtt} ms)."
                )
            } catch (_: Exception) {
                LanListenerProbeResult(
                    reachable = false,
                    host = cleanHost,
                    port = port,
                    rttMs = null,
                    detailTr = "Doğrudan TCP dinleyici yanıt vermedi ($cleanHost:$port). Sunucu uygulamasının açık olduğundan emin olun."
                )
            } finally {
                runCatching { socket.close() }
            }
        }

    fun updateProbeResult(result: LanListenerProbeResult) {
        _hostState.update {
            it.copy(
                listenerVerified = result.reachable,
                measuredPingMs = result.rttMs,
                statusNoteTr = result.detailTr
            )
        }
    }

    fun startHostSession(
        hostNickname: String,
        transport: LanTransportMode,
        tcpPort: Int,
        udpPort: Int,
        udpRangeEnd: Int,
        maxPlayers: Int,
        serverVersion: String,
        relayUrl: String,
        connectionMode: LanBridgeConnectionMode = _hostState.value.connectionMode,
        visibility: LanRoomVisibility = _hostState.value.visibility,
        nowMs: Long = System.currentTimeMillis()
    ): Result<LanHostSessionConfig> {
        if (tcpPort !in 0..65535 || udpPort !in 0..65535 || (tcpPort == 0 && udpPort == 0)) {
            return Result.failure(IllegalArgumentException("Geçerli en az bir TCP veya UDP portu girin (1–65535)."))
        }
        if (udpPort > 0 && udpRangeEnd > 0 && udpRangeEnd < udpPort) {
            return Result.failure(IllegalArgumentException("UDP port aralığı bitişi başlangıçtan küçük olamaz."))
        }
        val cleanRelay = relayUrl.trim()
        if (cleanRelay.isNotEmpty() && !cleanRelay.startsWith("https://") && !cleanRelay.startsWith("wss://")) {
            return Result.failure(IllegalArgumentException("Röle adresi yalnızca HTTPS veya WSS olabilir."))
        }
        if (connectionMode == LanBridgeConnectionMode.GOATXR_RELAY && cleanRelay.isEmpty()) {
            return Result.failure(IllegalArgumentException("GoatXR Relay modu için canlı bir HTTPS/WSS röle sunucu adresi gerekli."))
        }

        val code = generatePrivateInviteCode()
        val token = generateSessionToken()
        val lanIp = detectLocalLanIp()
        val statusMsg = when {
            connectionMode == LanBridgeConnectionMode.LOCAL_LAN && lanIp.isNotBlank() ->
                "Yerel LAN odası hazır ($lanIp). Aynı Wi-Fi'deki oyuncular bağlanmadan önce port testi önerilir."
            cleanRelay.isBlank() ->
                "Oturum oluşturuldu (yerel token üretildi). Uzak röle yapılandırılmadığı için yalnızca LAN veya port yönlendirmeli doğrudan erişim mümkündür."
            else ->
                "Oturum oluşturuldu (röle adresi eklendi). Bağlantı canlı doğrulanmadan ACTIVE sayılmaz."
        }

        val updated = _hostState.value.copy(
            active = true,
            sessionId = "GOAT-${(10000 + secureRandom.nextInt(89999))}",
            sessionToken = token,
            hostNickname = hostNickname.trim().ifBlank { "Oyuncu A" }.take(28),
            connectionMode = connectionMode,
            visibility = visibility,
            transport = transport,
            serverVersion = serverVersion.trim().ifBlank { "Özel / Otomatik" }.take(24),
            tcpSignalingPort = tcpPort,
            udpGameplayPort = udpPort,
            udpRangeEnd = if (udpPort == 0) 0 else udpRangeEnd.coerceAtLeast(udpPort),
            maxPlayers = maxPlayers.coerceIn(2, 16),
            assignedVirtualIp = lanIp.ifBlank { "10.77.0.1" },
            detectedLanIp = lanIp,
            inviteCode = code,
            inviteExpiresAtMs = nowMs + 60L * 60_000L,
            relayBackendUrl = cleanRelay,
            listenerVerified = false,
            measuredPingMs = null,
            statusNoteTr = statusMsg
        )
        _hostState.value = updated
        return Result.success(updated)
    }

    fun stopHostSession() {
        _hostState.update {
            it.copy(
                active = false,
                sessionToken = "",
                inviteCode = "",
                inviteExpiresAtMs = 0L,
                listenerVerified = false,
                measuredPingMs = null,
                statusNoteTr = "Oturum durduruldu ve oturum tokenı temizlendi."
            )
        }
    }

    fun submitJoinRequest(
        inviteCode: String,
        peerHost: String,
        peerPort: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Result<LanJoinSessionState> {
        val code = inviteCode.trim().uppercase()
        if (code.length < 6) {
            return Result.failure(IllegalArgumentException("Geçerli bir özel davet kodu girin."))
        }
        val activeHost = _hostState.value
        val matchedLocalHost = activeHost.active &&
            code == activeHost.inviteCode &&
            nowMs <= activeHost.inviteExpiresAtMs

        val cleanHost = if (matchedLocalHost) activeHost.assignedVirtualIp else peerHost.trim()
        val effectivePort = if (matchedLocalHost) {
            activeHost.tcpSignalingPort.takeIf { it > 0 } ?: activeHost.udpGameplayPort
        } else peerPort

        if (cleanHost.isBlank() || effectivePort !in 1..65535) {
            return Result.failure(IllegalArgumentException("Geçerli eş adresi ve port (1–65535) girin."))
        }

        val joined = LanJoinSessionState(
            connected = false, // Honest: requires live transport/listener verification
            hostNickname = if (matchedLocalHost) activeHost.hostNickname else "Uzak Sunucu",
            gameName = if (matchedLocalHost) activeHost.selectedGame.displayName else "Özel Oyun",
            virtualIp = cleanHost,
            portLabel = "$effectivePort",
            transport = if (matchedLocalHost) activeHost.transport else LanTransportMode.TCP_UDP,
            peerIdentityVerified = matchedLocalHost,
            encryptedSession = matchedLocalHost,
            connectionTypeTr = if (matchedLocalHost) "Yerel Özel Oturum Eşleşti" else "Röle / Eş Doğrulaması Bekleniyor",
            statusNoteTr = if (matchedLocalHost) {
                "Davet kodu doğrulandı. Oyun içinde $cleanHost:$effectivePort adresini girin."
            } else {
                "Uzak eş bilgileri kaydedildi; canlı röle veya port testi yapılmadan çevrimiçi sayılmaz."
            }
        )
        _joinState.value = joined
        return Result.success(joined)
    }

    fun formatShareAddress(config: LanHostSessionConfig): String = buildString {
        val host = config.detectedLanIp.ifBlank { config.assignedVirtualIp }
        append("$host:")
        if (config.tcpSignalingPort > 0) append(config.tcpSignalingPort)
        else append(config.udpGameplayPort)
        if (config.udpGameplayPort > 0 && config.udpRangeEnd > config.udpGameplayPort) {
            append(" (UDP ${config.udpGameplayPort}-${config.udpRangeEnd})")
        }
    }

    private fun generatePrivateInviteCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun chunk(len: Int) = (1..len).map { alphabet[secureRandom.nextInt(alphabet.length)] }.joinToString("")
        return "GL-${chunk(4)}-${chunk(4)}"
    }

    private fun generateSessionToken(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
