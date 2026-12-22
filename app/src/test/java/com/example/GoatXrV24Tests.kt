package com.example

import com.example.data.model.ProtocolType
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.GeoPolicyDecision
import com.example.mesh.BedrockTransportEra
import com.example.mesh.DiagnosticStepStatus
import com.example.mesh.LanBridgeConnectionMode
import com.example.mesh.LanHostSessionConfig
import com.example.mesh.MinecraftLanDiscovery
import com.example.vpn.EngineHealthManager
import com.example.vpn.EngineHealthState
import com.example.vpn.NativeCoreManager
import com.example.vpn.NativeCoreStatus
import com.example.vpn.TunEngineAdapter
import com.example.vpn.V17AdaptiveConnectionEngine
import com.example.vpn.VpnLanRouteHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV24Tests {

    @Test
    fun `filterValidNdkAbis removes deprecated armeabi and preserves valid NDK ABIs`() {
        val filtered = TunEngineAdapter.filterValidNdkAbis(
            listOf("arm64-v8a", "armeabi", "armeabi-v7a", "x86_64", "x86", "mips")
        )
        assertEquals(listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"), filtered)
        assertFalse(filtered.contains("armeabi"))
    }

    @Test
    fun `engine health manager reports PARTIAL_READY when optional cores are unbundled`() {
        val registry = NativeCoreManager.registry(
            sdkInt = 34,
            deviceAbis = listOf("arm64-v8a", "armeabi")
        )
        val snap = EngineHealthManager.inspectAll(
            sdkInt = 34,
            deviceAbis = listOf("arm64-v8a", "armeabi"),
            registry = registry
        )
        assertFalse(snap.deviceAbis.contains("armeabi"))
        assertEquals(EngineHealthState.PARTIAL_READY, snap.overallState)
        assertFalse(snap.coreNotFoundRootCauseTr.contains("wg-go.so paketlenmemiştir"))

        val singBox = registry.first { it.id == "sing_box_libbox" }
        val openVpn = registry.first { it.id == "openvpn3_core" }
        assertEquals(NativeCoreStatus.CORE_MISSING, singBox.status)
        assertEquals(NativeCoreStatus.CORE_MISSING, openVpn.status)
        assertTrue(snap.protocolMatrix.any { it.protocol == ProtocolType.SOCKS5 })
        assertTrue(snap.protocolMatrix.any { it.protocol == ProtocolType.WIREGUARD })
    }

    @Test
    fun `parseHttpStatusCode handles 200 407 403 405 and rejects malformed lines`() {
        assertEquals(200, V17AdaptiveConnectionEngine.parseHttpStatusCode("HTTP/1.1 200 Connection established"))
        assertEquals(407, V17AdaptiveConnectionEngine.parseHttpStatusCode("HTTP/1.0 407 Proxy Authentication Required"))
        assertEquals(403, V17AdaptiveConnectionEngine.parseHttpStatusCode("HTTP/1.1 403 Forbidden"))
        assertEquals(405, V17AdaptiveConnectionEngine.parseHttpStatusCode("HTTP/1.1 405 Method Not Allowed"))
        assertNull(V17AdaptiveConnectionEngine.parseHttpStatusCode("NOT_HTTP_RESPONSE"))
        assertNull(V17AdaptiveConnectionEngine.parseHttpStatusCode("HTTP/2 200"))
        assertNull(V17AdaptiveConnectionEngine.parseHttpStatusCode(""))
    }

    @Test
    fun `minecraft bedrock era detection and bds server properties parsing`() {
        assertEquals(BedrockTransportEra.RAKNET_LEGACY, MinecraftLanDiscovery.detectBedrockTransport("1.21.50"))
        assertEquals(BedrockTransportEra.NETHERNET_26_60_PLUS, MinecraftLanDiscovery.detectBedrockTransport("26.60.1"))
        assertEquals(BedrockTransportEra.NETHERNET_26_60_PLUS, MinecraftLanDiscovery.detectBedrockTransport("27.0"))

        val props = MinecraftLanDiscovery.parseBdsServerProperties(
            """
            # BDS sample
            server-port=19132
            server-portv6=19133
            server-udp-ports=50000-50020
            """.trimIndent()
        )
        assertEquals(19132, props.serverPort)
        assertEquals(19133, props.serverPortV6)
        assertEquals(50000, props.udpRangeStart)
        assertEquals(50020, props.udpRangeEnd)

        val singleUdp = MinecraftLanDiscovery.parseBdsServerProperties("server-udp-ports=7551")
        assertEquals(7551, singleUdp.udpRangeStart)
        assertEquals(7551, singleUdp.udpRangeEnd)
    }

    @Test
    fun `world load checklist has 10 steps and marks unconfigured relay as FAIL`() {
        val cfg = LanHostSessionConfig(
            connectionMode = LanBridgeConnectionMode.GOATXR_RELAY,
            relayBackendUrl = ""
        )
        val steps = MinecraftLanDiscovery.buildWorldLoadChecklist(
            config = cfg,
            subnet = null,
            discoveryRepliesObserved = 0,
            udpGameplayVerified = false
        )
        assertEquals(10, steps.size)
        val finalStep = steps.last()
        assertEquals(10, finalStep.order)
        assertEquals(DiagnosticStepStatus.FAIL, finalStep.status)
        assertTrue(finalStep.detailTr.contains("NOT CONFIGURED"))
    }

    @Test
    fun `lan route helper validates RFC1918 and IPv6 link-local CIDR pairs`() {
        val parsed4 = VpnLanRouteHelper.parseCidrPair("192.168.0.0/16")
        assertNotNull(parsed4)
        assertEquals("192.168.0.0" to 16, parsed4)

        val parsed6 = VpnLanRouteHelper.parseCidrPair(VpnLanRouteHelper.IPV6_LINK_LOCAL_PREFIX)
        assertEquals("fe80::" to 10, parsed6)

        assertNull(VpnLanRouteHelper.parseCidrPair("10.0.0.0/99"))
        assertNull(VpnLanRouteHelper.parseCidrPair("invalid"))
    }

    @Test
    fun `transparent region policy never blocks when disabled or emergency disabled and omits raw IP`() {
        val disabledPolicy = GeoPolicyConfig(policyEnabled = false)
        val allowedDefault = GeoAccessService.evaluateAccessDecision(
            networkCountryCode = "DE",
            networkCountryName = "Germany",
            publicIp = "198.51.100.77",
            secondaryLocaleCountry = "DE",
            policy = disabledPolicy
        )
        assertTrue(allowedDefault is GeoPolicyDecision.Allowed)
        assertEquals("", (allowedDefault as GeoPolicyDecision.Allowed).publicIp)

        val emergencyPolicy = GeoPolicyConfig(policyEnabled = true, emergencyDisable = true)
        assertFalse(emergencyPolicy.isEnforcementActive())
        val allowedEmergency = GeoAccessService.evaluateAccessDecision(
            networkCountryCode = "DE",
            networkCountryName = "Germany",
            publicIp = "198.51.100.77",
            secondaryLocaleCountry = "DE",
            policy = emergencyPolicy
        )
        assertTrue(allowedEmergency is GeoPolicyDecision.Allowed)

        val audit = disabledPolicy.toAuditSummary()
        assertTrue(audit.contains("active=false"))
        assertFalse(audit.contains("198.51.100.77"))
        assertTrue(disabledPolicy.euGeoBlockingNotice.contains("2018/302"))
    }
}
