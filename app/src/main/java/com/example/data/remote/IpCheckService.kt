package com.example.data.remote

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.CityVisualAsset
import com.example.data.model.SocketProtectionException
import com.example.security.KeystoreCryptoManager
import com.example.vpn.LocalSocksHttpBridge
import com.example.vpn.UpstreamProxyVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class PublicIpInfo(
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val city: String
)

/**
 * Verifies real exit IP and geolocation through the active proxy or protected socket.
 * Never fabricates IP addresses or locations.
 */
object IpCheckService {

    suspend fun fetchExitIpViaProxy(
        proxy: ProxyProfileEntity,
        connectTimeoutMs: Int = 10000,
        readTimeoutMs: Int = 12000,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Result<PublicIpInfo> = withContext(Dispatchers.IO) {
        if (proxy.host.isBlank() || proxy.port !in 1..65535) {
            return@withContext Result.failure(IllegalArgumentException("Invalid proxy host or port."))
        }
        val variant = when (proxy.protocol.uppercase()) {
            "SOCKS5" -> UpstreamProxyVariant.SOCKS5
            "SOCKS4" -> UpstreamProxyVariant.SOCKS4A
            "HTTPS" -> UpstreamProxyVariant.HTTPS
            else -> UpstreamProxyVariant.HTTP
        }
        val password = KeystoreCryptoManager.decrypt(proxy.encryptedPassword)
        val protectFailureRef = AtomicReference<SocketProtectionException?>(null)

        val bridge = LocalSocksHttpBridge(
            upstreamHost = proxy.host,
            upstreamPort = proxy.port,
            variant = variant,
            username = proxy.username,
            password = password,
            sock4UserId = proxy.sock4UserId,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs,
            relayIdleTimeoutMs = readTimeoutMs.coerceAtLeast(15_000),
            maxConcurrentClients = 8,
            socketProtector = { sock ->
                if (socketProtector == null) {
                    true
                } else {
                    val ok = socketProtector.invoke(sock)
                    if (!ok) {
                        protectFailureRef.compareAndSet(
                            null,
                            SocketProtectionException(
                                "VpnService.protect() returned false during EXIT_IP_CHECK (${proxy.protocol.uppercase()} ${proxy.host}:${proxy.port})"
                            )
                        )
                    }
                    ok
                }
            }
        )

        return@withContext try {
            val localPort = bridge.start()
            val localProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort))
            val client = OkHttpClient.Builder()
                .proxy(localProxy)
                .connectTimeout(connectTimeoutMs.coerceIn(2000, 20000).toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs.coerceIn(2000, 25000).toLong(), TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)
                .build()

            val resolved = queryGeoChain(client)
            val spEx = protectFailureRef.get()
            if (spEx != null) {
                Result.failure(spEx)
            } else if (resolved != null) {
                Result.success(resolved)
            } else {
                Result.failure(IllegalStateException("Exit IP verification endpoints failed through proxy."))
            }
        } catch (e: SocketProtectionException) {
            Result.failure(e)
        } catch (e: Exception) {
            val spEx = protectFailureRef.get()
            Result.failure(spEx ?: e)
        } finally {
            runCatching { bridge.close() }
        }
    }

    /**
     * Multi-provider Exit IP Intelligence probe (Amazon Check IP primary, IPify + Cloudflare Trace fallbacks).
     * Note: when verifying traffic inside an active VPN TUN, pass `socketProtector = null` so the probe
     * traverses the tunnel instead of bypassing it.
     */
    suspend fun verifyMultiProviderExitIp(
        proxy: ProxyProfileEntity? = null,
        connectTimeoutMs: Int = 8000,
        readTimeoutMs: Int = 10000,
        expectedTunnelActive: Boolean = false,
        tunnelDataPlaneReady: Boolean = expectedTunnelActive,
        directBaselineIpv4: String = "",
        socketProtector: ((Socket) -> Boolean)? = null
    ): GoatIpIntelligence.ExitIpVerificationResult = withContext(Dispatchers.IO) {
        var bridge: LocalSocksHttpBridge? = null
        val protectFailureRef = AtomicReference<SocketProtectionException?>(null)
        return@withContext try {
            val clientBuilder = OkHttpClient.Builder()
                .connectTimeout(connectTimeoutMs.coerceIn(2000, 20000).toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs.coerceIn(2000, 25000).toLong(), TimeUnit.MILLISECONDS)
                .retryOnConnectionFailure(false)

            if (proxy != null && proxy.host.isNotBlank() && proxy.port in 1..65535) {
                val variant = when (proxy.protocol.uppercase()) {
                    "SOCKS5" -> UpstreamProxyVariant.SOCKS5
                    "SOCKS4" -> UpstreamProxyVariant.SOCKS4A
                    "HTTPS" -> UpstreamProxyVariant.HTTPS
                    else -> UpstreamProxyVariant.HTTP
                }
                val password = KeystoreCryptoManager.decrypt(proxy.encryptedPassword)
                val b = LocalSocksHttpBridge(
                    upstreamHost = proxy.host,
                    upstreamPort = proxy.port,
                    variant = variant,
                    username = proxy.username,
                    password = password,
                    sock4UserId = proxy.sock4UserId,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    relayIdleTimeoutMs = readTimeoutMs.coerceAtLeast(15_000),
                    maxConcurrentClients = 8,
                    socketProtector = { sock ->
                        if (socketProtector == null) {
                            true
                        } else {
                            val ok = socketProtector.invoke(sock)
                            if (!ok) {
                                protectFailureRef.compareAndSet(
                                    null,
                                    SocketProtectionException("VpnService.protect() returned false during multi-provider IP check")
                                )
                            }
                            ok
                        }
                    }
                )
                bridge = b
                val localPort = b.start()
                clientBuilder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort)))
            }

            val client = clientBuilder.build()
            val probeResults = GoatIpIntelligence.DEFAULT_PROVIDERS.map { spec ->
                probeSingleProvider(client, spec)
            }

            val spEx = protectFailureRef.get()
            if (spEx != null) {
                GoatIpIntelligence.ExitIpVerificationResult(
                    status = GoatIpIntelligence.ExitIpVerificationStatus.FAILED,
                    agreement = GoatIpIntelligence.ProviderAgreement.INSUFFICIENT,
                    tunnelActive = false,
                    providerResults = probeResults,
                    checkedAtMs = System.currentTimeMillis(),
                    summaryMessage = spEx.message ?: "Socket protection failed."
                )
            } else {
                GoatIpIntelligence.evaluateProviders(
                    results = probeResults,
                    expectedTunnelActive = expectedTunnelActive,
                    tunnelDataPlaneReady = tunnelDataPlaneReady,
                    directBaselineIpv4 = directBaselineIpv4
                )
            }
        } catch (e: Exception) {
            GoatIpIntelligence.ExitIpVerificationResult(
                status = GoatIpIntelligence.ExitIpVerificationStatus.FAILED,
                agreement = GoatIpIntelligence.ProviderAgreement.INSUFFICIENT,
                tunnelActive = false,
                checkedAtMs = System.currentTimeMillis(),
                summaryMessage = e.message ?: "Exit IP verification failed."
            )
        } finally {
            runCatching { bridge?.close() }
        }
    }

    private fun probeSingleProvider(
        client: OkHttpClient,
        spec: GoatIpIntelligence.ProviderSpec
    ): GoatIpIntelligence.ProviderProbeResult {
        val start = System.currentTimeMillis()
        return try {
            val req = Request.Builder()
                .url(spec.url)
                .header("User-Agent", "GoatXr/28.0")
                .build()
            client.newCall(req).execute().use { resp ->
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    return GoatIpIntelligence.ProviderProbeResult(
                        providerId = spec.id,
                        providerName = spec.name,
                        url = spec.url,
                        latencyMs = elapsed,
                        success = false,
                        errorMessage = "HTTP ${resp.code}"
                    )
                }
                val raw = resp.body?.string()?.take(32 * 1024).orEmpty()
                val ip = if (spec.isTraceFormat) {
                    GoatIpIntelligence.parseCloudflareTraceIp(raw)
                } else {
                    GoatIpIntelligence.parsePlainIp(raw)
                }
                val country = if (spec.isTraceFormat) {
                    GoatIpIntelligence.parseCloudflareTraceCountry(raw)
                } else {
                    ""
                }
                if (ip == null) {
                    GoatIpIntelligence.ProviderProbeResult(
                        providerId = spec.id,
                        providerName = spec.name,
                        url = spec.url,
                        latencyMs = elapsed,
                        success = false,
                        errorMessage = "Invalid or non-public IP response"
                    )
                } else {
                    GoatIpIntelligence.ProviderProbeResult(
                        providerId = spec.id,
                        providerName = spec.name,
                        url = spec.url,
                        rawIp = ip,
                        family = GoatIpIntelligence.detectFamily(ip),
                        countryIso2 = country,
                        latencyMs = elapsed,
                        success = true
                    )
                }
            }
        } catch (e: Exception) {
            GoatIpIntelligence.ProviderProbeResult(
                providerId = spec.id,
                providerName = spec.name,
                url = spec.url,
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                success = false,
                errorMessage = e.message?.take(80) ?: e.javaClass.simpleName
            )
        }
    }

    private fun queryGeoChain(client: OkHttpClient): PublicIpInfo? {
        // V28 priority: 1) Amazon Check IP, 2) IPify, 3) Cloudflare Trace
        var verifiedIp: String? = null
        var verifiedCountry = ""

        for (spec in GoatIpIntelligence.DEFAULT_PROVIDERS) {
            val probe = probeSingleProvider(client, spec)
            if (probe.success && probe.rawIp.isNotBlank()) {
                verifiedIp = probe.rawIp
                if (probe.countryIso2.isNotBlank()) {
                    verifiedCountry = probe.countryIso2
                }
                break
            }
        }

        if (verifiedIp != null) {
            // Optional GeoIP enrichment — failure never hides a valid verified exit IP
            var countryName = ""
            var city = ""
            var countryCode = verifiedCountry
            runCatching {
                val req = Request.Builder()
                    .url("https://ipwho.is/$verifiedIp")
                    .header("User-Agent", "GoatXr/28.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val raw = resp.body?.string()?.take(256 * 1024).orEmpty()
                        val json = JSONObject(raw)
                        if (json.optBoolean("success", true)) {
                            val cc = normalizeIsoOrEmpty(json.optString("country_code"))
                            if (cc.isNotBlank()) countryCode = cc
                            countryName = json.optString("country").trim()
                            city = json.optString("city").trim()
                        }
                    }
                }
            }
            if (countryCode.isBlank()) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://api.country.is/$verifiedIp")
                        .header("User-Agent", "GoatXr/28.0")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val raw = resp.body?.string()?.take(64 * 1024).orEmpty()
                            val json = JSONObject(raw)
                            countryCode = normalizeIsoOrEmpty(json.optString("country"))
                        }
                    }
                }
            }
            return PublicIpInfo(
                ip = verifiedIp,
                countryCode = countryCode,
                countryName = countryName,
                city = city
            )
        }

        return null
    }

    private fun normalizeIsoOrEmpty(raw: String?): String = GoatIpIntelligence.sanitizeIso2(raw)
}

/**
 * Curated capital & landmark photography catalog using open Wikimedia Commons imagery
 * with Coil disk caching and local gradient/drawable fallback. Never generates fake URLs.
 */
object CityVisualCatalog {
    private val catalog = mapOf(
        "TR" to CityVisualAsset(
            countryCode = "TR",
            countryName = "Türkiye",
            capitalCity = "Ankara",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b2/An%C4%B1tkabir_Ankara.jpg/800px-An%C4%B1tkabir_Ankara.jpg",
            serverCityImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/23/Istanbul_Bosphorus_Sunset.jpg/800px-Istanbul_Bosphorus_Sunset.jpg"
        ),
        "DE" to CityVisualAsset(
            countryCode = "DE",
            countryName = "Germany",
            capitalCity = "Berlin",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a6/Brandenburger_Tor_abends.jpg/800px-Brandenburger_Tor_abends.jpg",
            serverCityImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9e/Frankfurt_am_Main_Skyline_2022.jpg/800px-Frankfurt_am_Main_Skyline_2022.jpg"
        ),
        "FR" to CityVisualAsset(
            countryCode = "FR",
            countryName = "France",
            capitalCity = "Paris",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4b/La_Tour_Eiffel_vue_de_la_Tour_Saint-Jacques%2C_Paris_ao%C3%BBt_2014_%282%29.jpg/800px-La_Tour_Eiffel_vue_de_la_Tour_Saint-Jacques%2C_Paris_ao%C3%BBt_2014_%282%29.jpg"
        ),
        "IT" to CityVisualAsset(
            countryCode = "IT",
            countryName = "Italy",
            capitalCity = "Rome",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/d/de/Colosseo_2020.jpg/800px-Colosseo_2020.jpg"
        ),
        "JP" to CityVisualAsset(
            countryCode = "JP",
            countryName = "Japan",
            capitalCity = "Tokyo",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b2/Skyscrapers_of_Shinjuku_2009_January.jpg/800px-Skyscrapers_of_Shinjuku_2009_January.jpg"
        ),
        "GB" to CityVisualAsset(
            countryCode = "GB",
            countryName = "United Kingdom",
            capitalCity = "London",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e4/Palace_of_Westminster_from_the_dome_on_Methodist_Central_Hall_%28cropped%29.jpg/800px-Palace_of_Westminster_from_the_dome_on_Methodist_Central_Hall_%28cropped%29.jpg"
        ),
        "US" to CityVisualAsset(
            countryCode = "US",
            countryName = "United States",
            capitalCity = "Washington, D.C.",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/4/4f/US_Capitol_west_side.JPG/800px-US_Capitol_west_side.JPG",
            serverCityImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/0/05/View_of_Empire_State_Building_from_Rockefeller_Center_New_York_City_dllu.jpg/800px-View_of_Empire_State_Building_from_Rockefeller_Center_New_York_City_dllu.jpg"
        ),
        "NL" to CityVisualAsset(
            countryCode = "NL",
            countryName = "Netherlands",
            capitalCity = "Amsterdam",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/be/KeizersgrachtReguliersgrachtAmsterdam.jpg/800px-KeizersgrachtReguliersgrachtAmsterdam.jpg"
        ),
        "CH" to CityVisualAsset(
            countryCode = "CH",
            countryName = "Switzerland",
            capitalCity = "Bern",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/9/9f/Bern_luftaufnahme.jpg/800px-Bern_luftaufnahme.jpg"
        ),
        "CA" to CityVisualAsset(
            countryCode = "CA",
            countryName = "Canada",
            capitalCity = "Ottawa",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/e/e0/Parliament_Hill_Ottawa_2018.jpg/800px-Parliament_Hill_Ottawa_2018.jpg"
        ),
        "SG" to CityVisualAsset(
            countryCode = "SG",
            countryName = "Singapore",
            capitalCity = "Singapore",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2e/Marina_Bay_Sands_in_the_evening_-_20101120.jpg/800px-Marina_Bay_Sands_in_the_evening_-_20101120.jpg"
        ),
        "ES" to CityVisualAsset(
            countryCode = "ES",
            countryName = "Spain",
            capitalCity = "Madrid",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/9/92/Gran_V%C3%ADa_%28Madrid%29_1.jpg/800px-Gran_V%C3%ADa_%28Madrid%29_1.jpg"
        ),
        "BR" to CityVisualAsset(
            countryCode = "BR",
            countryName = "Brazil",
            capitalCity = "Brasília",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/2d/Congresso_Nacional_do_Brasil_2022.jpg/800px-Congresso_Nacional_do_Brasil_2022.jpg"
        ),
        "ID" to CityVisualAsset(
            countryCode = "ID",
            countryName = "Indonesia",
            capitalCity = "Jakarta",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/bf/Bundaran_HI_Jakarta_2022.jpg/800px-Bundaran_HI_Jakarta_2022.jpg"
        ),
        "IN" to CityVisualAsset(
            countryCode = "IN",
            countryName = "India",
            capitalCity = "New Delhi",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/0/09/India_Gate_in_New_Delhi_03-2016.jpg/800px-India_Gate_in_New_Delhi_03-2016.jpg"
        ),
        "CN" to CityVisualAsset(
            countryCode = "CN",
            countryName = "China",
            capitalCity = "Beijing",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/9/91/Forbidden_City_Beijing_Shenwumen_Gate.jpg/800px-Forbidden_City_Beijing_Shenwumen_Gate.jpg"
        ),
        "BE" to CityVisualAsset(
            countryCode = "BE",
            countryName = "Belgium",
            capitalCity = "Brussels",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/c/c8/Grand_Place_Brussels_2018.jpg/800px-Grand_Place_Brussels_2018.jpg"
        ),
        "PL" to CityVisualAsset(
            countryCode = "PL",
            countryName = "Poland",
            capitalCity = "Warsaw",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/3/38/Warsaw_skyline_2021.jpg/800px-Warsaw_skyline_2021.jpg"
        ),
        "RU" to CityVisualAsset(
            countryCode = "RU",
            countryName = "Russia",
            capitalCity = "Moscow",
            capitalImageUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/a/a2/Moscow_Kremlin_view.jpg/800px-Moscow_Kremlin_view.jpg"
        )
    )

    fun resolveForCountry(countryCode: String?): CityVisualAsset? {
        val code = countryCode?.trim()?.uppercase() ?: return null
        return catalog[code]
    }
}
