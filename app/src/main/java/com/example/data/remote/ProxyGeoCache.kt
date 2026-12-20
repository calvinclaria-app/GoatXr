package com.example.data.remote

import com.example.ui.components.CountryFlagUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Shared exact policy strings required across UI, ViewModel, and VPN service layers.
 */
object GoatXrPolicyConstants {
    const val BLOCKED_EXIT_PROFILE_MESSAGE_TR =
        "Bu sunucu çıkış ülkesi mevcut bağlantı politikası nedeniyle kullanılamıyor."
    const val NO_SERVER_SELECTED_MESSAGE_TR =
        "Önce bir sunucu seçmelisiniz."
    const val RESTRICTED_REGION_BANNER_TR =
        "YASAKLI BÖLGE Bu bölgede uygulama bağlantı hizmetleri kullanılamıyor."
    const val RESTRICTED_REGION_EXPLANATION_TR =
        "Bağlantı hizmetleri ve sunucu tünelleme bu bölgede politika gereği devre dışıdır. Yerel ayarlarınız ve kayıtlı profilleriniz korunur."
    const val UNCERTAIN_REGION_WARNING_TR =
        "Bölge doğrulaması şu anda tamamlanamadı. Doğrulama tamamlanana kadar bağlantı hizmetleri kısıtlı olabilir."
}

data class GeoCacheEntry(
    val ipOrHost: String,
    val resolvedIp: String,
    val countryCode: String,
    val countryName: String,
    val city: String,
    val verified: Boolean,
    val source: String,
    val cachedAtMs: Long,
    val expiresAtMs: Long
) {
    val isUnknown: Boolean
        get() = !verified || countryCode.isBlank() || countryCode == "UN" || countryCode == "XX"

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs >= expiresAtMs
}

/**
 * Thread-safe, TTL-cached geolocation resolver for proxy endpoint country verification.
 * Never fabricates countries or flags; unverified endpoints always stay "UN" / "Unknown".
 */
class ProxyGeoCache(
    private val httpClient: OkHttpClient = defaultClient(),
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val maxEntries: Int = MAX_CACHE_ENTRIES,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val cache = ConcurrentHashMap<String, GeoCacheEntry>()
    private val inFlightMutex = Mutex()
    private val inFlightKeys = mutableSetOf<String>()

    fun getCached(ipOrHost: String): GeoCacheEntry? {
        val key = normalizeKey(ipOrHost) ?: return null
        val entry = cache[key] ?: return null
        if (entry.isExpired(clockMs())) {
            cache.remove(key)
            return null
        }
        return entry
    }

    fun putCached(
        ipOrHost: String,
        countryCode: String?,
        countryName: String?,
        city: String? = null,
        resolvedIp: String = ipOrHost,
        verified: Boolean = true,
        source: String = "provider-metadata"
    ): GeoCacheEntry? {
        val key = normalizeKey(ipOrHost) ?: return null
        val normIso = CountryFlagUtils.normalizeIsoCode(countryCode)?.uppercase() ?: "UN"
        val isRealIso = normIso.length == 2 && normIso != "UN" && normIso != "XX"
        val now = clockMs()
        val effectiveTtl = if (verified && isRealIso) ttlMs else NEGATIVE_CACHE_TTL_MS
        val entry = GeoCacheEntry(
            ipOrHost = key,
            resolvedIp = resolvedIp.trim().ifBlank { key },
            countryCode = if (isRealIso) normIso else "UN",
            countryName = if (isRealIso) {
                countryName?.trim()?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: normIso
            } else {
                "Unknown"
            },
            city = city?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown",
            verified = verified && isRealIso,
            source = source,
            cachedAtMs = now,
            expiresAtMs = now + effectiveTtl
        )
        evictIfNeeded(now)
        cache[key] = entry
        return entry
    }

    fun size(): Int = cache.size

    fun clear() {
        cache.clear()
    }

    /**
     * Resolves country metadata for a proxy IP/host without blocking or guessing.
     * Priority: valid TTL cache -> valid provider metadata -> optional live IP geolocation lookup.
     */
    suspend fun resolveCountry(
        hostOrIp: String,
        providerCountryCode: String? = null,
        providerCountryName: String? = null,
        providerCity: String? = null,
        allowNetworkLookup: Boolean = false
    ): GeoCacheEntry = withContext(Dispatchers.IO) {
        val key = normalizeKey(hostOrIp) ?: return@withContext unknownEntry(hostOrIp, "invalid-host")

        // 1. Fresh cache hit
        getCached(key)?.let { cached ->
            if (cached.verified || !allowNetworkLookup) return@withContext cached
        }

        // 2. Valid ISO-2 provider metadata (never mark UN as verified)
        val metaIso = CountryFlagUtils.normalizeIsoCode(providerCountryCode)?.uppercase()
        if (metaIso != null && metaIso.length == 2 && metaIso != "UN" && metaIso != "XX" && !allowNetworkLookup) {
            return@withContext putCached(
                ipOrHost = key,
                countryCode = metaIso,
                countryName = providerCountryName,
                city = providerCity,
                resolvedIp = key,
                verified = true,
                source = "provider-metadata"
            ) ?: unknownEntry(key, "provider-metadata")
        }

        if (!allowNetworkLookup || !isPublicIpLiteral(key)) {
            if (metaIso != null && metaIso.length == 2 && metaIso != "UN" && metaIso != "XX") {
                return@withContext putCached(
                    ipOrHost = key,
                    countryCode = metaIso,
                    countryName = providerCountryName,
                    city = providerCity,
                    resolvedIp = key,
                    verified = true,
                    source = "provider-metadata"
                ) ?: unknownEntry(key, "provider-metadata")
            }
            return@withContext unknownEntry(key, "unverified")
        }

        // 3. Deduplicate concurrent lookups for the same IP
        val acquired = inFlightMutex.withLock {
            if (inFlightKeys.contains(key)) false else {
                inFlightKeys.add(key)
                true
            }
        }
        if (!acquired) {
            return@withContext getCached(key) ?: unknownEntry(key, "in-flight")
        }

        try {
            val remote = lookupIpGeolocation(key)
            if (remote != null) {
                putCached(
                    ipOrHost = key,
                    countryCode = remote.countryCode,
                    countryName = remote.countryName,
                    city = remote.city,
                    resolvedIp = remote.ip.ifBlank { key },
                    verified = true,
                    source = remote.source
                ) ?: unknownEntry(key, "cache-error")
            } else if (metaIso != null && metaIso.length == 2 && metaIso != "UN" && metaIso != "XX") {
                putCached(
                    ipOrHost = key,
                    countryCode = metaIso,
                    countryName = providerCountryName,
                    city = providerCity,
                    resolvedIp = key,
                    verified = true,
                    source = "provider-metadata-fallback"
                ) ?: unknownEntry(key, "provider-metadata-fallback")
            } else {
                putCached(
                    ipOrHost = key,
                    countryCode = "UN",
                    countryName = "Unknown",
                    city = "Unknown",
                    resolvedIp = key,
                    verified = false,
                    source = "lookup-unavailable"
                ) ?: unknownEntry(key, "lookup-unavailable")
            }
        } finally {
            inFlightMutex.withLock { inFlightKeys.remove(key) }
        }
    }

    private data class RemoteGeo(
        val ip: String,
        val countryCode: String,
        val countryName: String,
        val city: String,
        val source: String
    )

    private fun lookupIpGeolocation(ip: String): RemoteGeo? {
        val ipWho = runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/$ip")
                .header("User-Agent", "GoatXr/8.5")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("success", true)) return@use null
                val iso = CountryFlagUtils.normalizeIsoCode(json.optString("country_code"))?.uppercase()
                if (iso != null && iso.length == 2 && iso != "UN" && iso != "XX") {
                    RemoteGeo(
                        ip = json.optString("ip", ip),
                        countryCode = iso,
                        countryName = json.optString("country", iso),
                        city = json.optString("city", "Unknown"),
                        source = "ipwho.is"
                    )
                } else null
            }
        }.getOrNull()
        if (ipWho != null) return ipWho

        return runCatching {
            val req = Request.Builder()
                .url("https://ipapi.co/$ip/json/")
                .header("User-Agent", "GoatXr/8.5")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val iso = CountryFlagUtils.normalizeIsoCode(json.optString("country_code"))?.uppercase()
                if (iso != null && iso.length == 2 && iso != "UN" && iso != "XX") {
                    RemoteGeo(
                        ip = json.optString("ip", ip),
                        countryCode = iso,
                        countryName = json.optString("country_name", iso),
                        city = json.optString("city", "Unknown"),
                        source = "ipapi.co"
                    )
                } else null
            }
        }.getOrNull()
    }

    private fun evictIfNeeded(now: Long) {
        if (cache.size < maxEntries) return
        val expiredKeys = cache.entries.filter { it.value.isExpired(now) }.map { it.key }
        expiredKeys.forEach { cache.remove(it) }
        if (cache.size >= maxEntries) {
            val oldest = cache.entries.minByOrNull { it.value.cachedAtMs }?.key
            if (oldest != null) cache.remove(oldest)
        }
    }

    private fun unknownEntry(hostOrIp: String, source: String): GeoCacheEntry {
        val now = clockMs()
        return GeoCacheEntry(
            ipOrHost = hostOrIp.trim(),
            resolvedIp = "",
            countryCode = "UN",
            countryName = "Unknown",
            city = "Unknown",
            verified = false,
            source = source,
            cachedAtMs = now,
            expiresAtMs = now + NEGATIVE_CACHE_TTL_MS
        )
    }

    private fun normalizeKey(raw: String): String? {
        val trimmed = raw.trim().lowercase().trim('[', ']')
        return trimmed.takeIf { it.isNotBlank() && it.length <= 253 }
    }

    companion object {
        const val DEFAULT_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
        const val NEGATIVE_CACHE_TTL_MS = 10L * 60L * 1000L // 10 minutes
        const val MAX_CACHE_ENTRIES = 1024

        private val IPV4_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

        fun isPublicIpLiteral(host: String): Boolean {
            val clean = host.trim()
            if (!IPV4_REGEX.matches(clean)) return false
            val parts = clean.split(".").mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            val a = parts[0]
            val b = parts[1]
            return when {
                a == 0 || a == 10 || a == 127 -> false
                a == 169 && b == 254 -> false
                a == 172 && b in 16..31 -> false
                a == 192 && b == 168 -> false
                a >= 224 -> false
                else -> true
            }
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
