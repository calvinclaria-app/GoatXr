package com.example

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ProtocolType
import com.example.data.remote.GoatIpIntelligence
import com.example.data.remote.ProxyTester
import com.example.i18n.trStrings
import com.example.mesh.GoatGamingMesh
import com.example.mesh.MeshMetricsCalculator
import com.example.mesh.MeshRoomLifecycleStage
import com.example.mesh.MeshTransportType
import com.example.util.AppVersionInfo
import com.example.vpn.Socks5UdpAssociateClient
import com.example.vpn.UdpFragmentationUnsupportedException
import com.example.vpn.VpnNotificationBuilder
import com.example.vpn.VpnNotificationSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class GoatXrV28Tests {

    // --- 1. SOCKS5 UDP ASSOCIATE (RFC 1928) & Transport Matrix ---

    @Test
    fun socks5UdpHeader_roundTripsIpv4DomainAndIpv6() {
        val payload = "GOATXR_MC_19132".toByteArray(StandardCharsets.US_ASCII)

        val v4Bytes = Socks5UdpAssociateClient.encodeUdpHeader("198.51.100.10", 19132, payload)
        val v4 = Socks5UdpAssociateClient.decodeUdpHeader(v4Bytes)
        assertEquals(0, v4.frag)
        assertEquals("198.51.100.10", v4.destHost)
        assertEquals(19132, v4.destPort)
        assertArrayEquals(payload, v4.payload)

        val domBytes = Socks5UdpAssociateClient.encodeUdpHeader("mc.example.org", 25565, payload)
        val dom = Socks5UdpAssociateClient.decodeUdpHeader(domBytes)
        assertEquals("mc.example.org", dom.destHost)
        assertEquals(25565, dom.destPort)
        assertArrayEquals(payload, dom.payload)

        val v6Bytes = Socks5UdpAssociateClient.encodeUdpHeader("2001:db8::42", 19132, payload)
        val v6 = Socks5UdpAssociateClient.decodeUdpHeader(v6Bytes)
        assertEquals(19132, v6.destPort)
        assertTrue(v6.destHost.startsWith("2001:db8:"))
        assertArrayEquals(payload, v6.payload)
    }

    @Test(expected = UdpFragmentationUnsupportedException::class)
    fun socks5UdpHeader_rejectsNonZeroFragField() {
        val payload = "frag".toByteArray(StandardCharsets.US_ASCII)
        val packet = Socks5UdpAssociateClient.encodeUdpHeader("198.51.100.1", 19132, payload)
        packet[2] = 0x01 // Non-zero FRAG must throw honestly
        Socks5UdpAssociateClient.decodeUdpHeader(packet)
    }

    @Test
    fun socks5UdpAssociate_realLoopbackEchoAndCoupledClose() {
        val echoServer = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val relayUdp = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val tcpServer = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val running = AtomicBoolean(true)
        val ready = CountDownLatch(1)

        val echoThread = thread(isDaemon = true) {
            val buf = ByteArray(1024)
            while (running.get() && !echoServer.isClosed) {
                runCatching {
                    val pkt = DatagramPacket(buf, buf.size)
                    echoServer.receive(pkt)
                    echoServer.send(DatagramPacket(pkt.data, pkt.length, pkt.address, pkt.port))
                }
            }
        }

        val relayThread = thread(isDaemon = true) {
            val buf = ByteArray(2048)
            while (running.get() && !relayUdp.isClosed) {
                runCatching {
                    val pkt = DatagramPacket(buf, buf.size)
                    relayUdp.receive(pkt)
                    val decoded = Socks5UdpAssociateClient.decodeUdpHeader(pkt.data, pkt.length)
                    // Forward payload to target echo server and bounce back wrapped
                    val fwd = DatagramSocket()
                    fwd.use { f ->
                        f.soTimeout = 2000
                        f.send(DatagramPacket(decoded.payload, decoded.payload.size, InetAddress.getByName(decoded.destHost), decoded.destPort))
                        val respBuf = ByteArray(1024)
                        val respPkt = DatagramPacket(respBuf, respBuf.size)
                        f.receive(respPkt)
                        val wrapped = Socks5UdpAssociateClient.encodeUdpHeader(
                            decoded.destHost,
                            decoded.destPort,
                            respPkt.data.copyOf(respPkt.length)
                        )
                        relayUdp.send(DatagramPacket(wrapped, wrapped.size, pkt.address, pkt.port))
                    }
                }
            }
        }

        val ctrlThread = thread(isDaemon = true) {
            ready.countDown()
            runCatching {
                tcpServer.accept().use { client ->
                    val inp = client.getInputStream()
                    val out = client.getOutputStream()
                    // Greeting: VER=5, NMETHODS=1, METHOD=0
                    val greet = ByteArray(3)
                    inp.read(greet)
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()
                    // Request: UDP ASSOCIATE
                    val req = ByteArray(10)
                    inp.read(req)
                    assertEquals(0x03, req[1].toInt()) // CMD=UDP ASSOCIATE
                    val rp = relayUdp.localPort
                    // Reply with wildcard 0.0.0.0 so client resolves proxyHost (127.0.0.1)
                    out.write(
                        byteArrayOf(
                            0x05, 0x00, 0x00, 0x01,
                            0x00, 0x00, 0x00, 0x00,
                            ((rp shr 8) and 0xFF).toByte(),
                            (rp and 0xFF).toByte()
                        )
                    )
                    out.flush()
                    // Keep alive until client closes TCP control socket
                    while (inp.read() != -1) {
                        // wait
                    }
                }
            }
        }

        try {
            assertTrue(ready.await(3, TimeUnit.SECONDS))
            val res = Socks5UdpAssociateClient.probeUdpAssociateAndEcho(
                proxyHost = "127.0.0.1",
                proxyPort = tcpServer.localPort,
                echoTargetHost = "127.0.0.1",
                echoTargetPort = echoServer.localPort,
                echoPayload = "BEDROCK_PING_V28".toByteArray(StandardCharsets.US_ASCII)
            )
            assertTrue(res.detailTr, res.success)
            assertTrue(res.echoVerified)
            assertEquals(relayUdp.localPort, res.relayPort)
            assertNotNull(res.rttMs)
        } finally {
            running.set(false)
            runCatching { tcpServer.close() }
            runCatching { relayUdp.close() }
            runCatching { echoServer.close() }
            ctrlThread.join(1000)
            relayThread.join(1000)
            echoThread.join(1000)
        }
    }

    @Test
    fun proxyTester_httpHttpsSocks4NeverClaimUdpSupport() = runBlocking {
        listOf("HTTP", "HTTPS", "SOCKS4").forEach { proto ->
            val profile = ProxyProfileEntity(
                id = "test_$proto",
                name = "Test $proto",
                protocol = proto,
                host = "127.0.0.1",
                port = 8080,
                countryCode = "DE",
                countryName = "Germany",
                city = "Frankfurt"
            )
            val result = ProxyTester.probeUdpTransport(profile)
            assertFalse("$proto must never claim UDP", result.success)
            assertFalse("$proto must never claim echoVerified", result.echoVerified)
            assertEquals("UDP_NOT_SUPPORTED_BY_PROTOCOL", result.errorCode)
        }
        assertFalse(Socks5UdpAssociateClient.transportCapabilityFor(ProtocolType.HTTP).supportsUdp)
        assertFalse(Socks5UdpAssociateClient.transportCapabilityFor(ProtocolType.HTTPS).supportsUdp)
        assertFalse(Socks5UdpAssociateClient.transportCapabilityFor(ProtocolType.SOCKS4).supportsUdp)
        assertFalse(Socks5UdpAssociateClient.transportCapabilityFor(ProtocolType.SOCKS5).supportsUdp)
    }

    // --- 2. GOAT IP Intelligence ---

    @Test
    fun goatIpIntelligence_parsesPlainAndCloudflareTraceAndRejectsGarbage() {
        assertEquals("203.0.114.9", GoatIpIntelligence.parsePlainIp("  203.0.114.9\n"))
        assertNull(GoatIpIntelligence.parsePlainIp("<html><body>403 Forbidden</body></html>"))
        assertNull(GoatIpIntelligence.parsePlainIp(""))
        assertNull(GoatIpIntelligence.parsePlainIp("192.168.1.1"))
        assertNull(GoatIpIntelligence.parsePlainIp("10.0.0.1"))
        assertNull(GoatIpIntelligence.parsePlainIp("127.0.0.1"))

        val cfTrace = """
            fl=123f45
            h=www.cloudflare.com
            ip=198.51.101.77
            loc=DE
            tls=TLSv1.3
        """.trimIndent()
        assertEquals("198.51.101.77", GoatIpIntelligence.parseCloudflareTraceIp(cfTrace))
        assertEquals("DE", GoatIpIntelligence.parseCloudflareTraceCountry(cfTrace))
        assertEquals("", GoatIpIntelligence.sanitizeIso2("UN"))
        assertEquals("", GoatIpIntelligence.sanitizeIso2("XX"))
    }

    @Test
    fun goatIpIntelligence_rejectsNonPublicRanges() {
        val rejected = listOf(
            "10.0.0.5", "172.16.0.1", "172.31.255.254", "192.168.100.1",
            "127.0.0.1", "169.254.1.2", "100.64.0.1", "0.0.0.0",
            "224.0.0.1", "192.0.2.1", "198.51.100.1", "203.0.113.1",
            "::1", "fe80::1", "fc00::1", "fd12::1", "2001:db8::1"
        )
        rejected.forEach { ip ->
            assertFalse("Expected $ip to be rejected as non-public", GoatIpIntelligence.isPublicRoutableIp(ip))
        }
        assertTrue(GoatIpIntelligence.isPublicRoutableIp("1.1.1.1"))
        assertTrue(GoatIpIntelligence.isPublicRoutableIp("2606:4700:4700::1111"))
    }

    @Test
    fun goatIpIntelligence_separatesDualStackAndDetectsConflicts() {
        val agreedDual = listOf(
            GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "https://checkip.amazonaws.com/", rawIp = "198.51.101.10", success = true),
            GoatIpIntelligence.ProviderProbeResult("ipify", "IPify", "https://api.ipify.org", rawIp = "198.51.101.10", success = true),
            GoatIpIntelligence.ProviderProbeResult("cloudflare_trace", "Cloudflare", "https://www.cloudflare.com/cdn-cgi/trace", rawIp = "2606:4700:4700::1111", countryIso2 = "DE", success = true)
        )
        val ok = GoatIpIntelligence.evaluateProviders(agreedDual, expectedTunnelActive = true, tunnelDataPlaneReady = true)
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.VERIFIED, ok.status)
        assertEquals(GoatIpIntelligence.ProviderAgreement.AGREED, ok.agreement)
        assertEquals("198.51.101.10", ok.ipv4)
        assertEquals("2606:4700:4700::1111", ok.ipv6)
        assertEquals("DE", ok.countryIso2)

        val conflict = listOf(
            GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "u1", rawIp = "198.51.101.10", success = true),
            GoatIpIntelligence.ProviderProbeResult("ipify", "IPify", "u2", rawIp = "198.51.101.99", success = true)
        )
        val mismatch = GoatIpIntelligence.evaluateProviders(conflict, expectedTunnelActive = true)
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.MISMATCH, mismatch.status)
        assertEquals(GoatIpIntelligence.ProviderAgreement.DISAGREED, mismatch.agreement)

        val single = listOf(
            GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "u1", rawIp = "198.51.101.10", success = true)
        )
        val partial = GoatIpIntelligence.evaluateProviders(single, expectedTunnelActive = false)
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.PARTIAL, partial.status)
        assertEquals(GoatIpIntelligence.ProviderAgreement.INSUFFICIENT, partial.agreement)
    }

    // --- 3. Minecraft / Goat Gaming Mesh ---

    @Test
    fun gamingMesh_failedTcpProbeMarksUnverifiedNeverRelayedOr100Loss() = runBlocking {
        val unusedPort = ServerSocket(0).use { it.localPort }
        GoatGamingMesh.createRoom("Test Oda", GoatGamingMesh.builtInGameProfiles.first { it.id == "minecraft_bedrock" })
        val code = GoatGamingMesh.state.value.inviteCode
        val added = GoatGamingMesh.addPendingPeer("Oyuncu1", code, endpointHost = "127.0.0.1", endpointPort = unusedPort).getOrThrow()
        assertEquals(19132, GoatGamingMesh.state.value.selectedGame.defaultPort)

        GoatGamingMesh.probePeerReachability(added.peerId, timeoutMs = 800)
        val peer = GoatGamingMesh.state.value.peers.first { it.peerId == added.peerId }
        assertEquals(MeshTransportType.UNVERIFIED, peer.transportType)
        assertNull(peer.measuredRttMs)
        assertNull(peer.packetLossPct)
        assertEquals("TCP", peer.probeProtocolLabel)
        GoatGamingMesh.disconnectRoom()
    }

    @Test
    fun gamingMesh_udpEchoProbeMeasuresRealRttJitterAndLoss() = runBlocking {
        val server = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val active = AtomicBoolean(true)
        val echoThread = thread(isDaemon = true) {
            val buf = ByteArray(128)
            while (active.get() && !server.isClosed) {
                runCatching {
                    val pkt = DatagramPacket(buf, buf.size)
                    server.receive(pkt)
                    server.send(DatagramPacket(pkt.data, pkt.length, pkt.address, pkt.port))
                }
            }
        }
        try {
            GoatGamingMesh.createRoom("Bedrock Oda")
            val code = GoatGamingMesh.state.value.inviteCode
            val peer = GoatGamingMesh.addPendingPeer("Steve", code, endpointHost = "127.0.0.1", endpointPort = server.localPort).getOrThrow()
            GoatGamingMesh.approvePeer(peer.peerId)
            assertEquals(MeshRoomLifecycleStage.READY, GoatGamingMesh.state.value.lifecycleStage)

            GoatGamingMesh.probePeerUdpEcho(peer.peerId, timeoutMs = 1000, probeCount = 3)
            val measured = GoatGamingMesh.state.value.peers.first { it.peerId == peer.peerId }
            assertEquals(MeshTransportType.DIRECT, measured.transportType)
            assertEquals("UDP", measured.probeProtocolLabel)
            assertNotNull(measured.measuredRttMs)
            assertNotNull(measured.jitterMs)
            assertEquals(0, measured.packetLossPct)

            GoatGamingMesh.recordPeerTrafficSample(peer.peerId, downBytesDelta = 2000L, upBytesDelta = 1000L, elapsedMs = 1000L)
            val withRates = GoatGamingMesh.state.value.peers.first { it.peerId == peer.peerId }
            assertEquals(16.0, withRates.downloadKbps ?: 0.0, 0.01)
            assertEquals(8.0, withRates.uploadKbps ?: 0.0, 0.01)
        } finally {
            active.set(false)
            runCatching { server.close() }
            echoThread.join(1000)
            GoatGamingMesh.disconnectRoom()
        }
    }

    @Test
    fun meshMetricsCalculator_formatsUnmeasuredHonestly() {
        assertEquals("—", MeshMetricsCalculator.formatMs(null))
        assertEquals("N/A", MeshMetricsCalculator.formatPct(null))
        assertEquals("—", MeshMetricsCalculator.formatRate(null, null))
        assertEquals(10, MeshMetricsCalculator.computeJitterMs(listOf(20, 30, 20)))
        assertEquals(25, MeshMetricsCalculator.computePacketLossPct(4, 3))
        assertNull(MeshMetricsCalculator.computePacketLossPct(0, 0))
    }

    // --- 4. Privacy-Minimal VPN Notification & Versioning ---

    @Test
    fun vpnNotification_isPrivateMinimalWithSingleDisconnectAction() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val strings = trStrings()
        val notification = VpnNotificationBuilder.build(
            context = ctx,
            snapshot = VpnNotificationSnapshot(
                title = "GOATXR VPN",
                stateLabel = "Connected",
                countryCode = "DE",
                countryName = "Germany",
                cityName = "Frankfurt",
                exitIp = "198.51.101.55",
                protocolLabel = "SOCKS5",
                downloadBytesPerSec = 5_000_000L,
                latencyMs = 42,
                isConnected = true
            ),
            strings = strings,
            disconnectAction = "com.example.vpn.DISCONNECT"
        )
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, notification.visibility)
        assertNotNull(notification.publicVersion)
        assertEquals(1, notification.actions?.size ?: 0)
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        assertEquals("GOATXR VPN • DE", title)
        assertEquals("DE", text)
        assertTrue(bigText.isEmpty())
        assertFalse(title.contains("198.51.101.55"))
        assertFalse(title.contains("Frankfurt"))
        assertFalse(title.contains("Germany"))
        assertFalse(title.contains("SOCKS5"))
        assertFalse(text.contains("42"))
        assertFalse(text.contains("Mbps"))
    }

    @Test
    fun appVersionInfo_matchesV28BuildConfig() {
        assertEquals("98.0", AppVersionInfo.versionName)
        assertEquals(98, AppVersionInfo.versionCode)
        assertEquals("GoatXR Vanilla", AppVersionInfo.headerBrandLabel())
    }
}
