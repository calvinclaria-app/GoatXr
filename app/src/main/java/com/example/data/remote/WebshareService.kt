package com.example.data.remote

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.VerificationStatus
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class WebshareSyncResult(
    val proxies: List<ProxyProfileEntity>,
    val statusMessage: String,
    val error: String? = null
)

/**
 * Official Webshare API v2 client using Authorization: Token <token>.
 * Never stores plain-text passwords or tokens; separates Webshare profiles from free public proxies.
 */
class WebshareService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun fetchProxies(account: WebshareAccountEntity): WebshareSyncResult = withContext(Dispatchers.IO) {
        val token = KeystoreCryptoManager.decrypt(account.encryptedApiToken).trim()
        if (token.isEmpty()) {
            return@withContext WebshareSyncResult(emptyList(), "Missing or unreadable API token", "Missing token")
        }

        val request = Request.Builder()
            .url("https://proxy.webshare.io/api/v2/proxy/list/?mode=direct&page=1&page_size=50")
            .header("Authorization", "Token $token")
            .header("Accept", "application/json")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = when (response.code) {
                        401, 403 -> "Authentication failed (HTTP ${response.code}). Verify your Webshare API token."
                        else -> "Webshare API error (HTTP ${response.code})"
                    }
                    return@withContext WebshareSyncResult(emptyList(), err, err)
                }

                val bodyStr = response.body?.string().orEmpty()
                val json = JSONObject(bodyStr)
                val results = json.optJSONArray("results")
                    ?: return@withContext WebshareSyncResult(emptyList(), "No results array returned", "Invalid format")

                val profiles = mutableListOf<ProxyProfileEntity>()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val host = item.optString("proxy_address")
                    val port = item.optInt("port", 0)
                    if (host.isBlank() || port !in 1..65535) continue

                    val username = item.optString("username")
                    val password = item.optString("password")
                    val countryCode = item.optString("country_code", "UN").uppercase().ifBlank { "UN" }
                    val cityName = item.optString("city_name", "Unknown").ifBlank { "Unknown" }
                    val valid = item.optBoolean("valid", false)

                    profiles.add(
                        ProxyProfileEntity(
                            id = "ws_${account.id}_${host}_${port}",
                            name = "${account.profileName} • $cityName",
                            protocol = "SOCKS5",
                            host = host,
                            port = port,
                            username = username,
                            encryptedPassword = KeystoreCryptoManager.encrypt(password),
                            authMethod = if (username.isNotBlank()) "USER_PASS" else "NONE",
                            supportsUdp = true,
                            sourceType = "WEBSHARE",
                            sourceUrl = "https://proxy.webshare.io/api/v2/proxy/list/",
                            countryCode = countryCode,
                            countryName = countryCode,
                            city = cityName,
                            verificationStatus = if (valid) VerificationStatus.UNCHECKED.name else VerificationStatus.UNAVAILABLE.name,
                            notes = "Webshare profile (${account.profileName}). Valid flag from API: $valid"
                        )
                    )
                }

                WebshareSyncResult(
                    proxies = profiles,
                    statusMessage = "Synced ${profiles.size} proxies from Webshare",
                    error = null
                )
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Connection failed"
            WebshareSyncResult(emptyList(), "Error: $msg", msg)
        }
    }
}
