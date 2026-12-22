package com.example

import com.example.data.model.GoatStarterProfiles
import com.example.data.model.ProtocolType
import com.example.data.model.VerificationStatus
import com.example.mesh.LanPortServerManager
import com.example.mesh.LanTransportMode
import com.example.mesh.SupportedGameEdition
import com.example.vpn.NativeCoreManager
import com.example.vpn.NativeCoreStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV18Tests {

    @Test
    fun `native core manager selects strictly compatible engines and never mixes protocols`() {
        val cores = NativeCoreManager.registry(
            sdkInt = 34,
            deviceAbis = listOf("arm64-v8a"),
            wireGuardReadyOverride = true,
            singBoxReadyOverride = false,
            openVpnReadyOverride = false
        )
        val wgChoice = NativeCoreManager.selectBestEngine(ProtocolType.WIREGUARD, cores)
        assertTrue(wgChoice.isReadyForTunnel)
        assertFalse(wgChoice.isScopedProxyFallback)
        assertEquals("wireguard_tunnel", wgChoice.selectedCore?.id)

        val httpChoice = NativeCoreManager.selectBestEngine(ProtocolType.HTTP, cores)
        assertTrue(httpChoice.isReadyForTunnel)
        assertTrue(httpChoice.isScopedProxyFallback)
        assertEquals("android_scoped_http", httpChoice.selectedCore?.id)

        // V22.2: SOCKS5 uses genuine protected LocalSocksHttpBridge (TCP-only, not raw UDP TUN).
        // OpenVPN and unbundled sing_box_libbox remain strictly CORE_MISSING.
        val socksChoice = NativeCoreManager.selectBestEngine(ProtocolType.SOCKS5, cores)
        assertTrue(socksChoice.isReadyForTunnel)
        assertTrue(socksChoice.isScopedProxyFallback)
        assertEquals("android_scoped_http", socksChoice.selectedCore?.id)
        assertFalse(socksChoice.selectedCore?.tunCapable ?: true)
        assertEquals(
            NativeCoreStatus.CORE_MISSING,
            cores.firstOrNull { it.id == "sing_box_libbox" }?.status
        )

        val ovpnChoice = NativeCoreManager.selectBestEngine(ProtocolType.OPENVPN, cores)
        assertFalse(ovpnChoice.isReadyForTunnel)
        assertEquals(NativeCoreStatus.CORE_MISSING, ovpnChoice.selectedCore?.status)
    }

    @Test
    fun `starter profiles are unverified and auto-connect skips quarantined and blocked endpoints`() {
        val defaults = GoatStarterProfiles.buildDefaults()
        assertEquals(2, defaults.size)
        defaults.forEach {
            assertEquals(VerificationStatus.UNCHECKED.name, it.verificationStatus)
            assertTrue(GoatStarterProfiles.isStarterProfile(it.id))
        }
        assertTrue(defaults.any { it.host == "192.155.82.124" && it.port == 5270 && it.protocol == "SOCKS5" })
        assertTrue(defaults.any { it.host == "192.155.82.124" && it.port == 8081 && it.protocol == "HTTP" })

        val chosen = GoatStarterProfiles.selectBestAutoConnectCandidate(defaults)
        assertNotNull(chosen)
        assertEquals(GoatStarterProfiles.STARTER_HTTP_ID, chosen?.id)

        val blockedOnly = listOf(defaults.first().copy(countryCode = "DE"), defaults.last().copy(isQuarantined = true))
        assertEquals(null, GoatStarterProfiles.selectBestAutoConnectCandidate(blockedOnly, blockedCountries = setOf("DE")))
    }

    @Test
    fun `lan port server supports minecraft bedrock tcp+udp range and java 25565 tcp`() {
        val bedrock = LanPortServerManager.curatedCatalogue.first { it.edition == SupportedGameEdition.MINECRAFT_BEDROCK }
        LanPortServerManager.selectGame(bedrock)
        val started = LanPortServerManager.startHostSession(
            hostNickname = "KazimHost",
            transport = LanTransportMode.TCP_UDP,
            tcpPort = 19132,
            udpPort = 19132,
            udpRangeEnd = 19135,
            maxPlayers = 4,
            serverVersion = "1.21.x",
            relayUrl = "",
            nowMs = 10_000L
        )
        assertTrue(started.isSuccess)
        val cfg = started.getOrThrow()
        assertTrue(cfg.active)
        val expectedHost = cfg.detectedLanIp.ifBlank { "10.77.0.1" }
        assertEquals("$expectedHost:19132 (UDP 19132-19135)", LanPortServerManager.formatShareAddress(cfg))

        // Reject invalid insecure relay URL
        val badRelay = LanPortServerManager.startHostSession(
            hostNickname = "Bad",
            transport = LanTransportMode.TCP,
            tcpPort = 25565,
            udpPort = 0,
            udpRangeEnd = 0,
            maxPlayers = 4,
            serverVersion = "Java",
            relayUrl = "http://insecure-relay.example"
        )
        assertTrue(badRelay.isFailure)

        // Valid join matching active local invite code
        val joined = LanPortServerManager.submitJoinRequest(cfg.inviteCode, "10.77.0.1", 19132, nowMs = 15_000L)
        assertTrue(joined.isSuccess)
        assertTrue(joined.getOrThrow().peerIdentityVerified)
        assertFalse(joined.getOrThrow().connected) // Never claims live tunnel without real transport test

        LanPortServerManager.stopHostSession()
        assertFalse(LanPortServerManager.hostState.value.active)
    }
}
