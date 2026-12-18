package com.example.vpn

import com.example.data.model.DnsMode
import com.example.data.model.SocketProtectionException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class DnsResolverEndpoint(
    val label: String,
    val mode: DnsMode,
    val serverIp: String,
    val dohUrl: String = "",
    val dotHost: String = ""
)

data class DnsResolutionAttempt(
    val endpointLabel: String,
    val mode: DnsMode,
    val succeeded: Boolean,
    val latencyMs: Int? = null,
    val errorDetail: String = ""
)

data class DnsCircumventionResult(
    val rawResponse: ByteArray,
    val resolvedEndpoint: DnsResolverEndpoint,
    val attempts: List<DnsResolutionAttempt>,
    val latencyMs: Int
)

/**
 * Multi-transport DNS circumvention resolver supporting:
 * - RFC 8484 DNS over HTTPS (DoH)
 * - RFC 7858 DNS over TLS (DoT port 853, strict TLS cert + SNI/hostname verification)
 * - Standard UDP/53
 *
 * CRITICAL SECURITY INVARIANT:
 * If [socketProtector] or [datagramProtector] is supplied (e.g. inside active VpnService),
 * ANY false return from VpnService.protect() immediately throws [SocketProtectionException]
 * and NEVER retries via an unprotected socket.
 */
object DnsCircumventionResolver {
    private val dnsMediaType = "application/dns-message".toMediaType()

    val trustedCircumventionChain: List<DnsResolverEndpoint> = listOf(
        DnsResolverEndpoint("Cloudflare DoH", DnsMode.DOH_CONFIGURED, "1.1.1.1", dohUrl = "https://cloudflare-dns.com/dns-query", dotHost = "cloudflare-dns.com"),
        DnsResolverEndpoint("Google DoH", DnsMode.DOH_CONFIGURED, "8.8.8.8", dohUrl = "https://dns.google/dns-query", dotHost = "dns.google"),
        DnsResolverEndpoint("Quad9 DoH", DnsMode.DOH_CONFIGURED, "9.9.9.9", dohUrl = "https://dns.quad9.net/dns-query", dotHost = "dns.quad9.net"),
        DnsResolverEndpoint("Cloudflare DoT", DnsMode.DOT_CONFIGURED, "1.1.1.1", dotHost = "cloudflare-dns.com"),
        DnsResolverEndpoint("Google DoT", DnsMode.DOT_CONFIGURED, "8.8.8.8", dotHost = "dns.google"),
        DnsResolverEndpoint("Cloudflare UDP/53", DnsMode.STANDARD_DNS, "1.1.1.1"),
        DnsResolverEndpoint("Google UDP/53", DnsMode.STANDARD_DNS, "8.8.8.8")
    )

    fun buildResolutionChain(
        primaryDnsIp: String,
        secondaryDnsIp: String,
        preferredMode: DnsMode,
        dohUrl: String,
        fallbackChainEnabled: Boolean
    ): List<DnsResolverEndpoint> {
        val primaryIp = primaryDnsIp.trim().ifBlank { "1.1.1.1" }
        val inferredHost = inferTlsHost(primaryIp, dohUrl)
        val primaryList = mutableListOf<DnsResolverEndpoint>()

        when (preferredMode) {
            DnsMode.DOH_CONFIGURED -> {
                val url = dohUrl.trim().takeIf { it.startsWith("https://", ignoreCase = true) }
                    ?: defaultDohForIp(primaryIp)
                if (url != null) {
                    primaryList += DnsResolverEndpoint("Active DoH ($primaryIp)", DnsMode.DOH_CONFIGURED, primaryIp, dohUrl = url, dotHost = inferredHost)
                }
                if (inferredHost.isNotBlank()) {
                    primaryList += DnsResolverEndpoint("Active DoT ($inferredHost)", DnsMode.DOT_CONFIGURED, primaryIp, dotHost = inferredHost)
                }
                primaryList += DnsResolverEndpoint("Active UDP ($primaryIp)", DnsMode.STANDARD_DNS, primaryIp)
            }
            DnsMode.DOT_CONFIGURED -> {
                if (inferredHost.isNotBlank()) {
                    primaryList += DnsResolverEndpoint("Active DoT ($inferredHost)", DnsMode.DOT_CONFIGURED, primaryIp, dotHost = inferredHost)
                }
                defaultDohForIp(primaryIp)?.let { url ->
                    primaryList += DnsResolverEndpoint("Active DoH ($primaryIp)", DnsMode.DOH_CONFIGURED, primaryIp, dohUrl = url, dotHost = inferredHost)
                }
                primaryList += DnsResolverEndpoint("Active UDP ($primaryIp)", DnsMode.STANDARD_DNS, primaryIp)
            }
            DnsMode.STANDARD_DNS -> {
                primaryList += DnsResolverEndpoint("Active UDP ($primaryIp)", DnsMode.STANDARD_DNS, primaryIp)
                if (secondaryDnsIp.isNotBlank()) {
                    primaryList += DnsResolverEndpoint("Secondary UDP (${secondaryDnsIp.trim()})", DnsMode.STANDARD_DNS, secondaryDnsIp.trim())
                }
            }
        }

        if (!fallbackChainEnabled) {
            return primaryList
        }

        val combined = LinkedHashMap<String, DnsResolverEndpoint>()
        primaryList.forEach { combined["${it.mode}:${it.serverIp}:${it.dohUrl}"] = it }
        trustedCircumventionChain.forEach { combined.putIfAbsent("${it.mode}:${it.serverIp}:${it.dohUrl}", it) }
        return combined.values.toList()
    }

    fun resolveWireQuery(
        dnsPayload: ByteArray,
        chain: List<DnsResolverEndpoint>,
        connectTimeoutMs: Int = 5000,
        readTimeoutMs: Int = 5000,
        socketProtector: ((Socket) -> Boolean)? = null,
        datagramProtector: ((DatagramSocket) -> Boolean)? = null
    ): DnsCircumventionResult {
        val attempts = mutableListOf<DnsResolutionAttempt>()
        var lastError: Throwable? = null

        for (endpoint in chain) {
            val start = System.currentTimeMillis()
            try {
                val resp = when (endpoint.mode) {
                    DnsMode.DOH_CONFIGURED -> executeDoh(
                        dnsPayload = dnsPayload,
                        dohUrl = endpoint.dohUrl,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        socketProtector = socketProtector
                    )
                    DnsMode.DOT_CONFIGURED -> executeDot(
                        dnsPayload = dnsPayload,
                        serverIp = endpoint.serverIp,
                        tlsHost = endpoint.dotHost,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs,
                        socketProtector = socketProtector
                    )
                    DnsMode.STANDARD_DNS -> executeUdp(
                        dnsPayload = dnsPayload,
                        serverIp = endpoint.serverIp,
                        timeoutMs = readTimeoutMs,
                        datagramProtector = datagramProtector
                    )
                }
                val latency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                attempts += DnsResolutionAttempt(endpoint.label, endpoint.mode, succeeded = true, latencyMs = latency)
                return DnsCircumventionResult(
                    rawResponse = resp,
                    resolvedEndpoint = endpoint,
                    attempts = attempts,
                    latencyMs = latency
                )
            } catch (e: SocketProtectionException) {
                // CRITICAL: Never continue or retry with unprotected sockets when VpnService.protect() fails
                throw e
            } catch (t: Throwable) {
                lastError = t
                attempts += DnsResolutionAttempt(
                    endpointLabel = endpoint.label,
                    mode = endpoint.mode,
                    succeeded = false,
                    errorDetail = t.localizedMessage ?: t.javaClass.simpleName
                )
            }
        }

        throw lastError ?: IllegalStateException("All DNS circumvention endpoints failed")
    }

    private fun executeDoh(
        dnsPayload: ByteArray,
        dohUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        socketProtector: ((Socket) -> Boolean)?
    ): ByteArray {
        require(dohUrl.startsWith("https://", ignoreCase = true)) { "DoH requires HTTPS URL" }
        val builder = OkHttpClient.Builder()
            .connectTimeout(connectTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
        if (socketProtector != null) {
            builder.socketFactory(ProtectedSocketFactory(socketProtector))
        }
        val client = builder.build()
        val request = Request.Builder()
            .url(dohUrl)
            .post(dnsPayload.toRequestBody(dnsMediaType))
            .header("Accept", "application/dns-message")
            .header("Content-Type", "application/dns-message")
            .header("User-Agent", "GoatXr/5.0")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("DoH HTTP ${resp.code}")
            }
            val bytes = resp.body?.bytes() ?: throw IllegalStateException("Empty DoH response")
            if (bytes.size > 65535 || bytes.size < 12) {
                throw IllegalStateException("Invalid DoH wire payload size: ${bytes.size}")
            }
            return bytes
        }
    }

    private fun executeDot(
        dnsPayload: ByteArray,
        serverIp: String,
        tlsHost: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        socketProtector: ((Socket) -> Boolean)?
    ): ByteArray {
        val raw = Socket()
        try {
            SocketFdInitializer.ensureTcpFd(raw, readTimeoutMs)
            if (socketProtector != null && !socketProtector(raw)) {
                throw SocketProtectionException("VpnService.protect() failed for DoT TCP socket")
            }
            val targetHost = serverIp.ifBlank { tlsHost }
            raw.connect(InetSocketAddress(targetHost, 853), connectTimeoutMs)
            raw.soTimeout = readTimeoutMs

            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val verifyName = tlsHost.ifBlank { targetHost }
            val ssl = sslFactory.createSocket(raw, verifyName, 853, true) as SSLSocket
            ssl.startHandshake()
            val verified = HttpsURLConnection.getDefaultHostnameVerifier().verify(verifyName, ssl.session)
            if (!verified) {
                throw SSLHandshakeException("DoT TLS hostname verification failed for $verifyName")
            }

            val dos = DataOutputStream(ssl.outputStream)
            dos.writeShort(dnsPayload.size)
            dos.write(dnsPayload)
            dos.flush()

            val dis = DataInputStream(ssl.inputStream)
            val respLen = dis.readUnsignedShort()
            if (respLen < 12 || respLen > 65535) {
                throw IllegalStateException("Invalid DoT frame length: $respLen")
            }
            val respBytes = ByteArray(respLen)
            dis.readFully(respBytes)
            return respBytes
        } finally {
            runCatching { raw.close() }
        }
    }

    private fun executeUdp(
        dnsPayload: ByteArray,
        serverIp: String,
        timeoutMs: Int,
        datagramProtector: ((DatagramSocket) -> Boolean)?
    ): ByteArray {
        val sock = DatagramSocket()
        try {
            sock.soTimeout = timeoutMs
            if (datagramProtector != null && !datagramProtector(sock)) {
                throw SocketProtectionException("VpnService.protect() failed for UDP/53 DNS socket")
            }
            val target = InetAddress.getByName(serverIp)
            sock.send(DatagramPacket(dnsPayload, dnsPayload.size, target, 53))
            val respBuf = ByteArray(4096)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            sock.receive(respPacket)
            if (respPacket.length < 12) {
                throw IllegalStateException("Truncated UDP DNS response")
            }
            return respBuf.copyOfRange(0, respPacket.length)
        } finally {
            runCatching { sock.close() }
        }
    }

    fun buildDnsQueryPacket(domain: String, recordType: Int = 1, txId: Int = 0x4758): ByteArray {
        val labels = domain.trim().trimEnd('.').split('.').filter { it.isNotBlank() }
        require(labels.isNotEmpty()) { "Domain name cannot be empty" }
        val baos = ByteArrayOutputStream()
        // Header (12 bytes)
        baos.write((txId shr 8) and 0xFF)
        baos.write(txId and 0xFF)
        baos.write(0x01) // RD = 1
        baos.write(0x00)
        baos.write(0x00); baos.write(0x01) // QDCOUNT = 1
        baos.write(0x00); baos.write(0x00) // ANCOUNT = 0
        baos.write(0x00); baos.write(0x00) // NSCOUNT = 0
        baos.write(0x00); baos.write(0x00) // ARCOUNT = 0
        for (label in labels) {
            val bytes = label.toByteArray(StandardCharsets.US_ASCII)
            require(bytes.size in 1..63) { "Invalid DNS label length" }
            baos.write(bytes.size)
            baos.write(bytes)
        }
        baos.write(0x00) // terminator
        baos.write((recordType shr 8) and 0xFF)
        baos.write(recordType and 0xFF)
        baos.write(0x00); baos.write(0x01) // QCLASS = IN
        return baos.toByteArray()
    }

    fun extractAnswerCount(dnsResponse: ByteArray): Int {
        if (dnsResponse.size < 12) return 0
        return ((dnsResponse[6].toInt() and 0xFF) shl 8) or (dnsResponse[7].toInt() and 0xFF)
    }

    fun extractResponseCode(dnsResponse: ByteArray): Int {
        if (dnsResponse.size < 4) return -1
        return dnsResponse[3].toInt() and 0x0F
    }

    private fun inferTlsHost(ip: String, dohUrl: String): String {
        if (dohUrl.startsWith("https://", ignoreCase = true)) {
            runCatching { URI(dohUrl).host }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return when (ip.trim()) {
            "1.1.1.1", "1.0.0.1" -> "cloudflare-dns.com"
            "8.8.8.8", "8.8.4.4" -> "dns.google"
            "9.9.9.9", "149.112.112.112" -> "dns.quad9.net"
            "208.67.222.222", "208.67.220.220" -> "dns.opendns.com"
            else -> ""
        }
    }

    private fun defaultDohForIp(ip: String): String? = when (ip.trim()) {
        "1.1.1.1", "1.0.0.1" -> "https://cloudflare-dns.com/dns-query"
        "8.8.8.8", "8.8.4.4" -> "https://dns.google/dns-query"
        "9.9.9.9", "149.112.112.112" -> "https://dns.quad9.net/dns-query"
        "208.67.222.222", "208.67.220.220" -> "https://doh.opendns.com/dns-query"
        else -> null
    }
}

object SocketFdInitializer {
    /**
     * Forces Java SocketImpl creation and kernel socket FD allocation before connect()
     * so VpnService.protect(Socket) operates on a valid native file descriptor.
     * Returns true when FD allocation/initialization succeeded without closing the socket.
     */
    fun ensureTcpFd(socket: Socket, timeoutMs: Int = 7000): Boolean {
        return runCatching {
            socket.soTimeout = timeoutMs.coerceIn(1000, 30000)
            socket.reuseAddress = false
            !socket.isClosed
        }.getOrDefault(false)
    }
}

/**
 * SocketFactory that ALWAYS allocates an unconnected OS socket descriptor and enforces
 * VpnService.protect(socket) BEFORE socket.connect(...). Never connects unprotected sockets.
 */
class ProtectedSocketFactory(
    private val socketProtector: (Socket) -> Boolean,
    private val connectTimeoutMs: Int = 10000
) : SocketFactory() {
    private val defaultFactory = getDefault()

    private fun createAndProtectUnconnected(): Socket {
        val socket = defaultFactory.createSocket()
        SocketFdInitializer.ensureTcpFd(socket, connectTimeoutMs)
        if (socket.isConnected) {
            runCatching { socket.close() }
            throw SocketProtectionException("Socket was connected before VpnService.protect()")
        }
        if (!socketProtector(socket)) {
            runCatching { socket.close() }
            throw SocketProtectionException("VpnService.protect() returned false on protected SocketFactory")
        }
        return socket
    }

    private fun connectProtected(
        socket: Socket,
        remote: InetSocketAddress,
        local: InetSocketAddress? = null
    ): Socket {
        return try {
            if (local != null) {
                socket.bind(local)
            }
            socket.connect(remote, connectTimeoutMs.coerceIn(1000, 25000))
            socket
        } catch (t: Throwable) {
            runCatching { socket.close() }
            throw t
        }
    }

    override fun createSocket(): Socket = createAndProtectUnconnected()

    override fun createSocket(host: String?, port: Int): Socket {
        val socket = createAndProtectUnconnected()
        return connectProtected(socket, InetSocketAddress(host, port))
    }

    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket {
        val socket = createAndProtectUnconnected()
        val local = if (localHost != null || localPort > 0) InetSocketAddress(localHost, localPort) else null
        return connectProtected(socket, InetSocketAddress(host, port), local)
    }

    override fun createSocket(host: InetAddress?, port: Int): Socket {
        val socket = createAndProtectUnconnected()
        return connectProtected(socket, InetSocketAddress(host, port))
    }

    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket {
        val socket = createAndProtectUnconnected()
        val local = if (localAddress != null || localPort > 0) InetSocketAddress(localAddress, localPort) else null
        return connectProtected(socket, InetSocketAddress(address, port), local)
    }
}
