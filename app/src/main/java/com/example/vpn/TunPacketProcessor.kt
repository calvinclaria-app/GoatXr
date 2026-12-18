package com.example.vpn

import android.net.VpnService
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong

data class ParsedDnsQuery(
    val ipVersion: Int,
    val ipHeaderLen: Int,
    val sourceAddress: ByteArray,
    val destAddress: ByteArray,
    val sourcePortBytes: ByteArray,
    val destPortBytes: ByteArray,
    val identificationBytes: ByteArray,
    val dnsPayload: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedDnsQuery) return false
        return ipVersion == other.ipVersion &&
            ipHeaderLen == other.ipHeaderLen &&
            sourceAddress.contentEquals(other.sourceAddress) &&
            destAddress.contentEquals(other.destAddress) &&
            sourcePortBytes.contentEquals(other.sourcePortBytes) &&
            destPortBytes.contentEquals(other.destPortBytes) &&
            dnsPayload.contentEquals(other.dnsPayload)
    }

    override fun hashCode(): Int {
        var result = ipVersion
        result = 31 * result + sourceAddress.contentHashCode()
        result = 31 * result + destAddress.contentHashCode()
        result = 31 * result + dnsPayload.contentHashCode()
        return result
    }
}

/**
 * Pure, unit-testable IPv4 & IPv6 UDP/53 packet parser and DNS response frame builder.
 * Handles only DNS datagrams; non-DNS TCP/UDP packets cannot be tunneled here without a native tun2socks core.
 */
object TunDnsPacketCodec {
    fun parseUdpDnsQuery(packet: ByteArray, length: Int): ParsedDnsQuery? {
        if (length <= 0 || packet.size < length) return null
        val version = (packet[0].toInt() shr 4) and 0x0F

        return when (version) {
            4 -> {
                if (length < 28) return null
                val ihl = (packet[0].toInt() and 0x0F) * 4
                if (ihl < 20 || length < ihl + 8) return null
                val protocol = packet[9].toInt() and 0xFF
                if (protocol != 17) return null

                val destPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or
                    (packet[ihl + 3].toInt() and 0xFF)
                if (destPort != 53) return null

                val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or
                    (packet[ihl + 5].toInt() and 0xFF)
                if (udpLen <= 8) return null
                val payloadLen = (udpLen - 8).coerceAtMost(length - ihl - 8)
                if (payloadLen <= 0) return null

                ParsedDnsQuery(
                    ipVersion = 4,
                    ipHeaderLen = ihl,
                    sourceAddress = packet.copyOfRange(12, 16),
                    destAddress = packet.copyOfRange(16, 20),
                    sourcePortBytes = packet.copyOfRange(ihl, ihl + 2),
                    destPortBytes = packet.copyOfRange(ihl + 2, ihl + 4),
                    identificationBytes = packet.copyOfRange(4, 6),
                    dnsPayload = packet.copyOfRange(ihl + 8, ihl + 8 + payloadLen)
                )
            }
            6 -> {
                if (length < 48) return null
                val nextHeader = packet[6].toInt() and 0xFF
                if (nextHeader != 17) return null
                val ihl = 40
                val destPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or
                    (packet[ihl + 3].toInt() and 0xFF)
                if (destPort != 53) return null

                val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or
                    (packet[ihl + 5].toInt() and 0xFF)
                if (udpLen <= 8) return null
                val payloadLen = (udpLen - 8).coerceAtMost(length - ihl - 8)
                if (payloadLen <= 0) return null

                ParsedDnsQuery(
                    ipVersion = 6,
                    ipHeaderLen = 40,
                    sourceAddress = packet.copyOfRange(8, 24),
                    destAddress = packet.copyOfRange(24, 40),
                    sourcePortBytes = packet.copyOfRange(ihl, ihl + 2),
                    destPortBytes = packet.copyOfRange(ihl + 2, ihl + 4),
                    identificationBytes = byteArrayOf(0, 0),
                    dnsPayload = packet.copyOfRange(ihl + 8, ihl + 8 + payloadLen)
                )
            }
            else -> null
        }
    }

    fun buildUdpDnsResponse(query: ParsedDnsQuery, dnsResponse: ByteArray, dnsRespLen: Int): ByteArray? {
        if (dnsRespLen <= 0 || dnsRespLen > dnsResponse.size) return null
        val udpLen = 8 + dnsRespLen

        return if (query.ipVersion == 4) {
            val totalIpLen = 20 + udpLen
            val outPacket = ByteArray(totalIpLen)
            outPacket[0] = 0x45.toByte()
            outPacket[1] = 0x00
            outPacket[2] = ((totalIpLen shr 8) and 0xFF).toByte()
            outPacket[3] = (totalIpLen and 0xFF).toByte()
            outPacket[4] = query.identificationBytes.getOrElse(0) { 0 }
            outPacket[5] = query.identificationBytes.getOrElse(1) { 0 }
            outPacket[6] = 0x40
            outPacket[7] = 0x00
            outPacket[8] = 64
            outPacket[9] = 17
            // Swap src/dst IPv4 addresses
            System.arraycopy(query.destAddress, 0, outPacket, 12, 4)
            System.arraycopy(query.sourceAddress, 0, outPacket, 16, 4)

            val ipChecksum = computeIpChecksum(outPacket, 20)
            outPacket[10] = ((ipChecksum shr 8) and 0xFF).toByte()
            outPacket[11] = (ipChecksum and 0xFF).toByte()

            // UDP header with swapped ports
            outPacket[20] = query.destPortBytes[0]
            outPacket[21] = query.destPortBytes[1]
            outPacket[22] = query.sourcePortBytes[0]
            outPacket[23] = query.sourcePortBytes[1]
            outPacket[24] = ((udpLen shr 8) and 0xFF).toByte()
            outPacket[25] = (udpLen and 0xFF).toByte()
            outPacket[26] = 0x00
            outPacket[27] = 0x00
            System.arraycopy(dnsResponse, 0, outPacket, 28, dnsRespLen)

            val udpChecksum = computeUdpChecksumV4(outPacket, 20, udpLen)
            outPacket[26] = ((udpChecksum shr 8) and 0xFF).toByte()
            outPacket[27] = (udpChecksum and 0xFF).toByte()
            outPacket
        } else if (query.ipVersion == 6) {
            val totalLen = 40 + udpLen
            val outPacket = ByteArray(totalLen)
            outPacket[0] = 0x60.toByte()
            outPacket[1] = 0x00
            outPacket[2] = 0x00
            outPacket[3] = 0x00
            outPacket[4] = ((udpLen shr 8) and 0xFF).toByte()
            outPacket[5] = (udpLen and 0xFF).toByte()
            outPacket[6] = 17 // UDP next header
            outPacket[7] = 64 // Hop limit
            // Swap src/dst IPv6 addresses
            System.arraycopy(query.destAddress, 0, outPacket, 8, 16)
            System.arraycopy(query.sourceAddress, 0, outPacket, 24, 16)

            // UDP header
            outPacket[40] = query.destPortBytes[0]
            outPacket[41] = query.destPortBytes[1]
            outPacket[42] = query.sourcePortBytes[0]
            outPacket[43] = query.sourcePortBytes[1]
            outPacket[44] = ((udpLen shr 8) and 0xFF).toByte()
            outPacket[45] = (udpLen and 0xFF).toByte()
            outPacket[46] = 0x00
            outPacket[47] = 0x00
            System.arraycopy(dnsResponse, 0, outPacket, 48, dnsRespLen)

            val udpChecksum = computeUdpChecksumV6(outPacket, 40, udpLen)
            outPacket[46] = ((udpChecksum shr 8) and 0xFF).toByte()
            outPacket[47] = (udpChecksum and 0xFF).toByte()
            outPacket
        } else null
    }

    fun computeIpChecksum(header: ByteArray, length: Int): Int {
        var sum = 0
        var i = 0
        while (i < length) {
            if (i != 10) {
                val word = ((header[i].toInt() and 0xFF) shl 8) or (header[i + 1].toInt() and 0xFF)
                sum += word
            }
            i += 2
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return sum.inv() and 0xFFFF
    }

    fun computeUdpChecksumV4(packet: ByteArray, ipHeaderLen: Int, udpLen: Int): Int {
        val buf = ByteBuffer.allocate(12 + udpLen + (udpLen % 2))
        buf.put(packet, 12, 8) // src + dst IPv4
        buf.put(0.toByte())
        buf.put(17.toByte())
        buf.putShort(udpLen.toShort())
        buf.put(packet, ipHeaderLen, udpLen)
        if (udpLen % 2 != 0) buf.put(0.toByte())
        buf.flip()
        return onesComplementChecksum(buf)
    }

    fun computeUdpChecksumV6(packet: ByteArray, ipHeaderLen: Int, udpLen: Int): Int {
        val buf = ByteBuffer.allocate(40 + udpLen + (udpLen % 2))
        buf.put(packet, 8, 32) // src + dst IPv6
        buf.putInt(udpLen)
        buf.put(0.toByte())
        buf.put(0.toByte())
        buf.put(0.toByte())
        buf.put(17.toByte())
        buf.put(packet, ipHeaderLen, udpLen)
        if (udpLen % 2 != 0) buf.put(0.toByte())
        buf.flip()
        return onesComplementChecksum(buf)
    }

    private fun onesComplementChecksum(buf: ByteBuffer): Int {
        var sum = 0
        while (buf.remaining() >= 2) {
            sum += buf.short.toInt() and 0xFFFF
        }
        while ((sum ushr 16) != 0) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        val res = sum.inv() and 0xFFFF
        return if (res == 0) 0xFFFF else res
    }
}

/**
 * User-space TUN packet reader & protected DNS/DoH/DoT bridge.
 * Handles IPv4 and IPv6 UDP/53 DNS datagrams using VpnService.protect() across DoH (RFC 8484),
 * DoT (RFC 7858), and UDP/53 with ordered fallback.
 *
 * SECURITY INVARIANT: Never skips failed VpnService.protect(); any false return immediately triggers
 * [onSocketProtectionFailure] and terminates processing without unprotected retries.
 * NOTE: Does NOT implement full arbitrary TCP/UDP NAT (tun2socks); non-DNS packets are counted in [unforwardedPackets].
 */
class TunPacketProcessor(
    private val vpnService: VpnService,
    private val tunFd: ParcelFileDescriptor,
    private val primaryDns: String,
    private val secondaryDns: String = "",
    private val dnsMode: com.example.data.model.DnsMode = com.example.data.model.DnsMode.STANDARD_DNS,
    private val dohUrl: String = "",
    private val dnsFallbackChainEnabled: Boolean = true,
    private val connectTimeoutMs: Int = 5000,
    private val readTimeoutMs: Int = 5000,
    private val onSocketProtectionFailure: (String) -> Unit = {},
    private val onBytesTransferred: (downDelta: Long, upDelta: Long) -> Unit = { _, _ -> }
) {
    private var loopJob: Job? = null
    private val activeSockets = Collections.synchronizedSet(mutableSetOf<DatagramSocket>())
    private val activeTcpSockets = Collections.synchronizedSet(mutableSetOf<java.net.Socket>())
    private var inputStream: FileInputStream? = null
    private var outputStream: FileOutputStream? = null

    val totalUp = AtomicLong(0)
    val totalDown = AtomicLong(0)
    val forwardedDnsQueries = AtomicLong(0)
    val unforwardedPackets = AtomicLong(0)
    val lastActiveResolverLabel = java.util.concurrent.atomic.AtomicReference("")

    fun start(scope: CoroutineScope) {
        loopJob?.cancel()
        loopJob = scope.launch(Dispatchers.IO) {
            val input = FileInputStream(tunFd.fileDescriptor).also { inputStream = it }
            val output = FileOutputStream(tunFd.fileDescriptor).also { outputStream = it }
            val packet = ByteArray(32767)
            val dnsChain = DnsCircumventionResolver.buildResolutionChain(
                primaryDnsIp = primaryDns,
                secondaryDnsIp = secondaryDns,
                preferredMode = dnsMode,
                dohUrl = dohUrl,
                fallbackChainEnabled = dnsFallbackChainEnabled
            )

            while (isActive) {
                val length = try {
                    input.read(packet)
                } catch (_: Exception) {
                    break
                }
                if (length <= 0) {
                    Thread.sleep(10)
                    continue
                }
                totalUp.addAndGet(length.toLong())
                onBytesTransferred(0L, length.toLong())

                val parsed = TunDnsPacketCodec.parseUdpDnsQuery(packet, length)
                if (parsed != null) {
                    launch(Dispatchers.IO) {
                        forwardDnsQuery(parsed, dnsChain, output)
                    }
                } else {
                    unforwardedPackets.incrementAndGet()
                }
            }
        }
    }

    private fun forwardDnsQuery(
        query: ParsedDnsQuery,
        dnsChain: List<DnsResolverEndpoint>,
        tunOut: FileOutputStream
    ) {
        try {
            val result = DnsCircumventionResolver.resolveWireQuery(
                dnsPayload = query.dnsPayload,
                chain = dnsChain,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                socketProtector = { tcpSock ->
                    activeTcpSockets.add(tcpSock)
                    vpnService.protect(tcpSock)
                },
                datagramProtector = { udpSock ->
                    activeSockets.add(udpSock)
                    vpnService.protect(udpSock)
                }
            )
            lastActiveResolverLabel.set(result.resolvedEndpoint.label)
            val outPacket = TunDnsPacketCodec.buildUdpDnsResponse(
                query,
                result.rawResponse,
                result.rawResponse.size
            ) ?: return
            synchronized(tunOut) {
                tunOut.write(outPacket)
            }
            forwardedDnsQueries.incrementAndGet()
            totalDown.addAndGet(outPacket.size.toLong())
            onBytesTransferred(outPacket.size.toLong(), 0L)
        } catch (e: com.example.data.model.SocketProtectionException) {
            stop()
            onSocketProtectionFailure(e.localizedMessage ?: "VpnService.protect() returned false")
        } catch (_: Exception) {
            // Resolver chain exhausted safely without unprotected fallback
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        synchronized(activeSockets) {
            activeSockets.forEach { runCatching { it.close() } }
            activeSockets.clear()
        }
        synchronized(activeTcpSockets) {
            activeTcpSockets.forEach { runCatching { it.close() } }
            activeTcpSockets.clear()
        }
        runCatching { inputStream?.close() }
        runCatching { outputStream?.close() }
        inputStream = null
        outputStream = null
    }
}
