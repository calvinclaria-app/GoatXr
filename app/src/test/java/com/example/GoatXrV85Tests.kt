package com.example

import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ApiResponseFormat
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState
import com.example.data.model.DiagnosticRedactor
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.GoatXrPolicyConstants
import com.example.data.remote.ProxyGeoCache
import com.example.data.remote.ProxyProviderRepository
import com.example.features.FeatureAvailabilityStatus
import com.example.features.V122FeatureRoadmap
import com.example.ui.screens.ServerLocationCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.net.ssl.SSLException

class GoatXrV85Tests {

    @Test
    fun `default exit policy blocks DE and never falsely blocks UN or blank`() {
        val policy = GeoPolicyConfig()
        assertTrue(policy.blockedExitCountries.contains("DE"))
        assertTrue(GeoAccessService.isCountryBlocked("DE", policy.blockedExitCountries))
        assertTrue(GeoAccessService.isCountryBlocked("de", policy.blockedExitCountries))
        assertFalse(GeoAccessService.isCountryBlocked("US", policy.blockedExitCountries))
        assertFalse(GeoAccessService.isCountryBlocked("UN", policy.blockedExitCountries))
        assertFalse(GeoAccessService.isCountryBlocked("XX", policy.blockedExitCountries))
        assertFalse(GeoAccessService.isCountryBlocked("", policy.blockedExitCountries))
        assertFalse(GeoAccessService.isCountryBlocked(null, policy.blockedExitCountries))
    }

    @Test
    fun `region policy never blocks solely on device locale when network country is missing`() {
        val activePolicy = GeoPolicyConfig(policyEnabled = true, legalReviewApproved = true)
        val decision = GeoAccessService.evaluateAccessDecision(
            networkCountryCode = "UN",
            networkCountryName = "Unknown",
            publicIp = "",
            secondaryLocaleCountry = "DE",
            policy = activePolicy
        )
        assertTrue(decision is GeoPolicyDecision.VerificationError)

        val allowedWithLocaleMismatch = GeoAccessService.evaluateAccessDecision(
            networkCountryCode = "US",
            networkCountryName = "United States",
            publicIp = "203.0.113.10",
            secondaryLocaleCountry = "DE",
            policy = activePolicy
        )
        assertTrue(allowedWithLocaleMismatch is GeoPolicyDecision.Allowed)
        assertTrue((allowedWithLocaleMismatch as GeoPolicyDecision.Allowed).localeMismatchWarning)

        val blocked = GeoAccessService.evaluateAccessDecision(
            networkCountryCode = "DE",
            networkCountryName = "Germany",
            publicIp = "198.51.100.22",
            secondaryLocaleCountry = "US",
            policy = activePolicy
        )
        assertTrue(blocked is GeoPolicyDecision.Blocked)
    }

    @Test
    fun `proxy geo cache honors TTL expiration and Unknown honesty`() {
        var now = 1_000_000L
        val cache = ProxyGeoCache(ttlMs = 60_000L, clockMs = { now })

        cache.putCached(
            ipOrHost = "203.0.113.5",
            countryCode = "NL",
            countryName = "Netherlands",
            city = "Amsterdam"
        )
        val hit = cache.getCached("203.0.113.5")
        assertNotNull(hit)
        assertEquals("NL", hit?.countryCode)
        assertFalse(hit!!.isUnknown)

        // Advance past TTL -> expires cleanly
        now += 61_000L
        assertNull(cache.getCached("203.0.113.5"))

        // Invalid country stays UN / Unknown
        val unknown = cache.putCached(
            ipOrHost = "203.0.113.9",
            countryCode = "XX",
            countryName = "FakeLand"
        )
        assertNotNull(unknown)
        assertEquals("UN", unknown?.countryCode)
        assertEquals("Unknown", unknown?.countryName)
        assertTrue(unknown!!.isUnknown)

        // Private/local IPs rejected from public lookup
        assertFalse(ProxyGeoCache.isPublicIpLiteral("127.0.0.1"))
        assertFalse(ProxyGeoCache.isPublicIpLiteral("192.168.1.1"))
        assertFalse(ProxyGeoCache.isPublicIpLiteral("10.0.0.1"))
        assertTrue(ProxyGeoCache.isPublicIpLiteral("1.1.1.1"))
    }

    @Test
    fun `proxy provider validates content type and classifies TLS packet header failure honestly`() {
        val htmlErr = ProxyProviderRepository.validateContentTypeAndBody(
            contentType = "text/html; charset=utf-8",
            rawText = "<!DOCTYPE html><html><body>Rate limited</body></html>",
            expectedFormat = ApiResponseFormat.PLAIN_TEXT
        )
        assertNotNull(htmlErr)

        val mismatchJson = ProxyProviderRepository.validateContentTypeAndBody(
            contentType = "text/plain",
            rawText = "1.2.3.4:8080",
            expectedFormat = ApiResponseFormat.JSON_ARRAY
        )
        assertNotNull(mismatchJson)

        val mismatchText = ProxyProviderRepository.validateContentTypeAndBody(
            contentType = "application/json",
            rawText = "[{\"ip\":\"1.2.3.4\",\"port\":8080}]",
            expectedFormat = ApiResponseFormat.PLAIN_TEXT
        )
        assertNotNull(mismatchText)

        assertNull(
            ProxyProviderRepository.validateContentTypeAndBody(
                contentType = "text/plain",
                rawText = "http://203.0.113.4:8080",
                expectedFormat = ApiResponseFormat.PLAIN_TEXT
            )
        )

        val tlsMsg = ProxyProviderRepository.classifyTlsFailure(
            SSLException("Unable to parse TLS packet header")
        )
        assertTrue(tlsMsg.contains("TLS"))
        assertTrue(tlsMsg.contains("açık tutuldu"))
    }

    @Test
    fun `proxy parser keeps JSON and plain text separate without fabricating countries`() {
        val repo = ProxyProviderRepository()
        val textSource = ApiSourceEntity(
            id = "src_text",
            name = "ProxyScrape Text",
            url = "https://api.proxyscrape.com/v4/free-proxy-list/get?format=text",
            responseFormat = ApiResponseFormat.PLAIN_TEXT.name
        )
        val parsedText = repo.parseResponse(
            rawText = "socks5://203.0.113.11:1080\nhttp://203.0.113.12:8080",
            format = ApiResponseFormat.PLAIN_TEXT,
            source = textSource
        )
        assertEquals(2, parsedText.size)
        assertTrue(parsedText.all { it.countryCode == "UN" && it.countryName == "Unknown" })

        val jsonSource = ApiSourceEntity(
            id = "src_json",
            name = "ProxyScrape JSON",
            url = "https://cdn.jsdelivr.net/gh/proxyscrape/free-proxy-list@main/proxies/all/data.json",
            responseFormat = ApiResponseFormat.JSON_ARRAY.name
        )
        val parsedJson = repo.parseResponse(
            rawText = """[{"ip":"203.0.113.20","port":443,"protocol":"https","country":"NL","city":"Amsterdam"}]""",
            format = ApiResponseFormat.JSON_ARRAY,
            source = jsonSource
        )
        assertEquals(1, parsedJson.size)
        assertEquals("NL", parsedJson.first().countryCode)
        assertEquals("HTTPS", parsedJson.first().protocol)
    }

    @Test
    fun `DE exit policy hides auto-scanned endpoints and keeps manual DE profile retained and blocked`() {
        val autoDe = ProxyProfileEntity(
            id = "auto_de",
            name = "Auto DE",
            protocol = "HTTPS",
            host = "198.51.100.5",
            port = 443,
            sourceType = "FREE_PROXY_API",
            countryCode = "DE",
            countryName = "Germany"
        )
        val manualDe = ProxyProfileEntity(
            id = "manual_de",
            name = "Manual DE",
            protocol = "HTTPS",
            host = "198.51.100.6",
            port = 443,
            sourceType = "USER_OWNED",
            countryCode = "DE",
            countryName = "Germany"
        )
        val autoNl = ProxyProfileEntity(
            id = "auto_nl",
            name = "Auto NL",
            protocol = "HTTPS",
            host = "198.51.100.7",
            port = 443,
            sourceType = "FREE_PROXY_API",
            countryCode = "NL",
            countryName = "Netherlands"
        )
        val entries = ServerLocationCatalog.buildEntries(
            proxies = listOf(autoDe, manualDe, autoNl),
            vpns = emptyList(),
            testingIds = emptySet(),
            blockedExitCountries = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
        )

        assertNull(entries.firstOrNull { it.id == "auto_de" })
        val keptManual = entries.firstOrNull { it.id == "manual_de" }
        assertNotNull(keptManual)
        assertTrue(keptManual!!.isPolicyBlocked)
        assertFalse(keptManual.isEngineConnectable)

        val keptNl = entries.firstOrNull { it.id == "auto_nl" }
        assertNotNull(keptNl)
        assertFalse(keptNl!!.isPolicyBlocked)
    }

    @Test
    fun `connection state machine contains all explicit V8_5 states and predicates`() {
        val expected = listOf(
            ConnectionState.DISCONNECTED,
            ConnectionState.SCANNING,
            ConnectionState.SERVER_SELECTED,
            ConnectionState.CONNECTING,
            ConnectionState.AUTHENTICATING,
            ConnectionState.HANDSHAKE_VERIFICATION,
            ConnectionState.CONNECTED,
            ConnectionState.RECONNECTING,
            ConnectionState.CONNECTION_FAILED,
            ConnectionState.REGION_RESTRICTED,
            ConnectionState.PROFILE_BLOCKED
        )
        assertTrue(expected.isNotEmpty())
        assertTrue(ConnectionState.CONNECTION_FAILED.isFailure)
        assertTrue(ConnectionState.REGION_RESTRICTED.isFailure)
        assertTrue(ConnectionState.PROFILE_BLOCKED.isFailure)
        assertFalse(ConnectionState.CONNECTED.isFailure)
        assertTrue(ConnectionState.AUTHENTICATING.isInProgress)
        assertTrue(ConnectionState.HANDSHAKE_VERIFICATION.isInProgress)
    }

    @Test
    fun `diagnostic technical report strictly redacts secrets and preserves required Turkish policy copy`() {
        val report = DiagnosticRedactor.buildTechnicalReport(
            state = ConnectionState.CONNECTION_FAILED.name,
            errorCategory = ConnectionErrorCategory.AUTHENTICATION_FAILURE,
            serverHost = "203.0.113.55",
            serverPort = 1080,
            protocol = "SOCKS5",
            countryCode = "NL",
            exitVerified = false,
            detail = "password=SuperSecret123 token=abcXYZ999 Bearer eyJhbGciOiJIUzI1NiJ9"
        )
        assertFalse(report.contains("SuperSecret123"))
        assertFalse(report.contains("abcXYZ999"))
        assertFalse(report.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertTrue(report.contains("[REDACTED]"))
        assertTrue(report.contains("tls_verification=STRICT_ENABLED"))

        assertEquals(
            "Bu sunucu çıkış ülkesi mevcut bağlantı politikası nedeniyle kullanılamıyor.",
            GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR
        )
        assertEquals(
            "Önce bir sunucu seçmelisiniz.",
            GoatXrPolicyConstants.NO_SERVER_SELECTED_MESSAGE_TR
        )
        assertEquals(
            "YASAKLI BÖLGE Bu bölgede uygulama bağlantı hizmetleri kullanılamıyor.",
            GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
        )
    }

    @Test
    fun `V12_2 roadmap exposes all 6 modules honestly as non-operational`() {
        val names = V122FeatureRoadmap.modules.map { it.name }.toSet()
        assertEquals(
            setOf("Ghost Mode", "Dimension Switch", "Kill Switch", "Double Tunnel", "Goat Shield", "Wine Protocol"),
            names
        )
        V122FeatureRoadmap.modules.forEach { module ->
            assertFalse("Planned/partial module must not claim operational: ${module.name}", V122FeatureRoadmap.isOperational(module.id))
            assertTrue(module.status != FeatureAvailabilityStatus.AVAILABLE)
        }
    }
}
