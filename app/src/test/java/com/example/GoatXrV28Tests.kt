package com.example

import android.os.Build
import com.example.data.local.GoatXrDatabase
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ApiResponseFormat
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionErrorClassifier
import com.example.data.model.DiagnosticRecoveryAction
import com.example.data.model.ProtocolType
import com.example.data.model.ProxyPingState
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.ProxyProviderRepository
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStrings
import com.example.i18n.GoatStringsRegistry
import com.example.ui.components.CountryFlagUtils
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.ThemeConfiguration
import com.example.vpn.TunDnsPacketCodec
import com.example.vpn.VpnEngineCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLHandshakeException

class GoatXrV28Tests {

    // 1. Country code normalization
    @Test
    fun `country code normalization lowercases valid ISO codes and rejects invalid inputs`() {
        assertEquals("tr", CountryFlagUtils.normalizeIsoCode("TR"))
        assertEquals("us", CountryFlagUtils.normalizeIsoCode(" us "))
        assertEquals("de", CountryFlagUtils.normalizeIsoCode("De"))

        assertNull(CountryFlagUtils.normalizeIsoCode(null))
        assertNull(CountryFlagUtils.normalizeIsoCode(""))
        assertNull(CountryFlagUtils.normalizeIsoCode("USA"))
        assertNull(CountryFlagUtils.normalizeIsoCode("T"))
        assertNull(CountryFlagUtils.normalizeIsoCode("12"))
        assertNull(CountryFlagUtils.normalizeIsoCode("UN"))
        assertNull(CountryFlagUtils.normalizeIsoCode("XX"))
        assertNull(CountryFlagUtils.normalizeIsoCode("EU"))
    }

    // 2. SVG flag URL generation
    @Test
    fun `svg flag url uses RestCountries v5 lowercase svg endpoint`() {
        assertEquals("https://flags.restcountries.com/v5/svg/tr.svg", CountryFlagUtils.buildFlagSvgUrl("TR"))
        assertEquals("https://flags.restcountries.com/v5/svg/us.svg", CountryFlagUtils.buildFlagSvgUrl("us"))
        assertEquals("https://flags.restcountries.com/v5/svg/de.svg", CountryFlagUtils.buildFlagSvgUrl("DE"))
        assertEquals("https://flags.restcountries.com/v5/svg/fr.svg", CountryFlagUtils.buildFlagSvgUrl("FR"))
    }

    // 3. Flag loading fallback (invalid / placeholder / unknown returns null safely without locale inference)
    @Test
    fun `flag fallback never guesses from device locale and returns null for unknown codes`() {
        val oldLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertNull(CountryFlagUtils.buildFlagSvgUrl("UN"))
            assertNull(CountryFlagUtils.buildFlagSvgUrl("Unknown"))
            assertNull(CountryFlagUtils.buildFlagSvgUrl("🇹🇷"))
            assertFalse(CountryFlagUtils.isValidIsoCode("UN"))
        } finally {
            Locale.setDefault(oldLocale)
        }
    }

    // 4. Proxy plain-text parsing
    @Test
    fun `proxy plain text parser handles valid lines, ignores comments, rejects local IPs, and marks unknown metadata`() {
        val repo = ProxyProviderRepository()
        val source = ProxyProviderRepository.builtInProxyScrapeSources().first()
        val rawText = """
            # Comment line
            socks5://185.10.20.30:1080
            http://198.51.100.44:8080
            127.0.0.1:8080
            10.0.0.5:3128
            malformed-line
            203.0.113.10:3128
        """.trimIndent()

        val parsed = repo.parseResponse(rawText, ApiResponseFormat.PLAIN_TEXT, source)
        assertEquals(3, parsed.size)

        val socks = parsed[0]
        assertEquals("SOCKS5", socks.protocol)
        assertEquals("185.10.20.30", socks.host)
        assertEquals(1080, socks.port)
        assertEquals("UN", socks.countryCode)
        assertEquals("Unknown", socks.countryName)
        assertEquals("Unknown", socks.city)
        assertEquals("Unknown", socks.anonymity)
        assertEquals(GoatXrDatabase.PROXYSCRAPE_TEXT_NAME, socks.providerName)

        val noProto = parsed[2]
        assertEquals("Unknown", noProto.protocol)
        assertEquals("203.0.113.10", noProto.host)
        assertEquals(3128, noProto.port)
    }

    // 5. Proxy JSON parsing
    @Test
    fun `proxy json parser normalizes ProxyScrape json array and nested ip_data safely`() {
        val repo = ProxyProviderRepository()
        val source = ProxyProviderRepository.builtInProxyScrapeSources()[1]
        val jsonPayload = """
            {
              "proxies": [
                {
                  "proxy": "http://198.51.100.22:8080",
                  "protocol": "http",
                  "ip": "198.51.100.22",
                  "port": 8080,
                  "anonymity": "elite",
                  "ip_data": {
                    "country": "Netherlands",
                    "countryCode": "NL",
                    "city": "Amsterdam"
                  }
                },
                {
                  "ip": "203.0.113.99",
                  "port": 1080,
                  "protocol": "socks5"
                },
                {
                  "ip": "192.168.1.5",
                  "port": 8080,
                  "protocol": "http"
                }
              ]
            }
        """.trimIndent()

        val parsed = repo.parseResponse(jsonPayload, ApiResponseFormat.JSON_ARRAY, source)
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals("HTTP", first.protocol)
        assertEquals("NL", first.countryCode)
        assertEquals("Netherlands", first.countryName)
        assertEquals("Amsterdam", first.city)
        assertEquals("Elite", first.anonymity)
        assertEquals(GoatXrDatabase.PROXYSCRAPE_JSON_NAME, first.providerName)

        val second = parsed[1]
        assertEquals("SOCKS5", second.protocol)
        assertEquals("UN", second.countryCode)
        assertEquals("Unknown", second.countryName)
        assertEquals("Unknown", second.city)
        assertEquals("Unknown", second.anonymity)
    }

    // 6. Duplicate proxy detection & source deduplication
    @Test
    fun `duplicate proxy detection merges metadata and attributes both providers`() {
        val sources = ProxyProviderRepository.builtInProxyScrapeSources()
        val duplicatedSourceList = listOf(sources[0], sources[0].copy(id = "dup"), sources[1])
        assertEquals(2, ProxyProviderRepository.deduplicateSourcesByUrl(duplicatedSourceList).size)

        val p1 = ProxyProfileEntity(
            id = "a",
            name = "Text",
            protocol = "SOCKS5",
            host = "198.51.100.5",
            port = 1080,
            providerName = "Provider A",
            countryCode = "UN",
            countryName = "Unknown",
            city = "Unknown"
        )
        val p2 = ProxyProfileEntity(
            id = "b",
            name = "JSON",
            protocol = "SOCKS5",
            host = "198.51.100.5",
            port = 1080,
            providerName = "Provider B",
            countryCode = "DE",
            countryName = "Germany",
            city = "Frankfurt"
        )
        val merged = ProxyProviderRepository.deduplicateProxiesAcrossProviders(listOf(p1, p2))
        assertEquals(1, merged.size)
        assertEquals("DE", merged.first().countryCode)
        assertEquals("Frankfurt", merged.first().city)
        assertTrue(merged.first().providerName.contains("Provider B"))
        assertTrue(merged.first().providerName.contains("Provider A"))
    }

    // 7. Provider failure isolation
    @Test
    fun `provider failure isolation keeps working provider results when another provider fails or rate limits`() = runBlocking {
        val mockClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                if (url == GoatXrDatabase.PROXYSCRAPE_TEXT_URL) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    val json = """[{"ip":"203.0.113.77","port":1080,"protocol":"socks5","countryCode":"US","countryName":"United States","city":"New York"}]"""
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            })
            .build()

        val repo = ProxyProviderRepository(httpClient = mockClient)
        val result = repo.refreshProviders(ProxyProviderRepository.builtInProxyScrapeSources(), forceRefresh = true)

        assertEquals(1, result.successCount)
        assertEquals(1, result.failureCount)
        assertEquals(1, result.mergedProxies.size)
        assertEquals("203.0.113.77", result.mergedProxies.first().host)
    }

    // 8. Automatic ping timeout, caching, and cancellation
    @Test
    fun `auto ping handles local reachability, caching, invalid rejection, and cancellation cleanly`() = runBlocking {
        val repo = ProxyProviderRepository()
        // Invalid/private host fails without hanging
        val invalid = repo.measureTcpPing("127.0.0.1", 8080)
        assertEquals(ProxyPingState.FAILED, invalid.pingState)
        assertNull(invalid.latencyMs)

        // Timeout test against unroutable TEST-NET-1 with short timeout (note public IP guard allows TEST-NET-1)
        val timedOut = repo.measureTcpPing("198.51.100.254", 65432, timeoutMs = 150)
        assertTrue(timedOut.pingState == ProxyPingState.TIMEOUT || timedOut.pingState == ProxyPingState.FAILED)
        assertNull(timedOut.latencyMs)

        // Cached entry should return fromCache = true within 60s
        val cachedAgain = repo.measureTcpPing("198.51.100.254", 65432, timeoutMs = 150, forceRefresh = false)
        assertTrue(cachedAgain.fromCache)

        // Coroutine cancellation stops batch ping cleanly
        val job = Job()
        val scope = CoroutineScope(Dispatchers.IO + job)
        var completed = false
        val launched = scope.launch {
            repo.measureTcpPing("203.0.113.250", 65431, timeoutMs = 3000, forceRefresh = true)
            completed = true
        }
        job.cancel(CancellationException("User left screen"))
        launched.join()
        assertFalse(completed)
        scope.cancel()
    }

    // 9. Turkish localization completeness & default language
    @Test
    fun `turkish is default language and all GoatStrings fields are populated cleanly without stale branding`() {
        val defaultPrefs = UserPreferencesSnapshot()
        assertEquals(AppLanguage.TR, defaultPrefs.language)

        val tr = GoatStringsRegistry.resolve(AppLanguage.TR)
        val en = GoatStringsRegistry.resolve(AppLanguage.EN)
        assertEquals("tr", tr.languageCode)
        assertEquals("en", en.languageCode)

        // Reflection ensures zero empty translation fields in TR or EN
        val stringGetters = GoatStrings::class.java.declaredMethods
            .filter { it.name.startsWith("get") && it.parameterCount == 0 && it.returnType == String::class.java }
        assertTrue(stringGetters.size > 100)
        stringGetters.forEach { getter ->
            val trVal = getter.invoke(tr) as? String ?: ""
            val enVal = getter.invoke(en) as? String ?: ""
            assertTrue("Empty TR string for ${getter.name}", trVal.isNotBlank())
            assertTrue("Empty EN string for ${getter.name}", enVal.isNotBlank())
            assertFalse("Stale branding in TR ${getter.name}", trVal.contains("ChillyProxy", ignoreCase = true))
            assertFalse("Stale branding in EN ${getter.name}", enVal.contains("ChillyProxy", ignoreCase = true))
        }

        // Verify fallback chain target -> EN -> TR
        assertEquals("EN_TEXT", GoatStringsRegistry.fallbackText("", "EN_TEXT", "TR_TEXT"))
        assertEquals("TR_TEXT", GoatStringsRegistry.fallbackText("", "", "TR_TEXT"))
    }

    // 10. Theme configuration defaults & enum completeness (DataStore persistence verified in GoatXrV28RobolectricTests)
    @Test
    fun `material ui is default theme and all 5 theme styles plus card colors are preserved`() {
        val snapshot = UserPreferencesSnapshot()
        assertEquals(GoatThemeStyle.MATERIAL_UI, snapshot.themeConfig.themeStyle)
        assertEquals(AppLanguage.TR, snapshot.language)
        assertFalse(snapshot.languageExplicitlySelected)
        assertEquals(5, GoatThemeStyle.entries.size)
        assertTrue(GoatCardColor.entries.size >= 9)

        val customized = ThemeConfiguration().copy(
            themeStyle = GoatThemeStyle.GLASS_AERO,
            cardColor = GoatCardColor.CYAN
        )
        assertEquals(GoatThemeStyle.GLASS_AERO, customized.themeStyle)
        assertEquals(GoatCardColor.CYAN, customized.cardColor)
    }

    // 11. Connection error classification (13 original + V5.0 §8 categories)
    @Test
    fun `connection error classifier maps all structured categories with TR and EN explanations`() {
        assertTrue(ConnectionErrorCategory.entries.size >= 24)

        val samples = listOf(
            ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION to ConnectionErrorClassifier.classify(isGeoBlocked = true),
            ConnectionErrorCategory.PROXY_UNAVAILABLE to ConnectionErrorClassifier.classify(throwable = ConnectException("Connection failed")),
            ConnectionErrorCategory.CONNECTION_REFUSED to ConnectionErrorClassifier.classify(throwable = ConnectException("Connection refused")),
            ConnectionErrorCategory.CONNECTION_TIMEOUT to ConnectionErrorClassifier.classify(throwable = SocketTimeoutException("Read timed out")),
            ConnectionErrorCategory.AUTHENTICATION_FAILURE to ConnectionErrorClassifier.classify(httpStatusCode = 407, detail = "HTTP 407 Proxy Auth Required"),
            ConnectionErrorCategory.UNSUPPORTED_PROTOCOL to ConnectionErrorClassifier.classify(isUnsupportedProtocol = true),
            ConnectionErrorCategory.INVALID_PROXY_CONFIG to ConnectionErrorClassifier.classify(isInvalidConfig = true),
            ConnectionErrorCategory.DNS_RESOLUTION_FAILURE to ConnectionErrorClassifier.classify(throwable = UnknownHostException("Unable to resolve host")),
            ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE to ConnectionErrorClassifier.classify(throwable = SSLHandshakeException("Cert mismatch")),
            ConnectionErrorCategory.VPN_PERMISSION_DENIED to ConnectionErrorClassifier.classify(isVpnPermissionDenied = true),
            ConnectionErrorCategory.TUN_INTERFACE_FAILURE to ConnectionErrorClassifier.classify(isTunFailure = true),
            ConnectionErrorCategory.SOCKET_PROTECTION_FAILURE to ConnectionErrorClassifier.classify(isSocketProtectionFailure = true),
            ConnectionErrorCategory.NETWORK_UNAVAILABLE to ConnectionErrorClassifier.classify(isNetworkUnavailable = true),
            ConnectionErrorCategory.REMOTE_SERVER_REJECTION to ConnectionErrorClassifier.classify(detail = "Request rejected by server"),
            ConnectionErrorCategory.UNKNOWN to ConnectionErrorClassifier.classify(detail = "Unexpected socket state")
        )

        samples.forEach { (expected, diag) ->
            assertEquals(expected, diag.category)
            assertTrue(expected.localizedTitle(AppLanguage.TR).isNotBlank())
            assertTrue(expected.localizedTitle(AppLanguage.EN).isNotBlank())
            assertTrue(expected.localizedExplanation(AppLanguage.TR).isNotBlank())
            assertTrue(expected.localizedExplanation(AppLanguage.EN).isNotBlank())
            assertTrue(expected.localizedLayer(AppLanguage.EN).isNotBlank())
            assertTrue(expected.localizedRecommendedAction(AppLanguage.EN).isNotBlank())
            assertTrue(expected.localizedRecoveryLabel(AppLanguage.TR).isNotBlank())
        }
        assertEquals(DiagnosticRecoveryAction.OPEN_DNS_SETTINGS, ConnectionErrorCategory.DNS_RESOLUTION_FAILURE.defaultRecoveryAction)
    }

    // 12. Country restriction handling (never confuse timeout with country restriction)
    @Test
    fun `country restrictions preserve DE FR BE PL RU and never misclassify timeouts as country blocks`() {
        val blocked = GeoPolicyConfig.DEFAULT_BLOCKED_ACCESS
        assertEquals(listOf("DE", "FR", "BE", "PL", "RU"), blocked)
        blocked.forEach { code -> assertTrue(GeoAccessService.isCountryBlocked(code, blocked)) }
        assertFalse(GeoAccessService.isCountryBlocked("UN", blocked))
        assertFalse(GeoAccessService.isCountryBlocked("TR", blocked))

        val timeoutDiag = ConnectionErrorClassifier.classify(
            throwable = SocketTimeoutException("connect timed out"),
            detail = "Connection timed out after 6000ms"
        )
        assertEquals(ConnectionErrorCategory.CONNECTION_TIMEOUT, timeoutDiag.category)

        val exitBlock = ConnectionErrorClassifier.classify(isExitCountryBlocked = true, detail = "DE")
        assertEquals(ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION, exitBlock.category)
        assertTrue(exitBlock.isExitCountryRestriction)
    }

    // 13. VPN engine capabilities & DNS literal validation
    @Test
    fun `vpn capabilities enforce honest protocol gating and dns ip literal validation`() {
        // HTTP/HTTPS on API 29+ (Android Q) uses VpnService.Builder.setHttpProxy + DNS relay
        assertTrue(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.HTTP, Build.VERSION_CODES.Q))
        assertTrue(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.HTTPS, 34))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.HTTP, 28))

        // SOCKS & unlinked VPN engines require tun2socks / native cores and must NOT claim full-device VPN
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.SOCKS5, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.SOCKS4, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.WIREGUARD, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.OPENVPN, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.V2RAY, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.SHADOWSOCKS, 35))
        assertFalse(VpnEngineCapabilities.supportsSystemTunRelay(ProtocolType.PPTP, 35))

        assertTrue(VpnEngineCapabilities.isValidDnsIpLiteral("1.1.1.1"))
        assertTrue(VpnEngineCapabilities.isValidDnsIpLiteral("2606:4700:4700::1111"))
        assertFalse(VpnEngineCapabilities.isValidDnsIpLiteral("not-an-ip.example"))
        assertFalse(VpnEngineCapabilities.isValidDnsIpLiteral("999.1.1.1"))
    }

    // 14. TUN DNS packet parsing & response framing (IPv4 & IPv6)
    @Test
    fun `tun dns packet codec parses ipv4 and ipv6 udp dns queries, skips tcp, and builds checksummed responses`() {
        // Build synthetic IPv4 UDP/53 packet (20-byte IP header + 8-byte UDP header + 12-byte DNS query)
        val v4Packet = ByteArray(40)
        v4Packet[0] = 0x45.toByte()
        v4Packet[3] = 40.toByte()
        v4Packet[9] = 17.toByte() // UDP
        // src 10.88.0.2 -> dst 1.1.1.1
        v4Packet[12] = 10; v4Packet[13] = 88.toByte(); v4Packet[14] = 0; v4Packet[15] = 2
        v4Packet[16] = 1; v4Packet[17] = 1; v4Packet[18] = 1; v4Packet[19] = 1
        // src port 51234 (0xC822), dst port 53 (0x0035), udp len 20
        v4Packet[20] = 0xC8.toByte(); v4Packet[21] = 0x22
        v4Packet[22] = 0x00; v4Packet[23] = 53
        v4Packet[24] = 0x00; v4Packet[25] = 20
        v4Packet[28] = 0xAB.toByte(); v4Packet[29] = 0xCD.toByte() // DNS TxID

        val parsedV4 = TunDnsPacketCodec.parseUdpDnsQuery(v4Packet, v4Packet.size)
        assertNotNull(parsedV4)
        assertEquals(4, parsedV4?.ipVersion)
        assertEquals(12, parsedV4?.dnsPayload?.size)

        val dnsResp = ByteArray(16)
        dnsResp[0] = 0xAB.toByte(); dnsResp[1] = 0xCD.toByte()
        val builtV4 = TunDnsPacketCodec.buildUdpDnsResponse(parsedV4!!, dnsResp, dnsResp.size)
        assertNotNull(builtV4)
        assertEquals(20 + 8 + 16, builtV4!!.size)
        // Src IP in response must now be 1.1.1.1 and Dst IP must be 10.88.0.2
        assertEquals(1.toByte(), builtV4[12])
        assertEquals(10.toByte(), builtV4[16])
        // Dst port in response must be 51234 (0xC822), src port 53
        assertEquals(53.toByte(), builtV4[21])
        assertEquals(0xC8.toByte(), builtV4[22])
        assertEquals(0x22.toByte(), builtV4[23])

        // Non-DNS TCP packet (protocol = 6) must return null so it isn't misparsed
        val tcpPacket = v4Packet.copyOf()
        tcpPacket[9] = 6.toByte()
        assertNull(TunDnsPacketCodec.parseUdpDnsQuery(tcpPacket, tcpPacket.size))

        // Build synthetic IPv6 UDP/53 packet (40-byte IPv6 header + 8-byte UDP + 12-byte DNS)
        val v6Packet = ByteArray(60)
        v6Packet[0] = 0x60.toByte()
        v6Packet[4] = 0x00; v6Packet[5] = 20 // payload len 20
        v6Packet[6] = 17.toByte() // next header UDP
        v6Packet[7] = 64.toByte()
        v6Packet[40] = 0xCA.toByte(); v6Packet[41] = 0xFE.toByte()
        v6Packet[42] = 0x00; v6Packet[43] = 53
        v6Packet[44] = 0x00; v6Packet[45] = 20
        v6Packet[48] = 0x11; v6Packet[49] = 0x22

        val parsedV6 = TunDnsPacketCodec.parseUdpDnsQuery(v6Packet, v6Packet.size)
        assertNotNull(parsedV6)
        assertEquals(6, parsedV6?.ipVersion)
        val builtV6 = TunDnsPacketCodec.buildUdpDnsResponse(parsedV6!!, dnsResp, dnsResp.size)
        assertNotNull(builtV6)
        assertEquals(40 + 8 + 16, builtV6!!.size)
    }
}
