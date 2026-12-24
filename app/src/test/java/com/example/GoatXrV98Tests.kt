package com.example

import com.example.data.model.ConnectionErrorCategory
import com.example.ui.components.MelissaMediaPolicy
import com.example.ui.screens.OpenSourceRegistry
import com.example.ui.screens.SettingsCategory
import com.example.ui.screens.SettingsCategoryRegistry
import com.example.ui.screens.SettingsSubRoute
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.ThemeConfiguration
import com.example.util.AppVersionInfo
import com.example.vpn.AutoPlusCoordinator
import com.example.vpn.AutoPlusFailoverPlan
import com.example.vpn.EngineHealthManager
import com.example.vpn.EngineHealthState
import com.example.vpn.MelissaConnectionState
import com.example.vpn.NativeCoreStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GoatXrV98Tests {

    @Test
    fun brandingAndVersion_matchGoatXrVanillaV98() {
        assertEquals("GoatXR Vanilla", AppVersionInfo.PRODUCT_NAME)
        assertEquals("GoatXR Vanilla", AppVersionInfo.headerBrandLabel())
        assertEquals("98.0", AppVersionInfo.versionName)
        assertEquals(98, AppVersionInfo.versionCode)
        assertEquals("V98.0", AppVersionInfo.displayVersionLabel())
        assertEquals("GoatXR Vanilla V98.0 (98)", AppVersionInfo.technicalVersionLabel())
    }

    @Test
    fun defaultTheme_isModernIosDark() {
        val config = ThemeConfiguration()
        assertEquals(GoatThemeStyle.IOS, config.themeStyle)
        assertTrue(config.darkMode)
    }

    @Test
    fun nativeCoreStatus_includesCoreTestFailedAndMapsToEngineFailed() {
        val names = NativeCoreStatus.entries.map { it.name }.toSet()
        assertTrue("CORE_READY" in names)
        assertTrue("CORE_LOADING" in names)
        assertTrue("CORE_MISSING" in names)
        assertTrue("CORE_UNSUPPORTED_ABI" in names)
        assertTrue("CORE_INTEGRITY_FAILED" in names)
        assertTrue("CORE_LICENSE_BLOCKED" in names)
        assertTrue("CORE_INITIALIZATION_FAILED" in names)
        assertTrue("CORE_TEST_FAILED" in names)
        assertTrue("CORE_RUNTIME_FAILED" in names)

        val snap = EngineHealthManager.inspectAll(sdkInt = 34, deviceAbis = listOf("arm64-v8a"))
        assertEquals(EngineHealthState.PARTIAL_READY, snap.overallState)
    }

    @Test
    fun autoPlusBackoff_supportsDeterministicJitterAndBounds() {
        val coordinator = AutoPlusCoordinator(
            plan = AutoPlusFailoverPlan(
                maxAttempts = 5,
                baseBackoffMs = 1_000L,
                maxBackoffMs = 8_000L
            )
        )
        assertEquals(1_000L, coordinator.computeBackoffMs(attemptNumber = 1, jitterRatio = 0.0))
        assertEquals(2_000L, coordinator.computeBackoffMs(attemptNumber = 2, jitterRatio = 0.0))
        assertEquals(4_000L, coordinator.computeBackoffMs(attemptNumber = 3, jitterRatio = 0.0))
        assertEquals(8_000L, coordinator.computeBackoffMs(attemptNumber = 4, jitterRatio = 0.0))

        // With 20% jitter: min sample (0.0) lowers delay, max sample (1.0) raises delay within maxBackoffMs
        val low = coordinator.computeBackoffMs(attemptNumber = 2, jitterRatio = 0.2, randomUnit = { 0.0 })
        val high = coordinator.computeBackoffMs(attemptNumber = 2, jitterRatio = 0.2, randomUnit = { 1.0 })
        assertEquals(1_600L, low)
        assertEquals(2_400L, high)

        // Non-retryable categories never failover
        assertFalse(AutoPlusCoordinator.isRetryableForFailover(ConnectionErrorCategory.VPN_PERMISSION_DENIED))
        assertFalse(AutoPlusCoordinator.isRetryableForFailover(ConnectionErrorCategory.AUTHENTICATION_FAILURE))
        assertFalse(AutoPlusCoordinator.isRetryableForFailover(ConnectionErrorCategory.INVALID_PROXY_CONFIG))
        assertFalse(AutoPlusCoordinator.isRetryableForFailover(ConnectionErrorCategory.NETWORK_UNAVAILABLE))
    }

    @Test
    fun settingsCategories_containEveryNonHubRouteExactlyOnce() {
        val expected = SettingsSubRoute.entries.filter { it != SettingsSubRoute.HUB }.toSet()
        val categorized = SettingsCategoryRegistry.allCategorizedRoutes
        assertEquals("No duplicate routes allowed across categories", categorized.size, categorized.toSet().size)
        assertEquals("All non-HUB routes must be categorized", expected, categorized.toSet())
        assertEquals(5, SettingsCategory.entries.size)

        // Admin stays hidden for non-admin users
        val devRoutesNonAdmin = SettingsCategoryRegistry.routesFor(SettingsCategory.DEVELOPER_SYSTEM, isAdmin = false)
        assertFalse(SettingsSubRoute.ADMIN in devRoutesNonAdmin)
        val devRoutesAdmin = SettingsCategoryRegistry.routesFor(SettingsCategory.DEVELOPER_SYSTEM, isAdmin = true)
        assertTrue(SettingsSubRoute.ADMIN in devRoutesAdmin)
    }

    @Test
    fun openSourceRegistry_keepsHonestLicenseStatusAndSingleRepoUrl() {
        assertEquals("https://github.com/calvinclaria-app/GoatXr", OpenSourceRegistry.REPOSITORY_URL)
        assertFalse(OpenSourceRegistry.HAS_DECLARED_ROOT_LICENSE)
        assertTrue(OpenSourceRegistry.dependencyNotices.any { it.name.contains("WireGuard") })
        assertTrue(OpenSourceRegistry.dependencyNotices.any { it.name.contains("sing-box") })
        assertTrue(OpenSourceRegistry.dependencyNotices.any { it.name.contains("tun2socks") })
        assertTrue(OpenSourceRegistry.dependencyNotices.any { it.name.contains("OpenVPN 3") })
    }

    @Test
    fun melissaMediaPolicy_playsVideoOnlyWhileConnectingOrRetryingInForeground() {
        assertTrue(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.PREPARING, true, true, false))
        assertTrue(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.CONNECTING, true, true, false))
        assertTrue(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.VERIFYING_EXIT_IP, true, true, false))
        assertTrue(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.RETRYING, true, true, false))

        // Background, reduced motion, or animations off stops playback
        assertFalse(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.CONNECTING, false, true, false))
        assertFalse(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.CONNECTING, true, false, false))
        assertFalse(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.CONNECTING, true, true, true))

        // Terminal & idle states stop decoder immediately
        assertFalse(MelissaMediaPolicy.shouldPlayConnectingVideo(MelissaConnectionState.CONNECTED, true, true, false))
        assertTrue(MelissaMediaPolicy.shouldShowStaticConnectedPoster(MelissaConnectionState.CONNECTED))
        assertTrue(MelissaMediaPolicy.shouldStopVideoDecoder(MelissaConnectionState.CONNECTED))
        assertTrue(MelissaMediaPolicy.shouldStopVideoDecoder(MelissaConnectionState.FAILED))
        assertTrue(MelissaMediaPolicy.shouldStopVideoDecoder(MelissaConnectionState.IDLE))
        assertTrue(MelissaMediaPolicy.shouldStopVideoDecoder(MelissaConnectionState.REVOKED))
    }
}
