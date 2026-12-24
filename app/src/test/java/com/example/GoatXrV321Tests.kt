package com.example

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState
import com.example.data.model.ProtocolType
import com.example.data.model.ServerSourceType
import com.example.vpn.AutoPlusCoordinator
import com.example.vpn.AutoPlusFailoverPlan
import com.example.vpn.ConnectionStateMachine
import com.example.vpn.MelissaConnectionState
import com.example.vpn.MelissaGoatScene
import com.example.vpn.NativeCoreManager
import com.example.vpn.NativeCoreStatus
import com.example.vpn.NetworkChangeDebouncer
import com.example.vpn.TunEngineAdapter
import com.example.vpn.engines.EngineProfileConfig
import com.example.vpn.engines.EngineSessionController
import com.example.vpn.engines.LibboxEngineAdapter
import com.example.vpn.engines.OpenVpn3EngineAdapter
import com.example.vpn.engines.Tun2SocksEngineAdapter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV321Tests {

    @Test
    fun nativeCoreStatusContainsAllNineCanonicalValues() {
        val names = NativeCoreStatus.entries.map { it.name }.toSet()
        val expected = setOf(
            "CORE_READY",
            "CORE_LOADING",
            "CORE_MISSING",
            "CORE_UNSUPPORTED_ABI",
            "CORE_INTEGRITY_FAILED",
            "CORE_LICENSE_BLOCKED",
            "CORE_CONFIG_UNSUPPORTED",
            "CORE_INITIALIZATION_FAILED",
            "CORE_TEST_FAILED",
            "CORE_RUNTIME_FAILED"
        )
        assertEquals(expected, names)
    }

    @Test
    fun stateMachineRejectsIllegalJumpAndGuardsDuplicateTaps() {
        val sm = ConnectionStateMachine()
        assertTrue(sm.canAcceptConnectTap())
        assertTrue(sm.transition(MelissaConnectionState.PREPARING))
        assertFalse(sm.canAcceptConnectTap()) // Duplicate tap rejected while busy
        assertTrue(sm.transition(MelissaConnectionState.FAILED, errorCategory = ConnectionErrorCategory.CONNECTION_TIMEOUT))
        assertTrue(sm.canAcceptConnectTap())
        // Illegal direct jump FAILED -> CONNECTED must be rejected
        assertFalse(sm.transition(MelissaConnectionState.CONNECTED, exitIpVerified = true))
        assertEquals(MelissaConnectionState.FAILED, sm.current().state)
        assertEquals(MelissaGoatScene.CONCERNED, sm.current().goatScene)
    }

    @Test
    fun mascotSceneMapsAccuratelyAcrossAllStates() {
        assertEquals(MelissaGoatScene.NEUTRAL, MelissaGoatScene.fromState(MelissaConnectionState.IDLE))
        assertEquals(MelissaGoatScene.RUNNING, MelissaGoatScene.fromState(MelissaConnectionState.PREPARING))
        assertEquals(MelissaGoatScene.RUNNING, MelissaGoatScene.fromState(MelissaConnectionState.CONNECTING))
        assertEquals(MelissaGoatScene.RUNNING, MelissaGoatScene.fromState(MelissaConnectionState.TUN_ESTABLISHING))
        assertEquals(MelissaGoatScene.RUNNING, MelissaGoatScene.fromState(MelissaConnectionState.HANDSHAKING))
        assertEquals(MelissaGoatScene.RUNNING, MelissaGoatScene.fromState(MelissaConnectionState.VERIFYING_EXIT_IP))
        assertEquals(MelissaGoatScene.PRAYING, MelissaGoatScene.fromState(MelissaConnectionState.RETRYING))
        assertEquals(MelissaGoatScene.LANDSCAPE_SUCCESS, MelissaGoatScene.fromState(MelissaConnectionState.CONNECTED))
        assertEquals(MelissaGoatScene.CONCERNED, MelissaGoatScene.fromState(MelissaConnectionState.FAILED))
        assertEquals(MelissaGoatScene.CONCERNED, MelissaGoatScene.fromState(MelissaConnectionState.REVOKED))
        assertEquals(MelissaGoatScene.DISCONNECTING, MelissaGoatScene.fromState(MelissaConnectionState.DISCONNECTING))
    }

    @Test
    fun connectedWithoutVerifiedExitIpShowsHonestUnverifiedHeadline() {
        val unverified = ConnectionStateMachine.fromLegacyState(
            state = ConnectionState.CONNECTED,
            exitIpVerified = false
        )
        assertEquals("Bağlandı — çıkış IP doğrulanmadı", unverified.primaryHeadline(isTurkish = true))

        val verified = ConnectionStateMachine.fromLegacyState(
            state = ConnectionState.CONNECTED,
            exitIpVerified = true
        )
        assertEquals("Bağlandı", verified.primaryHeadline(isTurkish = true))
    }

    @Test
    fun errorResolverDoesNotMaskNetworkFailuresAsCoreInitFailed() {
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.CONNECTION_TIMEOUT))
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.CONNECTION_REFUSED))
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.AUTHENTICATION_FAILURE))
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.HOST_UNREACHABLE))
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.PROXY_UNAVAILABLE))
        assertNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.INVALID_PROXY_CONFIG))
        assertNotNull(TunEngineAdapter.resolveEngineErrorCode(ConnectionErrorCategory.UNSUPPORTED_PROTOCOL, isNativeLoaded = false))
    }

    @Test
    fun autoPlusCoordinatorRespectsLimitDeduplicationAndNonRetryableCategories() {
        var now = 1_000L
        val coordinator = AutoPlusCoordinator(
            plan = AutoPlusFailoverPlan(
                maxAttempts = 3,
                baseBackoffMs = 500L,
                maxBackoffMs = 4_000L,
                cooldownMs = 10_000L,
                allowFreePublicFallback = false,
                allowPrivateOrPurchasedOptIn = false
            ),
            clockMs = { now }
        )

        val profiles = listOf(
            proxy("p1", "1.1.1.1", "NL", ServerSourceType.USER_OWNED, latency = 90),
            proxy("p2", "2.2.2.2", "NL", ServerSourceType.USER_OWNED, latency = 60),
            proxy("p3", "3.3.3.3", "SE", ServerSourceType.USER_OWNED, latency = 70),
            proxy("p4", "4.4.4.4", "FI", ServerSourceType.WEBSHARE, latency = 30), // protected unless opt-in
            proxy("p5", "5.5.5.5", "CH", ServerSourceType.FREE_PROXY_API, latency = 20) // excluded unless allowed
        )

        coordinator.beginNewCycle("p1")
        assertFalse(coordinator.shouldFailoverAfterError(ConnectionErrorCategory.VPN_PERMISSION_DENIED, isCurrentlyConnected = false))
        assertFalse(coordinator.shouldFailoverAfterError(ConnectionErrorCategory.AUTHENTICATION_FAILURE, isCurrentlyConnected = false))
        assertFalse(coordinator.shouldFailoverAfterError(ConnectionErrorCategory.CONNECTION_TIMEOUT, isCurrentlyConnected = true))
        assertTrue(coordinator.shouldFailoverAfterError(ConnectionErrorCategory.CONNECTION_TIMEOUT, isCurrentlyConnected = false))

        val second = coordinator.selectNextCandidate(profiles, blockedExitCountries = setOf("DE"))
        assertEquals("p2", second?.id)
        val third = coordinator.selectNextCandidate(profiles, blockedExitCountries = setOf("DE"))
        assertEquals("p3", third?.id)
        // Reached maxAttempts = 3, and p4/p5 are disallowed anyway
        val fourth = coordinator.selectNextCandidate(profiles, blockedExitCountries = setOf("DE"))
        assertNull(fourth)

        // Cancel clears active cycle cleanly
        coordinator.cancelCycle()
        assertTrue(coordinator.isCancelled())
        assertEquals(0, coordinator.currentAttempt())
    }

    @Test
    fun networkChangeDebouncerCollapsesDuplicateEventsAndForcesLoss() {
        var now = 10_000L
        val debouncer = NetworkChangeDebouncer(debounceMs = 800L, clockMs = { now })
        assertTrue(debouncer.shouldDispatch("Wi-Fi|VALIDATED|true|false|false"))
        now += 200L
        assertFalse(debouncer.shouldDispatch("Wi-Fi|VALIDATED|true|false|false"))
        now += 700L
        assertTrue(debouncer.shouldDispatch("Wi-Fi|VALIDATED|true|false|false"))
        now += 50L
        assertTrue(debouncer.shouldDispatch("LOST", forceOnLost = true))
    }

    @Test
    fun libboxAdapterHonestyLicenseGateAndSecretRedaction() = runTest {
        val missing = LibboxEngineAdapter(classPresentOverride = false, nativeLoadedOverride = false, rootLicenseGplCompatible = false)
        assertEquals(NativeCoreStatus.CORE_MISSING, missing.currentStatus(listOf("arm64-v8a")))
        assertFalse(missing.selfTest(listOf("arm64-v8a")).passed)

        val licenseBlocked = LibboxEngineAdapter(classPresentOverride = true, nativeLoadedOverride = true, rootLicenseGplCompatible = false)
        assertEquals(NativeCoreStatus.CORE_LICENSE_BLOCKED, licenseBlocked.currentStatus(listOf("arm64-v8a")))

        val unsupportedAbi = LibboxEngineAdapter(classPresentOverride = true, nativeLoadedOverride = true, rootLicenseGplCompatible = true)
        assertEquals(NativeCoreStatus.CORE_UNSUPPORTED_ABI, unsupportedAbi.currentStatus(listOf("mips")))

        val cfg = EngineProfileConfig(
            profileId = "1",
            profileName = "Test SOCKS5",
            protocol = ProtocolType.SOCKS5,
            host = "198.51.100.10",
            port = 1080,
            username = "alice",
            password = "super-secret-password",
            verifiedUdpAssociate = false
        )
        assertTrue(missing.validateProfile(cfg).valid)
        val json = missing.buildSingBoxConfigJson(cfg)
        assertTrue(json.contains("\"network\":\"tcp\""))
        val redacted = missing.redactDiagnostic(json)
        assertFalse(redacted.contains("super-secret-password"))
        assertTrue(redacted.contains("***"))
    }

    @Test
    fun tun2SocksEnforcesTcpOnlyAndSocks5EchoGate() = runTest {
        val adapter = Tun2SocksEngineAdapter(nativeLoadedOverride = true)
        val socks4Cfg = EngineProfileConfig("s4", "S4", ProtocolType.SOCKS4, "198.51.100.2", 1080, verifiedUdpAssociate = true)
        assertFalse(adapter.canRelayUdpForProfile(socks4Cfg))

        val socks5NoEcho = EngineProfileConfig("s5", "S5", ProtocolType.SOCKS5, "198.51.100.2", 1080, verifiedUdpAssociate = false)
        assertFalse(adapter.canRelayUdpForProfile(socks5NoEcho))

        val socks5Verified = socks5NoEcho.copy(verifiedUdpAssociate = true)
        assertTrue(adapter.canRelayUdpForProfile(socks5Verified))

        val socks4WithAuth = socks4Cfg.copy(username = "bob")
        assertFalse(adapter.validateProfile(socks4WithAuth).valid)
    }

    @Test
    fun openVpn3ParserValidatesAndRedactsPrivateMaterial() {
        val adapter = OpenVpn3EngineAdapter(nativeLoadedOverride = false)
        assertEquals(NativeCoreStatus.CORE_MISSING, adapter.currentStatus(listOf("arm64-v8a")))

        val validOvpn = """
            client
            proto udp
            remote vpn.example.com 1194
            <ca>
            -----BEGIN CERTIFICATE-----
            TESTCA
            -----END CERTIFICATE-----
            </ca>
            <key>
            -----BEGIN PRIVATE KEY-----
            TOP_SECRET_KEY_MATERIAL
            -----END PRIVATE KEY-----
            </key>
        """.trimIndent()
        val parsed = adapter.parseOvpnConfig(validOvpn)
        assertTrue(parsed.valid)
        assertEquals("vpn.example.com", parsed.remoteHost)
        assertEquals(1194, parsed.remotePort)
        assertEquals("udp", parsed.transportProto)
        assertTrue(parsed.hasPrivateKey)

        val redacted = adapter.redactDiagnostic(validOvpn)
        assertFalse(redacted.contains("TOP_SECRET_KEY_MATERIAL"))
        assertTrue(redacted.contains("REDACTED"))
    }

    @Test
    fun engineSessionControllerRejectsUnreadyAndMismatchedProtocols() = runTest {
        val controller = NativeCoreManager.defaultEngineController(rootLicenseGplCompatible = false)
        assertNull(controller.selectCompatibleAdapter(ProtocolType.OPENVPN, listOf("arm64-v8a"), requireFullTun = true))

        val openVpn = controller.registeredAdapters().first { it.engineId == "openvpn3_core" }
        val mismatched = EngineProfileConfig("m1", "SOCKS5", ProtocolType.SOCKS5, "198.51.100.5", 1080)
        val result = controller.startSession(openVpn, mismatched, listOf("arm64-v8a"))
        assertTrue(result.isFailure)
    }

    private fun proxy(
        id: String,
        host: String,
        cc: String,
        source: ServerSourceType,
        latency: Int
    ) = ProxyProfileEntity(
        id = id,
        name = "Proxy $id",
        protocol = ProtocolType.SOCKS5.name,
        sourceType = source.name,
        host = host,
        port = 1080,
        countryCode = cc,
        countryName = cc,
        city = "City",
        latencyMs = latency,
        verificationStatus = "TCP_REACHABLE"
    )
}
