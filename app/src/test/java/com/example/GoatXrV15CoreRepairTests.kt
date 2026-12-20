package com.example

import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.EngineErrorCode
import com.example.data.model.IpLocationResult
import com.example.data.model.IpLocationSourceStatus
import com.example.data.model.LatencyBand
import com.example.data.model.LatencyColorThresholds
import com.example.data.model.NetworkPerformanceSample
import com.example.data.model.ProtocolCapabilities
import com.example.data.model.ProtocolType
import com.example.data.model.classifyLatencyBand
import com.example.data.remote.IpLocationCache
import com.example.data.remote.NetworkPerformanceMonitor
import com.example.data.remote.SmartIpIntelligence
import com.example.data.remote.SmartIpStrings
import com.example.i18n.AppLanguage
import com.example.vpn.TunEngineAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoatXrV15CoreRepairTests {

    @Test
    fun `all 11 engine error codes exist with exact missing core copy and retryability`() {
        assertEquals(11, EngineErrorCode.entries.size)

        assertEquals("VPN çekirdeği başlatılamadı.", EngineErrorCode.CORE_NOT_FOUND.title(AppLanguage.TR))
        assertEquals(
            "Bu protokol için gerekli bağlantı motoru kullanıma hazır değil.",
            EngineErrorCode.CORE_NOT_FOUND.explanation(AppLanguage.TR)
        )
        assertEquals("VPN çekirdeği başlatılamadı.", EngineErrorCode.CORE_INITIALIZATION_FAILED.title(AppLanguage.TR))

        assertFalse(EngineErrorCode.CORE_NOT_FOUND.retryable)
        assertFalse(EngineErrorCode.CORE_INITIALIZATION_FAILED.retryable)
        assertFalse(EngineErrorCode.ABI_NOT_SUPPORTED.retryable)
        assertFalse(EngineErrorCode.SOCKS_VERSION_MISMATCH.retryable)
        assertFalse(EngineErrorCode.UDP_UNSUPPORTED.retryable)

        assertTrue(EngineErrorCode.VPN_PERMISSION_DENIED.retryable)
        assertTrue(EngineErrorCode.TUN_INTERFACE_FAILED.retryable)
        assertTrue(EngineErrorCode.SOCKS_HANDSHAKE_FAILED.retryable)
        assertTrue(EngineErrorCode.DNS_ROUTE_FAILED.retryable)
        assertTrue(EngineErrorCode.EXIT_IP_VERIFICATION_FAILED.retryable)
        assertTrue(EngineErrorCode.TUNNEL_VERIFICATION_FAILED.retryable)
    }

    @Test
    fun `protocol capabilities honestly restrict socks4 socks4a and socks5 udp`() {
        val socks4 = ProtocolCapabilities.resolve(
            protocol = ProtocolType.SOCKS4,
            engineAvailable = true,
            isSocks4a = false,
            verifiedUdpAssociate = true // Must still remain false for SOCKS4
        )
        assertTrue(socks4.tcpOnlyMode)
        assertFalse(socks4.udpSupported)
        assertFalse(socks4.authenticationSupported)
        assertFalse(socks4.domainNameSupported)
        assertEquals("SOCKS4 • TCP-only", socks4.modeBadge)

        val socks4a = ProtocolCapabilities.resolve(
            protocol = ProtocolType.SOCKS4,
            engineAvailable = true,
            isSocks4a = true,
            verifiedUdpAssociate = true
        )
        assertTrue(socks4a.tcpOnlyMode)
        assertFalse(socks4a.udpSupported)
        assertFalse(socks4a.authenticationSupported)
        assertTrue(socks4a.domainNameSupported)
        assertEquals("SOCKS4a • TCP-only", socks4a.modeBadge)

        val socks5TcpOnly = ProtocolCapabilities.resolve(
            protocol = ProtocolType.SOCKS5,
            engineAvailable = true,
            verifiedUdpAssociate = false
        )
        assertTrue(socks5TcpOnly.tcpOnlyMode)
        assertFalse(socks5TcpOnly.udpSupported)
        assertTrue(socks5TcpOnly.authenticationSupported)
        assertEquals("SOCKS5 • TCP-only", socks5TcpOnly.modeBadge)

        val socks5Udp = ProtocolCapabilities.resolve(
            protocol = ProtocolType.SOCKS5,
            engineAvailable = true,
            verifiedUdpAssociate = true
        )
        assertFalse(socks5Udp.tcpOnlyMode)
        assertTrue(socks5Udp.udpSupported)
        assertEquals("SOCKS5 • TCP+UDP", socks5Udp.modeBadge)

        val missingEngine = ProtocolCapabilities.resolve(
            protocol = ProtocolType.WIREGUARD,
            engineAvailable = false
        )
        assertFalse(missingEngine.tcpSupported)
        assertFalse(missingEngine.udpSupported)
        assertNotNull(missingEngine.unavailableReason)
    }

    @Test
    fun `tun engine adapter reports missing native core and unsupported abi honestly`() {
        val unbundled = TunEngineAdapter.inspectCoreStatus(
            protocol = ProtocolType.SOCKS4,
            supportedAbis = listOf("arm64-v8a"),
            isNativeLoadedOverride = false
        )
        assertFalse(unbundled.isLoaded)
        assertEquals("arm64-v8a", unbundled.activeAbi)
        assertEquals(EngineErrorCode.CORE_NOT_FOUND, unbundled.errorCode)

        val badAbi = TunEngineAdapter.inspectCoreStatus(
            protocol = ProtocolType.SOCKS5,
            supportedAbis = listOf("mips64"),
            isNativeLoadedOverride = true
        )
        assertFalse(badAbi.isLoaded)
        assertNull(badAbi.activeAbi)
        assertEquals(EngineErrorCode.ABI_NOT_SUPPORTED, badAbi.errorCode)

        assertEquals(
            EngineErrorCode.CORE_NOT_FOUND,
            TunEngineAdapter.resolveEngineErrorCode(
                category = ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
                detail = "TUN_ENGINE_START_FAILED",
                isNativeLoaded = false
            )
        )
        assertEquals(
            EngineErrorCode.SOCKS_VERSION_MISMATCH,
            TunEngineAdapter.resolveEngineErrorCode(
                category = ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
                detail = "non-SOCKS version mismatch"
            )
        )
    }

    @Test
    fun `smart ip cache honors 12 hour ttl and rejects private or malformed payloads`() {
        var now = 1_000_000L
        val cache = IpLocationCache(clockMs = { now })

        val sample = IpLocationResult(
            ipAddress = "185.40.232.10",
            continentCode = "EU",
            continentName = "Europe",
            countryCode = "NL",
            countryName = "Netherlands",
            nativeCountryName = "Nederland",
            regionCode = "NH",
            regionName = "North Holland",
            city = "Amsterdam",
            flag = "nl",
            verified = true,
            timestamp = now,
            sourceStatus = IpLocationSourceStatus.BACKEND_VERIFIED
        )
        cache.put(sample)

        // Valid within 12 hours
        now += 11L * 60L * 60L * 1000L
        val cached = cache.getValid("185.40.232.10")
        assertNotNull(cached)
        assertEquals(IpLocationSourceStatus.CACHED, cached?.sourceStatus)
        assertEquals("Amsterdam", cached?.city)

        // Expired after 12 hours
        now += 2L * 60L * 60L * 1000L
        assertNull(cache.getValid("185.40.232.10"))

        // Public IP validation rejects loopback / private / empty
        assertTrue(SmartIpIntelligence.isValidPublicIp("1.1.1.1"))
        assertFalse(SmartIpIntelligence.isValidPublicIp("127.0.0.1"))
        assertFalse(SmartIpIntelligence.isValidPublicIp("192.168.1.5"))
        assertFalse(SmartIpIntelligence.isValidPublicIp("10.0.0.2"))
        assertFalse(SmartIpIntelligence.isValidPublicIp(""))

        // Exact UI strings
        assertEquals("Smart IP Recognition", SmartIpStrings.FEATURE_NAME)
        assertEquals("VPN bağlantısı yok.", SmartIpStrings.DISCONNECTED_TR)
        assertEquals("IP konumu doğrulanamadı.", SmartIpStrings.LOOKUP_FAILED_TR)
    }

    @Test
    fun `smart ip parser handles valid and unverified backend json without guessing country`() {
        val validJson = """
            {"ip":"91.198.174.192","continentCode":"EU","continentName":"Europe","countryCode":"NL","countryName":"Netherlands","countryNameNative":"Nederland","regionCode":"NH","regionName":"North Holland","city":"Amsterdam"}
        """.trimIndent()
        val parsed = SmartIpIntelligence.parseBackendPayload(validJson, fallbackIp = "")
        assertTrue(parsed.verified)
        assertEquals("NL", parsed.countryCode)
        assertEquals("nl", parsed.flag)
        assertEquals("Nederland", parsed.nativeCountryName)
        assertEquals("Amsterdam, North Holland, Netherlands", parsed.formattedRegionOrUnknown())
        assertEquals(IpLocationSourceStatus.BACKEND_VERIFIED, parsed.sourceStatus)

        val invalidJson = """{"ip":"91.198.174.192","countryCode":"UN"}"""
        val unverified = SmartIpIntelligence.parseBackendPayload(invalidJson, fallbackIp = "91.198.174.192")
        assertFalse(unverified.verified)
        assertTrue(unverified.isUnknownCountry)
        assertEquals("Bilinmiyor", unverified.formattedRegionOrUnknown())
        assertEquals(IpLocationSourceStatus.UNAVAILABLE, unverified.sourceStatus)

        val broken = SmartIpIntelligence.parseBackendPayload("{broken", fallbackIp = "1.1.1.1")
        assertFalse(broken.verified)
        assertEquals(IpLocationSourceStatus.UNAVAILABLE, broken.sourceStatus)
    }

    @Test
    fun `network performance monitor computes real stats and never maps packet loss to zero ms`() {
        val disconnected = NetworkPerformanceMonitor.buildReport(
            connected = false,
            protocolLabel = "SOCKS4",
            isTcpOnly = true,
            samples = listOf(NetworkPerformanceSample(rttMs = 45, timestampMs = 1L)),
            ipLocation = IpLocationResult(ipAddress = "1.1.1.1", verified = true)
        )
        assertFalse(disconnected.connected)
        assertTrue(disconnected.samples.isEmpty())
        assertEquals("Bağlı değil", disconnected.stabilityLabelTr)
        assertEquals(IpLocationSourceStatus.DISCONNECTED, disconnected.ipLocation.sourceStatus)

        val samples = listOf(
            NetworkPerformanceSample(rttMs = 60, timestampMs = 1000L),
            NetworkPerformanceSample(rttMs = null, timestampMs = 2000L, packetLost = true),
            NetworkPerformanceSample(rttMs = 100, timestampMs = 3000L),
            NetworkPerformanceSample(rttMs = 80, timestampMs = 4000L)
        )
        val connected = NetworkPerformanceMonitor.buildReport(
            connected = true,
            protocolLabel = "SOCKS5",
            isTcpOnly = true,
            samples = samples,
            ipLocation = IpLocationResult(ipAddress = "185.40.232.10", countryCode = "NL", verified = true)
        )
        assertTrue(connected.connected)
        assertEquals(80, connected.averageMs) // (60+100+80)/3, NOT divided by 4 with 0 ms!
        assertEquals(60, connected.minMs)
        assertEquals(100, connected.maxMs)
        assertEquals(30, connected.jitterMs) // avg(|100-60|, |80-100|) = 30
        assertEquals(25, connected.packetLossPercent) // 1 of 4 lost

        val thresholds = LatencyColorThresholds(greenMaxMs = 80, amberMaxMs = 150)
        assertEquals(LatencyBand.GREEN, classifyLatencyBand(samples[0], true, thresholds))
        assertEquals(LatencyBand.LOSS, classifyLatencyBand(samples[1], true, thresholds))
        assertEquals(LatencyBand.AMBER, classifyLatencyBand(samples[2], true, thresholds))
        assertEquals(
            LatencyBand.RED,
            classifyLatencyBand(NetworkPerformanceSample(rttMs = 180, timestampMs = 5L), true, thresholds)
        )
        assertEquals(LatencyBand.INACTIVE, classifyLatencyBand(samples[0], false, thresholds))
    }
}
