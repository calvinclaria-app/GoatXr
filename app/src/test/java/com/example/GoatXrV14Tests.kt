package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ProxyHealthStatus
import com.example.data.model.ProxyQuarantineConstants
import com.example.data.model.QuarantineCategory
import com.example.data.model.QuarantinePolicy
import com.example.data.model.SmartServerSelector
import com.example.data.model.VerificationStatus
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.ProviderFetchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV14Tests {

    private fun sampleProxy(
        id: String = "p1",
        host: String = "203.0.113.10",
        port: Int = 1080,
        protocol: String = "SOCKS5",
        countryCode: String = "NL",
        latencyMs: Int? = 80,
        verificationStatus: String = VerificationStatus.UNCHECKED.name,
        healthStatus: String = ProxyHealthStatus.UNTESTED.name,
        isQuarantined: Boolean = false,
        failureCount: Int = 0
    ) = ProxyProfileEntity(
        id = id,
        name = "Proxy $id",
        protocol = protocol,
        host = host,
        port = port,
        countryCode = countryCode,
        countryName = if (countryCode == "NL") "Netherlands" else if (countryCode == "DE") "Germany" else "Unknown",
        providerName = "ProxyScrape",
        sourceType = "FREE_PROXY_API",
        latencyMs = latencyMs,
        verificationStatus = verificationStatus,
        healthStatus = healthStatus,
        isQuarantined = isQuarantined,
        failureCount = failureCount
    )

    @Test
    fun `all 13 proxy health statuses exist and TCP reachability is never verified usable`() {
        assertEquals(13, ProxyHealthStatus.entries.size)
        assertFalse(ProxyHealthStatus.NEW.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.UNTESTED.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.REACHABLE.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.TCP_TESTED.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.SLOW.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.TEMPORARY_FAILURE.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.INVALID_CONFIGURATION.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.PROTOCOL_FAILURE.isVerifiedUsable)
        assertFalse(ProxyHealthStatus.QUARANTINED.isVerifiedUsable)
        assertTrue(ProxyHealthStatus.PROTOCOL_VERIFIED.isVerifiedUsable)
        assertTrue(ProxyHealthStatus.TUNNEL_VERIFIED.isVerifiedUsable)
    }

    @Test
    fun `single timeout or high latency alone never triggers automatic quarantine`() {
        val fresh = sampleProxy(failureCount = 0)
        val firstTimeout = QuarantinePolicy.evaluateProbe(
            current = fresh,
            verificationStatus = VerificationStatus.UNAVAILABLE,
            errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT,
            latencyMs = null,
            detail = "Connection timed out after 6000ms",
            failureThreshold = 3
        )
        assertFalse(firstTimeout.shouldQuarantine)
        assertEquals(ProxyHealthStatus.TEMPORARY_FAILURE, firstTimeout.nextHealthStatus)
        assertEquals(1, firstTimeout.nextFailureCount)

        val slowReachable = QuarantinePolicy.evaluateProbe(
            current = fresh,
            verificationStatus = VerificationStatus.PORT_REACHABLE,
            errorCategory = null,
            latencyMs = 2400,
            detail = "TCP reachable (2400 ms)",
            tcpOnlyProbe = true,
            slowLatencyThresholdMs = 1500
        )
        assertFalse(slowReachable.shouldQuarantine)
        assertEquals(ProxyHealthStatus.SLOW, slowReachable.nextHealthStatus)
        assertFalse(slowReachable.nextHealthStatus.isVerifiedUsable)
    }

    @Test
    fun `repeated failures quarantine proxy and preserve identity while redacting credentials`() {
        val almostQuarantined = sampleProxy(failureCount = 2)
        val eval = QuarantinePolicy.evaluateProbe(
            current = almostQuarantined,
            verificationStatus = VerificationStatus.UNAVAILABLE,
            errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT,
            latencyMs = null,
            detail = "Timed out password=MySecretPass123 token=tok_987",
            failureThreshold = 3
        )
        assertTrue(eval.shouldQuarantine)
        assertEquals(ProxyHealthStatus.QUARANTINED, eval.nextHealthStatus)
        assertEquals(QuarantineCategory.REPEATED_TIMEOUT, eval.quarantineCategory)
        assertEquals(3, eval.nextFailureCount)
        assertFalse(eval.quarantineReason.contains("MySecretPass123"))
        assertFalse(eval.quarantineReason.contains("tok_987"))
    }

    @Test
    fun `invalid configuration quarantines immediately and protocol mismatch quarantines after repeat`() {
        val invalid = sampleProxy(host = "", port = 99999)
        val invalidEval = QuarantinePolicy.evaluateProbe(
            current = invalid,
            verificationStatus = VerificationStatus.UNAVAILABLE,
            errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
            latencyMs = null,
            detail = "Invalid host or port"
        )
        assertTrue(invalidEval.shouldQuarantine)
        assertEquals(QuarantineCategory.INVALID_CONFIGURATION, invalidEval.quarantineCategory)

        val p1 = sampleProxy(failureCount = 0)
        val firstMismatch = QuarantinePolicy.evaluateProbe(
            current = p1,
            verificationStatus = VerificationStatus.PORT_REACHABLE,
            errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
            latencyMs = 55,
            detail = "Port open, invalid SOCKS5 greeting"
        )
        assertFalse(firstMismatch.shouldQuarantine)
        assertEquals(ProxyHealthStatus.PROTOCOL_FAILURE, firstMismatch.nextHealthStatus)

        val secondMismatch = QuarantinePolicy.evaluateProbe(
            current = p1.copy(failureCount = firstMismatch.nextFailureCount),
            verificationStatus = VerificationStatus.PORT_REACHABLE,
            errorCategory = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
            latencyMs = 55,
            detail = "Port open, invalid SOCKS5 greeting"
        )
        assertTrue(secondMismatch.shouldQuarantine)
        assertEquals(QuarantineCategory.PROTOCOL_MISMATCH, secondMismatch.quarantineCategory)
    }

    @Test
    fun `quarantined proxy cannot be restored by TCP ping alone but recovers on full verification`() {
        val quarantined = sampleProxy(
            isQuarantined = true,
            healthStatus = ProxyHealthStatus.QUARANTINED.name,
            failureCount = 4
        )
        val tcpOnly = QuarantinePolicy.evaluateProbe(
            current = quarantined,
            verificationStatus = VerificationStatus.PORT_REACHABLE,
            errorCategory = null,
            latencyMs = 25,
            detail = "TCP reachable",
            tcpOnlyProbe = true
        )
        assertTrue(tcpOnly.shouldQuarantine)
        assertFalse(tcpOnly.restoredFromQuarantine)
        assertEquals(ProxyHealthStatus.QUARANTINED, tcpOnly.nextHealthStatus)

        val fullOk = QuarantinePolicy.evaluateProbe(
            current = quarantined,
            verificationStatus = VerificationStatus.TUNNEL_VERIFIED,
            errorCategory = null,
            latencyMs = 140,
            detail = "SOCKS5 tunnel verified"
        )
        assertFalse(fullOk.shouldQuarantine)
        assertTrue(fullOk.restoredFromQuarantine)
        assertEquals(ProxyHealthStatus.RESTORED, fullOk.nextHealthStatus)
        assertEquals(0, fullOk.nextFailureCount)
    }

    @Test
    fun `smart server selector guarantees low-ping failed endpoint never outranks verified server`() {
        val fastBroken = sampleProxy(
            id = "fast_broken",
            latencyMs = 12,
            verificationStatus = VerificationStatus.UNAVAILABLE.name,
            healthStatus = ProxyHealthStatus.PROTOCOL_FAILURE.name,
            failureCount = 2
        )
        val fastTcpOnly = sampleProxy(
            id = "fast_tcp",
            latencyMs = 18,
            verificationStatus = VerificationStatus.PORT_REACHABLE.name,
            healthStatus = ProxyHealthStatus.TCP_TESTED.name
        )
        val slowerVerified = sampleProxy(
            id = "verified_nl",
            latencyMs = 340,
            verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
            healthStatus = ProxyHealthStatus.TUNNEL_VERIFIED.name
        )
        val blockedDeVerified = sampleProxy(
            id = "verified_de",
            countryCode = "DE",
            latencyMs = 20,
            verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
            healthStatus = ProxyHealthStatus.TUNNEL_VERIFIED.name
        )
        val quarantinedVerified = sampleProxy(
            id = "quarantined_p",
            latencyMs = 15,
            verificationStatus = VerificationStatus.TUNNEL_VERIFIED.name,
            healthStatus = ProxyHealthStatus.QUARANTINED.name,
            isQuarantined = true
        )

        val selection = SmartServerSelector.selectBestVerified(
            proxies = listOf(fastBroken, fastTcpOnly, slowerVerified, blockedDeVerified, quarantinedVerified),
            blockedExitCountries = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
        )
        assertNotNull(selection.selected)
        assertEquals("verified_nl", selection.selected?.id)
        assertNull(selection.emptyMessage)
    }

    @Test
    fun `smart selector returns exact Turkish message when no verified server exists`() {
        val tcpOnly = sampleProxy(
            id = "tcp_only",
            latencyMs = 25,
            verificationStatus = VerificationStatus.PORT_REACHABLE.name,
            healthStatus = ProxyHealthStatus.TCP_TESTED.name
        )
        val selection = SmartServerSelector.selectBestVerified(listOf(tcpOnly))
        assertNull(selection.selected)
        assertEquals("Doğrulanmış sunucu bulunamadı.", selection.emptyMessage)
        assertEquals("Karantina Merkezi", ProxyQuarantineConstants.QUARANTINE_TITLE_TR)
    }

    @Test
    fun `provider fetch states include all 6 V14 statuses and all 6 quarantine categories exist`() {
        val expectedStates = setOf(
            ProviderFetchState.CONNECTED,
            ProviderFetchState.LOADING,
            ProviderFetchState.LOADED,
            ProviderFetchState.PARTIALLY_LOADED,
            ProviderFetchState.FAILED,
            ProviderFetchState.RETRYING
        )
        assertTrue(ProviderFetchState.entries.containsAll(expectedStates))
        assertTrue(ProviderFetchState.PARTIALLY_LOADED.isSuccess)
        assertTrue(ProviderFetchState.FAILED.isFailure)
        assertFalse(ProviderFetchState.RETRYING.isFailure)
        assertFalse(ProviderFetchState.RETRYING.isSuccess)
        assertEquals(6, QuarantineCategory.entries.size)
    }
}
