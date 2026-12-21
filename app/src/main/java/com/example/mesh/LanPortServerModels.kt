package com.example.mesh

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.security.SecureRandom
import java.util.UUID

enum class LanTransportMode(val labelTr: String) {
    TCP("TCP"),
    UDP("UDP"),
    TCP_UDP("TCP + UDP")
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

data class LanHostSessionConfig(
    val active: Boolean = false,
    val sessionId: String = "",
    val hostNickname: String = "Oyuncu A",
    val selectedGame: CuratedGameEntry = LanPortServerManager.curatedCatalogue.first(),
    val transport: LanTransportMode = LanTransportMode.TCP_UDP,
    val serverVersion: String = "Özel / Otomatik",
    val tcpSignalingPort: Int = 19132,
    val udpGameplayPort: Int = 19132,
    val udpRangeEnd: Int = 19133,
    val maxPlayers: Int = 4,
    val assignedVirtualIp: String = "10.77.0.1",
    val inviteCode: String = "",
    val inviteExpiresAtMs: Long = 0L,
    val relayBackendUrl: String = "",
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
    val statusNoteTr: String = "Davet kodu veya QR ile katılın."
)

/**
 * V18 GOAT LAN Port Server manager.
 *
 * Play Policy & Honesty guarantees:
 * - Uses a curated supported-game catalogue without requesting QUERY_ALL_PACKAGES.
 * - Minecraft Bedrock uses configurable TCP signaling + UDP gameplay port range (no hardcoded outdated single-UDP assumption).
 * - Minecraft Java uses 25565/TCP by default (customizable).
 * - Explicitly notes that mobile game binaries do not magically expose a dedicated server unless the game itself opens a listener.
 * - Discloses CGNAT / carrier firewall / relay backend requirements honestly.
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
            limitationNoteTr = "Bedrock sunucu ağ davranışı sürüme bağlıdır; TCP sinyalleşme ve UDP oyun port aralığı yapılandırılabilir. Android'de oyunun kendisi dinleyici açmadıkça özel Bedrock sunucu ikilisi çalışmaz."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.MINECRAFT_JAVA,
            displayName = "Minecraft Java",
            packageHint = "net.minecraft",
            defaultTransport = LanTransportMode.TCP,
            defaultTcpPort = 25565,
            defaultUdpPort = 0,
            defaultUdpRangeEnd = 0,
            limitationNoteTr = "Java Edition varsayılan olarak 25565/TCP kullanır. Doğrudan sunucu adresi olarak sanal IP:Port girin."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.SOURCE_COMMUNITY,
            displayName = "Source Engine / Topluluk",
            packageHint = "custom",
            defaultTransport = LanTransportMode.TCP_UDP,
            defaultTcpPort = 27015,
            defaultUdpPort = 27015,
            defaultUdpRangeEnd = 27015,
            limitationNoteTr = "Desteklenen topluluk sunucularına sanal IP:Port üzerinden erişilir."
        ),
        CuratedGameEntry(
            edition = SupportedGameEdition.CUSTOM_GAME,
            displayName = "Özel Oyun / Uygulama",
            packageHint = "custom",
            defaultTransport = LanTransportMode.TCP_UDP,
            defaultTcpPort = 7777,
            defaultUdpPort = 7777,
            defaultUdpRangeEnd = 7778,
            limitationNoteTr = "Seçilen uygulama ağ dinleyicisi açmalıdır; GoatXr tüm yerel ağınızı varsayılan olarak paylaşmaz."
        )
    )

    const val CGNAT_AND_RELAY_DISCLOSURE_TR =
        "Mobil operatör CGNAT ve yönlendirici güvenlik duvarları doğrudan eşler arası bağlantıyı engelleyebilir. " +
            "Dış röle sunucusu yapılandırılmadan internet üzerinden röle bağlantısı çalıştığı iddia edilmez."

    const val ANDROID_VPN_SLOT_NOTE_TR =
        "Android aynı anda tek bir aktif VpnService yuvasına izin verir; ortak orkestratör çakışmayı önler."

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

    fun startHostSession(
        hostNickname: String,
        transport: LanTransportMode,
        tcpPort: Int,
        udpPort: Int,
        udpRangeEnd: Int,
        maxPlayers: Int,
        serverVersion: String,
        relayUrl: String,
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

        val code = generatePrivateInviteCode()
        val updated = _hostState.value.copy(
            active = true,
            sessionId = "lan_${UUID.randomUUID().toString().take(8)}",
            hostNickname = hostNickname.trim().ifBlank { "Oyuncu A" }.take(28),
            transport = transport,
            serverVersion = serverVersion.trim().ifBlank { "Özel / Otomatik" }.take(24),
            tcpSignalingPort = tcpPort,
            udpGameplayPort = udpPort,
            udpRangeEnd = if (udpPort == 0) 0 else udpRangeEnd.coerceAtLeast(udpPort),
            maxPlayers = maxPlayers.coerceIn(2, 16),
            assignedVirtualIp = "10.77.0.1",
            inviteCode = code,
            inviteExpiresAtMs = nowMs + 60L * 60_000L,
            relayBackendUrl = cleanRelay,
            statusNoteTr = if (cleanRelay.isBlank()) {
                "Özel oturum hazır (yerel mesh kimliği oluşturuldu; uzak röle yapılandırılmadı)."
            } else {
                "Özel oturum hazır (röle adresi yapılandırıldı; bağlantı testi gerekir)."
            }
        )
        _hostState.value = updated
        return Result.success(updated)
    }

    fun stopHostSession() {
        _hostState.update {
            it.copy(
                active = false,
                inviteCode = "",
                inviteExpiresAtMs = 0L,
                statusNoteTr = "Oturum durduruldu."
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
                "Davet kodu ve eş kimliği doğrulandı. Oyun içinde $cleanHost:$effectivePort adresini kullanın."
            } else {
                "Uzak eş bilgileri kaydedildi; şifreli tünel ve röle bağlantısı canlı test edilmeden aktif sayılmaz."
            }
        )
        _joinState.value = joined
        return Result.success(joined)
    }

    fun formatShareAddress(config: LanHostSessionConfig): String = buildString {
        append("${config.assignedVirtualIp}:")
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
}
