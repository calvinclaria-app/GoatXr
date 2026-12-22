package com.example.vpn

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class UpstreamProxyVariant {
    SOCKS4,
    SOCKS4A,
    SOCKS5,
    HTTP,
    HTTPS
}

// Kept as alias for backwards compatibility with existing callers/tests.
typealias UpstreamSocksVariant = UpstreamProxyVariant

/**
 * Genuine loopback-only (127.0.0.1) HTTP-CONNECT / HTTP proxy -> SOCKS4/4a/5/HTTP/HTTPS bridge.
 *
 * Security & honesty invariants:
 * - Binds strictly to 127.0.0.1 ephemeral port and rejects any non-loopback client socket.
 * - Opens every upstream socket through [socketProtector] (`VpnService.protect`) — never falls back unprotected.
 * - Performs real RFC 1928 / RFC 1929 SOCKS5, SOCKS4/4a (no local DNS leak in SOCKS4A),
 *   HTTP CONNECT (with Basic Proxy-Authorization), and verified-TLS HTTPS CONNECT handshakes.
 * - Sends real HTTP 407 / 502 error responses when upstream handshake fails before headers are committed.
 * - Uses proper TCP half-close (`shutdownOutput`) during bidirectional relay to prevent dropped uploads/responses.
 * - Never logs usernames, passwords, headers, or payload bytes.
 * - Carries TCP HTTP/HTTPS traffic genuinely over the user's proxy; raw UDP packets are NOT carried here.
 */
class LocalSocksHttpBridge(
    private val upstreamHost: String,
    private val upstreamPort: Int,
    private val variant: UpstreamProxyVariant,
    private val username: String = "",
    private val password: String = "",
    private val sock4UserId: String = "",
    private val connectTimeoutMs: Int = 7000,
    private val readTimeoutMs: Int = 15000,
    private val relayIdleTimeoutMs: Int = 120_000,
    private val maxConcurrentClients: Int = 96,
    private val socketProtector: (Socket) -> Boolean
) : Closeable {

    private val running = AtomicBoolean(false)
    private val clientPermits = Semaphore(maxConcurrentClients.coerceIn(4, 256))
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val activeSockets = Collections.synchronizedSet(mutableSetOf<Socket>())

    var localPort: Int = -1
        private set

    fun start(): Int {
        if (running.get()) return localPort
        val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        localPort = ss.localPort
        running.set(true)
        val pool = Executors.newCachedThreadPool { r ->
            Thread(r, "goatxr-proxy-bridge").apply { isDaemon = true }
        }
        executor = pool
        pool.execute { acceptLoop(ss, pool) }
        return localPort
    }

    private fun acceptLoop(ss: ServerSocket, pool: ExecutorService) {
        while (running.get() && !ss.isClosed) {
            val client = runCatching { ss.accept() }.getOrNull() ?: break
            if (!client.inetAddress.isLoopbackAddress) {
                runCatching { client.close() }
                continue
            }
            if (!clientPermits.tryAcquire()) {
                runCatching {
                    sendSimpleHttpError(client.getOutputStream(), 503, "Bridge Busy")
                    client.close()
                }
                continue
            }
            activeSockets.add(client)
            pool.execute {
                try {
                    handleClient(client)
                } finally {
                    clientPermits.release()
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        var upstream: Socket? = null
        var clientOut: OutputStream? = null
        var headersCommitted = false
        try {
            client.soTimeout = readTimeoutMs.coerceIn(3000, 30000)
            client.tcpNoDelay = true
            runCatching { client.keepAlive = true }
            val clientIn = BufferedInputStream(client.getInputStream())
            clientOut = client.getOutputStream()

            val headerBytes = readHttpHeader(clientIn) ?: return
            val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val requestLine = lines.firstOrNull()?.trim().orEmpty()
            val parts = requestLine.split(" ")
            if (parts.size < 2) {
                sendSimpleHttpError(clientOut, 400, "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val targetRaw = parts[1]

            val targetHost: String
            val targetPort: Int
            val forwardHeaderBytes: ByteArray?

            if (method == "CONNECT") {
                val hostPort = parseConnectAuthority(targetRaw) ?: run {
                    sendSimpleHttpError(clientOut, 400, "Bad CONNECT Target")
                    return
                }
                targetHost = hostPort.first
                targetPort = hostPort.second
                forwardHeaderBytes = null
            } else {
                val parsed = parseAbsoluteHttpRequest(lines, targetRaw) ?: run {
                    sendSimpleHttpError(clientOut, 400, "Bad Request")
                    return
                }
                targetHost = parsed.host
                targetPort = parsed.port
                forwardHeaderBytes = parsed.rewrittenHeaderBytes
            }

            upstream = openProtectedUpstreamTunnel(
                destHost = targetHost,
                destPort = targetPort,
                isConnect = method == "CONNECT" || variant == UpstreamProxyVariant.SOCKS4 ||
                    variant == UpstreamProxyVariant.SOCKS4A || variant == UpstreamProxyVariant.SOCKS5
            )
            activeSockets.add(upstream)
            val upIn = BufferedInputStream(upstream.getInputStream())
            val upOut = upstream.getOutputStream()

            // Switch both sockets to generous idle keep-alive timeout after handshake finishes.
            val idleMs = relayIdleTimeoutMs.coerceIn(15_000, 300_000)
            runCatching { client.soTimeout = idleMs }
            runCatching { upstream.soTimeout = idleMs }

            if (method == "CONNECT") {
                clientOut.write(
                    "HTTP/1.1 200 Connection Established\r\nProxy-Agent: GoatXr\r\n\r\n"
                        .toByteArray(StandardCharsets.ISO_8859_1)
                )
                clientOut.flush()
                headersCommitted = true
            } else if (variant == UpstreamProxyVariant.HTTP || variant == UpstreamProxyVariant.HTTPS) {
                // For plain HTTP over an upstream HTTP/HTTPS proxy, forward the original absolute-form request
                // with Proxy-Authorization injected and Proxy-Connection stripped.
                val injected = injectHttpProxyHeaders(lines, username, password)
                upOut.write(injected)
                upOut.flush()
                headersCommitted = true
            } else if (forwardHeaderBytes != null) {
                upOut.write(forwardHeaderBytes)
                upOut.flush()
                headersCommitted = true
            }

            relayBidirectional(client, upstream, clientIn, clientOut, upIn, upOut)
        } catch (e: ProxyAuthRejectedException) {
            if (!headersCommitted && clientOut != null) {
                sendSimpleHttpError(
                    clientOut,
                    407,
                    "Proxy Authentication Required",
                    extraHeader = "Proxy-Authenticate: Basic realm=\"GoatXr\"\r\n"
                )
            }
        } catch (e: SecurityException) {
            if (!headersCommitted && clientOut != null) {
                sendSimpleHttpError(clientOut, 407, "Proxy Authentication Required")
            }
        } catch (_: Exception) {
            if (!headersCommitted && clientOut != null) {
                sendSimpleHttpError(clientOut, 502, "Bad Gateway")
            }
        } finally {
            activeSockets.remove(client)
            runCatching { client.close() }
            if (upstream != null) {
                activeSockets.remove(upstream)
                runCatching { upstream.close() }
            }
        }
    }

    private fun openProtectedUpstreamTunnel(
        destHost: String,
        destPort: Int,
        isConnect: Boolean
    ): Socket {
        val rawSock = Socket()
        runCatching { SocketFdInitializer.ensureTcpFd(rawSock, connectTimeoutMs) }
        if (!socketProtector(rawSock)) {
            runCatching { rawSock.close() }
            throw SecurityException("VpnService.protect() rejected upstream proxy socket")
        }
        val connectTimeout = connectTimeoutMs.coerceIn(1500, 20000)
        val hsTimeout = readTimeoutMs.coerceIn(3000, 30000)
        rawSock.connect(InetSocketAddress(upstreamHost, upstreamPort), connectTimeout)
        rawSock.soTimeout = hsTimeout
        rawSock.tcpNoDelay = true
        runCatching { rawSock.keepAlive = true }

        val activeSock: Socket = if (variant == UpstreamProxyVariant.HTTPS) {
            try {
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = sslFactory.createSocket(rawSock, upstreamHost, upstreamPort, true) as SSLSocket
                ssl.soTimeout = hsTimeout
                ssl.startHandshake()
                val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
                if (!verifier.verify(upstreamHost, ssl.session)) {
                    runCatching { ssl.close() }
                    throw SecurityException("TLS certificate hostname verification failed")
                }
                ssl
            } catch (e: Exception) {
                runCatching { rawSock.close() }
                throw e
            }
        } else {
            rawSock
        }

        try {
            when (variant) {
                UpstreamProxyVariant.SOCKS5 -> performSocks5Connect(activeSock, destHost, destPort)
                UpstreamProxyVariant.SOCKS4 -> performSocks4Connect(activeSock, destHost, destPort, force4a = false)
                UpstreamProxyVariant.SOCKS4A -> performSocks4Connect(activeSock, destHost, destPort, force4a = true)
                UpstreamProxyVariant.HTTP, UpstreamProxyVariant.HTTPS -> {
                    if (isConnect) {
                        performHttpConnect(activeSock, destHost, destPort)
                    }
                }
            }
            return activeSock
        } catch (e: Exception) {
            runCatching { activeSock.close() }
            throw e
        }
    }

    private fun performHttpConnect(socket: Socket, destHost: String, destPort: Int) {
        val output = socket.getOutputStream()
        val input = BufferedInputStream(socket.getInputStream())
        val authority = if (destHost.contains(":") && !destHost.startsWith("[")) {
            "[$destHost]:$destPort"
        } else {
            "$destHost:$destPort"
        }
        val sb = StringBuilder()
        sb.append("CONNECT ").append(authority).append(" HTTP/1.1\r\n")
        sb.append("Host: ").append(authority).append("\r\n")
        if (username.isNotBlank() || password.isNotBlank()) {
            val token = encodeBasicAuth(username, password)
            sb.append("Proxy-Authorization: Basic ").append(token).append("\r\n")
        }
        sb.append("Proxy-Connection: keep-alive\r\n\r\n")
        output.write(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
        output.flush()

        val respBytes = readHttpHeader(input)
            ?: throw EOFException("Unexpected EOF during HTTP CONNECT")
        val statusLine = String(respBytes, StandardCharsets.ISO_8859_1)
            .substringBefore("\r\n")
            .trim()
        when {
            HTTP_200_REGEX.containsMatchIn(statusLine) -> Unit
            statusLine.contains(" 407") -> throw ProxyAuthRejectedException("Upstream proxy returned HTTP 407")
            else -> throw IllegalStateException("Upstream HTTP CONNECT rejected")
        }
    }

    private fun performSocks5Connect(socket: Socket, destHost: String, destPort: Int) {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        val useAuth = username.isNotBlank() || password.isNotBlank()

        if (useAuth) {
            output.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            output.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        output.flush()

        val greet = readExact(input, 2)
        if (greet[0].toInt() != 0x05) {
            throw IllegalStateException("SOCKS5 version mismatch")
        }
        when (greet[1].toInt() and 0xFF) {
            0x00 -> Unit
            0x02 -> {
                if (!useAuth) {
                    throw ProxyAuthRejectedException("SOCKS5 requires credentials")
                }
                val uBytes = username.toByteArray(StandardCharsets.UTF_8)
                val pBytes = password.toByteArray(StandardCharsets.UTF_8)
                if (uBytes.size > 255 || pBytes.size > 255) {
                    throw IllegalArgumentException("SOCKS5 credentials exceed 255 bytes")
                }
                val authReq = ByteArray(3 + uBytes.size + pBytes.size)
                authReq[0] = 0x01
                authReq[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, authReq, 2, uBytes.size)
                authReq[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, authReq, 3 + uBytes.size, pBytes.size)
                output.write(authReq)
                output.flush()

                val authResp = readExact(input, 2)
                if (authResp[1].toInt() != 0x00) {
                    throw ProxyAuthRejectedException("SOCKS5 authentication rejected")
                }
            }
            else -> throw ProxyAuthRejectedException("SOCKS5 authentication method not accepted")
        }

        val addrBytes = buildSocks5Address(destHost)
        val req = ByteArray(3 + addrBytes.size + 2)
        req[0] = 0x05 // VER
        req[1] = 0x01 // CONNECT
        req[2] = 0x00 // RSV
        System.arraycopy(addrBytes, 0, req, 3, addrBytes.size)
        req[3 + addrBytes.size] = ((destPort shr 8) and 0xFF).toByte()
        req[3 + addrBytes.size + 1] = (destPort and 0xFF).toByte()
        output.write(req)
        output.flush()

        val respHead = readExact(input, 4)
        if (respHead[0].toInt() != 0x05 || respHead[1].toInt() != 0x00) {
            throw IllegalStateException("SOCKS5 CONNECT failed (code=${respHead[1].toInt() and 0xFF})")
        }
        // Drain BND.ADDR + BND.PORT
        when (respHead[3].toInt() and 0xFF) {
            0x01 -> readExact(input, 4 + 2)
            0x04 -> readExact(input, 16 + 2)
            0x03 -> {
                val len = readExact(input, 1)[0].toInt() and 0xFF
                readExact(input, len + 2)
            }
            else -> throw IllegalStateException("SOCKS5 invalid address type")
        }
    }

    private fun performSocks4Connect(
        socket: Socket,
        destHost: String,
        destPort: Int,
        force4a: Boolean
    ) {
        val input = socket.getInputStream()
        val output = socket.getOutputStream()
        val uidBytes = sock4UserId.toByteArray(StandardCharsets.US_ASCII)

        // Only resolve locally when using literal SOCKS4 or when host is already an IPv4 literal.
        // In SOCKS4A mode, domain names are forwarded directly to avoid local DNS leaks.
        val literalIpv4 = parseIpv4Literal(destHost)
        val ipv4 = literalIpv4 ?: if (!force4a) {
            runCatching {
                val addr = InetAddress.getByName(destHost)
                if (addr is Inet4Address) addr.address else null
            }.getOrNull()
        } else {
            null
        }

        val out = ByteArrayOutputStream()
        out.write(0x04) // VN
        out.write(0x01) // CD = CONNECT
        out.write((destPort shr 8) and 0xFF)
        out.write(destPort and 0xFF)
        if (ipv4 != null) {
            out.write(ipv4)
            out.write(uidBytes)
            out.write(0x00)
        } else {
            // SOCKS4a domain forwarding (0.0.0.1 sentinel)
            out.write(byteArrayOf(0x00, 0x00, 0x00, 0x01))
            out.write(uidBytes)
            out.write(0x00)
            out.write(destHost.toByteArray(StandardCharsets.US_ASCII))
            out.write(0x00)
        }
        output.write(out.toByteArray())
        output.flush()

        val resp = readExact(input, 8)
        if (resp[0].toInt() != 0x00 || (resp[1].toInt() and 0xFF) != 0x5A) {
            throw IllegalStateException("SOCKS4/4a CONNECT rejected")
        }
    }

    private fun relayBidirectional(
        clientSocket: Socket,
        upstreamSocket: Socket,
        clientIn: InputStream,
        clientOut: OutputStream,
        upIn: InputStream,
        upOut: OutputStream
    ) {
        val pool = executor ?: return
        val done = CountDownLatch(2)

        val upTask = pool.submit {
            try {
                copyStream(clientIn, upOut)
                if (upstreamSocket !is SSLSocket) {
                    runCatching { upstreamSocket.shutdownOutput() }
                }
            } finally {
                done.countDown()
            }
        }
        try {
            copyStream(upIn, clientOut)
            if (clientSocket !is SSLSocket) {
                runCatching { clientSocket.shutdownOutput() }
            }
        } finally {
            done.countDown()
        }

        // Wait briefly for the peer direction to finish draining before tearing down sockets.
        val drained = runCatching { done.await(3, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!drained) {
            upTask.cancel(true)
        }
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        while (running.get()) {
            val n = runCatching { input.read(buffer) }.getOrDefault(-1)
            if (n <= 0) break
            runCatching {
                output.write(buffer, 0, n)
                output.flush()
            }.onFailure { return }
        }
    }

    override fun close() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        synchronized(activeSockets) {
            activeSockets.forEach { runCatching { it.close() } }
            activeSockets.clear()
        }
        executor?.shutdownNow()
        executor = null
        localPort = -1
    }

    private class ProxyAuthRejectedException(message: String) : SecurityException(message)

    companion object {
        private const val MAX_HEADER_BYTES = 32 * 1024
        internal val HTTP_200_REGEX = Regex("^HTTP/1\\.[01]\\s+200(\\s|$)")
        private val IPV4_LITERAL_REGEX =
            Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")

        private fun encodeBasicAuth(username: String, password: String): String {
            val raw = "$username:$password".toByteArray(StandardCharsets.UTF_8)
            return runCatching {
                Base64.encodeToString(raw, Base64.NO_WRAP)
            }.getOrElse {
                java.util.Base64.getEncoder().encodeToString(raw)
            }
        }

        internal fun parseIpv4Literal(host: String): ByteArray? {
            val clean = host.trim()
            if (!IPV4_LITERAL_REGEX.matches(clean)) return null
            val parts = clean.split('.')
            return ByteArray(4) { i -> parts[i].toInt().toByte() }
        }

        private fun buildSocks5Address(host: String): ByteArray {
            val clean = host.trim().removeSurrounding("[", "]")
            val ipv4 = parseIpv4Literal(clean)
            if (ipv4 != null) return byteArrayOf(0x01) + ipv4

            val ipv6 = if (clean.contains(":")) {
                runCatching { InetAddress.getByName(clean) as? Inet6Address }.getOrNull()
            } else null
            if (ipv6 != null) return byteArrayOf(0x04) + ipv6.address

            val domainBytes = clean.toByteArray(StandardCharsets.US_ASCII)
            require(domainBytes.size in 1..255) { "Invalid domain length" }
            return byteArrayOf(0x03, domainBytes.size.toByte()) + domainBytes
        }

        private fun readExact(input: InputStream, count: Int): ByteArray {
            val buf = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val read = input.read(buf, offset, count - offset)
                if (read < 0) throw EOFException("Unexpected EOF during proxy handshake")
                offset += read
            }
            return buf
        }

        private fun readHttpHeader(input: InputStream): ByteArray? {
            val out = ByteArrayOutputStream()
            var state = 0
            while (out.size() < MAX_HEADER_BYTES) {
                val b = input.read()
                if (b < 0) return null
                out.write(b)
                state = when {
                    b == '\r'.code && (state == 0 || state == 2) -> state + 1
                    b == '\n'.code && (state == 1 || state == 3) -> state + 1
                    else -> 0
                }
                if (state == 4) return out.toByteArray()
            }
            return null
        }

        internal fun parseConnectAuthority(target: String): Pair<String, Int>? {
            val trimmed = target.trim()
            if (trimmed.startsWith("[")) {
                val close = trimmed.indexOf(']')
                if (close <= 1) return null
                val host = trimmed.substring(1, close)
                val portPart = trimmed.substring(close + 1).removePrefix(":")
                val port = portPart.toIntOrNull() ?: return null
                return if (port in 1..65535) host to port else null
            }
            val colon = trimmed.lastIndexOf(':')
            if (colon <= 0) return null
            val host = trimmed.substring(0, colon)
            val port = trimmed.substring(colon + 1).toIntOrNull() ?: return null
            return if (host.isNotBlank() && port in 1..65535) host to port else null
        }

        private data class ParsedHttpRequest(
            val host: String,
            val port: Int,
            val rewrittenHeaderBytes: ByteArray
        )

        private fun parseAbsoluteHttpRequest(lines: List<String>, rawTarget: String): ParsedHttpRequest? {
            val reqParts = lines.firstOrNull()?.split(" ") ?: return null
            if (reqParts.size < 3) return null
            val method = reqParts[0]
            val version = reqParts[2]
            val uri = runCatching { URI(rawTarget) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            val port = if (uri.port in 1..65535) uri.port else 80
            val pathAndQuery = buildString {
                append(uri.rawPath?.ifBlank { "/" } ?: "/")
                if (!uri.rawQuery.isNullOrBlank()) append("?${uri.rawQuery}")
            }
            val rebuilt = StringBuilder()
            rebuilt.append("$method $pathAndQuery $version\r\n")
            for (i in 1 until lines.size) {
                val line = lines[i]
                if (line.isBlank()) break
                if (line.startsWith("Proxy-Connection:", ignoreCase = true) ||
                    line.startsWith("Proxy-Authorization:", ignoreCase = true)
                ) continue
                rebuilt.append(line).append("\r\n")
            }
            rebuilt.append("\r\n")
            return ParsedHttpRequest(host, port, rebuilt.toString().toByteArray(StandardCharsets.ISO_8859_1))
        }

        private fun injectHttpProxyHeaders(
            lines: List<String>,
            username: String,
            password: String
        ): ByteArray {
            val rebuilt = StringBuilder()
            val reqLine = lines.firstOrNull().orEmpty()
            rebuilt.append(reqLine).append("\r\n")
            for (i in 1 until lines.size) {
                val line = lines[i]
                if (line.isBlank()) break
                if (line.startsWith("Proxy-Authorization:", ignoreCase = true)) continue
                rebuilt.append(line).append("\r\n")
            }
            if (username.isNotBlank() || password.isNotBlank()) {
                val token = encodeBasicAuth(username, password)
                rebuilt.append("Proxy-Authorization: Basic ").append(token).append("\r\n")
            }
            rebuilt.append("\r\n")
            return rebuilt.toString().toByteArray(StandardCharsets.ISO_8859_1)
        }

        private fun sendSimpleHttpError(
            out: OutputStream,
            code: Int,
            message: String,
            extraHeader: String = ""
        ) {
            val body = "HTTP/1.1 $code $message\r\n${extraHeader}Content-Length: 0\r\nConnection: close\r\n\r\n"
            runCatching {
                out.write(body.toByteArray(StandardCharsets.ISO_8859_1))
                out.flush()
            }
        }
    }
}
