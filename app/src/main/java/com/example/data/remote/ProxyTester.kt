package com.example.data.remote

import android.util.Base64
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionErrorClassifier
import com.example.data.model.NetworkStatus
import com.example.data.model.VerificationStatus
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class ProxyProbeResult(
    val status: VerificationStatus,
    val latencyMs: Int?,
    val detail: String,
    val networkStatus: NetworkStatus = when (status) {
        VerificationStatus.TUNNEL_VERIFIED,
        VerificationStatus.AUTH_OK,
        VerificationStatus.HANDSHAKE_OK -> NetworkStatus.ONLINE
        VerificationStatus.PORT_REACHABLE -> NetworkStatus.TCP_REACHABLE
        VerificationStatus.UNAVAILABLE -> NetworkStatus.CONNECTION_FAILED
        VerificationStatus.UNCHECKED -> NetworkStatus.UNKNOWN
    },
    val errorCategory: ConnectionErrorCategory? = null,
    val tcpLatencyMs: Int? = null,
    val handshakeDurationMs: Int? = null,
    val tunnelEstablishMs: Int? = null,
    val endToEndResponseMs: Int? = null,
    val udpSupported: Boolean = false,
    val udpDetail: String = ""
)

/**
 * Performs genuine TCP, SOCKS4, SOCKS5 (with optional RFC 1929 auth), and HTTP/HTTPS CONNECT probes.
 * Never fabricates 0 ms latency for failed/untested endpoints and never emits UDP_TESTED without an actual UDP probe.
 */
object ProxyTester {
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 7000

    /**
     * Honestly tests UDP transport capability for a proxy profile.
     * HTTP/HTTPS/SOCKS4 always return `udpSupported = false` with a clear explanation.
     * SOCKS5 requires a real RFC 1928 UDP ASSOCIATE handshake (and echo verification when target is provided).
     */
    suspend fun probeUdpTransport(
        profile: ProxyProfileEntity,
        echoTargetHost: String = "",
        echoTargetPort: Int = 0,
        socketProtector: ((Socket) -> Boolean)? = null,
        datagramProtector: ((java.net.DatagramSocket) -> Boolean)? = null,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = 4000
    ): com.example.vpn.Socks5UdpAssociateResult = withContext(Dispatchers.IO) {
        val proto = profile.protocol.uppercase()
        if (proto != "SOCKS5") {
            return@withContext com.example.vpn.Socks5UdpAssociateResult(
                success = false,
                errorCode = "UDP_NOT_SUPPORTED_BY_PROTOCOL",
                detailTr = com.example.vpn.Socks5UdpAssociateClient.HTTP_NO_UDP_MESSAGE_TR
            )
        }
        val password = KeystoreCryptoManager.decrypt(profile.encryptedPassword)
        if (echoTargetHost.isNotBlank() && echoTargetPort in 1..65535) {
            return@withContext com.example.vpn.Socks5UdpAssociateClient.probeUdpAssociateAndEcho(
                proxyHost = profile.host,
                proxyPort = profile.port,
                username = profile.username,
                password = password,
                echoTargetHost = echoTargetHost,
                echoTargetPort = echoTargetPort,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                socketProtector = socketProtector,
                datagramProtector = datagramProtector
            )
        }
        // Without an authorized echo server we only verify UDP ASSOCIATE negotiation, NEVER claiming echoVerified
        val client = com.example.vpn.Socks5UdpAssociateClient(
            proxyHost = profile.host,
            proxyPort = profile.port,
            username = profile.username,
            password = password,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
            socketProtector = socketProtector,
            datagramProtector = datagramProtector
        )
        client.use { c ->
            c.openAssociation().fold(
                onSuccess = { relay ->
                    com.example.vpn.Socks5UdpAssociateResult(
                        success = true,
                        relayHost = relay.address?.hostAddress.orEmpty(),
                        relayPort = relay.port,
                        echoVerified = false,
                        detailTr = "UDP ASSOCIATE yanıt verdi (${relay.address?.hostAddress}:${relay.port}); çift yönlü echo henüz doğrulanmadı."
                    )
                },
                onFailure = { ex ->
                    com.example.vpn.Socks5UdpAssociateResult(
                        success = false,
                        errorCode = if (ex.message?.contains("NO_UDP_ASSOCIATE") == true) "NO_UDP_ASSOCIATE" else "UDP_ASSOCIATE_FAILED",
                        detailTr = ex.message ?: "SOCKS5 UDP ASSOCIATE başarısız."
                    )
                }
            )
        }
    }

    suspend fun testProxy(
        profile: ProxyProfileEntity,
        socketProtector: ((Socket) -> Boolean)? = null,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        retryCount: Int = 0,
        retryDelayMs: Int = 750
    ): ProxyProbeResult = withContext(Dispatchers.IO) {
        if (profile.host.isBlank() || profile.port !in 1..65535) {
            return@withContext ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Invalid host or port",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG
            )
        }
        val password = KeystoreCryptoManager.decrypt(profile.encryptedPassword)
        val totalAttempts = (retryCount.coerceIn(0, 5) + 1)
        var lastFailure: ProxyProbeResult? = null

        for (attempt in 0 until totalAttempts) {
            val start = System.currentTimeMillis()
            val socket = Socket()
            try {
                com.example.vpn.SocketFdInitializer.ensureTcpFd(socket, readTimeoutMs)
                if (socketProtector != null && !socketProtector.invoke(socket)) {
                    // CRITICAL: Never retry or fall back to unprotected socket
                    runCatching { socket.close() }
                    return@withContext ProxyProbeResult(
                        status = VerificationStatus.UNAVAILABLE,
                        latencyMs = null,
                        detail = "VpnService.protect() returned false on upstream proxy socket",
                        networkStatus = NetworkStatus.CONNECTION_FAILED,
                        errorCategory = ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE
                    )
                }
                socket.connect(InetSocketAddress(profile.host, profile.port), connectTimeoutMs.coerceIn(1000, 20000))
                socket.soTimeout = readTimeoutMs.coerceIn(1000, 25000)
                val tcpLatency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)

                val result = when (profile.protocol.uppercase()) {
                    "SOCKS5" -> probeSocks5(socket, profile.username, password, tcpLatency)
                    "SOCKS4" -> probeSocks4(socket, profile.sock4UserId, tcpLatency)
                    "HTTP" -> probeHttpConnect(socket, profile.username, password, tcpLatency, isTls = false, host = profile.host)
                    "HTTPS" -> probeHttpConnect(socket, profile.username, password, tcpLatency, isTls = true, host = profile.host)
                    else -> ProxyProbeResult(
                        status = VerificationStatus.PORT_REACHABLE,
                        latencyMs = tcpLatency,
                        detail = "TCP reachable ($tcpLatency ms)",
                        networkStatus = NetworkStatus.TCP_REACHABLE,
                        tcpLatencyMs = tcpLatency
                    )
                }
                if (result.errorCategory == null || !result.errorCategory.retryable || attempt == totalAttempts - 1) {
                    return@withContext result
                }
                lastFailure = result
            } catch (e: SocketTimeoutException) {
                lastFailure = ProxyProbeResult(
                    status = VerificationStatus.UNAVAILABLE,
                    latencyMs = null,
                    detail = "Connection timed out after ${connectTimeoutMs}ms",
                    networkStatus = NetworkStatus.TIMEOUT,
                    errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT
                )
            } catch (e: UnknownHostException) {
                lastFailure = ProxyProbeResult(
                    status = VerificationStatus.UNAVAILABLE,
                    latencyMs = null,
                    detail = e.localizedMessage ?: "DNS resolution failed",
                    networkStatus = NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.DNS_RESOLUTION_FAILURE
                )
            } catch (e: SSLException) {
                return@withContext ProxyProbeResult(
                    status = VerificationStatus.UNAVAILABLE,
                    latencyMs = null,
                    detail = e.localizedMessage ?: "TLS handshake or certificate verification failed",
                    networkStatus = NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE
                )
            } catch (e: Exception) {
                val diag = ConnectionErrorClassifier.classify(
                    throwable = e,
                    detail = e.localizedMessage ?: "Connection failed"
                )
                lastFailure = ProxyProbeResult(
                    status = VerificationStatus.UNAVAILABLE,
                    latencyMs = null,
                    detail = diag.detail.ifBlank { "Connection failed" },
                    networkStatus = NetworkStatus.CONNECTION_FAILED,
                    errorCategory = diag.category
                )
                if (!diag.category.retryable) {
                    return@withContext lastFailure
                }
            } finally {
                runCatching { socket.close() }
            }

            if (attempt < totalAttempts - 1) {
                val backoffMs = (retryDelayMs.coerceIn(250, 5000).toLong() * (1L shl attempt)).coerceAtMost(8000L)
                kotlinx.coroutines.delay(backoffMs)
            }
        }
        lastFailure ?: ProxyProbeResult(
            status = VerificationStatus.UNAVAILABLE,
            latencyMs = null,
            detail = "Connection failed",
            networkStatus = NetworkStatus.CONNECTION_FAILED,
            errorCategory = ConnectionErrorCategory.PROXY_UNAVAILABLE
        )
    }

    suspend fun testMTProtoEndpoint(profile: MTProtoProfileEntity): ProxyProbeResult = withContext(Dispatchers.IO) {
        val secret = KeystoreCryptoManager.decrypt(profile.encryptedSecret)
        if (!isValidMTProtoSecret(secret)) {
            return@withContext ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Invalid MTProto secret format",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG
            )
        }
        val start = System.currentTimeMillis()
        val socket = Socket()
        return@withContext try {
            socket.connect(InetSocketAddress(profile.server, profile.port), CONNECT_TIMEOUT_MS)
            val latency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            ProxyProbeResult(
                status = VerificationStatus.PORT_REACHABLE,
                latencyMs = latency,
                detail = "TCP endpoint reachable ($latency ms). Telegram confirms MTProto handshake on connect.",
                networkStatus = NetworkStatus.TCP_REACHABLE
            )
        } catch (_: SocketTimeoutException) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "MTProto host timed out",
                networkStatus = NetworkStatus.TIMEOUT,
                errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT
            )
        } catch (e: UnknownHostException) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "MTProto DNS resolution failed",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.DNS_RESOLUTION_FAILURE
            )
        } catch (e: Exception) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "MTProto host unreachable",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorClassifier.classify(throwable = e, detail = e.localizedMessage.orEmpty()).category
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    suspend fun testTcpEndpoint(host: String, port: Int): ProxyProbeResult = withContext(Dispatchers.IO) {
        if (host.isBlank() || port !in 1..65535) {
            return@withContext ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Invalid host or port",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG
            )
        }
        val start = System.currentTimeMillis()
        val socket = Socket()
        return@withContext try {
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            val latency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            ProxyProbeResult(
                status = VerificationStatus.PORT_REACHABLE,
                latencyMs = latency,
                detail = "TCP port $port reachable ($latency ms)",
                networkStatus = NetworkStatus.TCP_REACHABLE
            )
        } catch (_: SocketTimeoutException) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "TCP port $port timed out",
                networkStatus = NetworkStatus.TIMEOUT,
                errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT
            )
        } catch (e: UnknownHostException) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "DNS resolution failed",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.DNS_RESOLUTION_FAILURE
            )
        } catch (e: Exception) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "Connection failed",
                networkStatus = NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorClassifier.classify(throwable = e, detail = e.localizedMessage.orEmpty()).category
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun probeSocks5(
        socket: Socket,
        username: String,
        password: String,
        tcpLatency: Int
    ): ProxyProbeResult {
        val handshakeStart = System.currentTimeMillis()
        val out = socket.getOutputStream()
        val input = socket.getInputStream()

        val hasCreds = username.isNotBlank() || password.isNotBlank()
        if (hasCreds) {
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val greetingResp = ByteArray(2)
        if (readExact(input, greetingResp) < 2 || greetingResp[0] != 0x05.toByte()) {
            return ProxyProbeResult(
                VerificationStatus.PORT_REACHABLE,
                tcpLatency,
                "Port open, invalid SOCKS5 greeting",
                NetworkStatus.TCP_REACHABLE,
                errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE
            )
        }

        val method = greetingResp[1].toInt() and 0xFF
        if (method == 0xFF) {
            return ProxyProbeResult(
                VerificationStatus.UNAVAILABLE,
                null,
                "SOCKS5 rejected auth methods",
                NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.AUTHENTICATION_FAILURE
            )
        }

        var authVerified = false
        if (method == 0x02) {
            if (!hasCreds) {
                return ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    tcpLatency,
                    "SOCKS5 requires username/password",
                    NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.AUTHENTICATION_FAILURE,
                    tcpLatencyMs = tcpLatency
                )
            }
            val uBytes = username.toByteArray(StandardCharsets.UTF_8)
            val pBytes = password.toByteArray(StandardCharsets.UTF_8)
            if (uBytes.size > 255 || pBytes.size > 255) {
                return ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    null,
                    "Credentials too long",
                    NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG
                )
            }
            val authPacket = ByteArray(3 + uBytes.size + pBytes.size)
            authPacket[0] = 0x01
            authPacket[1] = uBytes.size.toByte()
            System.arraycopy(uBytes, 0, authPacket, 2, uBytes.size)
            authPacket[2 + uBytes.size] = pBytes.size.toByte()
            System.arraycopy(pBytes, 0, authPacket, 3 + uBytes.size, pBytes.size)
            out.write(authPacket)
            out.flush()

            val authResp = ByteArray(2)
            if (readExact(input, authResp) < 2 || authResp[1] != 0x00.toByte()) {
                return ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    null,
                    "SOCKS5 authentication failed",
                    NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.AUTHENTICATION_FAILURE
                )
            }
            authVerified = true
        }

        // Send SOCKS5 CONNECT domain request to api.ipify.org:80 to confirm real tunnel forwarding
        val targetHost = "api.ipify.org".toByteArray(StandardCharsets.US_ASCII)
        val connectReq = ByteArray(7 + targetHost.size)
        connectReq[0] = 0x05
        connectReq[1] = 0x01 // CONNECT
        connectReq[2] = 0x00 // RSV
        connectReq[3] = 0x03 // DOMAINNAME
        connectReq[4] = targetHost.size.toByte()
        System.arraycopy(targetHost, 0, connectReq, 5, targetHost.size)
        connectReq[5 + targetHost.size] = 0x00 // Port 80 high byte
        connectReq[6 + targetHost.size] = 0x50 // Port 80 low byte
        out.write(connectReq)
        out.flush()

        val respHead = ByteArray(4)
        if (readExact(input, respHead) < 4 || respHead[0] != 0x05.toByte()) {
            return ProxyProbeResult(
                if (authVerified) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK,
                tcpLatency,
                "SOCKS5 handshake succeeded; CONNECT probe incomplete",
                NetworkStatus.TCP_REACHABLE
            )
        }
        val rep = respHead[1].toInt() and 0xFF
        val handshakeMs = (System.currentTimeMillis() - handshakeStart).toInt().coerceAtLeast(1)
        return if (rep == 0x00) {
            when (respHead[3].toInt() and 0xFF) {
                0x01 -> readExact(input, ByteArray(6))
                0x03 -> {
                    val len = input.read()
                    if (len > 0) readExact(input, ByteArray(len + 2))
                }
                0x04 -> readExact(input, ByteArray(18))
            }
            val e2eStart = System.currentTimeMillis()
            out.write("GET / HTTP/1.1\r\nHost: api.ipify.org\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            val reader = BufferedReader(InputStreamReader(input))
            val statusLine = reader.readLine().orEmpty()
            val e2eMs = (System.currentTimeMillis() - e2eStart).toInt().coerceAtLeast(1)
            if (statusLine.contains("200")) {
                ProxyProbeResult(
                    VerificationStatus.TUNNEL_VERIFIED,
                    tcpLatency,
                    "SOCKS5 tunnel verified (TCP ${tcpLatency}ms, HS ${handshakeMs}ms, E2E ${e2eMs}ms)",
                    NetworkStatus.ONLINE,
                    tcpLatencyMs = tcpLatency,
                    handshakeDurationMs = handshakeMs,
                    endToEndResponseMs = e2eMs
                )
            } else {
                ProxyProbeResult(
                    if (authVerified) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK,
                    tcpLatency,
                    "SOCKS5 CONNECT succeeded (TCP ${tcpLatency}ms, HS ${handshakeMs}ms)",
                    NetworkStatus.ONLINE,
                    tcpLatencyMs = tcpLatency,
                    handshakeDurationMs = handshakeMs
                )
            }
        } else {
            ProxyProbeResult(
                VerificationStatus.PORT_REACHABLE,
                tcpLatency,
                "SOCKS5 handshake OK, CONNECT refused (code $rep)",
                NetworkStatus.TCP_REACHABLE,
                errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
                tcpLatencyMs = tcpLatency,
                handshakeDurationMs = handshakeMs
            )
        }
    }

    private fun probeSocks4(socket: Socket, userId: String, tcpLatency: Int): ProxyProbeResult {
        val handshakeStart = System.currentTimeMillis()
        val out = socket.getOutputStream()
        val input = socket.getInputStream()
        val uidBytes = userId.toByteArray(StandardCharsets.US_ASCII)
        val hostBytes = "api.ipify.org".toByteArray(StandardCharsets.US_ASCII)
        val packet = ByteArray(8 + uidBytes.size + 1 + hostBytes.size + 1)
        packet[0] = 0x04
        packet[1] = 0x01
        packet[2] = 0x00
        packet[3] = 0x50 // 80
        packet[4] = 0x00
        packet[5] = 0x00
        packet[6] = 0x00
        packet[7] = 0x01 // 0.0.0.1 for SOCKS4a
        System.arraycopy(uidBytes, 0, packet, 8, uidBytes.size)
        packet[8 + uidBytes.size] = 0x00
        System.arraycopy(hostBytes, 0, packet, 9 + uidBytes.size, hostBytes.size)
        packet[packet.size - 1] = 0x00

        out.write(packet)
        out.flush()

        val resp = ByteArray(8)
        if (readExact(input, resp) < 8 || resp[0] != 0x00.toByte()) {
            return ProxyProbeResult(
                VerificationStatus.PORT_REACHABLE,
                tcpLatency,
                "Port open, non-SOCKS4 response",
                NetworkStatus.TCP_REACHABLE,
                errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
                tcpLatencyMs = tcpLatency
            )
        }
        val handshakeMs = (System.currentTimeMillis() - handshakeStart).toInt().coerceAtLeast(1)
        return if (resp[1] == 0x5A.toByte()) {
            ProxyProbeResult(
                VerificationStatus.HANDSHAKE_OK,
                tcpLatency,
                "SOCKS4/4a CONNECT granted (TCP ${tcpLatency}ms, HS ${handshakeMs}ms)",
                NetworkStatus.ONLINE,
                tcpLatencyMs = tcpLatency,
                handshakeDurationMs = handshakeMs
            )
        } else {
            ProxyProbeResult(
                VerificationStatus.UNAVAILABLE,
                null,
                "SOCKS4 request rejected (${resp[1].toInt() and 0xFF})",
                NetworkStatus.CONNECTION_FAILED,
                errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
                tcpLatencyMs = tcpLatency,
                handshakeDurationMs = handshakeMs
            )
        }
    }

    private fun probeHttpConnect(
        rawSocket: Socket,
        username: String,
        password: String,
        tcpLatency: Int,
        isTls: Boolean,
        host: String
    ): ProxyProbeResult {
        val handshakeStart = System.currentTimeMillis()
        val activeSocket: Socket = if (isTls) {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = sslFactory.createSocket(rawSocket, host, rawSocket.port, true) as SSLSocket
            ssl.startHandshake()
            val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
            if (!verifier.verify(host, ssl.session)) {
                return ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    null,
                    "TLS certificate hostname mismatch",
                    NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE,
                    tcpLatencyMs = tcpLatency
                )
            }
            ssl
        } else {
            rawSocket
        }

        val out = activeSocket.getOutputStream()
        val sb = StringBuilder()
        sb.append("CONNECT api.ipify.org:443 HTTP/1.1\r\n")
        sb.append("Host: api.ipify.org:443\r\n")
        if (username.isNotBlank()) {
            val creds = Base64.encodeToString("$username:$password".toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
            sb.append("Proxy-Authorization: Basic $creds\r\n")
        }
        sb.append("\r\n")
        out.write(sb.toString().toByteArray(StandardCharsets.US_ASCII))
        out.flush()

        val reader = BufferedReader(InputStreamReader(activeSocket.getInputStream()))
        val statusLine = reader.readLine()
            ?: return ProxyProbeResult(
                VerificationStatus.PORT_REACHABLE,
                tcpLatency,
                "No HTTP CONNECT proxy response",
                NetworkStatus.TCP_REACHABLE,
                errorCategory = ConnectionErrorCategory.HTTP_CONNECT_FAILURE,
                tcpLatencyMs = tcpLatency
            )
        val handshakeMs = (System.currentTimeMillis() - handshakeStart).toInt().coerceAtLeast(1)

        val http200Regex = Regex("^HTTP/1\\.[01]\\s+200(\\s|$)")
        return when {
            http200Regex.containsMatchIn(statusLine.trim()) -> {
                val status = if (username.isNotBlank() || password.isNotBlank()) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK
                ProxyProbeResult(
                    status,
                    tcpLatency,
                    "${if (isTls) "HTTPS TLS" else "HTTP"} CONNECT 200 OK (TCP ${tcpLatency}ms, HS ${handshakeMs}ms)",
                    NetworkStatus.ONLINE,
                    tcpLatencyMs = tcpLatency,
                    handshakeDurationMs = handshakeMs
                )
            }
            statusLine.contains(" 407") -> {
                ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    tcpLatency,
                    "Proxy requires authentication (HTTP 407)",
                    NetworkStatus.CONNECTION_FAILED,
                    errorCategory = ConnectionErrorCategory.AUTHENTICATION_FAILURE,
                    tcpLatencyMs = tcpLatency,
                    handshakeDurationMs = handshakeMs
                )
            }
            else -> {
                ProxyProbeResult(
                    VerificationStatus.PORT_REACHABLE,
                    tcpLatency,
                    "HTTP CONNECT responded: $statusLine",
                    NetworkStatus.TCP_REACHABLE,
                    errorCategory = ConnectionErrorCategory.HTTP_CONNECT_FAILURE,
                    tcpLatencyMs = tcpLatency,
                    handshakeDurationMs = handshakeMs
                )
            }
        }
    }

    private fun readExact(input: java.io.InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read <= 0) break
            total += read
        }
        return total
    }

    fun isValidMTProtoSecret(secret: String): Boolean {
        val s = secret.trim()
        val hexRegex = Regex("^(dd|ee)?[0-9a-fA-F]{32,}$")
        val b64Regex = Regex("^[A-Za-z0-9_\\-+/=]{22,}$")
        return hexRegex.matches(s) || b64Regex.matches(s)
    }
}
