package com.example.mesh

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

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

enum class MeshRoomLifecycleStage(val labelTr: String) {
    IDLE("Hazır"),
    CREATING("Oluşturuluyor"),
    DISCOVERING("Eş Aranıyor"),
    WAITING_FOR_PEERS("Eş Bekleniyor"),
    READY("Oda Hazır"),
    FAILED("Başarısız"),
    CANCELLED("İptal Edildi")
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
    val jitterMs: Int? = null,
    val packetLossPct: Int? = null,
    val downloadKbps: Double? = null,
    val uploadKbps: Double? = null,
    val probeProtocolLabel: String = "",
    val rttSamplesMs: List<Int> = emptyList(),
    val lastCheckedMs: Long = 0L
)

data class MeshRoomState(
    val active: Boolean = false,
    val lifecycleStage: MeshRoomLifecycleStage = MeshRoomLifecycleStage.IDLE,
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
    val relayConfigured: Boolean = false,
    val relayStatusLabelTr: String = "RELAY NOT CONFIGURED",
    val vpnSlotNoteTr: String = "Android aynı anda tek bir sistem VpnService yuvasına izin verir. Ana GoatXr VPN tüneli aktifken ikinci bir bağımsız sanal arayüz açılamaz. Uzak WAN/CGNAT eşleri için harici röle sunucusu gerekir (RELAY NOT CONFIGURED).",
    val statusMessageTr: String = "Oda oluşturulmadı."
)

/**
 * Pure, testable calculators & honest formatters for Goat Gaming Mesh telemetry.
 * Unmeasured metrics always render as "—" / "N/A" — never fake 0 ms or 0% loss.
 */
object MeshMetricsCalculator {
    private const val MAX_RTT_WINDOW = 20

    fun appendSample(existing: List<Int>, rttMs: Int): List<Int> {
        val next = existing + rttMs.coerceAtLeast(1)
        return if (next.size > MAX_RTT_WINDOW) next.takeLast(MAX_RTT_WINDOW) else next
    }

    /** Mean absolute difference between consecutive RTT samples (RFC-style jitter approximation). */
    fun computeJitterMs(samples: List<Int>): Int? {
        if (samples.size < 2) return null
        var diffSum = 0.0
        for (i in 1 until samples.size) {
            diffSum += abs(samples[i] - samples[i - 1])
        }
        return (diffSum / (samples.size - 1)).roundToInt()
    }

    /** Sliding-window packet loss percentage (0..100), or null when nothing was sent. */
    fun computePacketLossPct(sent: Int, received: Int): Int? {
        if (sent <= 0) return null
        val boundedReceived = received.coerceIn(0, sent)
        val lost = sent - boundedReceived
        return ((lost * 100.0) / sent).roundToInt().coerceIn(0, 100)
    }

    /** Computes throughput in kilobits/sec from real byte deltas and elapsed milliseconds. */
    fun computeRateKbps(bytesDelta: Long, elapsedMs: Long): Double? {
        if (bytesDelta < 0L || elapsedMs <= 0L) return null
        return (bytesDelta * 8.0) / elapsedMs.toDouble()
    }

    fun formatMs(value: Int?): String = value?.let { "$it ms" } ?: "—"

    fun formatPct(value: Int?): String = value?.let { "%$it" } ?: "N/A"

    fun formatRate(downKbps: Double?, upKbps: Double?): String {
        if (downKbps == null && upKbps == null) return "—"
        val d = downKbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
        val u = upKbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
        return "↓$d / ↑$u kbps"
    }
}

/**
 * Goat Gaming Mesh V28 — private authenticated room, peer approval, virtual IP assignment,
 * Minecraft Java (TCP/25565) & Bedrock (UDP/19132) profiles, honest TCP/UDP echo probes,
 * and nullable real-only metrics.
 *
 * Security & honesty guarantees:
 * - Rooms are private by default with expiring invite codes.
 * - Unauthorized/unapproved peers are excluded from routing.
 * - Unrelated LAN devices are isolated by default.
 * - Failed TCP/UDP probes NEVER claim RELAYED or fake 100% loss on single unverified attempts.
 * - No relay server is bundled — WAN/CGNAT honestly displays RELAY NOT CONFIGURED.
 */
object GoatGamingMesh {
    private val secureRandom = SecureRandom()
    const val UDP_ECHO_MAGIC: Int = 0x47584D53 // "GXMS"
    const val UDP_ECHO_PACKET_SIZE: Int = 16

    val builtInGameProfiles = listOf(
        GameConnectionProfile(
            id = "minecraft_java",
            name = "Minecraft (Java)",
            defaultPort = 25565,
            protocolLabel = "TCP",
            discoveryNoteTr = "Doğrudan sunucu adresi olarak sanal IP:25565 girin. Çok noktaya yayın (LAN multicast) her ağda aktarılmaz."
        ),
        GameConnectionProfile(
            id = "minecraft_bedrock",
            name = "Minecraft (Bedrock)",
            defaultPort = 19132,
            protocolLabel = "UDP",
            discoveryNoteTr = "Bedrock / BDS için UDP 19132 kullanılır. Doğrudan adres girin; NAT/CGNAT arkasında harici röle gerekir."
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

    fun buildUdpEchoPayload(seq: Int, sentNanos: Long = System.nanoTime()): ByteArray {
        val buf = ByteBuffer.allocate(UDP_ECHO_PACKET_SIZE)
        buf.putInt(UDP_ECHO_MAGIC)
        buf.putInt(seq)
        buf.putLong(sentNanos)
        return buf.array()
    }

    fun matchesUdpEchoPayload(data: ByteArray, length: Int, expectedSeq: Int): Boolean {
        if (length < UDP_ECHO_PACKET_SIZE || data.size < UDP_ECHO_PACKET_SIZE) return false
        val buf = ByteBuffer.wrap(data, 0, length)
        val magic = buf.int
        val seq = buf.int
        return magic == UDP_ECHO_MAGIC && seq == expectedSeq
    }

    fun createRoom(
        roomName: String,
        game: GameConnectionProfile = builtInGameProfiles.first(),
        nowMs: Long = System.currentTimeMillis()
    ) {
        val cleanName = roomName.trim().ifBlank { "GoatXr Oyun Odası" }.take(36)
        val roomId = "mesh_${UUID.randomUUID().toString().take(8)}"
        val code = generateInviteCode()
        _state.value = MeshRoomState(
            active = true,
            lifecycleStage = MeshRoomLifecycleStage.WAITING_FOR_PEERS,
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
                lifecycleStage = MeshRoomLifecycleStage.WAITING_FOR_PEERS,
                peers = it.peers + peer,
                statusMessageTr = "${peer.displayName} onay bekliyor ($assignedIp)."
            )
        }
        return Result.success(peer)
    }

    fun approvePeer(peerId: String) {
        _state.update { s ->
            val updated = s.peers.map { if (it.peerId == peerId && !it.revoked) it.copy(approved = true) else it }
            val hasApproved = updated.any { it.approved && !it.revoked }
            s.copy(
                peers = updated,
                lifecycleStage = if (hasApproved) MeshRoomLifecycleStage.READY else s.lifecycleStage,
                statusMessageTr = "Eş onaylandı."
            )
        }
    }

    fun removeOrRevokePeer(peerId: String) {
        _state.update { s ->
            val remaining = s.peers.filterNot { it.peerId == peerId }
            val nextStage = when {
                !s.active -> MeshRoomLifecycleStage.IDLE
                remaining.any { it.approved && !it.revoked } -> MeshRoomLifecycleStage.READY
                else -> MeshRoomLifecycleStage.WAITING_FOR_PEERS
            }
            s.copy(
                peers = remaining,
                lifecycleStage = nextStage,
                statusMessageTr = "Eş odadan çıkarıldı ve erişimi iptal edildi."
            )
        }
    }

    fun disconnectRoom() {
        _state.value = MeshRoomState(
            lifecycleStage = MeshRoomLifecycleStage.CANCELLED,
            statusMessageTr = "Oda bağlantısı kesildi."
        )
    }

    fun recordPeerTrafficSample(
        peerId: String,
        downBytesDelta: Long,
        upBytesDelta: Long,
        elapsedMs: Long
    ) {
        val down = MeshMetricsCalculator.computeRateKbps(downBytesDelta, elapsedMs)
        val up = MeshMetricsCalculator.computeRateKbps(upBytesDelta, elapsedMs)
        _state.update { s ->
            s.copy(
                peers = s.peers.map {
                    if (it.peerId == peerId) it.copy(downloadKbps = down, uploadKbps = up) else it
                }
            )
        }
    }

    /**
     * Real TCP reachability probe.
     * V28 fix: failed TCP connect sets UNVERIFIED with null RTT & null packet loss
     * (never fabricates RELAYED or 100% loss).
     */
    suspend fun probePeerReachability(peerId: String, timeoutMs: Int = 3000): Unit = withContext(Dispatchers.IO) {
        val peer = _state.value.peers.firstOrNull { it.peerId == peerId } ?: return@withContext
        val now = System.currentTimeMillis()
        if (peer.endpointHost.isBlank() || peer.endpointPort !in 1..65535) {
            _state.update { s ->
                s.copy(peers = s.peers.map {
                    if (it.peerId == peerId) it.copy(
                        measuredRttMs = null,
                        jitterMs = null,
                        packetLossPct = null,
                        probeProtocolLabel = "TCP",
                        transportType = MeshTransportType.UNVERIFIED,
                        lastCheckedMs = now
                    ) else it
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
            transport = MeshTransportType.UNVERIFIED
        } finally {
            runCatching { socket.close() }
        }
        _state.update { s ->
            s.copy(peers = s.peers.map { current ->
                if (current.peerId == peerId) {
                    val samples = if (rtt != null) MeshMetricsCalculator.appendSample(current.rttSamplesMs, rtt) else current.rttSamplesMs
                    current.copy(
                        measuredRttMs = rtt,
                        jitterMs = if (rtt != null) MeshMetricsCalculator.computeJitterMs(samples) else null,
                        packetLossPct = null, // Single TCP handshake does not represent UDP packet loss
                        probeProtocolLabel = "TCP",
                        rttSamplesMs = samples,
                        transportType = transport,
                        lastCheckedMs = System.currentTimeMillis()
                    )
                } else current
            })
        }
    }

    /**
     * Sequence-numbered UDP echo probe (for Minecraft Bedrock / UDP echo responders).
     * Measures genuine RTT, jitter, and sliding-window packet loss.
     * If no valid GXMS echo reply is received, marks peer UNVERIFIED (never fakes RELAYED).
     */
    suspend fun probePeerUdpEcho(
        peerId: String,
        timeoutMs: Int = 1500,
        probeCount: Int = 3
    ): Unit = withContext(Dispatchers.IO) {
        val peer = _state.value.peers.firstOrNull { it.peerId == peerId } ?: return@withContext
        val safeCount = probeCount.coerceIn(1, 10)
        if (peer.endpointHost.isBlank() || peer.endpointPort !in 1..65535) {
            _state.update { s ->
                s.copy(peers = s.peers.map {
                    if (it.peerId == peerId) it.copy(
                        measuredRttMs = null,
                        jitterMs = null,
                        packetLossPct = null,
                        probeProtocolLabel = "UDP",
                        transportType = MeshTransportType.UNVERIFIED,
                        lastCheckedMs = System.currentTimeMillis()
                    ) else it
                })
            }
            return@withContext
        }

        val collectedRtts = mutableListOf<Int>()
        var sent = 0
        var received = 0
        var socket: DatagramSocket? = null
        try {
            val targetAddr = InetAddress.getByName(peer.endpointHost)
            socket = DatagramSocket().apply {
                soTimeout = timeoutMs.coerceIn(300, 5000)
            }
            val recvBuf = ByteArray(128)
            for (seq in 1..safeCount) {
                val payload = buildUdpEchoPayload(seq)
                val outPkt = DatagramPacket(payload, payload.size, targetAddr, peer.endpointPort)
                val t0 = System.nanoTime()
                sent++
                socket.send(outPkt)
                try {
                    val inPkt = DatagramPacket(recvBuf, recvBuf.size)
                    socket.receive(inPkt)
                    if (matchesUdpEchoPayload(inPkt.data, inPkt.length, seq)) {
                        val rttMs = (((System.nanoTime() - t0) / 1_000_000.0).roundToInt()).coerceAtLeast(1)
                        collectedRtts += rttMs
                        received++
                    }
                } catch (_: SocketTimeoutException) {
                    // Honest timeout — counted as lost probe in sliding window
                }
            }
        } catch (_: Exception) {
            // Network/DNS error — keep unverified
        } finally {
            runCatching { socket?.close() }
        }

        val avgRtt = if (collectedRtts.isNotEmpty()) collectedRtts.average().roundToInt() else null
        val lossPct = if (sent > 0 && received > 0) {
            MeshMetricsCalculator.computePacketLossPct(sent, received)
        } else if (sent > 0 && received == 0) {
            // Honest: no echo responder detected, leave UNVERIFIED and loss null so we don't confuse filtered/non-echo peers
            null
        } else null
        val transport = if (received > 0) MeshTransportType.DIRECT else MeshTransportType.UNVERIFIED

        _state.update { s ->
            s.copy(peers = s.peers.map { current ->
                if (current.peerId == peerId) {
                    val merged = collectedRtts.fold(current.rttSamplesMs) { acc, sample ->
                        MeshMetricsCalculator.appendSample(acc, sample)
                    }
                    current.copy(
                        measuredRttMs = avgRtt,
                        jitterMs = if (collectedRtts.isNotEmpty()) MeshMetricsCalculator.computeJitterMs(merged) else null,
                        packetLossPct = lossPct,
                        probeProtocolLabel = "UDP",
                        rttSamplesMs = merged,
                        transportType = transport,
                        lastCheckedMs = System.currentTimeMillis()
                    )
                } else current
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
