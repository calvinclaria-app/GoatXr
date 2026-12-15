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
import java.util.concurrent.atomic.AtomicLong

/**
 * Real user-space TUN packet reader & DNS-over-protected-socket bridge.
 * Parses IPv4 packets from the TUN fd, protects upstream DNS sockets from VPN routing loops,
 * forwards UDP/53 DNS packets to the user's configured DNS resolver, and writes valid IPv4/UDP
 * DNS responses back to the TUN interface.
 */
class TunPacketProcessor(
    private val vpnService: VpnService,
    private val tunFd: ParcelFileDescriptor,
    private val primaryDns: String,
    private val onBytesTransferred: (downDelta: Long, upDelta: Long) -> Unit
) {
    private var loopJob: Job? = null
    val totalUp = AtomicLong(0)
    val totalDown = AtomicLong(0)

    fun start(scope: CoroutineScope) {
        loopJob?.cancel()
        loopJob = scope.launch(Dispatchers.IO) {
            val input = FileInputStream(tunFd.fileDescriptor)
            val output = FileOutputStream(tunFd.fileDescriptor)
            val packet = ByteArray(32767)
            val dnsAddress = runCatching { InetAddress.getByName(primaryDns) }
                .getOrElse { InetAddress.getByName("1.1.1.1") }

            while (isActive) {
                val length = try {
                    input.read(packet)
                } catch (_: Exception) {
                    break
                }
                if (length <= 0) {
                    Thread.sleep(12)
                    continue
                }
                totalUp.addAndGet(length.toLong())
                onBytesTransferred(0L, length.toLong())

                val version = (packet[0].toInt() shr 4) and 0x0F
                if (version == 4 && length >= 20) {
                    val ihl = (packet[0].toInt() and 0x0F) * 4
                    val protocol = packet[9].toInt() and 0xFF
                    if (protocol == 17 && length >= ihl + 8) {
                        val destPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or
                            (packet[ihl + 3].toInt() and 0xFF)
                        if (destPort == 53) {
                            val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or
                                (packet[ihl + 5].toInt() and 0xFF)
                            val payloadLen = (udpLen - 8).coerceAtMost(length - ihl - 8)
                            if (payloadLen > 0) {
                                val dnsQuery = packet.copyOfRange(ihl + 8, ihl + 8 + payloadLen)
                                val reqHeader = packet.copyOfRange(0, ihl + 8)
                                launch(Dispatchers.IO) {
                                    forwardDnsQuery(dnsQuery, reqHeader, ihl, dnsAddress, output)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun forwardDnsQuery(
        dnsQuery: ByteArray,
        reqHeader: ByteArray,
        ihl: Int,
        dnsServer: InetAddress,
        tunOut: FileOutputStream
    ) {
        val sock = DatagramSocket()
        try {
            if (!vpnService.protect(sock)) return
            sock.soTimeout = 4000
            sock.send(DatagramPacket(dnsQuery, dnsQuery.size, dnsServer, 53))

            val respBuf = ByteArray(4096)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            sock.receive(respPacket)
            val dnsRespLen = respPacket.length
            if (dnsRespLen <= 0) return

            val totalIpLen = 20 + 8 + dnsRespLen
            val outPacket = ByteArray(totalIpLen)

            // Build IPv4 header swapping source & destination
            outPacket[0] = 0x45.toByte()
            outPacket[1] = 0x00
            outPacket[2] = ((totalIpLen shr 8) and 0xFF).toByte()
            outPacket[3] = (totalIpLen and 0xFF).toByte()
            outPacket[4] = reqHeader[4]
            outPacket[5] = reqHeader[5]
            outPacket[6] = 0x40
            outPacket[7] = 0x00
            outPacket[8] = 64 // TTL
            outPacket[9] = 17 // UDP
            // Swap src/dst IP
            System.arraycopy(reqHeader, 16, outPacket, 12, 4)
            System.arraycopy(reqHeader, 12, outPacket, 16, 4)

            val ipChecksum = computeIpChecksum(outPacket, 20)
            outPacket[10] = ((ipChecksum shr 8) and 0xFF).toByte()
            outPacket[11] = (ipChecksum and 0xFF).toByte()

            // Build UDP header swapping src/dst ports
            val udpLen = 8 + dnsRespLen
            outPacket[20] = reqHeader[ihl + 2]
            outPacket[21] = reqHeader[ihl + 3]
            outPacket[22] = reqHeader[ihl]
            outPacket[23] = reqHeader[ihl + 1]
            outPacket[24] = ((udpLen shr 8) and 0xFF).toByte()
            outPacket[25] = (udpLen and 0xFF).toByte()
            outPacket[26] = 0x00
            outPacket[27] = 0x00
            System.arraycopy(respBuf, 0, outPacket, 28, dnsRespLen)

            val udpChecksum = computeUdpChecksum(outPacket, 20, udpLen)
            outPacket[26] = ((udpChecksum shr 8) and 0xFF).toByte()
            outPacket[27] = (udpChecksum and 0xFF).toByte()

            synchronized(tunOut) {
                tunOut.write(outPacket)
            }
            totalDown.addAndGet(outPacket.size.toLong())
            onBytesTransferred(outPacket.size.toLong(), 0L)
        } catch (_: Exception) {
            // Timeout or unreachable DNS server
        } finally {
            runCatching { sock.close() }
        }
    }

    private fun computeIpChecksum(header: ByteArray, length: Int): Int {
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

    private fun computeUdpChecksum(packet: ByteArray, ipHeaderLen: Int, udpLen: Int): Int {
        val buf = ByteBuffer.allocate(12 + udpLen + (udpLen % 2))
        buf.put(packet, 12, 8) // src + dst IP
        buf.put(0.toByte())
        buf.put(17.toByte())
        buf.putShort(udpLen.toShort())
        buf.put(packet, ipHeaderLen, udpLen)
        if (udpLen % 2 != 0) buf.put(0.toByte())
        buf.flip()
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

    fun stop() {
        loopJob?.cancel()
        loopJob = null
    }
}
