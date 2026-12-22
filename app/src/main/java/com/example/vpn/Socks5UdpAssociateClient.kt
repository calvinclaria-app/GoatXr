package com.example.vpn

import com.example.data.model.ProtocolType
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

class UdpFragmentationUnsupportedException(message: String) : IllegalArgumentException(message)

data class ProtocolTransportExpectation(
    val protocol: ProtocolType,
    val supportsTcp: Boolean,
    val supportsUdp: Boolean,
    val noteTr: String
)

data class Socks5UdpDatagram(
    val frag: Int,
    val destHost: String,
    val destPort: Int,
    val payload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Socks5UdpDatagram) return false
        return frag == other.frag &&
            destHost == other.destHost &&
            destPort == other.destPort &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = frag
        result = 31 * result + destHost.hashCode()
        result = 31 * result + destPort
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

data class Socks5UdpAssociateResult(
    val success: Boolean,
    val relayHost: String = "",
    val relayPort: Int = 0,
    val rttMs: Int? = null,
    val echoVerified: Boolean = false,
    val errorCode: String = "",
    val detailTr: String = ""
)

/**
 * Pure RFC 1928 SOCKS5 UDP ASSOCIATE client (`CMD = 0x03`).
 *
 * Security & honesty invariants:
 * - Keeps the TCP control connection alive for the lifetime of the UDP association; closing it
 *   closes the UDP relay socket immediately.
 * - Rejects non-zero FRAG fields cleanly with [UdpFragmentationUnsupportedException] instead of
 *   producing corrupted packets.
 * - Validates incoming relay datagrams originate from the verified relay address/port.
 * - Uses fail-fast [socketProtector] / [datagramProtector] without unprotected fallback.
 * - Never marks HTTP/HTTPS/SOCKS4 proxies as UDP-capable.
 */
class Socks5UdpAssociateClient(
    private val proxyHost: String,
    private val proxyPort: Int,
    private val username: String = "",
    private val password: String = "",
    private val connectTimeoutMs: Int = 6000,
    private val readTimeoutMs: Int = 6000,
    private val socketProtector: ((Socket) -> Boolean)? = null,
    private val datagramProtector: ((DatagramSocket) -> Boolean)? = null
) : Closeable {

    private var controlSocket: Socket? = null
    private var udpSocket: DatagramSocket? = null
    private var verifiedRelayAddress: InetAddress? = null
    private var verifiedRelayPort: Int = -1

    val isOpen: Boolean
        get() = controlSocket?.let { !it.isClosed && it.isConnected } == true &&
            udpSocket?.let { !it.isClosed } == true &&
            verifiedRelayAddress != null &&
            verifiedRelayPort in 1..65535

    fun openAssociation(): Result<InetSocketAddress> {
        close()
        if (proxyHost.isBlank() || proxyPort !in 1..65535) {
            return Result.failure(IllegalArgumentException("Geçersiz SOCKS5 sunucu adresi veya portu."))
        }
        val tcp = Socket()
        return try {
            SocketFdInitializer.ensureTcpFd(tcp, connectTimeoutMs)
            if (socketProtector != null && !socketProtector.invoke(tcp)) {
                runCatching { tcp.close() }
                return Result.failure(IllegalStateException("VpnService.protect() kontrol soketinde başarısız oldu."))
            }
            tcp.connect(InetSocketAddress(proxyHost, proxyPort), connectTimeoutMs.coerceIn(1000, 20000))
            tcp.soTimeout = readTimeoutMs.coerceIn(1000, 20000)

            val out = tcp.getOutputStream()
            val inp = tcp.getInputStream()

            // RFC 1928 method negotiation
            val hasCreds = username.isNotBlank() || password.isNotBlank()
            val greeting = if (hasCreds) byteArrayOf(0x05, 0x02, 0x00, 0x02) else byteArrayOf(0x05, 0x01, 0x00)
            out.write(greeting)
            out.flush()

            val methodReply = ByteArray(2)
            readExact(inp, methodReply)
            if (methodReply[0] != 0x05.toByte()) {
                throw IllegalStateException("Sunucu SOCKS5 sürümü (0x05) döndürmedi.")
            }
            when (methodReply[1].toInt() and 0xFF) {
                0x00 -> Unit
                0x02 -> {
                    if (!hasCreds) {
                        throw IllegalStateException("SOCKS5 kimlik doğrulaması gerekli.")
                    }
                    val uBytes = username.toByteArray(StandardCharsets.UTF_8)
                    val pBytes = password.toByteArray(StandardCharsets.UTF_8)
                    if (uBytes.size > 255 || pBytes.size > 255) {
                        throw IllegalArgumentException("SOCKS5 kullanıcı adı/parola çok uzun.")
                    }
                    val auth = ByteArray(3 + uBytes.size + pBytes.size)
                    auth[0] = 0x01
                    auth[1] = uBytes.size.toByte()
                    System.arraycopy(uBytes, 0, auth, 2, uBytes.size)
                    auth[2 + uBytes.size] = pBytes.size.toByte()
                    System.arraycopy(pBytes, 0, auth, 3 + uBytes.size, pBytes.size)
                    out.write(auth)
                    out.flush()

                    val authResp = ByteArray(2)
                    readExact(inp, authResp)
                    if (authResp[0] != 0x01.toByte() || authResp[1] != 0x00.toByte()) {
                        throw IllegalStateException("SOCKS5 kimlik doğrulaması reddedildi.")
                    }
                }
                0xFF -> throw IllegalStateException("SOCKS5 sunucusu sunulan kimlik yöntemini kabul etmedi.")
                else -> throw IllegalStateException("Beklenmeyen SOCKS5 kimlik yöntemi yanıtı.")
            }

            // Send UDP ASSOCIATE request (DST.ADDR = 0.0.0.0, DST.PORT = 0)
            val assocReq = byteArrayOf(0x05, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
            out.write(assocReq)
            out.flush()

            val head = ByteArray(4)
            readExact(inp, head)
            if (head[0] != 0x05.toByte()) {
                throw IllegalStateException("Geçersiz SOCKS5 UDP ASSOCIATE yanıt başlığı.")
            }
            val rep = head[1].toInt() and 0xFF
            if (rep != 0x00) {
                val reason = when (rep) {
                    0x07 -> "NO_UDP_ASSOCIATE: Sunucu UDP ASSOCIATE komutunu desteklemiyor."
                    0x02 -> "Sunucu politika gereği UDP ASSOCIATE isteğini reddetti."
                    else -> "SOCKS5 UDP ASSOCIATE reddedildi (REP=0x${rep.toString(16)})."
                }
                throw IllegalStateException(reason)
            }

            val bndHost = readBoundAddress(inp, head[3].toInt() and 0xFF)
            val portBytes = ByteArray(2)
            readExact(inp, portBytes)
            val bndPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)
            if (bndPort !in 1..65535) {
                throw IllegalStateException("Bozuk BND.PORT yanıtı: $bndPort")
            }

            // Per RFC 1928 practice, wildcard bound address resolves to the SOCKS5 proxy host itself
            val effectiveHost = if (bndHost == "0.0.0.0" || bndHost == "::" || bndHost.isBlank()) {
                proxyHost
            } else {
                bndHost
            }
            val relayAddr = InetAddress.getByName(effectiveHost)
            val udp = DatagramSocket()
            if (datagramProtector != null && !datagramProtector.invoke(udp)) {
                runCatching { udp.close() }
                throw IllegalStateException("VpnService.protect() UDP relay soketinde başarısız oldu.")
            }
            udp.soTimeout = readTimeoutMs.coerceIn(1000, 15000)

            controlSocket = tcp
            udpSocket = udp
            verifiedRelayAddress = relayAddr
            verifiedRelayPort = bndPort
            Result.success(InetSocketAddress(relayAddr, bndPort))
        } catch (e: Exception) {
            runCatching { tcp.close() }
            close()
            Result.failure(e)
        }
    }

    fun sendDatagram(destHost: String, destPort: Int, payload: ByteArray): Result<Unit> {
        if (!isOpen) {
            return Result.failure(IllegalStateException("SOCKS5 UDP association kapalı."))
        }
        val udp = udpSocket ?: return Result.failure(IllegalStateException("UDP soketi hazır değil."))
        val relayAddr = verifiedRelayAddress ?: return Result.failure(IllegalStateException("Relay adresi yok."))
        val frame = runCatching { encodeUdpHeader(destHost, destPort, payload) }
            .getOrElse { return Result.failure(it) }
        return runCatching {
            val packet = DatagramPacket(frame, frame.size, relayAddr, verifiedRelayPort)
            udp.send(packet)
        }
    }

    fun receiveDatagram(bufferSize: Int = 65507): Result<Socks5UdpDatagram> {
        if (!isOpen) {
            return Result.failure(IllegalStateException("SOCKS5 UDP association kapalı."))
        }
        val udp = udpSocket ?: return Result.failure(IllegalStateException("UDP soketi hazır değil."))
        val expectedAddr = verifiedRelayAddress ?: return Result.failure(IllegalStateException("Relay adresi yok."))
        val buf = ByteArray(bufferSize.coerceIn(512, 65507))
        val packet = DatagramPacket(buf, buf.size)
        return try {
            var matched: Socks5UdpDatagram? = null
            while (matched == null) {
                udp.receive(packet)
                // Strictly verify datagram source matches established relay endpoint
                if (packet.port != verifiedRelayPort || !addressesMatch(packet.address, expectedAddr)) {
                    continue
                }
                matched = decodeUdpHeader(packet.data, packet.length)
            }
            Result.success(matched)
        } catch (e: SocketTimeoutException) {
            Result.failure(e)
        } catch (e: UdpFragmentationUnsupportedException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun addressesMatch(a: InetAddress?, b: InetAddress): Boolean {
        if (a == null) return false
        if (a == b) return true
        return a.isLoopbackAddress && b.isLoopbackAddress
    }

    override fun close() {
        runCatching { udpSocket?.close() }
        runCatching { controlSocket?.close() }
        udpSocket = null
        controlSocket = null
        verifiedRelayAddress = null
        verifiedRelayPort = -1
    }

    companion object {
        const val HTTP_NO_UDP_MESSAGE_TR =
            "Bu proxy UDP taşımasını desteklemiyor; SOCKS5 UDP veya UDP destekli VPN/relay seçin."

        fun transportCapabilityFor(protocol: ProtocolType): ProtocolTransportExpectation = when (protocol) {
            ProtocolType.SOCKS5 -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = true,
                supportsUdp = false, // Must be proven at runtime via UDP ASSOCIATE + bidirectional echo!
                noteTr = "TCP CONNECT desteklenir. UDP yalnızca sunucu RFC 1928 UDP ASSOCIATE + echo testini geçerse etkinleşir."
            )
            ProtocolType.SOCKS4 -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = true,
                supportsUdp = false,
                noteTr = "SOCKS4/4a yalnızca TCP CONNECT sağlar; standart UDP relay desteklemez."
            )
            ProtocolType.HTTP -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = true,
                supportsUdp = false,
                noteTr = HTTP_NO_UDP_MESSAGE_TR
            )
            ProtocolType.HTTPS -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = true,
                supportsUdp = false,
                noteTr = HTTP_NO_UDP_MESSAGE_TR
            )
            ProtocolType.WIREGUARD -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = true,
                supportsUdp = true,
                noteTr = "UDP tabanlı şifreli WireGuard tüneli (geçerli .conf profili gerektirir)."
            )
            ProtocolType.OPENVPN -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = false,
                supportsUdp = false,
                noteTr = "Yapılandırmaya göre UDP/TCP; bu APK'da libovpnexec.so paketlenmedi (CORE_MISSING)."
            )
            ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = false,
                supportsUdp = false,
                noteTr = "Çalıştırmak için libbox.aar (sing-box) gerektirir (CORE_MISSING)."
            )
            ProtocolType.MTPROTO, ProtocolType.PPTP -> ProtocolTransportExpectation(
                protocol = protocol,
                supportsTcp = false,
                supportsUdp = false,
                noteTr = "Genel cihaz TCP/UDP VPN tünelinde desteklenmez."
            )
        }

        fun encodeUdpHeader(destHost: String, destPort: Int, payload: ByteArray): ByteArray {
            if (destHost.isBlank() || destPort !in 1..65535) {
                throw IllegalArgumentException("Geçersiz hedef UDP adresi veya portu.")
            }
            val ipv4 = parseIpv4Literal(destHost)
            val ipv6 = if (ipv4 == null && destHost.contains(':')) {
                runCatching { InetAddress.getByName(destHost) as? Inet6Address }.getOrNull()?.address
            } else null

            val addrHeader: ByteArray = when {
                ipv4 != null -> ByteArray(1 + 4).also {
                    it[0] = 0x01
                    System.arraycopy(ipv4, 0, it, 1, 4)
                }
                ipv6 != null -> ByteArray(1 + 16).also {
                    it[0] = 0x04
                    System.arraycopy(ipv6, 0, it, 1, 16)
                }
                else -> {
                    val hostBytes = destHost.trim().toByteArray(StandardCharsets.US_ASCII)
                    if (hostBytes.size > 255) throw IllegalArgumentException("Alan adı 255 baytı aşıyor.")
                    ByteArray(2 + hostBytes.size).also {
                        it[0] = 0x03
                        it[1] = hostBytes.size.toByte()
                        System.arraycopy(hostBytes, 0, it, 2, hostBytes.size)
                    }
                }
            }

            val out = ByteArray(3 + addrHeader.size + 2 + payload.size)
            out[0] = 0x00 // RSV
            out[1] = 0x00 // RSV
            out[2] = 0x00 // FRAG (unfragmented)
            System.arraycopy(addrHeader, 0, out, 3, addrHeader.size)
            val portOffset = 3 + addrHeader.size
            out[portOffset] = ((destPort shr 8) and 0xFF).toByte()
            out[portOffset + 1] = (destPort and 0xFF).toByte()
            System.arraycopy(payload, 0, out, portOffset + 2, payload.size)
            return out
        }

        fun decodeUdpHeader(data: ByteArray, length: Int = data.size): Socks5UdpDatagram {
            if (length < 10 || length > data.size) {
                throw IllegalArgumentException("SOCKS5 UDP datagramı çok kısa ($length bayt).")
            }
            val frag = data[2].toInt() and 0xFF
            if (frag != 0x00) {
                throw UdpFragmentationUnsupportedException("UDP fragmentation not supported (FRAG=$frag)")
            }
            val atyp = data[3].toInt() and 0xFF
            val (host, portOffset) = when (atyp) {
                0x01 -> {
                    if (length < 10) throw IllegalArgumentException("IPv4 UDP başlığı eksik.")
                    val addr = InetAddress.getByAddress(data.copyOfRange(4, 8)).hostAddress.orEmpty()
                    addr to 8
                }
                0x03 -> {
                    if (length < 7) throw IllegalArgumentException("Alan adı UDP başlığı eksik.")
                    val dLen = data[4].toInt() and 0xFF
                    if (dLen <= 0 || length < 7 + dLen) throw IllegalArgumentException("Alan adı uzunluğu bozuk.")
                    val domain = String(data, 5, dLen, StandardCharsets.US_ASCII)
                    domain to (5 + dLen)
                }
                0x04 -> {
                    if (length < 22) throw IllegalArgumentException("IPv6 UDP başlığı eksik.")
                    val addr = InetAddress.getByAddress(data.copyOfRange(4, 20)).hostAddress.orEmpty()
                    addr to 20
                }
                else -> throw IllegalArgumentException("Desteklenmeyen SOCKS5 ATYP: 0x${atyp.toString(16)}")
            }
            val port = ((data[portOffset].toInt() and 0xFF) shl 8) or (data[portOffset + 1].toInt() and 0xFF)
            val payloadStart = portOffset + 2
            val payload = data.copyOfRange(payloadStart, length)
            return Socks5UdpDatagram(frag = frag, destHost = host, destPort = port, payload = payload)
        }

        private fun readExact(input: InputStream, buffer: ByteArray) {
            var offset = 0
            while (offset < buffer.size) {
                val n = input.read(buffer, offset, buffer.size - offset)
                if (n < 0) throw EOFException("SOCKS5 kontrol bağlantısı erken kapandı.")
                offset += n
            }
        }

        private fun readBoundAddress(input: InputStream, atyp: Int): String = when (atyp) {
            0x01 -> {
                val ip = ByteArray(4)
                readExact(input, ip)
                InetAddress.getByAddress(ip).hostAddress.orEmpty()
            }
            0x03 -> {
                val lenBuf = ByteArray(1)
                readExact(input, lenBuf)
                val dLen = lenBuf[0].toInt() and 0xFF
                if (dLen <= 0) throw IllegalStateException("Bozuk BND.ADDR alan adı uzunluğu.")
                val domain = ByteArray(dLen)
                readExact(input, domain)
                String(domain, StandardCharsets.US_ASCII)
            }
            0x04 -> {
                val ip = ByteArray(16)
                readExact(input, ip)
                InetAddress.getByAddress(ip).hostAddress.orEmpty()
            }
            else -> throw IllegalStateException("Geçersiz BND.ADDR ATYP: 0x${atyp.toString(16)}")
        }

        private fun parseIpv4Literal(raw: String): ByteArray? {
            val parts = raw.trim().split(".")
            if (parts.size != 4) return null
            val out = ByteArray(4)
            for (i in 0 until 4) {
                val n = parts[i].toIntOrNull() ?: return null
                if (n !in 0..255) return null
                out[i] = n.toByte()
            }
            return out
        }

        /**
         * Opens a genuine RFC 1928 UDP ASSOCIATE channel and verifies bidirectional UDP echo
         * against [echoTargetHost]:[echoTargetPort] with [echoPayload].
         * Marks `echoVerified = true` ONLY when an exact matching echo reply is received back.
         */
        fun probeUdpAssociateAndEcho(
            proxyHost: String,
            proxyPort: Int,
            username: String = "",
            password: String = "",
            echoTargetHost: String,
            echoTargetPort: Int,
            echoPayload: ByteArray = "GOATXR_UDP_ECHO".toByteArray(StandardCharsets.US_ASCII),
            connectTimeoutMs: Int = 5000,
            readTimeoutMs: Int = 4000,
            socketProtector: ((Socket) -> Boolean)? = null,
            datagramProtector: ((DatagramSocket) -> Boolean)? = null
        ): Socks5UdpAssociateResult {
            val client = Socks5UdpAssociateClient(
                proxyHost = proxyHost,
                proxyPort = proxyPort,
                username = username,
                password = password,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                socketProtector = socketProtector,
                datagramProtector = datagramProtector
            )
            client.use { c ->
                val relay = c.openAssociation().getOrElse { ex ->
                    val code = when {
                        ex.message?.contains("NO_UDP_ASSOCIATE") == true -> "NO_UDP_ASSOCIATE"
                        ex.message?.contains("kimlik") == true -> "SOCKS_AUTH_FAILED"
                        else -> "UDP_ASSOCIATE_FAILED"
                    }
                    return Socks5UdpAssociateResult(
                        success = false,
                        errorCode = code,
                        detailTr = ex.message ?: "SOCKS5 UDP ASSOCIATE kurulamadı."
                    )
                }
                val start = System.currentTimeMillis()
                c.sendDatagram(echoTargetHost, echoTargetPort, echoPayload).getOrElse { ex ->
                    return Socks5UdpAssociateResult(
                        success = false,
                        relayHost = relay.address?.hostAddress.orEmpty(),
                        relayPort = relay.port,
                        errorCode = "UDP_SEND_FAILED",
                        detailTr = ex.message ?: "UDP datagramı gönderilemedi."
                    )
                }
                val reply = c.receiveDatagram().getOrElse { ex ->
                    val code = when (ex) {
                        is UdpFragmentationUnsupportedException -> "UDP_FRAGMENTATION_UNSUPPORTED"
                        is SocketTimeoutException -> "UDP_ECHO_TIMEOUT"
                        else -> "UDP_RECV_FAILED"
                    }
                    return Socks5UdpAssociateResult(
                        success = false,
                        relayHost = relay.address?.hostAddress.orEmpty(),
                        relayPort = relay.port,
                        errorCode = code,
                        detailTr = ex.message ?: "UDP echo yanıtı alınamadı."
                    )
                }
                val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                val exactMatch = reply.payload.contentEquals(echoPayload)
                return Socks5UdpAssociateResult(
                    success = exactMatch,
                    relayHost = relay.address?.hostAddress.orEmpty(),
                    relayPort = relay.port,
                    rttMs = if (exactMatch) rtt else null,
                    echoVerified = exactMatch,
                    errorCode = if (exactMatch) "" else "UDP_ECHO_MISMATCH",
                    detailTr = if (exactMatch) {
                        "SOCKS5 UDP ASSOCIATE ve çift yönlü echo doğrulandı ($rtt ms)."
                    } else {
                        "UDP yanıt yükü gönderilen echo verisiyle eşleşmedi."
                    }
                )
            }
        }
    }
}
