package com.example.host

import com.example.data.model.DiagnosticRedactor
import com.example.security.UrlSecurityValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class GoatHostMode(val labelTr: String, val descTr: String) {
    LOCAL_NETWORK(
        labelTr = "Yerel Ağ Sunucusu (Mod A)",
        descTr = "Yalnızca yerel Wi-Fi / LAN arayüzüne bağlanır. Kimlik doğrulama zorunludur."
    ),
    SECURE_REMOTE_RELAY(
        labelTr = "Güvenli Uzak Röle (Mod B)",
        descTr = "CGNAT ve güvenlik duvarı arkasından giden şifreli röle bağlantısı gerektirir."
    )
}

enum class GoatHostStatus(val labelTr: String) {
    STOPPED("Durduruldu"),
    STARTING("Başlatılıyor"),
    RUNNING_LOCAL("Çalışıyor (Yerel Ağ)"),
    RELAY_UNCONFIGURED("Röle Yapılandırılmadı"),
    ERROR("Hata")
}

data class GoatHostClientGrant(
    val peerId: String,
    val label: String,
    val pairingCode: String,
    val expiresAtMs: Long,
    val approved: Boolean = true,
    val revoked: Boolean = false,
    val bytesTransferred: Long = 0L,
    val activeSessions: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun isValidAt(nowMs: Long): Boolean = approved && !revoked && nowMs <= expiresAtMs
}

data class GoatHostConfig(
    val mode: GoatHostMode = GoatHostMode.LOCAL_NETWORK,
    val bindPort: Int = DEFAULT_PORT,
    val allowSocks5: Boolean = true,
    val allowHttpConnect: Boolean = true,
    val maxConcurrentClients: Int = 5,
    val bandwidthLimitKbps: Int = 2048,
    val allowedDestinationPorts: Set<Int> = DEFAULT_ALLOWED_PORTS,
    val sessionDurationMinutes: Int = 60,
    val remoteRelayUrl: String = "",
    val autoStartOnBoot: Boolean = false, // Always OFF by default
    val consentAccepted: Boolean = false
) {
    companion object {
        const val DEFAULT_PORT = 10880
        val DEFAULT_ALLOWED_PORTS = setOf(80, 443, 8080, 8443, 25565, 27015)
    }
}

data class GoatHostLogEntry(
    val timestampMs: Long,
    val level: String,
    val message: String
)

data class GoatHostSnapshot(
    val status: GoatHostStatus = GoatHostStatus.STOPPED,
    val mode: GoatHostMode = GoatHostMode.LOCAL_NETWORK,
    val localBindIp: String = "",
    val localPort: Int = GoatHostConfig.DEFAULT_PORT,
    val relayStatusTr: String = "Yapılandırılmadı",
    val publicAccessNoteTr: String = "Doğrulanmadı (mobil ağlar genellikle CGNAT kullanır).",
    val compatibilityNoteTr: String = "Geliştirici Seçenekleri veya ADB Kablosuz Hata Ayıklama gerekmez. Android uygulamaları tüm Wi-Fi bağlantısını kısıtlamasız ortak ağ geçidine çeviremez; yetkilendirilmiş proxy/röle çalışır.",
    val activeSessions: Int = 0,
    val totalConnections: Long = 0L,
    val rejectedConnections: Long = 0L,
    val bytesUploaded: Long = 0L,
    val bytesDownloaded: Long = 0L,
    val startedAtMs: Long = 0L,
    val lastRestartAtMs: Long = 0L,
    val clients: List<GoatHostClientGrant> = emptyList(),
    val logs: List<GoatHostLogEntry> = emptyList(),
    val lastError: String? = null
) {
    val endpointLabel: String
        get() = if (localBindIp.isNotBlank()) "$localBindIp:$localPort" else "Kapalı"
}

/**
 * Real authenticated local proxy host engine (SOCKS5 + HTTP CONNECT).
 * Security guarantees:
 * - Never exposes an unauthenticated public proxy.
 * - Binds strictly to a private/local IPv4 interface (never wildcard 0.0.0.0 by default).
 * - Requires a non-expired, non-revoked, approved pairing token on every connection.
 * - Enforces destination port allowlist, private-target blocking (SSRF protection), max clients,
 *   rate throttling, and explicit user consent before starting.
 * - Requires neither Developer Options nor ADB Wireless Debugging.
 */
object GoatHostEngine {
    private val secureRandom = SecureRandom()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val grants = ConcurrentHashMap<String, GoatHostClientGrant>()
    private val activeSessionCounter = AtomicInteger(0)
    private val totalConnections = AtomicLong(0L)
    private val rejectedConnections = AtomicLong(0L)
    private val bytesUp = AtomicLong(0L)
    private val bytesDown = AtomicLong(0L)
    private val recentAttemptTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()

    private val _config = MutableStateFlow(GoatHostConfig())
    val config: StateFlow<GoatHostConfig> = _config.asStateFlow()

    private val _snapshot = MutableStateFlow(GoatHostSnapshot())
    val snapshot: StateFlow<GoatHostSnapshot> = _snapshot.asStateFlow()

    private const val MAX_LOGS = 80
    private const val MAX_ATTEMPTS_PER_MIN_PER_IP = 30
    private const val RELAY_BUFFER_BYTES = 16 * 1024

    fun updateConfig(transform: (GoatHostConfig) -> GoatHostConfig) {
        _config.update {
            val updated = transform(it)
            updated.copy(
                bindPort = updated.bindPort.coerceIn(1024, 65535),
                maxConcurrentClients = updated.maxConcurrentClients.coerceIn(1, 20),
                bandwidthLimitKbps = updated.bandwidthLimitKbps.coerceIn(64, 100_000),
                sessionDurationMinutes = updated.sessionDurationMinutes.coerceIn(5, 1440)
            )
        }
    }

    fun generateOneTimeInvitation(
        label: String,
        durationMinutes: Int = _config.value.sessionDurationMinutes,
        nowMs: Long = System.currentTimeMillis()
    ): GoatHostClientGrant {
        val code = generatePairingCode()
        val grant = GoatHostClientGrant(
            peerId = "peer_${UUID.randomUUID().toString().take(8)}",
            label = label.trim().ifBlank { "Yetkili İstemci" }.take(32),
            pairingCode = code,
            expiresAtMs = nowMs + durationMinutes.coerceIn(5, 1440) * 60_000L,
            approved = true,
            revoked = false,
            createdAtMs = nowMs
        )
        grants[grant.peerId] = grant
        syncClients()
        appendLog("INFO", "Davetiye oluşturuldu: ${grant.peerId} (${durationMinutes} dk geçerli)")
        return grant
    }

    fun approveClient(peerId: String, approved: Boolean) {
        grants.computeIfPresent(peerId) { _, g -> g.copy(approved = approved) }
        syncClients()
        appendLog("INFO", "${peerId} onay durumu: ${if (approved) "Onaylandı" else "Beklemede"}")
    }

    fun revokeClient(peerId: String) {
        grants.computeIfPresent(peerId) { _, g -> g.copy(revoked = true, approved = false) }
        syncClients()
        appendLog("WARN", "Erişim iptal edildi: $peerId")
    }

    fun removeClient(peerId: String) {
        grants.remove(peerId)
        syncClients()
        appendLog("INFO", "İstemci kaydı silindi: $peerId")
    }

    fun clearAllClients() {
        grants.clear()
        syncClients()
        appendLog("WARN", "Tüm yetkili istemciler ve oturumlar temizlendi.")
    }

    fun validateInvitationToken(token: String?, nowMs: Long = System.currentTimeMillis()): GoatHostClientGrant? {
        val clean = token?.trim() ?: return null
        if (clean.length < 8) return null
        return grants.values.firstOrNull { grant ->
            constantTimeEquals(grant.pairingCode, clean) && grant.isValidAt(nowMs)
        }
    }

    fun isDestinationAllowed(
        host: String,
        port: Int,
        cfg: GoatHostConfig = _config.value
    ): Boolean {
        if (port !in 1..65535) return false
        if (cfg.allowedDestinationPorts.isNotEmpty() && port !in cfg.allowedDestinationPorts) return false
        if (host.isBlank() || host.length > 253) return false
        if (UrlSecurityValidator.isPrivateOrLocalHost(host)) return false
        return true
    }

    fun start(bindAddressOverride: String? = null): Result<String> {
        val cfg = _config.value
        if (!cfg.consentAccepted) {
            val err = "Başlatmadan önce ağ paylaşımı ve sorumluluk onayını kabul etmelisiniz."
            appendLog("WARN", err)
            return Result.failure(IllegalStateException(err))
        }
        if (cfg.mode == GoatHostMode.SECURE_REMOTE_RELAY && cfg.remoteRelayUrl.isBlank()) {
            _snapshot.update {
                it.copy(
                    status = GoatHostStatus.RELAY_UNCONFIGURED,
                    mode = cfg.mode,
                    relayStatusTr = "Röle URL'si yapılandırılmadı",
                    lastError = "Güvenli Uzak Röle için yapılandırılmış bir HTTPS/WSS röle adresi gerekir."
                )
            }
            appendLog("WARN", "Uzak röle URL'si boş olduğundan Mod B başlatılmadı.")
            return Result.failure(IllegalStateException("Uzak röle yapılandırılmadı."))
        }

        stopInternal(resetStatus = false)

        val localIp = bindAddressOverride ?: detectPrivateLanIpv4()
        if (localIp == null) {
            val err = "Özel yerel ağ (Wi-Fi/LAN) IPv4 arayüzü bulunamadı."
            _snapshot.update { it.copy(status = GoatHostStatus.ERROR, lastError = err) }
            appendLog("ERROR", err)
            return Result.failure(IllegalStateException(err))
        }

        return try {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(InetAddress.getByName(localIp), cfg.bindPort), cfg.maxConcurrentClients * 2)
            serverSocket = ss
            val actualPort = ss.localPort
            val now = System.currentTimeMillis()
            _snapshot.update {
                it.copy(
                    status = GoatHostStatus.RUNNING_LOCAL,
                    mode = cfg.mode,
                    localBindIp = localIp,
                    localPort = actualPort,
                    relayStatusTr = if (cfg.mode == GoatHostMode.SECURE_REMOTE_RELAY) {
                        "Yapılandırıldı (dış doğrulama bekleniyor)"
                    } else {
                        "Kapalı (Yerel Ağ Modu)"
                    },
                    startedAtMs = now,
                    lastRestartAtMs = now,
                    lastError = null
                )
            }
            appendLog("INFO", "Goat Host başlatıldı: $localIp:$actualPort (Kimlik doğrulama aktif)")

            acceptJob = scope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    val remoteIp = client.inetAddress?.hostAddress.orEmpty()
                    if (!checkRateLimit(remoteIp) || activeSessionCounter.get() >= _config.value.maxConcurrentClients) {
                        rejectedConnections.incrementAndGet()
                        runCatching { client.close() }
                        syncCounters()
                        appendLog("WARN", "Bağlantı reddedildi (limit/hız sınırı): $remoteIp")
                        continue
                    }
                    launch { handleClientSocket(client) }
                }
            }
            Result.success("$localIp:$actualPort")
        } catch (e: Exception) {
            val err = e.localizedMessage?.take(120) ?: "Sunucu soketi açılamadı."
            _snapshot.update { it.copy(status = GoatHostStatus.ERROR, lastError = err) }
            appendLog("ERROR", err)
            Result.failure(e)
        }
    }

    fun stop() {
        stopInternal(resetStatus = true)
        appendLog("INFO", "Goat Host durduruldu.")
    }

    fun restart(): Result<String> {
        stopInternal(resetStatus = false)
        return start()
    }

    private fun stopInternal(resetStatus: Boolean) {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        if (resetStatus) {
            _snapshot.update {
                it.copy(
                    status = GoatHostStatus.STOPPED,
                    activeSessions = 0
                )
            }
        }
    }

    private fun handleClientSocket(client: Socket) {
        activeSessionCounter.incrementAndGet()
        totalConnections.incrementAndGet()
        syncCounters()
        try {
            client.soTimeout = 15_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            input.mark(4)
            val firstByte = input.read()
            if (firstByte == -1) return
            input.reset()

            val cfg = _config.value
            if (firstByte == 0x05 && cfg.allowSocks5) {
                handleSocks5(input, output, cfg)
            } else if (cfg.allowHttpConnect && (firstByte == 'C'.code || firstByte == 'G'.code || firstByte == 'P'.code)) {
                handleHttpConnect(input, output, cfg)
            } else {
                rejectedConnections.incrementAndGet()
                appendLog("WARN", "Desteklenmeyen istemci protokolü reddedildi.")
            }
        } catch (_: Exception) {
            // Normal socket close / timeout
        } finally {
            runCatching { client.close() }
            activeSessionCounter.decrementAndGet()
            syncCounters()
        }
    }

    private fun handleSocks5(input: InputStream, output: OutputStream, cfg: GoatHostConfig) {
        val ver = input.read()
        val nMethods = input.read()
        if (ver != 0x05 || nMethods <= 0) return
        val methods = ByteArray(nMethods)
        if (!readFully(input, methods)) return

        // Require RFC 1929 Username/Password authentication (0x02) — never allow NO_AUTH (0x00).
        if (!methods.contains(0x02.toByte())) {
            output.write(byteArrayOf(0x05, 0xFF.toByte()))
            output.flush()
            rejectedConnections.incrementAndGet()
            return
        }
        output.write(byteArrayOf(0x05, 0x02))
        output.flush()

        val authVer = input.read()
        val uLen = input.read()
        if (authVer != 0x01 || uLen < 0) return
        val userBytes = ByteArray(uLen)
        if (!readFully(input, userBytes)) return
        val pLen = input.read()
        if (pLen < 0) return
        val passBytes = ByteArray(pLen)
        if (!readFully(input, passBytes)) return

        val token = String(passBytes, Charsets.UTF_8)
        val grant = validateInvitationToken(token)
        if (grant == null) {
            output.write(byteArrayOf(0x01, 0x01))
            output.flush()
            rejectedConnections.incrementAndGet()
            appendLog("WARN", "Yetkisiz SOCKS5 istemcisi reddedildi.")
            return
        }
        output.write(byteArrayOf(0x01, 0x00))
        output.flush()

        val header = ByteArray(4)
        if (!readFully(input, header) || header[0] != 0x05.toByte() || header[1] != 0x01.toByte()) {
            output.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            return
        }
        val targetHost = when (header[3].toInt() and 0xFF) {
            0x01 -> {
                val ip = ByteArray(4)
                if (!readFully(input, ip)) return
                InetAddress.getByAddress(ip).hostAddress ?: return
            }
            0x03 -> {
                val len = input.read()
                if (len <= 0) return
                val domain = ByteArray(len)
                if (!readFully(input, domain)) return
                String(domain, Charsets.UTF_8)
            }
            else -> return
        }
        val portBytes = ByteArray(2)
        if (!readFully(input, portBytes)) return
        val targetPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

        if (!isDestinationAllowed(targetHost, targetPort, cfg)) {
            output.write(byteArrayOf(0x05, 0x02, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            rejectedConnections.incrementAndGet()
            appendLog("WARN", "İzin verilmeyen hedef engellendi: port $targetPort")
            return
        }

        val upstream = Socket()
        try {
            upstream.connect(InetSocketAddress(targetHost, targetPort), 8_000)
            output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
            relayBidirectional(input, output, upstream, grant.peerId, cfg.bandwidthLimitKbps)
        } catch (_: Exception) {
            output.write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            output.flush()
        } finally {
            runCatching { upstream.close() }
        }
    }

    private fun handleHttpConnect(input: InputStream, output: OutputStream, cfg: GoatHostConfig) {
        val headerText = readHttpHeaders(input) ?: return
        val lines = headerText.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(" ") ?: return
        if (requestLine.size < 2 || !requestLine[0].equals("CONNECT", ignoreCase = true)) {
            output.write("HTTP/1.1 405 Method Not Allowed\r\n\r\n".toByteArray())
            output.flush()
            return
        }
        val authHeader = lines.firstOrNull { it.startsWith("Proxy-Authorization:", ignoreCase = true) }
            ?.substringAfter(":")?.trim()
        val token = extractBasicPasswordOrBearer(authHeader)
        val grant = validateInvitationToken(token)
        if (grant == null) {
            output.write("HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"GoatHost\"\r\n\r\n".toByteArray())
            output.flush()
            rejectedConnections.incrementAndGet()
            appendLog("WARN", "Yetkisiz HTTP CONNECT istemcisi reddedildi.")
            return
        }
        val hostPort = requestLine[1].trim()
        val host = hostPort.substringBeforeLast(':')
        val port = hostPort.substringAfterLast(':').toIntOrNull() ?: return
        if (!isDestinationAllowed(host, port, cfg)) {
            output.write("HTTP/1.1 403 Forbidden\r\n\r\n".toByteArray())
            output.flush()
            rejectedConnections.incrementAndGet()
            return
        }
        val upstream = Socket()
        try {
            upstream.connect(InetSocketAddress(host, port), 8_000)
            output.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
            output.flush()
            relayBidirectional(input, output, upstream, grant.peerId, cfg.bandwidthLimitKbps)
        } catch (_: Exception) {
            output.write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray())
            output.flush()
        } finally {
            runCatching { upstream.close() }
        }
    }

    private fun relayBidirectional(
        clientIn: InputStream,
        clientOut: OutputStream,
        upstream: Socket,
        peerId: String,
        limitKbps: Int
    ) {
        val upIn = upstream.getInputStream()
        val upOut = upstream.getOutputStream()
        val maxBytesPerSec = (limitKbps.coerceAtLeast(64) * 1024L) / 8L

        val upThread = Thread {
            pipeStream(clientIn, upOut, maxBytesPerSec) { n ->
                bytesUp.addAndGet(n)
                grants.computeIfPresent(peerId) { _, g -> g.copy(bytesTransferred = g.bytesTransferred + n) }
            }
        }
        upThread.start()
        pipeStream(upIn, clientOut, maxBytesPerSec) { n ->
            bytesDown.addAndGet(n)
            grants.computeIfPresent(peerId) { _, g -> g.copy(bytesTransferred = g.bytesTransferred + n) }
        }
        runCatching { upThread.join(1000) }
    }

    private fun pipeStream(input: InputStream, output: OutputStream, maxBytesPerSec: Long, onBytes: (Long) -> Unit) {
        val buffer = ByteArray(RELAY_BUFFER_BYTES)
        var windowStart = System.currentTimeMillis()
        var windowBytes = 0L
        try {
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                output.flush()
                onBytes(read.toLong())
                windowBytes += read
                val elapsed = System.currentTimeMillis() - windowStart
                if (windowBytes >= maxBytesPerSec && elapsed < 1000L) {
                    runCatching { Thread.sleep(1000L - elapsed) }
                    windowStart = System.currentTimeMillis()
                    windowBytes = 0L
                } else if (elapsed >= 1000L) {
                    windowStart = System.currentTimeMillis()
                    windowBytes = 0L
                }
            }
        } catch (_: Exception) {
            // Stream closed
        }
    }

    fun exportRedactedDiagnosticsJson(): String {
        val snap = _snapshot.value
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        val obj = buildJsonObject {
            put("status", snap.status.name)
            put("mode", snap.mode.name)
            put("endpoint", snap.endpointLabel)
            put("activeSessions", snap.activeSessions)
            put("totalConnections", snap.totalConnections)
            put("rejectedConnections", snap.rejectedConnections)
            put("bytesUploaded", snap.bytesUploaded)
            put("bytesDownloaded", snap.bytesDownloaded)
            put("relayStatus", snap.relayStatusTr)
            put("clients", buildJsonArray {
                snap.clients.forEach { c ->
                    add(buildJsonObject {
                        put("peerId", c.peerId)
                        put("label", c.label)
                        put("approved", c.approved)
                        put("revoked", c.revoked)
                        put("bytesTransferred", c.bytesTransferred)
                    })
                }
            })
            put("logs", buildJsonArray {
                snap.logs.takeLast(30).forEach { log ->
                    add(buildJsonObject {
                        put("time", df.format(Date(log.timestampMs)))
                        put("level", log.level)
                        put("message", DiagnosticRedactor.redact(log.message))
                    })
                }
            })
        }
        return Json { prettyPrint = true }.encodeToString(obj)
    }

    fun detectPrivateLanIpv4(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        interfaces
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { addr -> !addr.isLoopbackAddress && addr.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private fun checkRateLimit(remoteIp: String): Boolean {
        val now = System.currentTimeMillis()
        val q = recentAttemptTimestamps.computeIfAbsent(remoteIp) { ArrayDeque() }
        synchronized(q) {
            while (q.isNotEmpty() && now - q.first() > 60_000L) q.removeFirst()
            return if (q.size < MAX_ATTEMPTS_PER_MIN_PER_IP) {
                q.addLast(now)
                true
            } else {
                false
            }
        }
    }

    private fun extractBasicPasswordOrBearer(header: String?): String? {
        if (header.isNullOrBlank()) return null
        return when {
            header.startsWith("Bearer ", ignoreCase = true) -> header.substring(7).trim()
            header.startsWith("Basic ", ignoreCase = true) -> runCatching {
                val decoded = String(Base64.getDecoder().decode(header.substring(6).trim()), Charsets.UTF_8)
                decoded.substringAfter(':', "")
            }.getOrNull()
            else -> null
        }
    }

    private fun readHttpHeaders(input: InputStream): String? {
        val sb = StringBuilder()
        val buf = ByteArray(1)
        while (sb.length < 8192) {
            val r = input.read(buf)
            if (r <= 0) return null
            sb.append(buf[0].toInt().toChar())
            if (sb.endsWith("\r\n\r\n")) return sb.toString()
        }
        return null
    }

    private fun readFully(input: InputStream, dest: ByteArray): Boolean {
        var offset = 0
        while (offset < dest.size) {
            val read = input.read(dest, offset, dest.size - offset)
            if (read <= 0) return false
            offset += read
        }
        return true
    }

    private fun generatePairingCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val chars = CharArray(12) { alphabet[secureRandom.nextInt(alphabet.length)] }
        return "${chars.concatToString(0, 4)}-${chars.concatToString(4, 8)}-${chars.concatToString(8, 12)}"
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private fun syncClients() {
        _snapshot.update { it.copy(clients = grants.values.sortedByDescending { c -> c.createdAtMs }) }
    }

    private fun syncCounters() {
        _snapshot.update {
            it.copy(
                activeSessions = activeSessionCounter.get(),
                totalConnections = totalConnections.get(),
                rejectedConnections = rejectedConnections.get(),
                bytesUploaded = bytesUp.get(),
                bytesDownloaded = bytesDown.get()
            )
        }
    }

    private fun appendLog(level: String, message: String) {
        val safe = DiagnosticRedactor.redact(message)
        _snapshot.update { snap ->
            snap.copy(logs = (snap.logs + GoatHostLogEntry(System.currentTimeMillis(), level, safe)).takeLast(MAX_LOGS))
        }
    }
}
