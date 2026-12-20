package com.example.data.remote

import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.NetworkStatus
import com.example.data.model.ProxyPingState
import com.example.data.model.VerificationStatus
import com.example.security.UrlSecurityValidator
import com.example.ui.components.CountryFlagUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Filter & pagination query parameters documented by ProxMint:
 * https://proxmint.com/free-proxies#api
 */
enum class ProxMintSortOption(val apiValue: String, val labelTr: String) {
    LATENCY("latency", "En Düşük Gecikme"),
    UPTIME("uptime", "En Yüksek Çalışma Süresi"),
    SCORE("score", "En Yüksek Puan")
}

enum class ProxMintAnonymityFilter(val apiValue: String, val labelTr: String) {
    ALL("ALL", "Tümü"),
    ELITE("elite", "Elite"),
    ANONYMOUS("anonymous", "Anonymous"),
    UNKNOWN("unknown", "Bilinmiyor")
}

data class ProxMintQuery(
    val protocol: String = "socks5", // socks5, socks4, http, https, or ALL
    val country: String = "ALL",
    val anonymity: ProxMintAnonymityFilter = ProxMintAnonymityFilter.ALL,
    val sort: ProxMintSortOption = ProxMintSortOption.LATENCY,
    val page: Int = 1,
    val pageSize: Int = DEFAULT_PAGE_SIZE,
    val format: String = "json"
) {
    fun normalized(): ProxMintQuery = copy(
        protocol = protocol.trim().lowercase().ifBlank { "socks5" },
        country = country.trim().uppercase().ifBlank { "ALL" },
        page = page.coerceAtLeast(1),
        pageSize = pageSize.coerceIn(1, MAX_PAGE_SIZE),
        format = "json"
    )

    fun cacheKey(): String {
        val q = normalized()
        return "${q.protocol}|${q.country}|${q.anonymity.apiValue}|${q.sort.apiValue}|${q.page}|${q.pageSize}|${q.format}"
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 25
        const val MAX_PAGE_SIZE = 100
    }
}

/**
 * Provider-reported metadata kept strictly separate from locally measured verification metrics.
 * A provider score must NEVER override a failed local handshake.
 */
data class ProxMintRowMetadata(
    val proxyId: String,
    val providerLatencyMs: Int?,
    val uptimePct: Double?,
    val providerScore: Double?,
    val lastCheckedAt: String,
    val anonymity: String
)

data class ProxMintPageResult(
    val proxies: List<ProxyProfileEntity>,
    val metadataById: Map<String, ProxMintRowMetadata>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val fetchedAtMs: Long,
    val fromCache: Boolean = false,
    val filteredBlockedCount: Int = 0,
    val skippedMalformedRows: Int = 0,
    val error: String? = null,
    val httpStatusCode: Int? = null
) {
    val hasNextPage: Boolean
        get() = page * pageSize < total
    val hasPreviousPage: Boolean
        get() = page > 1
    val countryCoverage: Set<String>
        get() = proxies.map { it.countryCode }
            .filter { CountryFlagUtils.isValidIsoCode(it) }
            .toSet()
    val protocolCoverage: Set<String>
        get() = proxies.map { it.protocol }
            .filter { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
            .toSet()
}

/**
 * Sliding-window client-side rate limiter enforcing ProxMint's documented 60 requests/min/IP limit.
 */
class SlidingWindowRateLimiter(
    private val maxRequests: Int = 60,
    private val windowMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        while (timestamps.isNotEmpty() && now - timestamps.first() >= windowMs) {
            timestamps.removeFirst()
        }
        return if (timestamps.size < maxRequests) {
            timestamps.addLast(now)
            true
        } else {
            false
        }
    }

    @Synchronized
    fun remainingRequests(): Int {
        val now = clockMs()
        while (timestamps.isNotEmpty() && now - timestamps.first() >= windowMs) {
            timestamps.removeFirst()
        }
        return (maxRequests - timestamps.size).coerceAtLeast(0)
    }
}

/**
 * Independent ProxMint free proxy data engine.
 * - Uses strict HTTPS TLS verification.
 * - Honors 60 req/min rate limit & ~30 min source revalidation cache.
 * - Prevents duplicate concurrent refreshes via mutex.
 * - Uses exponential backoff on transient failures (429 / 5xx / timeout).
 * - Never marks proxies as verified from provider metadata alone.
 */
class ProxMintProvider(
    private val httpClient: OkHttpClient = defaultClient(),
    private val rateLimiter: SlidingWindowRateLimiter = SlidingWindowRateLimiter(maxRequests = 55),
    private val cacheTtlMs: Long = DEFAULT_CACHE_TTL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val pageCache = ConcurrentHashMap<String, ProxMintPageResult>()
    private val metadataRegistry = ConcurrentHashMap<String, ProxMintRowMetadata>()
    private val refreshMutex = Mutex()

    fun getMetadata(proxyId: String): ProxMintRowMetadata? = metadataRegistry[proxyId]

    fun getAllMetadata(): Map<String, ProxMintRowMetadata> = metadataRegistry.toMap()

    fun clearCache() {
        pageCache.clear()
    }

    suspend fun fetchProxies(
        query: ProxMintQuery = ProxMintQuery(),
        forceRefresh: Boolean = false,
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
    ): ProxMintPageResult = withContext(Dispatchers.IO) {
        val normalized = query.normalized()
        val key = normalized.cacheKey()
        val now = clockMs()

        if (!forceRefresh) {
            val cached = pageCache[key]
            if (cached != null && (now - cached.fetchedAtMs) <= cacheTtlMs) {
                return@withContext cached.copy(fromCache = true)
            }
        }

        if (!refreshMutex.tryLock()) {
            return@withContext pageCache[key]?.copy(fromCache = true) ?: ProxMintPageResult(
                proxies = emptyList(),
                metadataById = emptyMap(),
                total = 0,
                page = normalized.page,
                pageSize = normalized.pageSize,
                fetchedAtMs = now,
                error = "ProxMint yenilemesi zaten devam ediyor."
            )
        }

        try {
            if (!rateLimiter.tryAcquire()) {
                return@withContext pageCache[key]?.copy(fromCache = true) ?: ProxMintPageResult(
                    proxies = emptyList(),
                    metadataById = emptyMap(),
                    total = 0,
                    page = normalized.page,
                    pageSize = normalized.pageSize,
                    fetchedAtMs = now,
                    error = "ProxMint hız sınırı (60 istek/dk) koruması devrede. Lütfen kısa süre sonra tekrar deneyin."
                )
            }

            val url = buildUrl(normalized)
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "GoatXr-Android/16")
                .build()

            var lastError: String? = null
            var lastCode: Int? = null
            for (attempt in 0..MAX_RETRIES) {
                if (attempt > 0) {
                    delay(BASE_BACKOFF_MS * (1L shl (attempt - 1)))
                }
                try {
                    httpClient.newCall(request).execute().use { resp ->
                        lastCode = resp.code
                        if (resp.code == 429) {
                            lastError = "HTTP 429: ProxMint hız sınırı aşıldı."
                            return@use
                        }
                        if (!resp.isSuccessful) {
                            lastError = "HTTP ${resp.code}: ProxMint yanıt vermedi."
                            if (resp.code !in 500..599) return@withContext emptyError(normalized, now, lastError, resp.code)
                            return@use
                        }
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        if (contentType.contains("text/html")) {
                            return@withContext emptyError(normalized, now, "Beklenmeyen HTML yanıtı alındı.", resp.code)
                        }
                        val raw = resp.body?.string()?.take(MAX_RESPONSE_BYTES).orEmpty()
                        if (raw.isBlank()) {
                            return@withContext emptyError(normalized, now, "ProxMint boş yanıt döndürdü.", resp.code)
                        }
                        val parsed = parseResponse(
                            rawJson = raw,
                            fallbackQuery = normalized,
                            blockedExitCountries = blockedExitCountries,
                            nowMs = clockMs(),
                            sourceUrl = url
                        )
                        if (parsed.error == null) {
                            pageCache[key] = parsed
                            metadataRegistry.putAll(parsed.metadataById)
                        }
                        return@withContext parsed.copy(httpStatusCode = resp.code)
                    }
                } catch (e: SSLException) {
                    lastError = ProxyProviderRepository.classifyTlsFailure(e)
                    break
                } catch (e: IOException) {
                    lastError = e.localizedMessage?.take(120) ?: "ProxMint ağ bağlantı hatası."
                } catch (e: Exception) {
                    lastError = e.localizedMessage?.take(120) ?: "ProxMint ayrıştırma hatası."
                    break
                }
            }
            pageCache[key]?.copy(fromCache = true, error = lastError)
                ?: emptyError(normalized, now, lastError ?: "ProxMint isteği başarısız.", lastCode)
        } finally {
            refreshMutex.unlock()
        }
    }

    internal fun parseResponse(
        rawJson: String,
        fallbackQuery: ProxMintQuery = ProxMintQuery(),
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        nowMs: Long = clockMs(),
        sourceUrl: String = API_BASE_URL
    ): ProxMintPageResult {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonObject
            ?: return emptyError(fallbackQuery, nowMs, "ProxMint JSON şeması okunamadı.", null)

        val rows = root["rows"] as? JsonArray
            ?: return emptyError(fallbackQuery, nowMs, "ProxMint yanıtında 'rows' dizisi bulunamadı.", null)

        val total = root.intField("total") ?: rows.size
        val page = (root.intField("page") ?: fallbackQuery.page).coerceAtLeast(1)
        val pageSize = (root.intField("pageSize") ?: fallbackQuery.pageSize).coerceIn(1, ProxMintQuery.MAX_PAGE_SIZE)

        val parsed = mutableListOf<ProxyProfileEntity>()
        val metaMap = LinkedHashMap<String, ProxMintRowMetadata>()
        var skipped = 0
        var filteredBlocked = 0
        val seenIds = HashSet<String>()

        for (element in rows) {
            val obj = element as? JsonObject ?: run {
                skipped++
                continue
            }
            val host = obj.strField("ip")?.lowercase()?.trim('[', ']') ?: run {
                skipped++
                continue
            }
            val port = obj.intField("port") ?: run {
                skipped++
                continue
            }
            if (port !in 1..65535 || host.isBlank() || host.length > 253 || UrlSecurityValidator.isPrivateOrLocalHost(host)) {
                skipped++
                continue
            }

            val rawProto = obj.strField("protocol")
            val normalizedProto = ProxyProviderRepository.normalizeProtocol(rawProto)
            if (normalizedProto == ProxyProviderRepository.UNKNOWN_VALUE) {
                skipped++
                continue
            }

            val rawCc = obj.strField("countryCode")
            val isoLower = CountryFlagUtils.normalizeIsoCode(rawCc)
            val countryCode = isoLower?.uppercase() ?: "UN"
            val countryName = obj.strField("countryName")?.ifBlank { null }
                ?: if (countryCode != "UN") countryCode else "Unknown"

            if (GeoAccessService.isCountryBlocked(countryCode, blockedExitCountries)) {
                filteredBlocked++
                continue
            }

            val anonymity = obj.strField("anonymity")?.replaceFirstChar { it.uppercase() } ?: "Unknown"
            val providerLatency = obj.intField("latencyMs")?.takeIf { it > 0 }
            val uptimePct = obj.doubleField("uptimePct")?.coerceIn(0.0, 100.0)
            val score = obj.doubleField("score")
            val lastChecked = obj.strField("lastCheckedAt").orEmpty()

            val stableId = stableProxyId(normalizedProto, host, port)
            if (!seenIds.add(stableId)) continue

            // Provider metadata MUST NOT mark the proxy verified or overwrite local measured latency.
            val noteParts = buildList {
                add("ProxMint (CC BY 4.0)")
                if (providerLatency != null) add("Sağlayıcı gecikmesi: ${providerLatency} ms")
                if (uptimePct != null) add("Çalışma: %${String.format("%.1f", uptimePct)}")
                if (score != null) add("Puan: ${String.format("%.1f", score)}")
                add("Anonimlik: $anonymity")
                if (lastChecked.isNotBlank()) add("Kontrol: $lastChecked")
            }

            val entity = ProxyProfileEntity(
                id = stableId,
                name = "ProxMint • $normalizedProto",
                protocol = normalizedProto,
                host = host,
                port = port,
                supportsUdp = false, // Promoted only after local UDP ASSOCIATE verification
                sourceType = "FREE_PROXY_API",
                sourceUrl = sourceUrl,
                providerName = PROVIDER_NAME,
                anonymity = anonymity,
                pingState = ProxyPingState.IDLE.name,
                countryCode = countryCode,
                countryName = countryName,
                city = "Unknown",
                latencyMs = null, // Kept null until locally measured
                verificationStatus = VerificationStatus.UNCHECKED.name,
                networkStatus = NetworkStatus.UNKNOWN.name,
                notes = noteParts.joinToString(" • ")
            )

            parsed.add(entity)
            metaMap[stableId] = ProxMintRowMetadata(
                proxyId = stableId,
                providerLatencyMs = providerLatency,
                uptimePct = uptimePct,
                providerScore = score,
                lastCheckedAt = lastChecked,
                anonymity = anonymity
            )
        }

        return ProxMintPageResult(
            proxies = parsed,
            metadataById = metaMap,
            total = total,
            page = page,
            pageSize = pageSize,
            fetchedAtMs = nowMs,
            fromCache = false,
            filteredBlockedCount = filteredBlocked,
            skippedMalformedRows = skipped
        )
    }

    private fun emptyError(
        query: ProxMintQuery,
        nowMs: Long,
        error: String,
        statusCode: Int?
    ): ProxMintPageResult = ProxMintPageResult(
        proxies = emptyList(),
        metadataById = emptyMap(),
        total = 0,
        page = query.page,
        pageSize = query.pageSize,
        fetchedAtMs = nowMs,
        error = error,
        httpStatusCode = statusCode
    )

    companion object {
        const val SOURCE_ID = "builtin_proxmint_json"
        const val PROVIDER_NAME = "ProxMint Free Proxy"
        const val API_BASE_URL = "https://proxmint.com/api/free-proxies"
        const val DEFAULT_SOURCE_URL = "https://proxmint.com/api/free-proxies?protocol=socks5&sort=latency&format=json&page=1&pageSize=25"
        const val DOCS_URL = "https://proxmint.com/free-proxies#api"
        const val ATTRIBUTION_TEXT_TR = "Veri kaynağı: ProxMint (CC BY 4.0) — kamuya açık proxy listeleri güvenlik veya gizlilik garantisi vermez."
        const val SECURITY_WARNING_TR = "Uyarı: Kamuya açık ücretsiz proxyler üçüncü taraflara aittir. Hassas veri veya şifresiz trafik için güvenilir değildir; kullanmadan önce yerel doğrulama yapın."
        const val DEFAULT_CACHE_TTL_MS = 30L * 60L * 1000L // ~30 min source revalidation window
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        private const val MAX_RETRIES = 2
        private const val BASE_BACKOFF_MS = 600L

        fun stableProxyId(protocol: String, host: String, port: Int): String =
            "proxmint_${protocol.trim().lowercase()}_${host.trim().lowercase()}_$port"

        fun buildUrl(query: ProxMintQuery): String {
            val q = query.normalized()
            val builder = API_BASE_URL.toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("format", "json")
                .addQueryParameter("sort", q.sort.apiValue)
                .addQueryParameter("page", q.page.toString())
                .addQueryParameter("pageSize", q.pageSize.toString())
            if (!q.protocol.equals("ALL", ignoreCase = true)) {
                builder.addQueryParameter("protocol", q.protocol.lowercase())
            }
            if (!q.country.equals("ALL", ignoreCase = true) && CountryFlagUtils.isValidIsoCode(q.country)) {
                builder.addQueryParameter("country", q.country.uppercase())
            }
            if (q.anonymity != ProxMintAnonymityFilter.ALL) {
                builder.addQueryParameter("anonymity", q.anonymity.apiValue)
            }
            return builder.build().toString()
        }

        fun builtInApiSource(): ApiSourceEntity = ApiSourceEntity(
            id = SOURCE_ID,
            name = PROVIDER_NAME,
            url = DEFAULT_SOURCE_URL,
            responseFormat = "JSON_OBJECT",
            refreshIntervalMinutes = 30,
            protocolFilter = "ALL",
            countryFilter = "ALL",
            enabled = true,
            allowInsecureHttp = false,
            isBuiltInDefault = true,
            lastStatusMessage = "Yenilemeye hazır (CC BY 4.0)"
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()

        private fun JsonObject.strField(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

        private fun JsonObject.intField(key: String): Int? {
            val p = this[key] as? JsonPrimitive ?: return null
            return p.intOrNull ?: p.contentOrNull?.trim()?.toIntOrNull()
        }

        private fun JsonObject.doubleField(key: String): Double? {
            val p = this[key] as? JsonPrimitive ?: return null
            return p.doubleOrNull ?: p.contentOrNull?.trim()?.toDoubleOrNull()
        }
    }
}
