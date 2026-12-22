package com.example.vpn

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import com.example.diagnostics.AdvancedPingLab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ConnectionPipelineStage(val order: Int, val code: String, val labelTr: String) {
    PROFILE_VALIDATION(1, "STAGE_1_PROFILE", "Profil Doğrulama"),
    NETWORK_VALIDATION(2, "STAGE_2_NETWORK", "Ağ & Erişim Doğrulama"),
    PROTOCOL_VALIDATION(3, "STAGE_3_PROTOCOL", "Protokol El Sıkışması"),
    ENGINE_VALIDATION(4, "STAGE_4_ENGINE", "Motor & ABI Kontrolü"),
    VPN_ESTABLISHMENT(5, "STAGE_5_VPN_TUN", "VPN & TUN Kurulumu"),
    END_TO_END_VERIFICATION(6, "STAGE_6_VERIFY", "Uçtan Uca Doğrulama"),
    SUCCESS(7, "STAGE_7_SUCCESS", "Bağlantı Doğrulandı")
}

/**
 * Complete V17 structured error classification matching all required diagnostic codes.
 */
enum class V17DiagnosticErrorCode(
    val titleTr: String,
    val explanationTr: String,
    val retryable: Boolean
) {
    CORE_NOT_FOUND(
        "VPN çekirdeği eksik",
        "Bu protokol için gerekli yerel TUN motoru bu derlemede paketlenmemiş.",
        retryable = false
    ),
    CORE_INITIALIZATION_FAILED(
        "Çekirdek başlatılamadı",
        "Seçili ağ motoru başlatma kontrolünü geçemedi.",
        retryable = false
    ),
    CORE_ABI_UNSUPPORTED(
        "Mimari desteklenmiyor",
        "Bu cihazın işlemci mimarisi için uyumlu yerel kütüphane bulunamadı.",
        retryable = false
    ),
    VPN_PERMISSION_DENIED(
        "VPN izni verilmedi",
        "Tünel açmak için Android VPN iznini onaylayın.",
        retryable = true
    ),
    TUN_INTERFACE_FAILED(
        "TUN arayüzü kurulamadı",
        "Android sanal ağ arayüzü oluşturulamadı.",
        retryable = true
    ),
    DNS_RESOLUTION_FAILED(
        "DNS çözümlenemedi",
        "Sunucu alan adı IP adresine çözümlenemedi.",
        retryable = true
    ),
    TCP_CONNECT_TIMEOUT(
        "TCP bağlantı zaman aşımı",
        "Uç nokta belirlenen sürede TCP bağlantısına yanıt vermedi.",
        retryable = true
    ),
    TCP_CONNECTION_REFUSED(
        "Bağlantı reddedildi",
        "Hedef port bağlantıyı aktif olarak reddetti.",
        retryable = false
    ),
    PROTOCOL_MISMATCH(
        "Protokol uyuşmazlığı",
        "Sunucu yanıtı bildirilen protokolle eşleşmiyor.",
        retryable = false
    ),
    SOCKS_HANDSHAKE_FAILED(
        "SOCKS el sıkışması başarısız",
        "Seçili SOCKS sunucusu el sıkışmayı tamamlayamadı.",
        retryable = true
    ),
    SOCKS_AUTHENTICATION_FAILED(
        "SOCKS kimlik doğrulama hatası",
        "Kullanıcı adı/parola veya kimlik doğrulama yöntemi reddedildi.",
        retryable = false
    ),
    UDP_UNSUPPORTED(
        "UDP desteklenmiyor",
        "Bu protokol/motor yapılandırmasında doğrulanmış UDP desteği yok.",
        retryable = false
    ),
    REMOTE_CONNECTION_CLOSED(
        "Uzak bağlantı kapandı",
        "Uzak sunucu el sıkışma tamamlanmadan bağlantıyı kapattı.",
        retryable = true
    ),
    TUNNEL_VERIFICATION_FAILED(
        "Tünel doğrulanamadı",
        "Gerçek giden trafik yönlendirmesi doğrulanamadı.",
        retryable = true
    ),
    EXIT_IP_UNVERIFIED(
        "Çıkış IP doğrulanamadı",
        "Tünel üzerinden gerçek çıkış IP adresi okunamadı.",
        retryable = true
    ),
    DNS_LEAK_DETECTED(
        "DNS sızıntısı algılandı",
        "DNS sorgularının beklenen tünel rotasını takip etmediği görüldü.",
        retryable = false
    ),
    CONNECTION_TIMEOUT(
        "Bağlantı zaman aşımı",
        "İşlem izin verilen toplam sürede tamamlanamadı.",
        retryable = true
    )
}

enum class SmartRecoveryMode(val labelTr: String, val descTr: String) {
    DISABLED("Kapalı", "Otomatik tekrar veya sunucu değişimi yapılmaz."),
    AUTOMATIC_RETRY("Otomatik Yeniden Dene", "Yalnızca geçici hatalarda kontrollü yeniden deneme yapılır."),
    AUTOMATIC_SERVER_SWITCHING("Otomatik Sunucu Değiştir", "Hata sonrası engelli/karantinadaki olmayan uyumlu adaya geçilir."),
    FULL_SMART_RECOVERY("Tam Akıllı Kurtarma", "Açık kullanıcı onayı ile yeniden deneme + sıralı yedek geçiş (maks. 5 aday).")
}

enum class ConnectionEngineMode(val labelTr: String, val noticeTr: String) {
    FULL_DEVICE_VPN(
        "Tam Cihaz VPN Modu",
        "Desteklenen cihaz trafiğini VpnService ve uyumlu TUN çekirdeği üzerinden yönlendirir."
    ),
    APP_LEVEL_PROXY(
        "Uygulama Düzeyi Proxy Modu",
        "Bu mod tüm cihaz trafiğini VPN üzerinden yönlendirmez."
    )
}

data class ProtocolCompatibilityRule(
    val protocol: ProtocolType,
    val label: String,
    val tcpSupported: Boolean,
    val udpSupportedNote: String,
    val hostnameHandling: String,
    val authRequirement: String,
    val requiresNativeEngine: Boolean
)

data class EndpointCompatibilityReport(
    val host: String,
    val port: Int,
    val declaredProtocol: ProtocolType,
    val addressValid: Boolean,
    val dnsResolved: Boolean,
    val tcpReachable: Boolean,
    val protocolRecognized: Boolean,
    val authAccepted: Boolean,
    val tunnelSupported: Boolean,
    val tunnelEstablished: Boolean = false, // Reachable port is NEVER proof of a working VPN tunnel
    val tcpLatencyMs: Int? = null,
    val handshakeDurationMs: Int? = null,
    val failedStage: ConnectionPipelineStage? = null,
    val errorCode: V17DiagnosticErrorCode? = null,
    val detailTr: String = "",
    val testedAtMs: Long = System.currentTimeMillis()
)

data class PipelineLogEntry(
    val timestampMs: Long,
    val attemptNumber: Int,
    val stage: ConnectionPipelineStage,
    val engineResponse: String = "",
    val endpointResponse: String = "",
    val protocolResult: String = "",
    val tunnelResult: String = "",
    val exitIpResult: String = "",
    val finalState: String = ""
)

/**
 * V17 Adaptive Connection Engine.
 * Implements strict 7-stage validation, protocol compatibility rules, real declared-protocol
 * Endpoint Compatibility Testing, smart candidate ranking, and redacted diagnostic terminal output.
 */
object V17AdaptiveConnectionEngine {
    const val DEFAULT_MAX_RECOVERY_CANDIDATES = 5
    const val APP_LEVEL_PROXY_DISCLOSURE_TR = "Bu mod tüm cihaz trafiğini VPN üzerinden yönlendirmez."

    val protocolCompatibilityMatrix: List<ProtocolCompatibilityRule> = listOf(
        ProtocolCompatibilityRule(
            ProtocolType.SOCKS4, "SOCKS4 / SOCKS4a",
            tcpSupported = true,
            udpSupportedNote = "Desteklenmez (TCP odaklı)",
            hostnameHandling = "SOCKS4a ile alan adı desteği",
            authRequirement = "Kullanıcı adı/parola yok (opsiyonel USERID)",
            requiresNativeEngine = true
        ),
        ProtocolCompatibilityRule(
            ProtocolType.SOCKS5, "SOCKS5",
            tcpSupported = true,
            udpSupportedNote = "Yalnızca doğrulanmış UDP ASSOCIATE sonrası",
            hostnameHandling = "ATYP=DOMAIN desteklenir",
            authRequirement = "NO_AUTH veya RFC 1929 kullanıcı/parola",
            requiresNativeEngine = true
        ),
        ProtocolCompatibilityRule(
            ProtocolType.HTTP, "HTTP Proxy",
            tcpSupported = true,
            udpSupportedNote = "Desteklenmez",
            hostnameHandling = "Tam HTTP/CONNECT alan adı",
            authRequirement = "Opsiyonel Basic Proxy-Authorization",
            requiresNativeEngine = false
        ),
        ProtocolCompatibilityRule(
            ProtocolType.HTTPS, "HTTPS / HTTP CONNECT",
            tcpSupported = true,
            udpSupportedNote = "Desteklenmez",
            hostnameHandling = "TLS/CONNECT alan adı",
            authRequirement = "Opsiyonel Basic Proxy-Authorization",
            requiresNativeEngine = false
        ),
        ProtocolCompatibilityRule(
            ProtocolType.WIREGUARD, "WireGuard",
            tcpSupported = true,
            udpSupportedNote = "Gerçek çekirdek ve anahtar yapılandırması gerekir",
            hostnameHandling = "Uç nokta DNS çözümlemesi",
            authRequirement = "Özel/Genel anahtar çifti",
            requiresNativeEngine = true
        ),
        ProtocolCompatibilityRule(
            ProtocolType.OPENVPN, "OpenVPN",
            tcpSupported = true,
            udpSupportedNote = "Gerçek ovpnexec çekirdeği ve .ovpn profili gerekir",
            hostnameHandling = "Profil içi uzak sunucu",
            authRequirement = "Sertifika / kimlik bilgisi",
            requiresNativeEngine = true
        )
    )

    fun ruleFor(protocol: ProtocolType): ProtocolCompatibilityRule? =
        protocolCompatibilityMatrix.firstOrNull { it.protocol == protocol }

    /**
     * Ranks eligible recovery candidates strictly avoiding failed IDs, quarantined endpoints,
     * blocked countries, and mismatched protocols. Real verification outweighs provider metadata.
     */
    fun rankRecoveryCandidates(
        candidates: List<ProxyProfileEntity>,
        excludeProfileIds: Set<String>,
        blockedCountries: Set<String>,
        requiredProtocol: ProtocolType? = null,
        maxCandidates: Int = DEFAULT_MAX_RECOVERY_CANDIDATES
    ): List<ProxyProfileEntity> {
        val blocked = blockedCountries.map { it.trim().uppercase() }.toSet()
        return candidates
            .asSequence()
            .filter { it.id !in excludeProfileIds }
            .filter { !it.isQuarantined }
            .filter { it.countryCode.trim().uppercase() !in blocked }
            .filter { p ->
                requiredProtocol == null || p.protocol.equals(requiredProtocol.name, ignoreCase = true)
            }
            .distinctBy { "${it.host.trim().lowercase()}:${it.port}:${it.protocol.uppercase()}" }
            .sortedByDescending { p ->
                val verificationBonus = when (p.verificationStatus.uppercase()) {
                    "TUNNEL_VERIFIED" -> 1000
                    "HANDSHAKE_OK", "VERIFIED" -> 600
                    "REACHABLE" -> 250
                    else -> 0
                }
                val healthBonus = when (p.healthStatus.uppercase()) {
                    "HEALTHY" -> 300
                    "DEGRADED" -> 100
                    "UNAVAILABLE" -> -500
                    else -> 0
                }
                val latencyPenalty = (p.endToEndResponseMs ?: p.latencyMs ?: 2000).coerceIn(0, 2000) / 5
                val failurePenalty = p.failureCount * 80
                verificationBonus + healthBonus - latencyPenalty - failurePenalty
            }
            .take(maxCandidates.coerceIn(1, 10))
            .toList()
    }

    /**
     * Executes a controlled compatibility check strictly on the declared host, port, and protocol.
     * Does NOT scan unrelated ports, guess passwords, or misrepresent TCP reachability as a working VPN.
     */
    suspend fun runEndpointCompatibilityTest(
        hostRaw: String,
        port: Int,
        protocol: ProtocolType,
        username: String = "",
        password: String = "",
        timeoutMs: Int = 5_000,
        engineSnapshot: EngineSystemHealthSnapshot = EngineHealthManager.inspectAll()
    ): EndpointCompatibilityReport = withContext(Dispatchers.IO) {
        val host = hostRaw.trim()
        val addressOk = AdvancedPingLab.validateTarget(
            com.example.diagnostics.PingTargetConfig(webAddress = host, port = port)
        ).valid
        if (!addressOk) {
            return@withContext EndpointCompatibilityReport(
                host = host, port = port, declaredProtocol = protocol,
                addressValid = false, dnsResolved = false, tcpReachable = false,
                protocolRecognized = false, authAccepted = false, tunnelSupported = false,
                failedStage = ConnectionPipelineStage.PROFILE_VALIDATION,
                errorCode = V17DiagnosticErrorCode.PROTOCOL_MISMATCH,
                detailTr = "Geçersiz adres veya port aralığı (1–65535)."
            )
        }

        val resolvedAddr = runCatching { InetAddress.getByName(host) }.getOrNull()
        if (resolvedAddr == null) {
            return@withContext EndpointCompatibilityReport(
                host = host, port = port, declaredProtocol = protocol,
                addressValid = true, dnsResolved = false, tcpReachable = false,
                protocolRecognized = false, authAccepted = false, tunnelSupported = false,
                failedStage = ConnectionPipelineStage.NETWORK_VALIDATION,
                errorCode = V17DiagnosticErrorCode.DNS_RESOLUTION_FAILED,
                detailTr = "Alan adı DNS ile çözümlenemedi."
            )
        }

        val engineForProto = engineSnapshot.reports.firstOrNull {
            protocol in it.supportedProtocols && it.tunCapable && it.initialized
        } ?: engineSnapshot.reports.firstOrNull {
            protocol in it.supportedProtocols && it.initialized
        }
        val tunnelSupported = engineForProto?.tunCapable == true && engineForProto.initialized

        val socket = Socket()
        var tcpMs: Int? = null
        var handshakeMs: Int? = null
        try {
            val t0 = System.nanoTime()
            socket.connect(InetSocketAddress(resolvedAddr, port), timeoutMs)
            tcpMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            socket.soTimeout = timeoutMs

            val h0 = System.nanoTime()
            val (protoOk, authOk, errCode, detail) = probeDeclaredProtocolHandshake(
                socket = socket,
                host = host,
                port = port,
                protocol = protocol,
                username = username,
                password = password
            )
            handshakeMs = ((System.nanoTime() - h0) / 1_000_000L).toInt().coerceAtLeast(1)

            val finalError = errCode ?: if (!tunnelSupported) V17DiagnosticErrorCode.CORE_NOT_FOUND else null
            val failedStage = when {
                errCode != null -> ConnectionPipelineStage.PROTOCOL_VALIDATION
                !tunnelSupported -> ConnectionPipelineStage.ENGINE_VALIDATION
                else -> null
            }

            EndpointCompatibilityReport(
                host = host,
                port = port,
                declaredProtocol = protocol,
                addressValid = true,
                dnsResolved = true,
                tcpReachable = true,
                protocolRecognized = protoOk,
                authAccepted = authOk,
                tunnelSupported = tunnelSupported,
                tunnelEstablished = false,
                tcpLatencyMs = tcpMs,
                handshakeDurationMs = handshakeMs,
                failedStage = failedStage,
                errorCode = finalError,
                detailTr = detail + if (!tunnelSupported) " (Not: TCP/protokol ulaşılabilir olsa da tam cihaz TUN çekirdeği bu derlemede yok.)" else ""
            )
        } catch (e: SocketTimeoutException) {
            EndpointCompatibilityReport(
                host = host, port = port, declaredProtocol = protocol,
                addressValid = true, dnsResolved = true, tcpReachable = false,
                protocolRecognized = false, authAccepted = false, tunnelSupported = tunnelSupported,
                failedStage = ConnectionPipelineStage.NETWORK_VALIDATION,
                errorCode = V17DiagnosticErrorCode.TCP_CONNECT_TIMEOUT,
                detailTr = "TCP bağlantı zaman aşımı (${timeoutMs} ms)."
            )
        } catch (e: Exception) {
            val refused = e.message.orEmpty().lowercase().contains("refused")
            EndpointCompatibilityReport(
                host = host, port = port, declaredProtocol = protocol,
                addressValid = true, dnsResolved = true, tcpReachable = false,
                protocolRecognized = false, authAccepted = false, tunnelSupported = tunnelSupported,
                failedStage = ConnectionPipelineStage.NETWORK_VALIDATION,
                errorCode = if (refused) V17DiagnosticErrorCode.TCP_CONNECTION_REFUSED else V17DiagnosticErrorCode.REMOTE_CONNECTION_CLOSED,
                detailTr = DiagnosticRedactor.redact(e.message ?: "TCP bağlantısı başarısız.")
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    private data class HandshakeCheck(
        val protocolRecognized: Boolean,
        val authAccepted: Boolean,
        val errorCode: V17DiagnosticErrorCode?,
        val detailTr: String
    )

    private fun probeDeclaredProtocolHandshake(
        socket: Socket,
        host: String,
        port: Int,
        protocol: ProtocolType,
        username: String,
        password: String
    ): HandshakeCheck {
        val out: OutputStream = socket.getOutputStream()
        val inp: InputStream = socket.getInputStream()
        return when (protocol) {
            ProtocolType.SOCKS5 -> {
                val hasCreds = username.isNotBlank() || password.isNotBlank()
                val greeting = if (hasCreds) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
                out.write(greeting)
                out.flush()
                val reply = ByteArray(2)
                val n = inp.read(reply)
                if (n < 2) {
                    return HandshakeCheck(false, false, V17DiagnosticErrorCode.REMOTE_CONNECTION_CLOSED, "SOCKS5 yanıtı eksik.")
                }
                if (reply[0].toInt() != 0x05) {
                    return HandshakeCheck(false, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "Sunucu SOCKS5 yanıtı vermedi (sürüm: ${reply[0]}).")
                }
                when (reply[1].toInt() and 0xFF) {
                    0x00 -> HandshakeCheck(true, true, null, "SOCKS5 el sıkışması başarılı (kimlik doğrulama gerekmiyor).")
                    0x02 -> {
                        if (!hasCreds) {
                            HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED, "SOCKS5 kullanıcı adı/parola gerektiriyor.")
                        } else {
                            val u = username.toByteArray(Charsets.UTF_8)
                            val p = password.toByteArray(Charsets.UTF_8)
                            if (u.size > 255 || p.size > 255) {
                                return HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED, "Kimlik bilgisi uzunluğu geçersiz.")
                            }
                            out.write(byteArrayOf(0x01, u.size.toByte()) + u + byteArrayOf(p.size.toByte()) + p)
                            out.flush()
                            val ar = ByteArray(2)
                            if (inp.read(ar) == 2 && ar[1].toInt() == 0x00) {
                                HandshakeCheck(true, true, null, "SOCKS5 RFC 1929 kimlik doğrulaması kabul edildi.")
                            } else {
                                HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED, "SOCKS5 kimlik doğrulaması reddedildi.")
                            }
                        }
                    }
                    0xFF -> HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED, "SOCKS5 sunucusu sunulan kimlik yöntemini kabul etmedi.")
                    else -> HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_HANDSHAKE_FAILED, "SOCKS5 beklenmeyen yöntem yanıtı: ${reply[1]}.")
                }
            }
            ProtocolType.SOCKS4 -> {
                // Send SOCKS4 CONNECT probe to invalid 0.0.0.0:0 just to inspect protocol framing cleanly
                out.write(byteArrayOf(0x04, 0x01, 0x00, 0x50, 127, 0, 0, 1, 0x00))
                out.flush()
                val reply = ByteArray(8)
                val n = inp.read(reply)
                if (n < 2) {
                    HandshakeCheck(false, false, V17DiagnosticErrorCode.REMOTE_CONNECTION_CLOSED, "SOCKS4 yanıtı eksik.")
                } else if (reply[0].toInt() != 0x00) {
                    HandshakeCheck(false, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "Sunucu SOCKS4 çerçevesiyle yanıt vermedi.")
                } else {
                    HandshakeCheck(true, true, null, "SOCKS4 çerçevesi algılandı (yalnızca TCP; UDP desteklenmez).")
                }
            }
            ProtocolType.HTTP, ProtocolType.HTTPS -> {
                val activeSocket: Socket = if (protocol == ProtocolType.HTTPS) {
                    val sslResult = runCatching {
                        val factory = javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
                        val ssl = factory.createSocket(socket, host, port, false) as javax.net.ssl.SSLSocket
                        ssl.soTimeout = socket.soTimeout
                        ssl.startHandshake()
                        val verified = javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier()
                            .verify(host, ssl.session)
                        if (!verified) {
                            throw javax.net.ssl.SSLPeerUnverifiedException("TLS sertifika alan adı eşleşmiyor ($host)")
                        }
                        ssl
                    }
                    sslResult.getOrElse { ex ->
                        return HandshakeCheck(
                            protocolRecognized = false,
                            authAccepted = false,
                            errorCode = V17DiagnosticErrorCode.PROTOCOL_MISMATCH,
                            detailTr = "HTTPS proxy TLS doğrulaması başarısız: ${DiagnosticRedactor.redact(ex.message ?: "sertifika hatası")}"
                        )
                    }
                } else {
                    socket
                }

                val activeOut = activeSocket.getOutputStream()
                val activeIn = activeSocket.getInputStream()
                val authHeader = if (username.isNotBlank() || password.isNotBlank()) {
                    val encoded = java.util.Base64.getEncoder()
                        .encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
                    "Proxy-Authorization: Basic $encoded\r\n"
                } else ""
                val req = "CONNECT api.ipify.org:443 HTTP/1.1\r\n" +
                    "Host: api.ipify.org:443\r\n" +
                    authHeader +
                    "Proxy-Connection: close\r\n\r\n"
                activeOut.write(req.toByteArray(Charsets.US_ASCII))
                activeOut.flush()
                val buf = ByteArray(512)
                val n = activeIn.read(buf)
                if (n <= 0) {
                    HandshakeCheck(false, false, V17DiagnosticErrorCode.REMOTE_CONNECTION_CLOSED, "HTTP CONNECT yanıtı alınamadı.")
                } else {
                    val statusLine = String(buf, 0, n, Charsets.US_ASCII).lineSequence().firstOrNull().orEmpty().trim()
                    val code = parseHttpStatusCode(statusLine)
                    when {
                        code == null ->
                            HandshakeCheck(false, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "Geçersiz HTTP yanıt satırı: $statusLine")
                        code == 200 ->
                            HandshakeCheck(true, true, null, "${protocol.name} CONNECT 200 OK — tünel uç noktası doğrulandı (TCP/HTTP).")
                        code == 407 ->
                            HandshakeCheck(true, false, V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED, "Proxy kimlik doğrulaması gerekli (HTTP 407).")
                        code == 403 ->
                            HandshakeCheck(true, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "HTTP 403 Yasak: Proxy CONNECT isteğini politika nedeniyle reddetti.")
                        code == 405 ->
                            HandshakeCheck(true, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "HTTP 405 İzin Verilmeyen Yöntem: Sunucu yanıt veriyor ancak CONNECT tünel proxy değil ($statusLine). Uç nokta çevrimdışı değildir.")
                        else ->
                            HandshakeCheck(true, false, V17DiagnosticErrorCode.PROTOCOL_MISMATCH, "HTTP CONNECT beklenmeyen yanıt kodu: $code ($statusLine).")
                    }
                }
            }
            else -> HandshakeCheck(
                protocolRecognized = false,
                authAccepted = false,
                errorCode = V17DiagnosticErrorCode.CORE_NOT_FOUND,
                detailTr = "${protocol.displayName} için uyumlu çekirdek ve sunucu yapılandırması gerekir."
            )
        }
    }

    fun parseHttpStatusCode(statusLine: String): Int? {
        val m = Regex("^HTTP/1\\.[01]\\s+(\\d{3})(\\s|$)").find(statusLine.trim()) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    fun formatRedactedTerminal(entries: List<PipelineLogEntry>): String {
        if (entries.isEmpty()) return "Henüz teknik kayıt yok."
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return entries.joinToString("\n") { e ->
            buildString {
                append("[${fmt.format(Date(e.timestampMs))}] #${e.attemptNumber} ${e.stage.code}")
                if (e.engineResponse.isNotBlank()) append(" | engine=${DiagnosticRedactor.redact(e.engineResponse)}")
                if (e.endpointResponse.isNotBlank()) append(" | ep=${DiagnosticRedactor.redact(e.endpointResponse)}")
                if (e.protocolResult.isNotBlank()) append(" | proto=${DiagnosticRedactor.redact(e.protocolResult)}")
                if (e.tunnelResult.isNotBlank()) append(" | tunnel=${DiagnosticRedactor.redact(e.tunnelResult)}")
                if (e.exitIpResult.isNotBlank()) append(" | exit=${DiagnosticRedactor.redact(e.exitIpResult)}")
                if (e.finalState.isNotBlank()) append(" => ${DiagnosticRedactor.redact(e.finalState)}")
            }
        }
    }
}
