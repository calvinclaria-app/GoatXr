package com.example.data.remote

import com.example.BuildConfig
import com.example.data.model.IpLocationResult
import com.example.data.model.IpLocationSourceStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object SmartIpStrings {
    const val FEATURE_NAME = "Smart IP Recognition"
    const val DISCONNECTED_TR = "VPN bağlantısı yok."
    const val LOOKUP_FAILED_TR = "IP konumu doğrulanamadı."
    const val UNKNOWN_TR = "Bilinmiyor"
}

/**
 * 12-hour adjustable cache keyed strictly by public exit IP address.
 * Never fabricates location fields when upstream lookup fails.
 */
class IpLocationCache(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class Entry(val result: IpLocationResult, val expiresAtMs: Long)
    private val map = ConcurrentHashMap<String, Entry>()

    fun getValid(ip: String): IpLocationResult? {
        val key = ip.trim()
        if (key.isEmpty()) return null
        val entry = map[key] ?: return null
        return if (clockMs() <= entry.expiresAtMs) {
            entry.result.copy(sourceStatus = IpLocationSourceStatus.CACHED)
        } else {
            map.remove(key)
            null
        }
    }

    fun put(result: IpLocationResult) {
        val key = result.ipAddress.trim()
        if (key.isEmpty() || !result.verified) return
        map[key] = Entry(result = result, expiresAtMs = clockMs() + ttlMs)
    }

    fun clear() = map.clear()

    companion object {
        const val DEFAULT_TTL_MS: Long = 12L * 60L * 60L * 1000L // 12 hours
    }
}

/**
 * Client for Smart IP Recognition routed exclusively through the protected GoatXr backend relay
 * (`/v1/ip-location`), which holds the apiip.net access key server-side.
 *
 * Security guarantees:
 * - Never embeds or hardcodes any apiip.net access key in Android source, XML, or APK assets.
 * - Keeps the feature safely disabled when GOATXR_BACKEND_URL is unconfigured.
 * - Never displays third-party provider ads or branding in the UI.
 */
class SmartIpIntelligence(
    private val backendBaseUrlProvider: () -> String = { readConfiguredBackendUrl() },
    private val cache: IpLocationCache = IpLocationCache(),
    private val httpClient: OkHttpClient = defaultClient()
) {
    suspend fun lookupExitIp(
        exitIp: String,
        isTunnelConnected: Boolean
    ): IpLocationResult = withContext(Dispatchers.IO) {
        if (!isTunnelConnected) {
            return@withContext IpLocationResult(
                sourceStatus = IpLocationSourceStatus.DISCONNECTED
            )
        }
        val cleanIp = exitIp.trim()
        if (!isValidPublicIp(cleanIp)) {
            return@withContext IpLocationResult(
                ipAddress = cleanIp,
                verified = false,
                timestamp = System.currentTimeMillis(),
                sourceStatus = IpLocationSourceStatus.UNAVAILABLE
            )
        }

        // Return still-valid 12-hour cached entry without hammering backend
        cache.getValid(cleanIp)?.let { return@withContext it }

        val backend = backendBaseUrlProvider().trim().trimEnd('/')
        if (backend.isEmpty() || backend.equals("UNCONFIGURED", ignoreCase = true) ||
            (!backend.startsWith("https://") && !backend.startsWith("http://10.0.2.2") && !backend.startsWith("http://127.0.0.1"))
        ) {
            return@withContext IpLocationResult(
                ipAddress = cleanIp,
                verified = false,
                timestamp = System.currentTimeMillis(),
                sourceStatus = IpLocationSourceStatus.UNCONFIGURED
            )
        }

        val req = Request.Builder()
            .url("$backend/v1/ip-location?ip=${java.net.URLEncoder.encode(cleanIp, "UTF-8")}")
            .header("Accept", "application/json")
            .header("User-Agent", "GoatXr-Android/14")
            .build()

        return@withContext try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@use IpLocationResult(
                        ipAddress = cleanIp,
                        verified = false,
                        timestamp = System.currentTimeMillis(),
                        sourceStatus = if (resp.code == 503) IpLocationSourceStatus.UNCONFIGURED else IpLocationSourceStatus.UNAVAILABLE
                    )
                }
                val raw = resp.body?.string()?.take(64 * 1024).orEmpty()
                val parsed = parseBackendPayload(raw, fallbackIp = cleanIp)
                if (parsed.verified) {
                    cache.put(parsed)
                }
                parsed
            }
        } catch (_: Exception) {
            // Fall back strictly to valid cache if any, otherwise honest UNAVAILABLE
            cache.getValid(cleanIp) ?: IpLocationResult(
                ipAddress = cleanIp,
                verified = false,
                timestamp = System.currentTimeMillis(),
                sourceStatus = IpLocationSourceStatus.UNAVAILABLE
            )
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private fun JsonObject.str(key: String, default: String = ""): String =
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { default }

        fun parseBackendPayload(
            rawJson: String,
            fallbackIp: String,
            nowMs: Long = System.currentTimeMillis()
        ): IpLocationResult {
            return try {
                val obj = json.parseToJsonElement(rawJson) as? JsonObject
                    ?: throw IllegalArgumentException("Expected JSON object")
                val ip = obj.str("ip", fallbackIp)
                val cc = obj.str("countryCode", "UN").uppercase()
                val validCc = cc.length == 2 && cc != "UN" && cc != "XX" && cc.all { it in 'A'..'Z' }
                val countryName = obj.str("countryName").ifBlank { if (validCc) cc else "Unknown" }
                IpLocationResult(
                    ipAddress = ip,
                    continentCode = obj.str("continentCode").uppercase(),
                    continentName = obj.str("continentName"),
                    countryCode = if (validCc) cc else "UN",
                    countryName = countryName,
                    nativeCountryName = obj.str("countryNameNative")
                        .ifBlank { obj.str("officialCountryName") },
                    regionCode = obj.str("regionCode"),
                    regionName = obj.str("regionName"),
                    city = obj.str("city"),
                    flag = if (validCc) cc.lowercase() else "",
                    verified = validCc && ip.isNotBlank(),
                    timestamp = nowMs,
                    sourceStatus = if (validCc && ip.isNotBlank()) IpLocationSourceStatus.BACKEND_VERIFIED else IpLocationSourceStatus.UNAVAILABLE
                )
            } catch (_: Exception) {
                IpLocationResult(
                    ipAddress = fallbackIp,
                    verified = false,
                    timestamp = nowMs,
                    sourceStatus = IpLocationSourceStatus.UNAVAILABLE
                )
            }
        }

        fun isValidPublicIp(ip: String): Boolean {
            if (ip.isBlank() || ip.length > 45) return false
            return try {
                val addr = InetAddress.getByName(ip)
                !(addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isMulticastAddress)
            } catch (_: Exception) {
                false
            }
        }

        private fun readConfiguredBackendUrl(): String = runCatching {
            val field = BuildConfig::class.java.getField("GOATXR_BACKEND_URL")
            (field.get(null) as? String).orEmpty()
        }.getOrDefault("")

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}
