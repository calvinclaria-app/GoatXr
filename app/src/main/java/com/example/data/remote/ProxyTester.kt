package com.example.data.remote

import android.util.Base64
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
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
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection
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
    }
)

/**
 * Performs genuine TCP, SOCKS4, SOCKS5 (with optional RFC 1929 auth), and HTTP/HTTPS CONNECT probes.
 * Never fabricates 0 ms latency for failed/untested endpoints and never emits UDP_TESTED without an actual UDP probe.
 */
object ProxyTester {
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 7000

    suspend fun testProxy(
        profile: ProxyProfileEntity,
        socketProtector: ((Socket) -> Boolean)? = null
    ): ProxyProbeResult = withContext(Dispatchers.IO) {
        if (profile.host.isBlank() || profile.port !in 1..65535) {
            return@withContext ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Invalid host or port",
                networkStatus = NetworkStatus.CONNECTION_FAILED
            )
        }
        val password = KeystoreCryptoManager.decrypt(profile.encryptedPassword)
        val start = System.currentTimeMillis()
        val socket = Socket()
        try {
            socketProtector?.invoke(socket)
            socket.connect(InetSocketAddress(profile.host, profile.port), CONNECT_TIMEOUT_MS)
            socket.soTimeout = READ_TIMEOUT_MS
            val tcpLatency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)

            return@withContext when (profile.protocol.uppercase()) {
                "SOCKS5" -> probeSocks5(socket, profile.username, password, tcpLatency)
                "SOCKS4" -> probeSocks4(socket, profile.sock4UserId, tcpLatency)
                "HTTP" -> probeHttpConnect(socket, profile.username, password, tcpLatency, isTls = false, host = profile.host)
                "HTTPS" -> probeHttpConnect(socket, profile.username, password, tcpLatency, isTls = true, host = profile.host)
                else -> ProxyProbeResult(
                    status = VerificationStatus.PORT_REACHABLE,
                    latencyMs = tcpLatency,
                    detail = "TCP reachable ($tcpLatency ms)",
                    networkStatus = NetworkStatus.TCP_REACHABLE
                )
            }
        } catch (e: SocketTimeoutException) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Connection timed out after ${CONNECT_TIMEOUT_MS}ms",
                networkStatus = NetworkStatus.TIMEOUT
            )
        } catch (e: Exception) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "Connection failed",
                networkStatus = NetworkStatus.CONNECTION_FAILED
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    suspend fun testMTProtoEndpoint(profile: MTProtoProfileEntity): ProxyProbeResult = withContext(Dispatchers.IO) {
        val secret = KeystoreCryptoManager.decrypt(profile.encryptedSecret)
        if (!isValidMTProtoSecret(secret)) {
            return@withContext ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = "Invalid MTProto secret format",
                networkStatus = NetworkStatus.CONNECTION_FAILED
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
                networkStatus = NetworkStatus.TIMEOUT
            )
        } catch (e: Exception) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "MTProto host unreachable",
                networkStatus = NetworkStatus.CONNECTION_FAILED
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
                networkStatus = NetworkStatus.CONNECTION_FAILED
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
                networkStatus = NetworkStatus.TIMEOUT
            )
        } catch (e: Exception) {
            ProxyProbeResult(
                status = VerificationStatus.UNAVAILABLE,
                latencyMs = null,
                detail = e.localizedMessage ?: "Connection failed",
                networkStatus = NetworkStatus.CONNECTION_FAILED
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
        val out = socket.getOutputStream()
        val input = socket.getInputStream()

        val hasCreds = username.isNotBlank()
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
                NetworkStatus.TCP_REACHABLE
            )
        }

        val method = greetingResp[1].toInt() and 0xFF
        if (method == 0xFF) {
            return ProxyProbeResult(
                VerificationStatus.UNAVAILABLE,
                null,
                "SOCKS5 rejected auth methods",
                NetworkStatus.CONNECTION_FAILED
            )
        }

        var authVerified = false
        if (method == 0x02) {
            if (!hasCreds) {
                return ProxyProbeResult(
                    VerificationStatus.HANDSHAKE_OK,
                    tcpLatency,
                    "SOCKS5 requires username/password",
                    NetworkStatus.TCP_REACHABLE
                )
            }
            val uBytes = username.toByteArray(StandardCharsets.UTF_8)
            val pBytes = password.toByteArray(StandardCharsets.UTF_8)
            if (uBytes.size > 255 || pBytes.size > 255) {
                return ProxyProbeResult(
                    VerificationStatus.UNAVAILABLE,
                    null,
                    "Credentials too long",
                    NetworkStatus.CONNECTION_FAILED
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
                    NetworkStatus.CONNECTION_FAILED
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
        return if (rep == 0x00) {
            when (respHead[3].toInt() and 0xFF) {
                0x01 -> readExact(input, ByteArray(6))
                0x03 -> {
                    val len = input.read()
                    if (len > 0) readExact(input, ByteArray(len + 2))
                }
                0x04 -> readExact(input, ByteArray(18))
            }
            out.write("GET / HTTP/1.1\r\nHost: api.ipify.org\r\nConnection: close\r\n\r\n".toByteArray())
            out.flush()
            val reader = BufferedReader(InputStreamReader(input))
            val statusLine = reader.readLine().orEmpty()
            if (statusLine.contains("200")) {
                ProxyProbeResult(
                    VerificationStatus.TUNNEL_VERIFIED,
                    tcpLatency,
                    "SOCKS5 tunnel verified ($tcpLatency ms)",
                    NetworkStatus.ONLINE
                )
            } else {
                ProxyProbeResult(
                    if (authVerified) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK,
                    tcpLatency,
                    "SOCKS5 CONNECT succeeded ($tcpLatency ms)",
                    NetworkStatus.ONLINE
                )
            }
        } else {
            ProxyProbeResult(
                if (authVerified) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK,
                tcpLatency,
                "SOCKS5 handshake OK, CONNECT refused (code $rep)",
                NetworkStatus.TCP_REACHABLE
            )
        }
    }

    private fun probeSocks4(socket: Socket, userId: String, tcpLatency: Int): ProxyProbeResult {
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
        if (readExact(input, resp) < 8) {
            return ProxyProbeResult(
                VerificationStatus.PORT_REACHABLE,
                tcpLatency,
                "Port open, non-SOCKS4 response",
                NetworkStatus.TCP_REACHABLE
            )
        }
        return if (resp[1] == 0x5A.toByte()) {
            ProxyProbeResult(
                VerificationStatus.HANDSHAKE_OK,
                tcpLatency,
                "SOCKS4 CONNECT granted ($tcpLatency ms)",
                NetworkStatus.ONLINE
            )
        } else {
            ProxyProbeResult(
                VerificationStatus.UNAVAILABLE,
                null,
                "SOCKS4 request rejected (${resp[1].toInt() and 0xFF})",
                NetworkStatus.CONNECTION_FAILED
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
                    NetworkStatus.CONNECTION_FAILED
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
                "No HTTP proxy response",
                NetworkStatus.TCP_REACHABLE
            )

        return when {
            statusLine.contains(" 200") -> {
                val status = if (username.isNotBlank()) VerificationStatus.AUTH_OK else VerificationStatus.HANDSHAKE_OK
                ProxyProbeResult(
                    status,
                    tcpLatency,
                    "${if (isTls) "HTTPS TLS" else "HTTP"} CONNECT 200 OK ($tcpLatency ms)",
                    NetworkStatus.ONLINE
                )
            }
            statusLine.contains("407") -> {
                ProxyProbeResult(
                    VerificationStatus.HANDSHAKE_OK,
                    tcpLatency,
                    "Proxy requires authentication (HTTP 407)",
                    NetworkStatus.TCP_REACHABLE
                )
            }
            else -> {
                ProxyProbeResult(
                    VerificationStatus.PORT_REACHABLE,
                    tcpLatency,
                    "Proxy responded: $statusLine",
                    NetworkStatus.TCP_REACHABLE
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
