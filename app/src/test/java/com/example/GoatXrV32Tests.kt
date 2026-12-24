package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ConnectionState
import com.example.data.remote.GoatIpIntelligence
import com.example.ui.components.MelissaMascotMood
import com.example.ui.navigation.MainDestination
import com.example.ui.screens.SettingsSubRoute
import com.example.ui.screens.WebProxyUrlGuard
import com.example.util.AppVersionInfo
import com.example.vpn.OtoPlusEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GoatXrV32Tests {

    @Test
    fun brandAndVersion_matchGoatXrMelissaV32() {
        assertEquals("GoatXR Vanilla", AppVersionInfo.PRODUCT_NAME)
        assertEquals("GoatXR Vanilla", AppVersionInfo.headerBrandLabel())
        assertEquals("98.0", AppVersionInfo.versionName)
        assertEquals(98, AppVersionInfo.versionCode)
        assertEquals("V98.0", AppVersionInfo.displayVersionLabel())
    }

    @Test
    fun mascotMood_mapsConnectionStatesCorrectly() {
        assertEquals(MelissaMascotMood.CONNECTED, MelissaMascotMood.fromConnectionState(ConnectionState.CONNECTED))
        assertEquals(MelissaMascotMood.RECONNECTING, MelissaMascotMood.fromConnectionState(ConnectionState.CONNECTING))
        assertEquals(MelissaMascotMood.RECONNECTING, MelissaMascotMood.fromConnectionState(ConnectionState.RECONNECTING))
        assertEquals(MelissaMascotMood.RECONNECTING, MelissaMascotMood.fromConnectionState(ConnectionState.SCANNING))
        assertEquals(MelissaMascotMood.DISCONNECTED, MelissaMascotMood.fromConnectionState(ConnectionState.DISCONNECTED))
        assertEquals(MelissaMascotMood.ERROR, MelissaMascotMood.fromConnectionState(ConnectionState.CONNECTION_FAILED))
    }

    @Test
    fun checkIp_baselineVsExit_neverReusedOrConfused() {
        val baseline = GoatIpIntelligence.evaluateProviders(
            results = listOf(
                GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "u1", rawIp = "203.0.114.10", success = true)
            ),
            expectedTunnelActive = false,
            tunnelDataPlaneReady = false
        )
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.PARTIAL, baseline.status)
        assertFalse(baseline.tunnelActive)

        val sameIpThroughTunnel = GoatIpIntelligence.evaluateProviders(
            results = listOf(
                GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "u1", rawIp = "203.0.114.10", success = true),
                GoatIpIntelligence.ProviderProbeResult("ipify", "IPify", "u2", rawIp = "203.0.114.10", success = true)
            ),
            expectedTunnelActive = true,
            tunnelDataPlaneReady = true,
            directBaselineIpv4 = "203.0.114.10"
        )
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.ROUTE_BYPASS_SUSPECTED, sameIpThroughTunnel.status)
        assertFalse(sameIpThroughTunnel.tunnelActive)

        val distinctExit = GoatIpIntelligence.evaluateProviders(
            results = listOf(
                GoatIpIntelligence.ProviderProbeResult("amazon_checkip", "Amazon", "u1", rawIp = "198.51.101.88", success = true),
                GoatIpIntelligence.ProviderProbeResult("ipify", "IPify", "u2", rawIp = "198.51.101.88", success = true)
            ),
            expectedTunnelActive = true,
            tunnelDataPlaneReady = true,
            directBaselineIpv4 = "203.0.114.10"
        )
        assertEquals(GoatIpIntelligence.ExitIpVerificationStatus.VERIFIED, distinctExit.status)
        assertTrue(distinctExit.tunnelActive)
        assertNotEquals(baseline.primaryIp, distinctExit.primaryIp)
    }

    @Test
    fun otoPlus_defaultsOff_excludesPptp_andGatesFreeSources() {
        val defaults = UserPreferencesSnapshot()
        assertFalse(defaults.otoPlusEnabled)
        assertFalse(defaults.otoPlusDisclosureAccepted)
        assertFalse(defaults.otoPlusAllowFreeSources)
        assertTrue(defaults.otoPlusPrioritizePurchased)
        assertFalse(defaults.bootAutoStartEnabled)
        assertFalse(defaults.floatingBubbleEnabled)

        val guardDefault = OtoPlusEngine.checkScanGuards(
            prefs = defaults,
            isWifiConnected = true,
            isMobileConnected = false,
            isRoaming = false,
            batteryPercent = 90,
            isPowerSaveMode = false,
            estimatedBytesUsedToday = 0L,
            lastScanCompletedAtMs = 0L
        )
        assertFalse(guardDefault.allowed)

        val profiles = listOf(
            ProxyProfileEntity(id = "pptp1", name = "Legacy PPTP", protocol = "PPTP", host = "198.51.101.1", port = 1723, sourceType = "USER_OWNED"),
            ProxyProfileEntity(id = "free1", name = "Free Proxy", protocol = "SOCKS5", host = "198.51.101.2", port = 1080, sourceType = "FREE_PUBLIC", providerName = "ProxMint"),
            ProxyProfileEntity(id = "owned1", name = "My Private", protocol = "HTTPS", host = "198.51.101.3", port = 8443, sourceType = "PURCHASED", username = "secretUser", encryptedPassword = "secretPassword")
        )

        val enabledNoFree = defaults.copy(otoPlusEnabled = true, otoPlusDisclosureAccepted = true, otoPlusAllowFreeSources = false)
        val selectedNoFree = OtoPlusEngine.selectCandidates(profiles, enabledNoFree)
        assertEquals(1, selectedNoFree.size)
        assertEquals("owned1", selectedNoFree.first().id)

        val enabledWithFree = enabledNoFree.copy(otoPlusAllowFreeSources = true)
        val selectedWithFree = OtoPlusEngine.selectCandidates(profiles, enabledWithFree)
        assertEquals(2, selectedWithFree.size)
        assertEquals("owned1", selectedWithFree.first().id) // Purchased/owned always prioritized first
        assertFalse(selectedWithFree.any { it.protocol == "PPTP" })

        val scoreOwned = OtoPlusEngine.computeScore(
            protocol = "HTTPS",
            sourceTier = OtoPlusEngine.CandidateSourceTier.PURCHASED_OR_OWNED,
            reachable = true,
            latencyMs = 95L,
            exitIpVerified = true,
            udpSupported = false,
            tlsProtected = true,
            failureCount = 0
        )
        val summary = OtoPlusEngine.formatSafeSummary(
            OtoPlusEngine.OtoPlusCandidateResult(
                profileId = "owned1",
                displayName = "My Private",
                maskedEndpoint = OtoPlusEngine.maskHost("198.51.101.3") + ":8443",
                protocol = "HTTPS",
                sourceTier = OtoPlusEngine.CandidateSourceTier.PURCHASED_OR_OWNED,
                countryIso2 = "DE",
                reachable = true,
                exitIpVerified = true,
                udpSupported = false,
                tlsProtected = true,
                latencyMs = 95L,
                score = scoreOwned,
                statusMessage = "OK",
                testedAtMs = 1L
            )
        )
        assertFalse(summary.contains("secretUser"))
        assertFalse(summary.contains("secretPassword"))
        assertTrue(scoreOwned.total > 70)
    }

    @Test
    fun otoPlus_enforcesLowBatteryCooldownAndBudgetGuards() {
        val enabled = UserPreferencesSnapshot(
            otoPlusEnabled = true,
            otoPlusDisclosureAccepted = true,
            otoPlusPauseOnLowBattery = true,
            otoPlusDailyDataBudgetMb = 5,
            otoPlusCooldownMinutes = 15
        )
        assertFalse(
            OtoPlusEngine.checkScanGuards(enabled, true, false, false, 15, false, 0L, 0L).allowed
        )
        assertFalse(
            OtoPlusEngine.checkScanGuards(enabled, true, false, false, 80, true, 0L, 0L).allowed
        )
        assertFalse(
            OtoPlusEngine.checkScanGuards(enabled, true, false, false, 80, false, 6L * 1024L * 1024L, 0L).allowed
        )
        val now = 1_000_000L
        assertFalse(
            OtoPlusEngine.checkScanGuards(enabled, true, false, false, 80, false, 0L, now - 60_000L, nowMs = now).allowed
        )
        assertTrue(
            OtoPlusEngine.checkScanGuards(enabled, true, false, false, 80, false, 0L, now - 20L * 60_000L, nowMs = now).allowed
        )
    }

    @Test
    fun webProxyUrlGuard_blocksDangerousSchemesAndAcceptsHttps() {
        assertTrue(WebProxyUrlGuard.resolveInput("javascript:alert(1)") is WebProxyUrlGuard.Resolution.Blocked)
        assertTrue(WebProxyUrlGuard.resolveInput("file:///etc/passwd") is WebProxyUrlGuard.Resolution.Blocked)
        assertTrue(WebProxyUrlGuard.resolveInput("content://com.android.contacts/data") is WebProxyUrlGuard.Resolution.Blocked)
        assertTrue(WebProxyUrlGuard.resolveInput("data:text/html,hi") is WebProxyUrlGuard.Resolution.Blocked)
        assertTrue(WebProxyUrlGuard.resolveInput("intent://scan/#Intent;end") is WebProxyUrlGuard.Resolution.Blocked)

        val ok = WebProxyUrlGuard.resolveInput("example.com") as WebProxyUrlGuard.Resolution.Allowed
        assertEquals("https://example.com", ok.url)
        assertTrue(ok.isHttps)

        val search = WebProxyUrlGuard.resolveInput("check my ip") as WebProxyUrlGuard.Resolution.Allowed
        assertTrue(search.url.startsWith("https://duckduckgo.com/?q="))
        assertFalse(WebProxyUrlGuard.isRequestUrlAllowed("javascript:void(0)"))
        assertTrue(WebProxyUrlGuard.isRequestUrlAllowed("https://checkip.amazonaws.com/"))
    }

    @Test
    fun navigation_replacesMarketplaceWithWebProxyAndPreservesSecondaryRoutes() {
        assertTrue(MainDestination.entries.contains(MainDestination.WEB_PROXY))
        assertFalse(MainDestination.entries.any { it.name == "MARKETPLACE" })
        assertTrue(SettingsSubRoute.entries.contains(SettingsSubRoute.MARKETPLACE))
        assertTrue(SettingsSubRoute.entries.contains(SettingsSubRoute.OTO_PLUS))
        assertTrue(SettingsSubRoute.entries.contains(SettingsSubRoute.EXPERIMENTAL_LAB))
    }
}
