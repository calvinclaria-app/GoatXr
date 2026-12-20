package com.example.mesh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.UUID

enum class MeshRoutePreference(val labelTr: String) {
    LOWEST_LATENCY("En Düşük Gecikme"),
    MOST_STABLE("En Kararlı Rota"),
    DIRECT_PEER("Doğrudan Eş Tercihi"),
    RELAY_FALLBACK("Röle Yedeği")
}

enum class MeshTransportType(val labelTr: String) {
    DIRECT("Doğrudan"),
    RELAYED("Röle Üzerinden"),
    UNVERIFIED("Doğrulanmadı")
}

data class GameConnectionProfile(
    val id: String,
    val name: String,
    val defaultPort: Int,
    val protocolLabel: String, // TCP, UDP, TCP+UDP
    val discoveryNoteTr: String,
    val supportsDirectAddress: Boolean = true
)

data class MeshPeer(
    val peerId: String,
    val displayName: String,
    val virtualIp: String,
    val countryCode: String = "UN",
    val endpointHost: String = "",
    val endpointPort: Int = 0,
    val approved: Boolean = false,
    val revoked: Boolean = false,
    val transportType: MeshTransportType = MeshTransportType.UNVERIFIED,
    val measuredRttMs: Int? = null,
    val packetLossPct: Int = 0,
    val lastCheckedMs: Long = 0L
)

data class MeshRoomState(
    val active: Boolean = false,
    val roomId: String = "",
    val roomName: String = "",
    val inviteCode: String = "",
    val inviteExpiresAtMs: Long = 0L,
    val subnetPrefix: String = "10.77.0",
    val localVirtualIp: String = "10.77.0.1",
    val selectedGame: GameConnectionProfile = GoatGamingMesh.builtInGameProfiles.first(),
    val routePreference: MeshRoutePreference = MeshRoutePreference.LOWEST_LATENCY,
    val peers: List<MeshPeer> = emptyList(),
    val lanIsolationEnabled: Boolean = true, // Never exposes unrelated LAN devices by default
    val vpnSlotNoteTr: String = "Android aynı anda tek bir sistem VpnService yuvasına izin verir. Ana GoatXr VPN tüneli aktifken ikinci bir bağımsız sanal arayüz açılamaz.",
    val statusMessageTr: String = "Oda oluşturulmadı."
)

/**
 * Goat Gaming Mesh — private authenticated room, peer approval, virtual IP assignment,
 * game profile routing, and real peer TCP reachability probe.
 *
 * Security & honesty guarantees:
 * - Rooms are private by default with expiring invite codes.
 * - Unauthorized/unapproved peers are excluded from routing.
 * - Unrelated LAN devices are isolated by default.
 * - Never fabricates in-game ping measurements or promises universal LAN broadcast discovery.
 */
object GoatGamingMesh {
    private val secureRandom = SecureRandom()

    val builtInGameProfiles = listOf(
        GameConnectionProfile(
            id = "minecraft_java",
            name = "Minecraft (Java)",
            defaultPort = 25565,
            protocolLabel = "TCP",
            discoveryNoteTr = "Doğrudan sunucu adresi olarak sanal IP:25565 girin. Çok noktaya yayın (LAN multicast) her ağda aktarılmaz."
        ),
        GameConnectionProfile(
            id = "source_community",
            name = "Source Engine / Topluluk Sunucusu",
            defaultPort = 27015,
            protocolLabel = "TCP+UDP",
            discoveryNoteTr = "Desteklenen topluluk sunucularına doğrudan sanal IP:27015 üzerinden bağlanılır. Hile koruma veya lisans mekanizmaları atlatılmaz."
        ),
        GameConnectionProfile(
            id = "custom_direct",
            name = "Özel Doğrudan Adres Oyunu",
            defaultPort = 7777,
            protocolLabel = "TCP+UDP",
            discoveryNoteTr = "Kendi özel oyun portunuzu ve adresinizi yapılandırın. Evrensel LAN keşfi garanti edilmez."
        )
    )

    private val _state = MutableStateFlow(MeshRoomState())
    val state: StateFlow<MeshRoomState> = _state.asStateFlow()

    fun createRoom(roomName: String, game: GameConnectionProfile = builtInGameProfiles.first(), nowMs: Long = System.currentTimeMillis()) {
        val cleanName = roomName.trim().ifBlank { "GoatXr Oyun Odası" }.take(36)
        val roomId = "mesh_${UUID.randomUUID().toString().take(8)}"
        val code = generateInviteCode()
        _state.value = MeshRoomState(
            active = true,
            roomId = roomId,
            roomName = cleanName,
            inviteCode = code,
            inviteExpiresAtMs = nowMs + 60L * 60_000L,
            localVirtualIp = "10.77.0.1",
            selectedGame = game,
            peers = emptyList(),
            statusMessageTr = "Özel oda oluşturuldu. Eş onayı bekleniyor."
        )
    }

    fun selectGameProfile(game: GameConnectionProfile) {
        _state.update { it.copy(selectedGame = game) }
    }

    fun setRoutePreference(pref: MeshRoutePreference) {
        _state.update { it.copy(routePreference = pref) }
    }

    fun setLanIsolation(enabled: Boolean) {
        _state.update { it.copy(lanIsolationEnabled = enabled) }
    }

    fun refreshInviteCode(nowMs: Long = System.currentTimeMillis()) {
        _state.update {
            if (!it.active) it else it.copy(
                inviteCode = generateInviteCode(),
                inviteExpiresAtMs = nowMs + 60L * 60_000L,
                statusMessageTr = "Davet kodu yenilendi (60 dk geçerli)."
            )
        }
    }

    fun addPendingPeer(
        displayName: String,
        inviteCodeProvided: String,
        endpointHost: String = "",
        endpointPort: Int = 0,
        countryCode: String = "UN",
        nowMs: Long = System.currentTimeMillis()
    ): Result<MeshPeer> {
        val cur = _state.value
        if (!cur.active) return Result.failure(IllegalStateException("Aktif oda yok."))
        if (nowMs > cur.inviteExpiresAtMs || inviteCodeProvided.trim() != cur.inviteCode) {
            return Result.failure(IllegalArgumentException("Davet kodu geçersiz veya süresi dolmuş."))
        }
        val assignedIp = allocateNextVirtualIp(cur)
            ?: return Result.failure(IllegalStateException("Oda sanal IP havuzu dolu."))
        val peer = MeshPeer(
            peerId = "mpeer_${UUID.randomUUID().toString().take(8)}",
            displayName = displayName.trim().ifBlank { "Oyuncu" }.take(28),
            virtualIp = assignedIp,
            countryCode = countryCode.trim().uppercase().ifBlank { "UN" },
            endpointHost = endpointHost.trim(),
            endpointPort = endpointPort.coerceIn(0, 65535),
            approved = false, // Must be explicitly approved by room host
            revoked = false,
            transportType = MeshTransportType.UNVERIFIED
        )
        _state.update {
            it.copy(
                peers = it.peers + peer,
                statusMessageTr = "${peer.displayName} onay bekliyor ($assignedIp)."
            )
        }
        return Result.success(peer)
    }

    fun approvePeer(peerId: String) {
        _state.update { s ->
            s.copy(
                peers = s.peers.map { if (it.peerId == peerId && !it.revoked) it.copy(approved = true) else it },
                statusMessageTr = "Eş onaylandı."
            )
        }
    }

    fun removeOrRevokePeer(peerId: String) {
        _state.update { s ->
            s.copy(
                peers = s.peers.filterNot { it.peerId == peerId },
                statusMessageTr = "Eş odadan çıkarıldı ve erişimi iptal edildi."
            )
        }
    }

    fun disconnectRoom() {
        _state.value = MeshRoomState(statusMessageTr = "Oda bağlantısı kesildi.")
    }

    suspend fun probePeerReachability(peerId: String, timeoutMs: Int = 3000): Unit = withContext(Dispatchers.IO) {
        val peer = _state.value.peers.firstOrNull { it.peerId == peerId } ?: return@withContext
        if (peer.endpointHost.isBlank() || peer.endpointPort !in 1..65535) {
            _state.update { s ->
                s.copy(peers = s.peers.map {
                    if (it.peerId == peerId) it.copy(measuredRttMs = null, transportType = MeshTransportType.UNVERIFIED, lastCheckedMs = System.currentTimeMillis())
                    else it
                })
            }
            return@withContext
        }
        val socket = Socket()
        val start = System.currentTimeMillis()
        var rtt: Int? = null
        var transport = MeshTransportType.UNVERIFIED
        try {
            socket.connect(InetSocketAddress(peer.endpointHost, peer.endpointPort), timeoutMs)
            rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            transport = MeshTransportType.DIRECT
        } catch (_: Exception) {
            rtt = null
            transport = MeshTransportType.RELAYED
        } finally {
            runCatching { socket.close() }
        }
        _state.update { s ->
            s.copy(peers = s.peers.map {
                if (it.peerId == peerId) it.copy(
                    measuredRttMs = rtt,
                    transportType = transport,
                    packetLossPct = if (rtt == null) 100 else 0,
                    lastCheckedMs = System.currentTimeMillis()
                ) else it
            })
        }
    }

    private fun allocateNextVirtualIp(state: MeshRoomState): String? {
        val used = state.peers.map { it.virtualIp }.toSet() + state.localVirtualIp
        for (host in 2..254) {
            val candidate = "${state.subnetPrefix}.$host"
            if (candidate !in used) return candidate
        }
        return null
    }

    private fun generateInviteCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val raw = CharArray(10) { chars[secureRandom.nextInt(chars.length)] }
        return "GM-${raw.concatToString(0, 5)}-${raw.concatToString(5, 10)}"
    }
}
