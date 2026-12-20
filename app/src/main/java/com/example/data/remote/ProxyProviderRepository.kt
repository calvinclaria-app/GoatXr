package com.example.data.remote

import com.example.data.local.ApiSourceEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ApiResponseFormat
import com.example.data.model.NetworkStatus
import com.example.data.model.ProxyPingState
import com.example.data.model.VerificationStatus
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult
import com.example.ui.components.CountryFlagUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

enum class ProviderFetchState(val labelTr: String, val isSuccess: Boolean = false, val isFailure: Boolean = false) {
    IDLE("Hazır"),
    CONNECTED("Bağlı", isSuccess = true),
    LOADING("Yükleniyor"),
    LOADED("Yüklendi", isSuccess = true),
    PARTIALLY_LOADED("Kısmen Yüklendi", isSuccess = true),
    RETRYING("Yeniden Deneniyor"),
    FAILED("Başarısız", isFailure = true);

    companion object {
        val SUCCESS: ProviderFetchState get() = LOADED
        val ERROR: ProviderFetchState get() = FAILED
    }
}

data class ProviderRefreshOutcome(
    val sourceId: String,
    val providerName: String,
    val sourceUrl: String,
    val proxies: List<ProxyProfileEntity>,
    val statusMessage: String,
    val error: String? = null,
    val skippedDueToCooldown: Boolean = false,
    val skippedDuplicateInFlight: Boolean = false,
    val fetchState: ProviderFetchState = if (error == null) ProviderFetchState.LOADED else ProviderFetchState.FAILED,
    val isTlsError: Boolean = false,
    val filteredBlockedCount: Int = 0,
    val skippedMalformedLines: Int = 0,
    val httpStatusCode: Int? = null
)

data class ProviderBatchRefreshResult(
    val outcomes: List<ProviderRefreshOutcome>,
    val mergedProxies: List<ProxyProfileEntity>,
    val successCount: Int,
    val failureCount: Int,
    val filteredBlockedCount: Int = 0,
    val skippedDuplicateBatch: Boolean = false
)

data class CachedPingEntry(
    val pingState: ProxyPingState,
    val latencyMs: Int?,
    val measuredAtMs: Long
)

data class TcpPingResult(
    val pingState: ProxyPingState,
    val latencyMs: Int?,
    val detail: String,
    val fromCache: Boolean = false
)

/**
 * Centralized repository for ProxyScrape (Plain Text API + JSON CDN) and user-configured proxy feeds.
 * Enforces URL deduplication, provider failure isolation, strict payload bounds, unknown-metadata honesty,
 * and short-term TCP latency caching separate from protocol verification.
 */
class ProxyProviderRepository(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val http1FallbackClient: OkHttpClient = defaultHttp1Client(),
    val geoCache: ProxyGeoCache = ProxyGeoCache()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val pingCache = ConcurrentHashMap<String, CachedPingEntry>()
    private val refreshMutex = Mutex()
    private val activeSourceUrls = ConcurrentHashMap.newKeySet<String>()
    private var batchRefreshActive = false

    suspend fun refreshProviders(
        sources: List<ApiSourceEntity>,
        forceRefresh: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        onStateChange: ((sourceId: String, state: ProviderFetchState) -> Unit)? = null
    ): ProviderBatchRefreshResult {
        val claimedBatch = refreshMutex.withLock {
            if (batchRefreshActive) false else {
                batchRefreshActive = true
                true
            }
        }
        if (!claimedBatch) {
            return ProviderBatchRefreshResult(
                outcomes = emptyList(),
                mergedProxies = emptyList(),
                successCount = 0,
                failureCount = 0,
                skippedDuplicateBatch = true
            )
        }
        return try {
            supervisorScope {
                val uniqueEnabled = deduplicateSourcesByUrl(sources.filter { it.enabled })
                val outcomes = uniqueEnabled.map { source ->
                    async(Dispatchers.IO) {
                        val cooldownMs = (source.refreshIntervalMinutes.coerceIn(1, 1440)) * 60_000L
                        val lastAt = source.lastFetchedAt
                        if (!forceRefresh && lastAt != null && (nowMs - lastAt) < cooldownMs) {
                            ProviderRefreshOutcome(
                                sourceId = source.id,
                                providerName = source.name,
                                sourceUrl = source.url,
                                proxies = emptyList(),
                                statusMessage = source.lastStatusMessage,
                                error = null,
                                skippedDueToCooldown = true,
                                fetchState = ProviderFetchState.IDLE
                            )
                        } else {
                            fetchSingleProvider(
                                source = source,
                                blockedExitCountries = blockedExitCountries,
                                onStateChange = onStateChange
                            )
                        }
                    }
                }.awaitAll()

                val allParsed = outcomes.flatMap { it.proxies }
                val deduplicated = deduplicateProxiesAcrossProviders(allParsed)
                val successes = outcomes.count {
                    it.error == null && !it.skippedDueToCooldown && !it.skippedDuplicateInFlight
                }
                val failures = outcomes.count { it.error != null }
                val blockedFiltered = outcomes.sumOf { it.filteredBlockedCount }

                ProviderBatchRefreshResult(
                    outcomes = outcomes,
                    mergedProxies = deduplicated,
                    successCount = successes,
                    failureCount = failures,
                    filteredBlockedCount = blockedFiltered
                )
            }
        } finally {
            refreshMutex.withLock { batchRefreshActive = false }
        }
    }

    suspend fun fetchSingleProvider(
        source: ApiSourceEntity,
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        onStateChange: ((sourceId: String, state: ProviderFetchState) -> Unit)? = null
    ): ProviderRefreshOutcome = withContext(Dispatchers.IO) {
        when (val validation = UrlSecurityValidator.validateRemoteUrl(source.url, source.allowInsecureHttp)) {
            is UrlValidationResult.Invalid -> return@withContext ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "Engellendi: ${validation.reason}",
                error = validation.reason,
                fetchState = ProviderFetchState.ERROR
            )
            is UrlValidationResult.RequiresHttpConsent -> return@withContext ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "Güvensiz HTTP URL onayı gerekiyor",
                error = "HTTP consent required",
                fetchState = ProviderFetchState.ERROR
            )
            is UrlValidationResult.Valid -> Unit
        }

        val urlKey = source.url.trim().lowercase()
        if (!activeSourceUrls.add(urlKey)) {
            return@withContext ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "Kaynak zaten yenileniyor...",
                error = null,
                skippedDuplicateInFlight = true,
                fetchState = ProviderFetchState.LOADING
            )
        }

        try {
            val format = enumValues<ApiResponseFormat>()
                .firstOrNull { it.name == source.responseFormat } ?: ApiResponseFormat.AUTO
            val acceptHeader = when (format) {
                ApiResponseFormat.PLAIN_TEXT -> "text/plain, text/*;q=0.9, */*;q=0.5"
                ApiResponseFormat.JSON_ARRAY,
                ApiResponseFormat.JSON_OBJECT,
                ApiResponseFormat.CUSTOM_MAPPING -> "application/json, text/plain;q=0.6, */*;q=0.4"
                ApiResponseFormat.AUTO -> "application/json, text/plain;q=0.9, */*;q=0.8"
            }

            val request = Request.Builder()
                .url(source.url.trim())
                .header("Accept", acceptHeader)
                .header("User-Agent", "GoatXr-Android/8.5")
                .build()

            var lastOutcome: ProviderRefreshOutcome? = null
            // Attempt 0: default client (HTTP/2+TLS strict). Attempt 1: HTTP/1.1 fallback (strict TLS still enforced) with short backoff.
            for (attempt in 0..MAX_FETCH_RETRIES) {
                if (attempt == 0) {
                    onStateChange?.invoke(source.id, ProviderFetchState.LOADING)
                } else {
                    onStateChange?.invoke(source.id, ProviderFetchState.RETRYING)
                }
                val client = if (attempt == 0) httpClient else http1FallbackClient
                val outcome = executeProviderRequest(
                    client = client,
                    request = request,
                    source = source,
                    format = format,
                    blockedExitCountries = blockedExitCountries
                )
                if (outcome.error == null || !isRetryableOutcome(outcome) || attempt == MAX_FETCH_RETRIES) {
                    lastOutcome = outcome
                    break
                }
                lastOutcome = outcome
                delay(RETRY_BACKOFF_MS * (attempt + 1))
            }
            val finalOutcome = lastOutcome ?: ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "Hata: İstek tamamlanamadı",
                error = "Request failed",
                fetchState = ProviderFetchState.FAILED
            )
            onStateChange?.invoke(source.id, finalOutcome.fetchState)
            finalOutcome
        } finally {
            activeSourceUrls.remove(urlKey)
        }
    }

    private fun executeProviderRequest(
        client: OkHttpClient,
        request: Request,
        source: ApiSourceEntity,
        format: ApiResponseFormat,
        blockedExitCountries: List<String>
    ): ProviderRefreshOutcome {
        return try {
            client.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    val msg = "HTTP 429: Hız sınırı aşıldı, daha sonra tekrar deneyin"
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = msg,
                        error = msg,
                        fetchState = ProviderFetchState.ERROR
                    )
                }
                if (!response.isSuccessful) {
                    val msg = "HTTP ${response.code}: ${response.message.ifBlank { "Sunucu hatası" }}"
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = msg,
                        error = msg,
                        fetchState = ProviderFetchState.ERROR
                    )
                }

                val contentType = response.header("Content-Type").orEmpty()
                val body = response.body ?: return ProviderRefreshOutcome(
                    sourceId = source.id,
                    providerName = source.name,
                    sourceUrl = source.url,
                    proxies = emptyList(),
                    statusMessage = "Boş yanıt gövdesi",
                    error = "Empty response",
                    fetchState = ProviderFetchState.ERROR
                )
                val contentLength = body.contentLength()
                if (contentLength > MAX_RESPONSE_BYTES) {
                    val msg = "Yanıt 2 MB güvenlik sınırını aştı"
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = msg,
                        error = msg,
                        fetchState = ProviderFetchState.ERROR
                    )
                }

                val rawText = body.string()
                if (rawText.toByteArray().size > MAX_RESPONSE_BYTES) {
                    val msg = "Yanıt 2 MB güvenlik sınırını aştı"
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = msg,
                        error = msg,
                        fetchState = ProviderFetchState.ERROR
                    )
                }

                val contentError = validateContentTypeAndBody(contentType, rawText, format)
                if (contentError != null) {
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = "İçerik hatası: $contentError",
                        error = contentError,
                        fetchState = ProviderFetchState.ERROR
                    )
                }

                if (rawText.isBlank()) {
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = "Kaynak boş yanıt döndürdü (0 kayıt)",
                        error = "Empty provider payload",
                        fetchState = ProviderFetchState.FAILED,
                        httpStatusCode = response.code
                    )
                }

                val parsedAll = parseResponse(rawText, format, source)
                if (parsedAll.isEmpty()) {
                    return ProviderRefreshOutcome(
                        sourceId = source.id,
                        providerName = source.name,
                        sourceUrl = source.url,
                        proxies = emptyList(),
                        statusMessage = "HTTP ${response.code} alındı ancak geçerli proxy ayrıştırılamadı",
                        error = "No valid proxy entries parsed",
                        fetchState = ProviderFetchState.FAILED,
                        httpStatusCode = response.code
                    )
                }

                val rawNonEmptyLines = if (format == ApiResponseFormat.PLAIN_TEXT) {
                    rawText.lineSequence().count {
                        val t = it.trim()
                        t.isNotEmpty() && !t.startsWith("#") && !t.startsWith("//")
                    }
                } else parsedAll.size
                val skippedMalformed = (rawNonEmptyLines - parsedAll.size).coerceAtLeast(0)

                // Cache valid provider country metadata for reuse and filter blocked exit countries (e.g. DE) from auto-scanned list
                val allowed = mutableListOf<ProxyProfileEntity>()
                var filteredOut = 0
                parsedAll.forEach { proxy ->
                    if (GeoAccessService.isValidIso2Country(proxy.countryCode)) {
                        geoCache.putCached(
                            ipOrHost = proxy.host,
                            countryCode = proxy.countryCode,
                            countryName = proxy.countryName,
                            city = proxy.city,
                            resolvedIp = proxy.host,
                            verified = true,
                            source = source.name
                        )
                    }
                    if (GeoAccessService.isCountryBlocked(proxy.countryCode, blockedExitCountries)) {
                        filteredOut++
                    } else {
                        allowed.add(proxy)
                    }
                }

                val isPartial = allowed.isNotEmpty() && (skippedMalformed > 0 || filteredOut > 0)
                val finalState = when {
                    allowed.isEmpty() -> ProviderFetchState.PARTIALLY_LOADED
                    isPartial -> ProviderFetchState.PARTIALLY_LOADED
                    else -> ProviderFetchState.LOADED
                }
                val suffixParts = buildList {
                    if (filteredOut > 0) add("$filteredOut engelli ülke gizlendi")
                    if (skippedMalformed > 0) add("$skippedMalformed hatalı satır atlandı")
                }
                val statusSuffix = if (suffixParts.isNotEmpty()) " (${suffixParts.joinToString(", ")})" else ""
                ProviderRefreshOutcome(
                    sourceId = source.id,
                    providerName = source.name,
                    sourceUrl = source.url,
                    proxies = allowed,
                    statusMessage = "${allowed.size} proxy yüklendi$statusSuffix",
                    error = null,
                    fetchState = finalState,
                    filteredBlockedCount = filteredOut,
                    skippedMalformedLines = skippedMalformed,
                    httpStatusCode = response.code
                )
            }
        } catch (e: SSLHandshakeException) {
            val friendly = classifyTlsFailure(e)
            ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "TLS Hatası: $friendly",
                error = friendly,
                fetchState = ProviderFetchState.ERROR,
                isTlsError = true
            )
        } catch (e: SSLException) {
            val friendly = classifyTlsFailure(e)
            ProviderRefreshOutcome(
                sourceId = source.id,
                providerName = source.name,
                sourceUrl = source.url,
                proxies = emptyList(),
                statusMessage = "TLS Hatası: $friendly",
                error = friendly,
                fetchState = ProviderFetchState.ERROR,
                isTlsError = true
            )
        } catch (e: SocketTimeoutException) {
            val msg = "Zaman aşımı: Kaynak yanıt vermedi"
            ProviderRefreshOutcome(source.id, source.name, source.url, emptyList(), msg, msg, fetchState = ProviderFetchState.ERROR)
        } catch (e: IOException) {
            val msg = e.localizedMessage?.take(120) ?: "Ağ bağlantı hatası"
            ProviderRefreshOutcome(source.id, source.name, source.url, emptyList(), "Hata: $msg", msg, fetchState = ProviderFetchState.ERROR)
        } catch (e: Exception) {
            val msg = e.localizedMessage?.take(120) ?: "Beklenmeyen ayrıştırma/ağ hatası"
            ProviderRefreshOutcome(source.id, source.name, source.url, emptyList(), "Hata: $msg", msg, fetchState = ProviderFetchState.ERROR)
        }
    }

    private fun isRetryableOutcome(outcome: ProviderRefreshOutcome): Boolean {
        if (outcome.isTlsError) return true
        val err = outcome.error?.lowercase().orEmpty()
        return err.contains("zaman aşımı") ||
            err.contains("timeout") ||
            err.contains("reset") ||
            err.contains("unexpected end") ||
            err.contains("http 502") ||
            err.contains("http 503") ||
            err.contains("http 504")
    }

    fun parseResponse(
        rawText: String,
        format: ApiResponseFormat,
        source: ApiSourceEntity
    ): List<ProxyProfileEntity> {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return emptyList()

        val effectiveFormat = when (format) {
            ApiResponseFormat.AUTO -> when {
                trimmed.startsWith("[") -> ApiResponseFormat.JSON_ARRAY
                trimmed.startsWith("{") -> ApiResponseFormat.JSON_OBJECT
                else -> ApiResponseFormat.PLAIN_TEXT
            }
            else -> format
        }

        val rawList = when (effectiveFormat) {
            ApiResponseFormat.PLAIN_TEXT -> parsePlainText(trimmed, source)
            ApiResponseFormat.JSON_ARRAY,
            ApiResponseFormat.JSON_OBJECT,
            ApiResponseFormat.CUSTOM_MAPPING -> parseJsonPayload(trimmed, source)
            ApiResponseFormat.AUTO -> parsePlainText(trimmed, source)
        }

        return rawList
            .distinctBy { dedupeKey(it) }
            .filter { item ->
                val protoMatch = source.protocolFilter.equals("ALL", ignoreCase = true) ||
                    item.protocol.equals(source.protocolFilter, ignoreCase = true)
                val countryMatch = source.countryFilter.equals("ALL", ignoreCase = true) ||
                    item.countryCode.equals(source.countryFilter, ignoreCase = true)
                protoMatch && countryMatch
            }
            .take(MAX_PROXIES_PER_PROVIDER)
    }

    internal fun parsePlainText(text: String, source: ApiSourceEntity): List<ProxyProfileEntity> {
        val results = mutableListOf<ProxyProfileEntity>()
        text.lineSequence().forEach { line ->
            if (results.size >= MAX_PROXIES_PER_PROVIDER) return@forEach
            val clean = line.trim()
            if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("//")) return@forEach

            val schemeMatch = SCHEME_PROXY_REGEX.matchEntire(clean)
            if (schemeMatch != null) {
                val proto = normalizeProtocol(schemeMatch.groupValues[1])
                val hostPortRaw = schemeMatch.groupValues[2].substringAfterLast('@')
                val (host, port) = splitHostPort(hostPortRaw)
                if (host != null && port != null && isValidPublicHostPort(host, port)) {
                    results.add(
                        buildProxyEntity(
                            host = host,
                            port = port,
                            protocol = proto,
                            countryCode = "UN",
                            countryName = "Unknown",
                            city = "Unknown",
                            anonymity = "Unknown",
                            source = source
                        )
                    )
                }
                return@forEach
            }

            // Plain IP:PORT without explicit protocol scheme: never invent protocol unless source filter constrains it
            val (host, port) = splitHostPort(clean)
            if (host != null && port != null && isValidPublicHostPort(host, port)) {
                val explicitFilterProto = source.protocolFilter.takeIf {
                    !it.equals("ALL", ignoreCase = true) && it.isNotBlank()
                }?.let { normalizeProtocol(it) }
                val proto = explicitFilterProto ?: UNKNOWN_VALUE
                results.add(
                    buildProxyEntity(
                        host = host,
                        port = port,
                        protocol = proto,
                        countryCode = "UN",
                        countryName = "Unknown",
                        city = "Unknown",
                        anonymity = "Unknown",
                        source = source
                    )
                )
            }
        }
        return results
    }

    internal fun parseJsonPayload(rawJson: String, source: ApiSourceEntity): List<ProxyProfileEntity> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        return when (root) {
            is JsonArray -> parseJsonArray(root, source)
            is JsonObject -> {
                val containerKeys = listOf("proxies", "data", "results", "items", "list")
                val arrayElem = containerKeys.firstNotNullOfOrNull { key -> root[key] as? JsonArray }
                if (arrayElem != null) {
                    parseJsonArray(arrayElem, source)
                } else {
                    parseJsonObjectEntry(root, source)?.let { listOf(it) } ?: emptyList()
                }
            }
            else -> emptyList()
        }
    }

    private fun parseJsonArray(array: JsonArray, source: ApiSourceEntity): List<ProxyProfileEntity> {
        val results = mutableListOf<ProxyProfileEntity>()
        for (element in array) {
            if (results.size >= MAX_PROXIES_PER_PROVIDER) break
            when (element) {
                is JsonPrimitive -> {
                    val str = element.contentOrNull
                    if (!str.isNullOrBlank()) {
                        results.addAll(parsePlainText(str, source))
                    }
                }
                is JsonObject -> {
                    parseJsonObjectEntry(element, source)?.let { results.add(it) }
                }
                else -> Unit
            }
        }
        return results
    }

    private fun parseJsonObjectEntry(obj: JsonObject, source: ApiSourceEntity): ProxyProfileEntity? {
        // Optional combined field such as "ip:port" or "socks5://ip:port"
        val combinedProxy = obj.stringField("proxy")
        var host = obj.firstString(source.hostField, "ip", "host", "address", "server")
        var port = obj.firstInt(source.portField, "port")
        var fallbackProto: String? = null

        if ((host.isNullOrBlank() || port == null) && !combinedProxy.isNullOrBlank()) {
            val schemeMatch = SCHEME_PROXY_REGEX.matchEntire(combinedProxy.trim())
            if (schemeMatch != null) {
                fallbackProto = normalizeProtocol(schemeMatch.groupValues[1])
                val (h, p) = splitHostPort(schemeMatch.groupValues[2].substringAfterLast('@'))
                if (host.isNullOrBlank()) host = h
                if (port == null) port = p
            } else {
                val (h, p) = splitHostPort(combinedProxy.trim())
                if (host.isNullOrBlank()) host = h
                if (port == null) port = p
            }
        }

        val cleanHost = host?.trim()?.lowercase()?.trim('[', ']') ?: return null
        val validPort = port ?: return null
        if (!isValidPublicHostPort(cleanHost, validPort)) return null

        val rawProto = obj.firstString(source.protocolField, "protocol", "type", "scheme") ?: fallbackProto
        val normalizedProto = normalizeProtocol(rawProto)

        val ipDataObj = obj["ip_data"] as? JsonObject
        val rawCountryCode = obj.firstString(source.countryField, "country_code", "countryCode", "country")
            ?: ipDataObj?.firstString("countryCode", "country_code", "countryIso")
        val normalizedIso = CountryFlagUtils.normalizeIsoCode(rawCountryCode)?.uppercase() ?: "UN"

        val countryName = obj.firstString("country_name", "countryName")
            ?: ipDataObj?.firstString("country", "countryName", "country_name")
            ?: if (normalizedIso != "UN") normalizedIso else UNKNOWN_VALUE

        val city = obj.firstString("city")
            ?: ipDataObj?.firstString("city")
            ?: UNKNOWN_VALUE

        val anonymity = obj.firstString("anonymity", "anonymityLevel", "anon")
            ?.replaceFirstChar { it.uppercase() }
            ?: UNKNOWN_VALUE

        return buildProxyEntity(
            host = cleanHost,
            port = validPort,
            protocol = normalizedProto,
            countryCode = normalizedIso,
            countryName = countryName,
            city = city,
            anonymity = anonymity,
            source = source
        )
    }

    private fun buildProxyEntity(
        host: String,
        port: Int,
        protocol: String,
        countryCode: String,
        countryName: String,
        city: String,
        anonymity: String,
        source: ApiSourceEntity
    ): ProxyProfileEntity {
        val cleanHost = host.trim().lowercase()
        val stableId = "free_${protocol.lowercase()}_${cleanHost}_${port}"
        return ProxyProfileEntity(
            id = stableId,
            name = "${source.name.take(24)} • $protocol",
            protocol = protocol,
            host = cleanHost,
            port = port,
            supportsUdp = protocol == "SOCKS5",
            sourceType = "FREE_PROXY_API",
            sourceUrl = source.url,
            providerName = source.name,
            anonymity = anonymity.ifBlank { UNKNOWN_VALUE },
            pingState = ProxyPingState.IDLE.name,
            countryCode = countryCode,
            countryName = countryName.ifBlank { UNKNOWN_VALUE },
            city = city.ifBlank { UNKNOWN_VALUE },
            latencyMs = null,
            verificationStatus = VerificationStatus.UNCHECKED.name,
            networkStatus = NetworkStatus.UNKNOWN.name,
            notes = "${source.name} • Anonimlik: ${anonymity.ifBlank { UNKNOWN_VALUE }}"
        )
    }

    /**
     * Performs a fast TCP reachability & RTT ping ONLY (never marks proxy protocol as HANDSHAKE_OK or TUNNEL_VERIFIED).
     * Uses a 60s in-memory cache unless forceRefresh=true.
     */
    suspend fun measureTcpPing(
        host: String,
        port: Int,
        timeoutMs: Int = PING_TIMEOUT_MS,
        forceRefresh: Boolean = false,
        cacheTtlMs: Long = PING_CACHE_TTL_MS,
        socketProtector: ((Socket) -> Boolean)? = null
    ): TcpPingResult = withContext(Dispatchers.IO) {
        if (!isValidPublicHostPort(host, port)) {
            return@withContext TcpPingResult(
                pingState = ProxyPingState.FAILED,
                latencyMs = null,
                detail = "Geçersiz sunucu veya port"
            )
        }
        val key = "${host.trim().lowercase()}:$port"
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            val cached = pingCache[key]
            if (cached != null && (now - cached.measuredAtMs) <= cacheTtlMs) {
                return@withContext TcpPingResult(
                    pingState = cached.pingState,
                    latencyMs = cached.latencyMs,
                    detail = when (cached.pingState) {
                        ProxyPingState.REACHABLE -> "Önbellek TCP: ${cached.latencyMs} ms"
                        ProxyPingState.TIMEOUT -> "Zaman aşımı (önbellek)"
                        else -> "Başarısız (önbellek)"
                    },
                    fromCache = true
                )
            }
        }

        val socket = Socket()
        val startNs = System.nanoTime()
        return@withContext try {
            socketProtector?.invoke(socket)
            socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            pingCache[key] = CachedPingEntry(ProxyPingState.REACHABLE, elapsedMs, now)
            TcpPingResult(
                pingState = ProxyPingState.REACHABLE,
                latencyMs = elapsedMs,
                detail = "TCP erişilebilir ($elapsedMs ms) — protokol henüz doğrulanmadı"
            )
        } catch (_: SocketTimeoutException) {
            pingCache[key] = CachedPingEntry(ProxyPingState.TIMEOUT, null, now)
            TcpPingResult(
                pingState = ProxyPingState.TIMEOUT,
                latencyMs = null,
                detail = "TCP zaman aşımı (${timeoutMs} ms)"
            )
        } catch (e: Exception) {
            pingCache[key] = CachedPingEntry(ProxyPingState.FAILED, null, now)
            TcpPingResult(
                pingState = ProxyPingState.FAILED,
                latencyMs = null,
                detail = e.localizedMessage?.take(80) ?: "TCP bağlantısı başarısız"
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    fun getCachedPing(host: String, port: Int, nowMs: Long = System.currentTimeMillis()): CachedPingEntry? {
        val key = "${host.trim().lowercase()}:$port"
        val cached = pingCache[key] ?: return null
        return if ((nowMs - cached.measuredAtMs) <= PING_CACHE_TTL_MS) cached else null
    }

    fun clearPingCache() {
        pingCache.clear()
    }

    companion object {
        const val UNKNOWN_VALUE = "Unknown"
        const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
        const val MAX_PROXIES_PER_PROVIDER = 250
        const val PING_TIMEOUT_MS = 3500
        const val PING_CACHE_TTL_MS = 60_000L
        const val MAX_FETCH_RETRIES = 1
        const val RETRY_BACKOFF_MS = 600L

        private val SCHEME_PROXY_REGEX =
            Regex("^(socks5|socks4|https|http)://([^/\\s]+).*$", RegexOption.IGNORE_CASE)

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()

        /**
         * HTTP/1.1 retry client used when HTTP/2/ALPN negotiation or middlebox TLS framing triggers an SSLException.
         * TLS certificate & hostname verification remain STRICTLY enabled.
         */
        fun defaultHttp1Client(): OkHttpClient = OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()

        fun classifyTlsFailure(error: Throwable): String {
            val msg = error.localizedMessage.orEmpty().lowercase()
            return when {
                msg.contains("unable to parse tls packet header") ->
                    "TLS paket başlığı okunamadı (ağ/güvenlik duvarı müdahalesi veya protokol uyumsuzluğu). TLS doğrulaması güvenlik gereği açık tutuldu."
                msg.contains("certificate") || msg.contains("certpath") ->
                    "Sertifika doğrulaması başarısız oldu; güvenli olmayan bağlantı reddedildi."
                msg.contains("handshake") ->
                    "TLS el sıkışması tamamlanamadı; JSON CDN kaynağı kullanılabilir."
                else ->
                    "TLS/SSL bağlantı hatası (${error.localizedMessage?.take(80) ?: "bilinmiyor"}). Doğrulama kapatılmadı."
            }
        }

        fun validateContentTypeAndBody(
            contentType: String,
            rawText: String,
            expectedFormat: ApiResponseFormat
        ): String? {
            val lowerType = contentType.lowercase()
            val trimmed = rawText.trimStart()
            if (lowerType.contains("text/html") ||
                trimmed.startsWith("<!doctype html", ignoreCase = true) ||
                trimmed.startsWith("<html", ignoreCase = true)
            ) {
                return "Beklenmeyen HTML yanıtı alındı (captive portal veya hız sınırı sayfası)"
            }
            if (expectedFormat == ApiResponseFormat.JSON_ARRAY ||
                expectedFormat == ApiResponseFormat.JSON_OBJECT
            ) {
                if (trimmed.isNotEmpty() && !trimmed.startsWith("[") && !trimmed.startsWith("{")) {
                    return "JSON bekleniyordu ancak farklı içerik türü döndü ($contentType)"
                }
            }
            if (expectedFormat == ApiResponseFormat.PLAIN_TEXT && lowerType.contains("application/json")) {
                return "Düz metin bekleniyordu ancak JSON yanıtı alındı"
            }
            return null
        }

        fun builtInProxyScrapeSources(): List<ApiSourceEntity> = listOf(
            ApiSourceEntity(
                id = GoatXrDatabase.PROXYSCRAPE_TEXT_ID,
                name = GoatXrDatabase.PROXYSCRAPE_TEXT_NAME,
                url = GoatXrDatabase.PROXYSCRAPE_TEXT_URL,
                responseFormat = ApiResponseFormat.PLAIN_TEXT.name,
                refreshIntervalMinutes = 30,
                protocolFilter = "ALL",
                countryFilter = "ALL",
                enabled = true,
                allowInsecureHttp = false,
                isBuiltInDefault = true,
                lastStatusMessage = "Yenilemeye hazır"
            ),
            ApiSourceEntity(
                id = GoatXrDatabase.PROXYSCRAPE_JSON_ID,
                name = GoatXrDatabase.PROXYSCRAPE_JSON_NAME,
                url = GoatXrDatabase.PROXYSCRAPE_JSON_URL,
                responseFormat = ApiResponseFormat.JSON_ARRAY.name,
                refreshIntervalMinutes = 30,
                protocolFilter = "ALL",
                countryFilter = "ALL",
                enabled = true,
                allowInsecureHttp = false,
                isBuiltInDefault = true,
                lastStatusMessage = "Yenilemeye hazır"
            )
        )

        fun deduplicateSourcesByUrl(sources: List<ApiSourceEntity>): List<ApiSourceEntity> {
            val seen = HashSet<String>()
            val result = mutableListOf<ApiSourceEntity>()
            sources.forEach { src ->
                val norm = src.url.trim().lowercase()
                if (norm.isNotEmpty() && seen.add(norm)) {
                    result.add(src)
                }
            }
            return result
        }

        fun deduplicateProxiesAcrossProviders(proxies: List<ProxyProfileEntity>): List<ProxyProfileEntity> {
            val map = LinkedHashMap<String, ProxyProfileEntity>()
            for (candidate in proxies) {
                val key = dedupeKey(candidate)
                val existing = map[key]
                if (existing == null) {
                    map[key] = candidate
                } else {
                    map[key] = mergeDuplicateProxy(existing, candidate)
                }
            }
            return map.values.toList()
        }

        private fun dedupeKey(proxy: ProxyProfileEntity): String =
            "${proxy.protocol.uppercase()}:${proxy.host.trim().lowercase()}:${proxy.port}"

        private fun mergeDuplicateProxy(
            first: ProxyProfileEntity,
            second: ProxyProfileEntity
        ): ProxyProfileEntity {
            val preferred = if (metadataScore(second) > metadataScore(first)) second else first
            val other = if (preferred === second) first else second
            val combinedProvider = listOf(preferred.providerName, other.providerName)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" + ")

            return preferred.copy(
                providerName = combinedProvider,
                countryCode = if (preferred.countryCode != "UN") preferred.countryCode else other.countryCode,
                countryName = if (preferred.countryName != UNKNOWN_VALUE) preferred.countryName else other.countryName,
                city = if (preferred.city != UNKNOWN_VALUE) preferred.city else other.city,
                anonymity = if (preferred.anonymity != UNKNOWN_VALUE) preferred.anonymity else other.anonymity
            )
        }

        private fun metadataScore(p: ProxyProfileEntity): Int {
            var score = 0
            if (p.countryCode != "UN") score += 3
            if (p.countryName != UNKNOWN_VALUE) score += 2
            if (p.city != UNKNOWN_VALUE) score += 1
            if (p.anonymity != UNKNOWN_VALUE) score += 2
            if (p.protocol != UNKNOWN_VALUE) score += 2
            return score
        }

        internal fun normalizeProtocol(raw: String?): String {
            return when (raw?.trim()?.uppercase()) {
                "SOCKS5" -> "SOCKS5"
                "SOCKS4" -> "SOCKS4"
                "HTTPS" -> "HTTPS"
                "HTTP" -> "HTTP"
                else -> UNKNOWN_VALUE
            }
        }

        internal fun splitHostPort(raw: String): Pair<String?, Int?> {
            val clean = raw.trim()
            if (clean.isEmpty()) return null to null
            val lastColon = clean.lastIndexOf(':')
            if (lastColon <= 0 || lastColon >= clean.length - 1) return null to null
            val hostPart = clean.substring(0, lastColon).trim().trim('[', ']')
            val portPart = clean.substring(lastColon + 1).trim().takeWhile { it.isDigit() }.toIntOrNull()
            return hostPart to portPart
        }

        internal fun isValidPublicHostPort(host: String, port: Int?): Boolean {
            if (port == null || port !in 1..65535) return false
            if (host.isBlank() || host.length > 253 || host.contains(" ")) return false
            return !UrlSecurityValidator.isPrivateOrLocalHost(host)
        }

        private fun JsonObject.stringField(key: String): String? {
            if (key.isBlank()) return null
            val elem: JsonElement = this[key] ?: return null
            val primitive = elem as? JsonPrimitive ?: return null
            return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        }

        private fun JsonObject.firstString(vararg keys: String): String? {
            return keys.firstNotNullOfOrNull { k -> stringField(k) }
        }

        private fun JsonObject.firstInt(vararg keys: String): Int? {
            for (key in keys) {
                if (key.isBlank()) continue
                val primitive = this[key] as? JsonPrimitive ?: continue
                val asInt = primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
                if (asInt != null) return asInt
            }
            return null
        }
    }
}
