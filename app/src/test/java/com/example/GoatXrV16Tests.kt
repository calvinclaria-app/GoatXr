package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ProtocolType
import com.example.data.model.ProxyHealthStatus
import com.example.data.model.SmartFailoverEngine
import com.example.data.model.SmartFailoverMode
import com.example.data.remote.ProxMintAnonymityFilter
import com.example.data.remote.ProxMintProvider
import com.example.data.remote.ProxMintQuery
import com.example.data.remote.ProxMintRowMetadata
import com.example.data.remote.ProxMintSortOption
import com.example.data.remote.SlidingWindowRateLimiter
import com.example.diagnostics.AdvancedPingLab
import com.example.diagnostics.PingMeasurementEvent
import com.example.diagnostics.PingTargetConfig
import com.example.diagnostics.PingTestMethod
import com.example.host.GoatHostConfig
import com.example.host.GoatHostEngine
import com.example.mesh.GoatGamingMesh
import com.example.vpn.CoreCapabilityRegistry
import com.example.vpn.CoreUpdateManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV16Tests {

    @Test
    fun `proxmint query builder schema parser deduplication and rate limiter work accurately`() {
        val url = ProxMintProvider.buildUrl(
            ProxMintQuery(
                protocol = "socks5",
                country = "nl",
                anonymity = ProxMintAnonymityFilter.ELITE,
                sort = ProxMintSortOption.LATENCY,
                page = 2,
                pageSize = 250 // must clamp to 100
            )
        )
        assertTrue(url.contains("protocol=socks5"))
        assertTrue(url.contains("country=NL"))
        assertTrue(url.contains("anonymity=elite"))
        assertTrue(url.contains("sort=latency"))
        assertTrue(url.contains("page=2"))
        assertTrue(url.contains("pageSize=100"))
        assertTrue(url.contains("format=json"))

        val sampleJson = """
            {
              "total": 42,
              "page": 1,
              "pageSize": 25,
              "rows": [
                {"ip":"185.10.20.30","port":1080,"protocol":"socks5","countryCode":"nl","countryName":"Netherlands","anonymity":"elite","latencyMs":55,"uptimePct":99.2,"score":95.0,"lastCheckedAt":"2026-12-20T12:00:00Z"},
                {"ip":"185.10.20.30","port":1080,"protocol":"socks5","countryCode":"NL"},
                {"ip":"192.168.1.10","port":1080,"protocol":"socks5"},
                {"ip":"91.198.174.192","port":8080,"protocol":"http","countryCode":"DE"},
                {"ip":"45.76.10.20","port":1080,"protocol":"socks4"}
              ]
            }
        """.trimIndent()

        val provider = ProxMintProvider()
        val res = provider.parseResponse(sampleJson, blockedExitCountries = listOf("DE"))
        assertNull(res.error)
        assertEquals(42, res.total)
        assertEquals(2, res.proxies.size) // duplicate, private IP, and blocked DE excluded
        assertEquals(1, res.filteredBlockedCount)
        assertEquals(1, res.skippedMalformedRows)

        val nl = res.proxies.first { it.countryCode == "NL" }
        assertEquals("UNCHECKED", nl.verificationStatus) // Never verified by provider metadata alone
        assertNull(nl.latencyMs) // Local measured latency stays null until tested
        assertFalse(nl.supportsUdp)
        val meta = res.metadataById[nl.id]
        assertEquals(55, meta?.providerLatencyMs)
        assertEquals(95.0, meta?.providerScore ?: 0.0, 0.01)

        val unknownCountry = res.proxies.first { it.protocol == "SOCKS4" }
        assertEquals("UN", unknownCountry.countryCode)

        // Rate limiter window test
        var clock = 0L
        val limiter = SlidingWindowRateLimiter(maxRequests = 2, windowMs = 60_000L, clockMs = { clock })
        assertTrue(limiter.tryAcquire())
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire())
        clock += 61_000L
        assertTrue(limiter.tryAcquire())
    }

    @Test
    fun `smart failover ranks verified proxies above high-score untested proxies and bounds attempts`() {
        val verifiedSlow = ProxyProfileEntity(
            id = "p_verified", name = "Verified", protocol = "SOCKS5", host = "1.1.1.2", port = 1080,
            countryCode = "NL", healthStatus = ProxyHealthStatus.PROTOCOL_VERIFIED.name, tcpLatencyMs = 180
        )
        val untestedHighScore = ProxyProfileEntity(
            id = "p_untested", name = "HighScore", protocol = "SOCKS5", host = "1.1.1.3", port = 1080,
            countryCode = "NL", healthStatus = ProxyHealthStatus.UNTESTED.name, latencyMs = 10
        )
        val quarantined = ProxyProfileEntity(
            id = "p_quar", name = "Quarantined", protocol = "SOCKS5", host = "1.1.1.4", port = 1080,
            countryCode = "NL", isQuarantined = true, healthStatus = ProxyHealthStatus.QUARANTINED.name
        )
        val blockedDe = ProxyProfileEntity(
            id = "p_de", name = "Germany", protocol = "SOCKS5", host = "1.1.1.5", port = 1080,
            countryCode = "DE", healthStatus = ProxyHealthStatus.TUNNEL_VERIFIED.name
        )
        val metaMap = mapOf(
            "p_untested" to ProxMintRowMetadata("p_untested", 10, 99.9, 100.0, "", "elite")
        )

        val plan = SmartFailoverEngine.selectBoundedPlan(
            failedProfileId = "p_failed",
            allProfiles = listOf(untestedHighScore, quarantined, blockedDe, verifiedSlow),
            maxAttempts = 5,
            blockedExitCountries = listOf("DE"),
            providerMetadata = metaMap
        )
        assertEquals(listOf("p_verified", "p_untested"), plan.map { it.profile.id })
        assertEquals(SmartFailoverMode.OFF, SmartFailoverMode.fromStored("UNKNOWN"))
        assertEquals(10, SmartFailoverEngine.clampMaxAttempts(99))
    }

    @Test
    fun `core capability registry validates trusted official updates and blocks arbitrary hosts`() {
        val valid = CoreCapabilityRegistry.validateTrustedCoreUpdate(
            manifest = CoreUpdateManifest(
                engineId = "libbox_singbox",
                version = "1.10.0",
                abi = "arm64-v8a",
                downloadUrl = "https://github.com/SagerNet/sing-box/releases/download/v1.10.0/libbox.aar",
                sha256Checksum = "a".repeat(64),
                signatureVerified = true,
                licenseName = "GPL-3.0"
            ),
            deviceAbis = listOf("arm64-v8a")
        )
        assertTrue(valid.allowed)

        val badHost = CoreCapabilityRegistry.validateTrustedCoreUpdate(
            manifest = CoreUpdateManifest(
                engineId = "libbox_singbox",
                version = "1.10.0",
                abi = "arm64-v8a",
                downloadUrl = "https://random-proxy.example.com/libbox.so",
                sha256Checksum = "a".repeat(64),
                signatureVerified = true,
                licenseName = "GPL-3.0"
            ),
            deviceAbis = listOf("arm64-v8a")
        )
        assertFalse(badHost.allowed)

        val noSig = CoreCapabilityRegistry.validateTrustedCoreUpdate(
            manifest = CoreUpdateManifest(
                engineId = "libbox_singbox",
                version = "1.10.0",
                abi = "arm64-v8a",
                downloadUrl = "https://github.com/SagerNet/sing-box/releases/download/v1.10.0/libbox.aar",
                sha256Checksum = "a".repeat(64),
                signatureVerified = false,
                licenseName = "GPL-3.0"
            ),
            deviceAbis = listOf("arm64-v8a")
        )
        assertFalse(noSig.allowed)

        // Built-in HTTP scoped proxy is recognized while unbundled native TUN engines are not fabricated
        val specs = CoreCapabilityRegistry.snapshot(
            deviceAbis = listOf("arm64-v8a"),
            singBoxLoaded = false,
            tun2SocksLoaded = false,
            wireGuardLoaded = false,
            openVpnLoaded = false,
            v2rayLoaded = false
        )
        assertNull(CoreCapabilityRegistry.selectCompatibleEngine(ProtocolType.SOCKS4, requireTun = true, registry = specs))
        assertNotNull(CoreCapabilityRegistry.selectCompatibleEngine(ProtocolType.HTTPS, requireTun = false, registry = specs))
    }

    @Test
    fun `goat host enforces consent token expiry revocation and destination port allowlist`() {
        GoatHostEngine.clearAllClients()
        val now = 1_000_000L
        val grant = GoatHostEngine.generateOneTimeInvitation("TestDevice", durationMinutes = 10, nowMs = now)
        assertNotNull(GoatHostEngine.validateInvitationToken(grant.pairingCode, nowMs = now + 60_000L))
        assertNull(GoatHostEngine.validateInvitationToken(grant.pairingCode, nowMs = now + 11 * 60_000L))

        GoatHostEngine.revokeClient(grant.peerId)
        assertNull(GoatHostEngine.validateInvitationToken(grant.pairingCode, nowMs = now + 60_000L))

        val cfg = GoatHostConfig(allowedDestinationPorts = setOf(443, 25565))
        assertTrue(GoatHostEngine.isDestinationAllowed("example.com", 443, cfg))
        assertFalse(GoatHostEngine.isDestinationAllowed("example.com", 22, cfg))
        assertFalse(GoatHostEngine.isDestinationAllowed("127.0.0.1", 443, cfg))
        assertFalse(GoatHostEngine.isDestinationAllowed("192.168.0.1", 443, cfg))
        assertFalse(GoatHostEngine.config.value.autoStartOnBoot) // OFF by default
    }

    @Test
    fun `advanced ping lab validates targets computes stats and exports redacted csv json`() {
        assertTrue(AdvancedPingLab.validateTarget(PingTargetConfig(ipAddress = "1.1.1.1", port = 443)).valid)
        assertTrue(AdvancedPingLab.validateTarget(PingTargetConfig(webAddress = "example.com", port = 443)).valid)
        assertFalse(AdvancedPingLab.validateTarget(PingTargetConfig(ipAddress = "999.1.1.1", port = 443)).valid)
        assertFalse(AdvancedPingLab.validateTarget(PingTargetConfig(ipAddress = "1.1.1.1", port = 0)).valid)
        assertFalse(AdvancedPingLab.validateTarget(PingTargetConfig(ipAddress = "", webAddress = "", port = 443)).valid)

        val events = listOf(
            PingMeasurementEvent(1000L, "1.1.1.1:443", PingTestMethod.TCP_CONNECT, 20, true, "SUCCESS"),
            PingMeasurementEvent(2000L, "1.1.1.1:443", PingTestMethod.TCP_CONNECT, null, false, "TIMEOUT", "password=secretValue123"),
            PingMeasurementEvent(3000L, "1.1.1.1:443", PingTestMethod.TCP_CONNECT, 40, true, "SUCCESS")
        )
        val stats = AdvancedPingLab.computeStats(events)
        assertEquals(3, stats.totalTests)
        assertEquals(2, stats.successCount)
        assertEquals(1, stats.timeoutCount)
        assertEquals(30, stats.averageMs)
        assertEquals(20, stats.jitterMs)
        assertEquals(33, stats.packetLossPct)

        val csv = AdvancedPingLab.exportCsv(events)
        assertTrue(csv.contains("TCP CONNECT"))
        assertFalse(csv.contains("secretValue123"))

        val json = AdvancedPingLab.exportJson(events)
        assertTrue(json.contains("\"averageMs\": 30"))
        assertFalse(json.contains("secretValue123"))
    }

    @Test
    fun `goat gaming mesh manages private rooms invite expiry peer approval and virtual ips`() {
        val now = 1_000_000L
        GoatGamingMesh.createRoom("TestOda", nowMs = now)
        val room = GoatGamingMesh.state.value
        assertTrue(room.active)
        assertTrue(room.lanIsolationEnabled)
        assertEquals("10.77.0.1", room.localVirtualIp)

        assertTrue(GoatGamingMesh.addPendingPeer("BadCode", "WRONG", nowMs = now).isFailure)
        assertTrue(GoatGamingMesh.addPendingPeer("Expired", room.inviteCode, nowMs = now + 120L * 60_000L).isFailure)

        val added = GoatGamingMesh.addPendingPeer("PlayerB", room.inviteCode, countryCode = "NL", nowMs = now)
        assertTrue(added.isSuccess)
        val peer = added.getOrThrow()
        assertEquals("10.77.0.2", peer.virtualIp)
        assertFalse(peer.approved)

        GoatGamingMesh.approvePeer(peer.peerId)
        assertTrue(GoatGamingMesh.state.value.peers.first().approved)

        GoatGamingMesh.removeOrRevokePeer(peer.peerId)
        assertTrue(GoatGamingMesh.state.value.peers.isEmpty())
        GoatGamingMesh.disconnectRoom()
        assertFalse(GoatGamingMesh.state.value.active)
    }
}
