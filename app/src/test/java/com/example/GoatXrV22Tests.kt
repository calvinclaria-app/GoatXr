package com.example

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ProtocolType
import com.example.mesh.LanBridgeConnectionMode
import com.example.mesh.LanPortServerManager
import com.example.mesh.LanTransportMode
import com.example.mesh.SupportedGameEdition
import com.example.vpn.LocalSocksHttpBridge
import com.example.vpn.NativeCoreManager
import com.example.vpn.NativeCoreStatus
import com.example.vpn.ProxyUriParserV22
import com.example.vpn.V22AdapterRegistry
import com.example.vpn.V22ErrorCode
import com.example.vpn.VpnNotificationBuilder
import com.example.vpn.VpnNotificationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV22Tests {

    @Test
    fun v22ErrorCodes_coverAllRequiredCategoriesAndMapAccurately() {
        val required = setOf(
            "CORE_NOT_FOUND",
            "TUN_ENGINE_START_FAILED",
            "DNS_RESOLUTION_FAILED",
            "PROXY_AUTH_FAILED",
            "PROXY_HANDSHAKE_FAILED",
            "ENDPOINT_UNREACHABLE",
            "TLS_CERTIFICATE_INVALID",
            "ROUTE_INSTALL_FAILED",
            "EXIT_IP_VERIFICATION_FAILED"
        )
        assertEquals(required, V22ErrorCode.entries.map { it.name }.toSet())
        assertEquals(
            V22ErrorCode.PROXY_AUTH_FAILED,
            V22ErrorCode.fromCategory(ConnectionErrorCategory.AUTHENTICATION_FAILURE)
        )
        assertEquals(
            V22ErrorCode.TLS_CERTIFICATE_INVALID,
            V22ErrorCode.fromCategory(ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE)
        )
        assertEquals(
            V22ErrorCode.CORE_NOT_FOUND,
            V22ErrorCode.fromCategory(ConnectionErrorCategory.UNSUPPORTED_PROTOCOL)
        )
    }

    @Test
    fun adapterRegistry_andNativeCoreManager_selectSocksBridgeHonestyOnApi29Plus() {
        val adapters = V22AdapterRegistry.listAdapters(sdkInt = 34, wireGuardReadyOverride = true)
        val socksAdapter = adapters.first { it.id == "adapter_socks_bridge" }
        assertTrue(socksAdapter.isAvailableInBuild)
        assertTrue(socksAdapter.supportsTcp)
        assertFalse(socksAdapter.supportsUdp) // Honest: raw UDP requires libbox/tun2socks

        val cores = NativeCoreManager.registry(
            sdkInt = 34,
            deviceAbis = listOf("arm64-v8a"),
            wireGuardReadyOverride = true,
            singBoxReadyOverride = false,
            openVpnReadyOverride = false
        )
        val socksSelection = NativeCoreManager.selectBestEngine(ProtocolType.SOCKS5, cores)
        assertTrue(socksSelection.isReadyForTunnel)
        assertTrue(socksSelection.isScopedProxyFallback)
        assertEquals(NativeCoreStatus.CORE_READY, socksSelection.selectedCore?.status)
    }

    @Test
    fun uriParser_redactsSecretsAndParsesSupportedConfigs() {
        val parsed = ProxyUriParserV22.parseUri("socks5://user123:supersecret@47.245.165.201:1080")
        assertTrue(parsed.isSuccess)
        val summary = parsed.getOrThrow()
        assertEquals("SOCKS5", summary.protocolLabel)
        assertEquals("47.245.165.201", summary.host)
        assertEquals(1080, summary.port)
        assertTrue(summary.hasAuth)
        assertTrue(summary.isSupportedByLocalBridge)
        assertFalse(summary.sanitizedSummary.contains("supersecret"))

        val vless = ProxyUriParserV22.parseUri("vless://uuid@example.com:443?security=tls")
        assertTrue(vless.isSuccess)
        assertFalse(vless.getOrThrow().isSupportedByLocalBridge)

        assertTrue(ProxyUriParserV22.isWireGuardConf("[Interface]\nPrivateKey = abc\n[Peer]\nPublicKey = xyz"))
        assertTrue(ProxyUriParserV22.isOpenVpnProfile("client\nproto udp\nremote vpn.example.com 1194"))
    }

    @Test
    fun localSocksBridge_parsesConnectAuthoritySafely() {
        assertEquals("example.com" to 443, LocalSocksHttpBridge.parseConnectAuthority("example.com:443"))
        assertEquals("2001:db8::1" to 8443, LocalSocksHttpBridge.parseConnectAuthority("[2001:db8::1]:8443"))
        assertNull(LocalSocksHttpBridge.parseConnectAuthority("invalid-authority"))
        assertNull(LocalSocksHttpBridge.parseConnectAuthority("example.com:99999"))
    }

    @Test
    fun vpnNotificationBuilder_neverDisplaysUnAsCountryAndFormatsMbps() {
        val unknownHeader = VpnNotificationBuilder.formatCountryHeader(
            VpnNotificationSnapshot(countryCode = "UN", countryName = "Unknown", cityName = "Unknown")
        )
        assertFalse(unknownHeader.contains("UN"))
        assertEquals("GOATXR VPN • --", unknownHeader)

        val deHeader = VpnNotificationBuilder.formatCountryHeader(
            VpnNotificationSnapshot(countryCode = "de", countryName = "Germany", cityName = "Frankfurt")
        )
        assertEquals("GOATXR VPN • DE", deHeader)
        assertFalse(deHeader.contains("Germany"))
        assertFalse(deHeader.contains("Frankfurt"))
        assertEquals("8.0 Mbps", VpnNotificationBuilder.formatMbps(1_000_000L))
    }

    @Test
    fun lanPortServer_requiresRelayUrlForRelayModeAndStartsUnverifiedUntilProbed() {
        val relayFail = LanPortServerManager.startHostSession(
            hostNickname = "Mehmet",
            transport = LanTransportMode.TCP_UDP,
            tcpPort = 19132,
            udpPort = 19132,
            udpRangeEnd = 19134,
            maxPlayers = 8,
            serverVersion = "1.21",
            relayUrl = "",
            connectionMode = LanBridgeConnectionMode.GOATXR_RELAY
        )
        assertTrue(relayFail.isFailure)

        val javaEntry = LanPortServerManager.curatedCatalogue.first { it.edition == SupportedGameEdition.MINECRAFT_JAVA }
        LanPortServerManager.selectGame(javaEntry)
        val ok = LanPortServerManager.startHostSession(
            hostNickname = "Mehmet",
            transport = LanTransportMode.TCP,
            tcpPort = 25565,
            udpPort = 0,
            udpRangeEnd = 0,
            maxPlayers = 8,
            serverVersion = "1.21",
            relayUrl = "",
            connectionMode = LanBridgeConnectionMode.LOCAL_LAN
        )
        assertTrue(ok.isSuccess)
        val cfg = ok.getOrThrow()
        assertTrue(cfg.active)
        assertTrue(cfg.sessionToken.length >= 32)
        assertFalse(cfg.listenerVerified) // Honest until real probe succeeds
        assertNotNull(cfg.inviteCode)
        LanPortServerManager.stopHostSession()
    }

    @Test
    fun localSocksBridge_parsesIpv4LiteralsAndMatchesStrictHttp200() {
        val v4 = LocalSocksHttpBridge.parseIpv4Literal("192.168.1.42")
        assertNotNull(v4)
        assertEquals(4, v4?.size)
        assertNull(LocalSocksHttpBridge.parseIpv4Literal("999.1.1.1"))
        assertNull(LocalSocksHttpBridge.parseIpv4Literal("example.com"))

        assertTrue(LocalSocksHttpBridge.HTTP_200_REGEX.containsMatchIn("HTTP/1.1 200 Connection established"))
        assertTrue(LocalSocksHttpBridge.HTTP_200_REGEX.containsMatchIn("HTTP/1.0 200 OK"))
        assertFalse(LocalSocksHttpBridge.HTTP_200_REGEX.containsMatchIn("HTTP/1.1 407 Proxy Auth Required"))
        assertFalse(LocalSocksHttpBridge.HTTP_200_REGEX.containsMatchIn("HTTP/1.1 502 Error 200"))
    }

    @Test
    fun localSocksBridge_relaysSocks5AuthConnectAndReturns502WhenUpstreamDown() {
        // 1) Dead upstream port must return HTTP 502 cleanly (never silent hang/empty close)
        val deadSocket = java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))
        val closedPort = deadSocket.localPort
        deadSocket.close()

        val failingBridge = LocalSocksHttpBridge(
            upstreamHost = "127.0.0.1",
            upstreamPort = closedPort,
            variant = com.example.vpn.UpstreamProxyVariant.SOCKS5,
            connectTimeoutMs = 1500,
            readTimeoutMs = 1500,
            socketProtector = { true }
        )
        failingBridge.use { b ->
            val port = b.start()
            java.net.Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 4000
                client.getOutputStream().write("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n".toByteArray())
                client.getOutputStream().flush()
                val status = java.io.BufferedReader(java.io.InputStreamReader(client.getInputStream())).readLine().orEmpty()
                assertTrue("Expected 502 Bad Gateway, got: $status", status.contains("502"))
            }
        }

        // 2) Live loopback SOCKS5 server with RFC 1929 auth + CONNECT tunnel echo
        val socksServer = java.net.ServerSocket(0, 2, java.net.InetAddress.getByName("127.0.0.1"))
        val socksThread = Thread {
            socksServer.use { ss ->
                ss.accept().use { s ->
                    val ins = s.getInputStream()
                    val outs = s.getOutputStream()
                    // Greeting: VER=5, NMETHODS=2, [0,2]
                    val ver = ins.read(); val nMethods = ins.read()
                    assertEquals(5, ver)
                    val methods = ByteArray(nMethods); ins.read(methods)
                    // Require username/password auth (0x02)
                    outs.write(byteArrayOf(0x05, 0x02)); outs.flush()
                    // Auth subnegotiation
                    assertEquals(1, ins.read())
                    val uLen = ins.read(); val uBuf = ByteArray(uLen); ins.read(uBuf)
                    val pLen = ins.read(); val pBuf = ByteArray(pLen); ins.read(pBuf)
                    val ok = String(uBuf) == "goat" && String(pBuf) == "pass"
                    outs.write(byteArrayOf(0x01, if (ok) 0x00 else 0x01)); outs.flush()
                    if (!ok) return@use
                    // CONNECT request header
                    val head = ByteArray(4); ins.read(head)
                    val dLen = ins.read(); val domain = ByteArray(dLen); ins.read(domain)
                    ins.read(); ins.read() // port
                    // Reply success (0.0.0.0:0)
                    outs.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); outs.flush()
                    // Echo payload back
                    val payload = ByteArray(64)
                    val r = ins.read(payload)
                    if (r > 0) {
                        outs.write(payload, 0, r)
                        outs.flush()
                    }
                    s.shutdownOutput()
                }
            }
        }.apply { isDaemon = true; start() }

        val liveBridge = LocalSocksHttpBridge(
            upstreamHost = "127.0.0.1",
            upstreamPort = socksServer.localPort,
            variant = com.example.vpn.UpstreamProxyVariant.SOCKS5,
            username = "goat",
            password = "pass",
            connectTimeoutMs = 3000,
            readTimeoutMs = 3000,
            socketProtector = { true }
        )
        liveBridge.use { b ->
            val port = b.start()
            java.net.Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 4000
                client.getOutputStream().write("CONNECT test.local:443 HTTP/1.1\r\nHost: test.local:443\r\n\r\n".toByteArray())
                client.getOutputStream().flush()
                val reader = java.io.BufferedReader(java.io.InputStreamReader(client.getInputStream()))
                val status = reader.readLine().orEmpty()
                assertTrue("Expected 200 Connection Established, got: $status", status.contains("200"))
                // Drain response headers
                while (reader.readLine().orEmpty().isNotEmpty()) { /* drain */ }
                client.getOutputStream().write("PING_V22".toByteArray())
                client.getOutputStream().flush()
                val echo = CharArray(8)
                val readCount = reader.read(echo)
                assertEquals("PING_V22", String(echo, 0, readCount.coerceAtLeast(0)))
            }
        }
        socksThread.join(2000)
    }
}
