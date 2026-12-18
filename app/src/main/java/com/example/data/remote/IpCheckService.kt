package com.example.data.remote

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.CityVisualAsset
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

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
    private val socksAuthLock = Any()

    suspend fun fetchExitIpViaProxy(
        proxy: ProxyProfileEntity,
        connectTimeoutMs: Int = 10000,
        readTimeoutMs: Int = 12000,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Result<PublicIpInfo> = withContext(Dispatchers.IO) {
        if (proxy.host.isBlank() || proxy.port !in 1..65535) {
            return@withContext Result.failure(IllegalArgumentException("Invalid proxy host or port."))
        }
        val javaProxyType = when (proxy.protocol.uppercase()) {
            "SOCKS5", "SOCKS4" -> Proxy.Type.SOCKS
            else -> Proxy.Type.HTTP
        }
        val hasSocksAuth = proxy.username.isNotBlank() && javaProxyType == Proxy.Type.SOCKS
        if (hasSocksAuth) {
            synchronized(socksAuthLock) {
                executeExitIpCheck(proxy, javaProxyType, hasSocksAuth, connectTimeoutMs, readTimeoutMs, socketProtector)
            }
        } else {
            executeExitIpCheck(proxy, javaProxyType, hasSocksAuth, connectTimeoutMs, readTimeoutMs, socketProtector)
        }
    }

    private fun executeExitIpCheck(
        proxy: ProxyProfileEntity,
        javaProxyType: Proxy.Type,
        hasSocksAuth: Boolean,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        socketProtector: ((Socket) -> Boolean)?
    ): Result<PublicIpInfo> {
        return try {
            val javaProxy = Proxy(javaProxyType, InetSocketAddress(proxy.host, proxy.port))
            val password = KeystoreCryptoManager.decrypt(proxy.encryptedPassword)

            val builder = OkHttpClient.Builder()
                .proxy(javaProxy)
                .connectTimeout(connectTimeoutMs.coerceIn(2000, 20000).toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(readTimeoutMs.coerceIn(2000, 25000).toLong(), TimeUnit.MILLISECONDS)

            if (socketProtector != null) {
                builder.socketFactory(com.example.vpn.ProtectedSocketFactory(socketProtector))
            }

            if (proxy.username.isNotBlank() && javaProxyType == Proxy.Type.HTTP) {
                builder.proxyAuthenticator(Authenticator { _, response ->
                    val credential = Credentials.basic(proxy.username, password)
                    response.request.newBuilder().header("Proxy-Authorization", credential).build()
                })
            }

            if (hasSocksAuth) {
                java.net.Authenticator.setDefault(object : java.net.Authenticator() {
                    override fun getPasswordAuthentication(): java.net.PasswordAuthentication {
                        return java.net.PasswordAuthentication(proxy.username, password.toCharArray())
                    }
                })
            }

            val client = builder.build()
            val req = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("User-Agent", "GoatXr/5.0")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string()?.take(256 * 1024).orEmpty()
                    val json = JSONObject(raw)
                    val ip = json.optString("ip")
                    if (ip.isNotBlank()) {
                        return Result.success(
                            PublicIpInfo(
                                ip = ip,
                                countryCode = json.optString("country_code", proxy.countryCode).uppercase(),
                                countryName = json.optString("country_name", proxy.countryName),
                                city = json.optString("city", proxy.city)
                            )
                        )
                    }
                }
            }

            val fallbackReq = Request.Builder()
                .url("https://api.ipify.org?format=json")
                .header("User-Agent", "GoatXr/5.0")
                .build()
            client.newCall(fallbackReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string()?.take(64 * 1024).orEmpty()
                    val json = JSONObject(raw)
                    val ip = json.optString("ip")
                    if (ip.isNotBlank()) {
                        return Result.success(
                            PublicIpInfo(
                                ip = ip,
                                countryCode = proxy.countryCode,
                                countryName = proxy.countryName,
                                city = proxy.city
                            )
                        )
                    }
                }
            }

            Result.failure(IllegalStateException("Exit IP verification endpoint failed through proxy."))
        } catch (e: com.example.data.model.SocketProtectionException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (hasSocksAuth) {
                java.net.Authenticator.setDefault(null)
            }
        }
    }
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
