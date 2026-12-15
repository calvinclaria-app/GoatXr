package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.LatencyTier
import com.example.data.model.LiveStatusClassifier
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtocolType
import com.example.data.model.ServerLiveStatus
import com.example.data.model.VerificationStatus
import com.example.data.remote.LiveServerMonitorPolicy
import com.example.data.remote.ProfileImportParser
import com.example.data.remote.SingleFlightProbeRegistry
import com.example.data.remote.V2RayConfigHelper
import com.example.security.UrlSecurityValidator
import com.example.ui.screens.ServerAvailabilityFilter
import com.example.ui.screens.ServerLocationCatalog
import com.example.ui.screens.ServerSortMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class GoatXrV15Tests {

    @Test
    fun `latency tiers and live statuses classify real measurements accurately`() {
        assertNull(LiveStatusClassifier.classifyLatencyTier(null))
        assertEquals(LatencyTier.EXCELLENT, LiveStatusClassifier.classifyLatencyTier(42))
        assertEquals(LatencyTier.EXCELLENT, LiveStatusClassifier.classifyLatencyTier(100))
        assertEquals(LatencyTier.GOOD, LiveStatusClassifier.classifyLatencyTier(150))
        assertEquals(LatencyTier.MODERATE, LiveStatusClassifier.classifyLatencyTier(320))
        assertEquals(LatencyTier.HIGH_LATENCY, LiveStatusClassifier.classifyLatencyTier(450))

        assertEquals(
            ServerLiveStatus.TESTING,
            LiveStatusClassifier.resolveLiveStatus(true, NetworkStatus.UNKNOWN, VerificationStatus.UNCHECKED, null)
        )
        assertEquals(
            ServerLiveStatus.OFFLINE,
            LiveStatusClassifier.resolveLiveStatus(false, NetworkStatus.TIMEOUT, VerificationStatus.UNAVAILABLE, null)
        )
        assertEquals(
            ServerLiveStatus.OFFLINE,
            LiveStatusClassifier.resolveLiveStatus(false, NetworkStatus.CONNECTION_FAILED, VerificationStatus.UNAVAILABLE, null)
        )
        assertEquals(
            ServerLiveStatus.UNKNOWN,
            LiveStatusClassifier.resolveLiveStatus(false, NetworkStatus.UNKNOWN, VerificationStatus.UNCHECKED, null)
        )
        assertEquals(
            ServerLiveStatus.ONLINE,
            LiveStatusClassifier.resolveLiveStatus(false, NetworkStatus.ONLINE, VerificationStatus.HANDSHAKE_OK, 85)
        )
        assertEquals(
            ServerLiveStatus.HIGH_LATENCY,
            LiveStatusClassifier.resolveLiveStatus(false, NetworkStatus.TCP_REACHABLE, VerificationStatus.PORT_REACHABLE, 520)
        )
    }

    @Test
    fun `live server monitor clamps interval deduplicates single-flight probes and prioritizes untested servers`() {
        assertEquals(30, LiveServerMonitorPolicy.clampIntervalSeconds(5))
        assertEquals(45, LiveServerMonitorPolicy.clampIntervalSeconds(45))
        assertEquals(60, LiveServerMonitorPolicy.clampIntervalSeconds(120))

        val registry = SingleFlightProbeRegistry()
        assertTrue(registry.tryAcquire("srv_1"))
        assertFalse(registry.tryAcquire("srv_1"))
        registry.release("srv_1")
        assertTrue(registry.tryAcquire("srv_1"))

        val now = 1_000_000L
        val proxies = listOf(
            ProxyProfileEntity(id = "tested_recent", name = "Recent", protocol = "SOCKS5", host = "1.1.1.1", port = 1080, lastTestedAt = now - 5_000L),
            ProxyProfileEntity(id = "tested_stale", name = "Stale", protocol = "SOCKS5", host = "1.1.1.2", port = 1080, lastTestedAt = now - 90_000L),
            ProxyProfileEntity(id = "untested", name = "Untested", protocol = "SOCKS5", host = "1.1.1.3", port = 1080, lastTestedAt = null),
            ProxyProfileEntity(id = "busy_id", name = "Busy", protocol = "SOCKS5", host = "1.1.1.4", port = 1080, lastTestedAt = null),
            ProxyProfileEntity(id = "invalid_host", name = "Invalid", protocol = "SOCKS5", host = "", port = 1080, lastTestedAt = null)
        )

        val due = LiveServerMonitorPolicy.selectDueProxyIds(
            proxies = proxies,
            nowMs = now,
            intervalMs = 45_000L,
            activeTestingIds = setOf("busy_id"),
            forceAll = false,
            maxBatchSize = 10
        )
        assertEquals(listOf("untested", "tested_stale"), due.map { it.id })
    }

    @Test
    fun `server locations default sort puts online lowest ping first and never fabricates failed latency`() {
        val proxies = listOf(
            ProxyProfileEntity(
                id = "offline",
                name = "Offline Node",
                protocol = "SOCKS5",
                host = "185.10.10.1",
                port = 1080,
                countryCode = "NL",
                verificationStatus = VerificationStatus.UNAVAILABLE.name,
                networkStatus = NetworkStatus.TIMEOUT.name,
                latencyMs = null
            ),
            ProxyProfileEntity(
                id = "high_lat",
                name = "Slow Node",
                protocol = "HTTPS",
                host = "185.10.10.2",
                port = 443,
                countryCode = "DE",
                verificationStatus = VerificationStatus.HANDSHAKE_OK.name,
                networkStatus = NetworkStatus.ONLINE.name,
                latencyMs = 540
            ),
            ProxyProfileEntity(
                id = "fast",
                name = "Fast Node",
                protocol = "SOCKS5",
                host = "185.10.10.3",
                port = 1080,
                countryCode = "NL",
                verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
                networkStatus = NetworkStatus.ONLINE.name,
                latencyMs = 42,
                favorite = true
            ),
            ProxyProfileEntity(
                id = "untested",
                name = "Untested",
                protocol = "HTTP",
                host = "185.10.10.4",
                port = 8080,
                countryCode = "US"
            )
        )
        val vpns = listOf(
            VpnProfileEntity(
                id = "vpn_1",
                name = "V2Ray Node",
                protocol = ProtocolType.V2RAY.name,
                host = "v2.example.org",
                port = 443,
                countryCode = "JP",
                verificationStatus = VerificationStatus.PORT_REACHABLE.name,
                networkStatus = NetworkStatus.TCP_REACHABLE.name,
                latencyMs = 110
            )
        )

        val entries = ServerLocationCatalog.buildEntries(proxies, vpns, emptySet())
        val sortedDefault = ServerLocationCatalog.filterAndSort(
            entries = entries,
            searchQuery = "",
            availabilityFilter = ServerAvailabilityFilter.ALL,
            selectedProtocol = "ALL",
            selectedCountry = "ALL",
            selectedSource = "ALL",
            sortMode = ServerSortMode.DEFAULT_ONLINE_PING
        )
        assertEquals(listOf("fast", "vpn_1", "high_lat", "untested", "offline"), sortedDefault.map { it.id })
        assertNull(sortedDefault.last().latencyMs)
        assertFalse(entries.first { it.id == "vpn_1" }.isEngineConnectable)
        assertTrue(entries.first { it.id == "fast" }.isEngineConnectable)

        val nlOnline = ServerLocationCatalog.filterAndSort(
            entries = entries,
            searchQuery = "",
            availabilityFilter = ServerAvailabilityFilter.ONLINE_ONLY,
            selectedProtocol = "ALL",
            selectedCountry = "NL",
            selectedSource = "ALL",
            sortMode = ServerSortMode.DEFAULT_ONLINE_PING
        )
        assertEquals(listOf("fast"), nlOnline.map { it.id })
    }

    @Test
    fun `v2ray config helper validates formats masks secrets and detects errors`() {
        val rawV2RayJson = """
            {"remarks":"NL VLESS Edge","outbounds":[{"protocol":"vless","settings":{"vnext":[{"address":"nl.edge.example.com","port":443,"users":[{"id":"9f3a1122-3344-5566-7788-99aabbccc12e","encryption":"none"}]}]},"streamSettings":{"network":"ws","security":"tls","tlsSettings":{"serverName":"cdn.example.com"}}}]}
        """.trimIndent()

        val formatted = V2RayConfigHelper.formatJsonIfValid(rawV2RayJson)
        assertTrue(formatted.isSuccess)
        assertTrue(formatted.getOrThrow().contains("\n"))

        val valid = V2RayConfigHelper.validateAndParseConfig(rawV2RayJson)
        assertTrue(valid.isValid)
        val preview = valid.preview
        assertNotNull(preview)
        assertEquals("NL VLESS Edge", preview?.profileName)
        assertEquals(ProtocolType.V2RAY, preview?.protocol)
        assertEquals("VLESS", preview?.protocolSubtype)
        assertEquals("nl.edge.example.com", preview?.host)
        assertEquals(443, preview?.port)
        assertEquals("ws", preview?.transport)
        assertTrue(preview?.tlsInfo?.contains("TLS") == true)
        assertFalse(preview?.maskedCredential?.contains("3344-5566") == true)
        assertTrue(preview?.maskedCredential?.contains("9f3a") == true)

        val brokenJson = V2RayConfigHelper.validateAndParseConfig("""{"outbounds":[{broken""")
        assertFalse(brokenJson.isValid)
        assertTrue(brokenJson.errors.isNotEmpty())

        val missingUuid = V2RayConfigHelper.validateAndParseConfig(
            """{"outbounds":[{"protocol":"vless","settings":{"vnext":[{"address":"1.2.3.4","port":443,"users":[{}]}]}}]}"""
        )
        assertFalse(missingUuid.isValid)
        assertTrue(missingUuid.errors.any { it.contains("UUID", ignoreCase = true) })

        val unsupportedProto = V2RayConfigHelper.validateAndParseConfig("pptp://1.2.3.4:1723")
        assertFalse(unsupportedProto.isValid)
    }

    @Test
    fun `vless vmess trojan shadowsocks and wireguard configs parse cleanly with masked secrets`() {
        val vless = V2RayConfigHelper.validateAndParseConfig(
            "vless://abcdef12-3456-7890-abcd-ef1234567890@vless.example.com:443?type=grpc&security=reality&sni=example.org#MyVLESS"
        )
        assertTrue(vless.isValid)
        assertEquals("MyVLESS", vless.preview?.profileName)
        assertEquals("grpc", vless.preview?.transport)
        assertFalse(vless.preview?.maskedCredential?.contains("3456-7890") == true)

        val vmessJson = """{"v":"2","ps":"DE VMess","add":"de.example.com","port":8443,"id":"11112222-3333-4444-5555-666677778888","net":"ws","tls":"tls"}"""
        val vmessB64 = java.util.Base64.getEncoder().encodeToString(vmessJson.toByteArray(StandardCharsets.UTF_8))
        val vmess = V2RayConfigHelper.validateAndParseConfig("vmess://$vmessB64")
        assertTrue(vmess.isValid)
        assertEquals("DE VMess", vmess.preview?.profileName)
        assertEquals(8443, vmess.preview?.port)

        val trojan = V2RayConfigHelper.validateAndParseConfig(
            "trojan://superSecretPass999@tr.example.com:443?security=tls&type=tcp#TrojanNode"
        )
        assertTrue(trojan.isValid)
        assertEquals("TrojanNode", trojan.preview?.profileName)
        assertFalse(trojan.preview?.maskedCredential?.contains("superSecretPass999") == true)

        val ssCredsB64 = java.util.Base64.getEncoder().encodeToString("chacha20-ietf-poly1305:myOutlineSecretKey123".toByteArray(StandardCharsets.UTF_8))
        val ss = V2RayConfigHelper.validateAndParseConfig("ss://$ssCredsB64@outline.example.com:8388/#OutlineBerlin")
        assertTrue(ss.isValid)
        assertEquals(ProtocolType.SHADOWSOCKS, ss.preview?.protocol)
        assertEquals(8388, ss.preview?.port)
        assertFalse(ss.preview?.maskedCredential?.contains("myOutlineSecretKey123") == true)
    }

    @Test
    fun `profile import parser handles multi-format payloads and blocks github html links`() {
        val mixedPayload = """
            socks5://user1:pass1@185.10.20.30:1080#NL-Socks
            http://185.10.20.31:8080
            vless://abcdef12-3456-7890-abcd-ef1234567890@vless.example.com:443?type=ws&security=tls#VlessNode
            pptp://1.2.3.4:1723
        """.trimIndent()

        val result = ProfileImportParser.parseContent(mixedPayload, "TestBatch", emptySet())
        assertEquals(4, result.totalEntries)
        assertEquals(3, result.validEntries)
        assertEquals(1, result.unsupportedEntries)

        val githubHtml = UrlSecurityValidator.detectGitHubHtmlUrl(
            "https://github.com/user/repo/blob/main/proxies.txt"
        )
        assertEquals("https://raw.githubusercontent.com/user/repo/main/proxies.txt", githubHtml)
    }
}
