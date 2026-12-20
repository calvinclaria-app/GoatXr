package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ProtocolType
import com.example.util.AppVersionInfo
import com.example.vpn.ConnectionEngineMode
import com.example.vpn.ConnectionPipelineStage
import com.example.vpn.CoreCapabilityRegistry
import com.example.vpn.EngineHealthManager
import com.example.vpn.EngineHealthState
import com.example.vpn.PipelineLogEntry
import com.example.vpn.SmartRecoveryMode
import com.example.vpn.V17AdaptiveConnectionEngine
import com.example.vpn.V17DiagnosticErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GoatXrV17Tests {

    @Test
    fun `dynamic version info reflects authoritative BuildConfig value`() {
        assertEquals("V${BuildConfig.VERSION_NAME}", AppVersionInfo.displayVersionLabel())
        assertEquals("GoatXr V${BuildConfig.VERSION_NAME}", AppVersionInfo.headerBrandLabel())
        assertEquals("V17.0", AppVersionInfo.displayVersionLabel("v17.0"))
        assertEquals("GoatXr V17.2", AppVersionInfo.headerBrandLabel("17.2"))
    }

    @Test
    fun `engine health manager honestly reports unbundled native cores and root cause`() {
        val registry = CoreCapabilityRegistry.snapshot(
            deviceAbis = listOf("arm64-v8a"),
            singBoxLoaded = false,
            tun2SocksLoaded = false,
            wireGuardLoaded = false,
            openVpnLoaded = false,
            v2rayLoaded = false
        )
        val snap = EngineHealthManager.inspectAll(
            sdkInt = 34,
            deviceAbis = listOf("arm64-v8a"),
            registry = registry
        )
        assertFalse(snap.fullDeviceTunAvailable)
        assertTrue(snap.scopedHttpProxyAvailable)
        assertEquals(EngineHealthState.ENGINE_MISSING, snap.overallState)
        assertTrue(snap.coreNotFoundRootCauseTr.contains("jniLibs"))
        assertTrue(snap.coreNotFoundRootCauseTr.contains("CORE_NOT_FOUND"))

        val socks5Report = snap.reports.first { it.engineId == "libbox_singbox" }
        assertEquals(EngineHealthState.ENGINE_MISSING, socks5Report.healthState)
        assertFalse(socks5Report.tunCapable)
    }

    @Test
    fun `adaptive engine defines all 7 pipeline stages and 17 diagnostic codes`() {
        assertEquals(7, ConnectionPipelineStage.entries.size)
        assertEquals(17, V17DiagnosticErrorCode.entries.size)
        assertFalse(V17DiagnosticErrorCode.CORE_NOT_FOUND.retryable)
        assertFalse(V17DiagnosticErrorCode.SOCKS_AUTHENTICATION_FAILED.retryable)
        assertTrue(V17DiagnosticErrorCode.TCP_CONNECT_TIMEOUT.retryable)
        assertEquals(SmartRecoveryMode.DISABLED.labelTr, "Kapalı")
        assertTrue(
            ConnectionEngineMode.APP_LEVEL_PROXY.noticeTr.contains(
                "Bu mod tüm cihaz trafiğini VPN üzerinden yönlendirmez."
            )
        )
    }

    @Test
    fun `smart recovery ranks verified healthy candidates and skips failed quarantined and blocked`() {
        val candidates = listOf(
            ProxyProfileEntity(
                id = "failed_low_ping", name = "Failed", host = "1.1.1.1", port = 1080,
                protocol = "SOCKS5", countryCode = "NL", latencyMs = 15, verificationStatus = "REACHABLE",
                healthStatus = "HEALTHY"
            ),
            ProxyProfileEntity(
                id = "blocked_de", name = "DE", host = "2.2.2.2", port = 1080,
                protocol = "SOCKS5", countryCode = "DE", latencyMs = 10, verificationStatus = "TUNNEL_VERIFIED",
                healthStatus = "HEALTHY"
            ),
            ProxyProfileEntity(
                id = "quarantined", name = "Q", host = "3.3.3.3", port = 1080,
                protocol = "SOCKS5", countryCode = "US", latencyMs = 20, isQuarantined = true,
                verificationStatus = "TUNNEL_VERIFIED", healthStatus = "HEALTHY"
            ),
            ProxyProfileEntity(
                id = "http_mismatch", name = "HTTP", host = "4.4.4.4", port = 8080,
                protocol = "HTTP", countryCode = "US", latencyMs = 25, verificationStatus = "TUNNEL_VERIFIED",
                healthStatus = "HEALTHY"
            ),
            ProxyProfileEntity(
                id = "best_verified", name = "Best", host = "5.5.5.5", port = 1080,
                protocol = "SOCKS5", countryCode = "CH", latencyMs = 95, verificationStatus = "TUNNEL_VERIFIED",
                healthStatus = "HEALTHY"
            ),
            ProxyProfileEntity(
                id = "second_ok", name = "Second", host = "6.6.6.6", port = 1080,
                protocol = "SOCKS5", countryCode = "FI", latencyMs = 40, verificationStatus = "HANDSHAKE_OK",
                healthStatus = "HEALTHY"
            )
        )
        val ranked = V17AdaptiveConnectionEngine.rankRecoveryCandidates(
            candidates = candidates,
            excludeProfileIds = setOf("failed_low_ping"),
            blockedCountries = setOf("DE"),
            requiredProtocol = ProtocolType.SOCKS5,
            maxCandidates = 5
        )
        assertEquals(listOf("best_verified", "second_ok"), ranked.map { it.id })
    }

    @Test
    fun `diagnostic terminal redacts passwords and tokens`() {
        val output = V17AdaptiveConnectionEngine.formatRedactedTerminal(
            listOf(
                PipelineLogEntry(
                    timestampMs = 1_700_000_000_000L,
                    attemptNumber = 1,
                    stage = ConnectionPipelineStage.PROTOCOL_VALIDATION,
                    endpointResponse = "password=superSecretPassword99 token=abc123def456",
                    finalState = "SOCKS_AUTHENTICATION_FAILED"
                )
            )
        )
        assertTrue(output.contains("STAGE_3_PROTOCOL"))
        assertFalse(output.contains("superSecretPassword99"))
        assertFalse(output.contains("abc123def456"))
    }

    @Test
    fun `offline malbora kazim quotes resource exists and contains valid entries`() {
        val file = File("src/main/res/values/malbora_quotes.xml")
            .takeIf { it.exists() }
            ?: File("app/src/main/res/values/malbora_quotes.xml")
        assertTrue("malbora_quotes.xml should exist", file.exists())
        val xml = file.readText(Charsets.UTF_8)
        assertTrue(xml.contains("malbora_kazim_quotes"))
        assertTrue(xml.contains("Malbora Kazım"))
        assertTrue(xml.contains("Keçi yolunu kaybetmez"))
    }
}
