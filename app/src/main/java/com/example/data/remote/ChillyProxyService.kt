package com.example.data.remote

import com.example.data.local.ApiSourceEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ApiResponseFormat
import com.example.data.model.VerificationStatus
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ApiFetchResult(
    val sourceId: String,
    val proxies: List<ProxyProfileEntity>,
    val statusMessage: String,
    val error: String? = null
)

class ProxyApiScraperService {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    suspend fun fetchFromSource(source: ApiSourceEntity): ApiFetchResult = withContext(Dispatchers.IO) {
        when (val validation = UrlSecurityValidator.validateRemoteUrl(source.url, source.allowInsecureHttp)) {
            is UrlValidationResult.Invalid -> return@withContext ApiFetchResult(
                source.id, emptyList(), "Blocked: ${validation.reason}", validation.reason
            )
            is UrlValidationResult.RequiresHttpConsent -> return@withContext ApiFetchResult(
                source.id, emptyList(), "Explicit consent required for insecure HTTP URL", "Requires HTTP consent"
            )
            is UrlValidationResult.Valid -> Unit
        }

        val request = Request.Builder()
            .url(source.url.trim())
            .header("Accept", "application/json, text/plain;q=0.9, */*;q=0.8")
            .header("User-Agent", "GoatXr-Android/1.0")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val msg = "HTTP ${response.code}: ${response.message}"
                    return@withContext ApiFetchResult(source.id, emptyList(), msg, msg)
                }
                val body = response.body ?: return@withContext ApiFetchResult(
                    source.id, emptyList(), "Empty response body", "Empty response"
                )
                val contentLength = body.contentLength()
                if (contentLength > MAX_RESPONSE_BYTES) {
                    val msg = "Response exceeded 2 MB limit"
                    return@withContext ApiFetchResult(source.id, emptyList(), msg, msg)
                }

                val rawText = body.string().take(MAX_RESPONSE_BYTES)
                if (rawText.isBlank()) {
                    return@withContext ApiFetchResult(source.id, emptyList(), "API returned 0 entries", null)
                }

                val format = enumValues<ApiResponseFormat>()
                    .firstOrNull { it.name == source.responseFormat } ?: ApiResponseFormat.AUTO

                val parsed = parseResponse(rawText, format, source)
                if (parsed.isEmpty() && rawText.trimStart().startsWith("{")) {
                    val obj = runCatching { JSONObject(rawText) }.getOrNull()
                    val apiErr = obj?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: obj?.optString("message")?.takeIf { it.isNotBlank() }
                    if (apiErr != null) {
                        return@withContext ApiFetchResult(source.id, emptyList(), "API error: $apiErr", apiErr)
                    }
                }

                ApiFetchResult(
                    sourceId = source.id,
                    proxies = parsed,
                    statusMessage = "Loaded ${parsed.size} entries",
                    error = null
                )
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Network failure"
            ApiFetchResult(source.id, emptyList(), "Error: $msg", msg)
        }
    }

    internal fun parseResponse(
        rawText: String,
        format: ApiResponseFormat,
        source: ApiSourceEntity
    ): List<ProxyProfileEntity> {
        val trimmed = rawText.trim()
        val effectiveFormat = when (format) {
            ApiResponseFormat.AUTO -> when {
                trimmed.startsWith("[") -> ApiResponseFormat.JSON_ARRAY
                trimmed.startsWith("{") -> ApiResponseFormat.JSON_OBJECT
                else -> ApiResponseFormat.PLAIN_TEXT
            }
            else -> format
        }

        val list = when (effectiveFormat) {
            ApiResponseFormat.PLAIN_TEXT -> parsePlainText(trimmed, source)
            ApiResponseFormat.JSON_ARRAY -> parseJsonArray(runCatching { JSONArray(trimmed) }.getOrNull(), source)
            ApiResponseFormat.JSON_OBJECT, ApiResponseFormat.CUSTOM_MAPPING -> {
                if (trimmed.startsWith("[")) {
                    parseJsonArray(runCatching { JSONArray(trimmed) }.getOrNull(), source)
                } else {
                    parseJsonObject(runCatching { JSONObject(trimmed) }.getOrNull(), source)
                }
            }
            ApiResponseFormat.AUTO -> parsePlainText(trimmed, source)
        }

        // Deduplicate by protocol + host + port and apply configured filters
        return list
            .distinctBy { "${it.protocol}:${it.host}:${it.port}" }
            .filter { item ->
                val protoMatch = source.protocolFilter.equals("ALL", ignoreCase = true) ||
                    item.protocol.equals(source.protocolFilter, ignoreCase = true)
                val countryMatch = source.countryFilter.equals("ALL", ignoreCase = true) ||
                    item.countryCode.equals(source.countryFilter, ignoreCase = true)
                protoMatch && countryMatch
            }
    }

    private fun parsePlainText(text: String, source: ApiSourceEntity): List<ProxyProfileEntity> {
        val results = mutableListOf<ProxyProfileEntity>()
        text.lineSequence().forEach { line ->
            val clean = line.trim()
            if (clean.isEmpty() || clean.startsWith("#") || clean.startsWith("//")) return@forEach

            // Check scheme://host:port
            val schemeRegex = Regex("^(socks5|socks4|https|http)://([^:/\\s]+):(\\d{1,5}).*$", RegexOption.IGNORE_CASE)
            val schemeMatch = schemeRegex.matchEntire(clean)
            if (schemeMatch != null) {
                val proto = schemeMatch.groupValues[1].uppercase()
                val host = schemeMatch.groupValues[2]
                val port = schemeMatch.groupValues[3].toIntOrNull()
                if (isValidHostPort(host, port)) {
                    results.add(buildApiProxyEntity(host, port!!, proto, "UN", "Unknown", source))
                }
                return@forEach
            }

            // Plain IP:PORT
            val parts = clean.split(":")
            if (parts.size >= 2) {
                val host = parts[0].trim()
                val port = parts[1].trim().toIntOrNull()
                if (isValidHostPort(host, port)) {
                    val proto = if (!source.protocolFilter.equals("ALL", true)) {
                        source.protocolFilter.uppercase()
                    } else {
                        "SOCKS5"
                    }
                    results.add(buildApiProxyEntity(host, port!!, proto, "UN", "Unknown", source))
                }
            }
        }
        return results
    }

    private fun parseJsonObject(obj: JSONObject?, source: ApiSourceEntity): List<ProxyProfileEntity> {
        if (obj == null) return emptyList()
        val arrayKeys = listOf("proxies", "data", "results", "items", "list")
        for (key in arrayKeys) {
            val arr = obj.optJSONArray(key)
            if (arr != null) return parseJsonArray(arr, source)
        }
        // Check single object representing one proxy
        return parseJsonEntry(obj, source)?.let { listOf(it) } ?: emptyList()
    }

    private fun parseJsonArray(arr: JSONArray?, source: ApiSourceEntity): List<ProxyProfileEntity> {
        if (arr == null) return emptyList()
        val results = mutableListOf<ProxyProfileEntity>()
        for (i in 0 until arr.length()) {
            val item = arr.opt(i) ?: continue
            when (item) {
                is String -> results.addAll(parsePlainText(item, source))
                is JSONObject -> parseJsonEntry(item, source)?.let { results.add(it) }
            }
        }
        return results
    }

    private fun parseJsonEntry(obj: JSONObject, source: ApiSourceEntity): ProxyProfileEntity? {
        val host = listOf(source.hostField, "ip", "host", "address", "server")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
            ?: return null
        val port = listOf(source.portField, "port")
            .firstNotNullOfOrNull { key ->
                val v = obj.opt(key)
                when (v) {
                    is Number -> v.toInt()
                    is String -> v.toIntOrNull()
                    else -> null
                }
            } ?: return null

        if (!isValidHostPort(host, port)) return null

        val rawProto = listOf(source.protocolField, "protocol", "type", "scheme")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
            ?: "HTTP"
        val normalizedProto = when (rawProto.uppercase()) {
            "SOCKS5", "SOCKS4", "HTTP", "HTTPS" -> rawProto.uppercase()
            else -> "HTTP"
        }

        // Only populate country metadata if explicitly present in API payload
        val rawCountry = listOf(source.countryField, "country_code", "countryCode", "country")
            .firstNotNullOfOrNull { key -> obj.optString(key).takeIf { it.isNotBlank() } }
        val countryCode = if (rawCountry != null && rawCountry.length == 2) rawCountry.uppercase() else "UN"
        val countryName = obj.optString("country_name").takeIf { it.isNotBlank() }
            ?: if (countryCode != "UN") countryCode else "Unknown"

        return buildApiProxyEntity(host, port, normalizedProto, countryCode, countryName, source)
    }

    private fun buildApiProxyEntity(
        host: String,
        port: Int,
        protocol: String,
        countryCode: String,
        countryName: String,
        source: ApiSourceEntity
    ): ProxyProfileEntity {
        val stableId = "free_${protocol.lowercase()}_${host}_${port}"
        return ProxyProfileEntity(
            id = stableId,
            name = "${source.name.take(18)} ($protocol)",
            protocol = protocol,
            host = host,
            port = port,
            supportsUdp = protocol == "SOCKS5",
            sourceType = "FREE_PROXY_API",
            sourceUrl = source.url,
            countryCode = countryCode,
            countryName = countryName,
            city = "Unknown",
            verificationStatus = VerificationStatus.UNCHECKED.name,
            notes = "Public proxy from ${source.name}. Unverified until tested."
        )
    }

    private fun isValidHostPort(host: String, port: Int?): Boolean {
        if (port == null || port !in 1..65535) return false
        if (host.isBlank() || host.length > 253 || host.contains(" ")) return false
        return !UrlSecurityValidator.isPrivateOrLocalHost(host)
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    }
}
