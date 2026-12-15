package com.example.data.remote

import com.example.data.model.ImportCandidate
import com.example.data.model.ImportPreviewResult
import com.example.data.model.ProtocolType
import com.example.security.UrlSecurityValidator
import com.example.security.UrlValidationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Robust import engine supporting .txt, .conf (WireGuard), .ovpn (OpenVPN), .json, .yaml,
 * proxy URIs, Telegram tg://proxy links, V2Ray/Shadowsocks URIs, and GitHub raw URLs.
 * Never executes imported files or silently trusts/activates imported entries.
 */
object ProfileImportParser {
    private const val MAX_IMPORT_BYTES = 2 * 1024 * 1024

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    suspend fun fetchAndParseUrl(
        rawUrl: String,
        allowInsecureHttp: Boolean,
        existingKeys: Set<String>
    ): ImportPreviewResult = withContext(Dispatchers.IO) {
        val githubRawSuggestion = UrlSecurityValidator.detectGitHubHtmlUrl(rawUrl)
        if (githubRawSuggestion != null) {
            return@withContext ImportPreviewResult(
                sourceLabel = rawUrl,
                candidates = emptyList(),
                totalEntries = 0,
                validEntries = 0,
                invalidEntries = 0,
                duplicateEntries = 0,
                unsupportedEntries = 0,
                warningMessage = "GitHub HTML page detected. Please use the direct raw file URL instead:\n$githubRawSuggestion"
            )
        }

        when (val validation = UrlSecurityValidator.validateRemoteUrl(rawUrl, allowInsecureHttp)) {
            is UrlValidationResult.Invalid -> {
                return@withContext ImportPreviewResult(
                    sourceLabel = rawUrl,
                    candidates = emptyList(),
                    totalEntries = 0,
                    validEntries = 0,
                    invalidEntries = 0,
                    duplicateEntries = 0,
                    unsupportedEntries = 0,
                    warningMessage = validation.reason
                )
            }
            is UrlValidationResult.RequiresHttpConsent -> {
                return@withContext ImportPreviewResult(
                    sourceLabel = rawUrl,
                    candidates = emptyList(),
                    totalEntries = 0,
                    validEntries = 0,
                    invalidEntries = 0,
                    duplicateEntries = 0,
                    unsupportedEntries = 0,
                    warningMessage = "HTTPS_REQUIRED: Enable insecure HTTP consent to fetch from ${validation.url}"
                )
            }
            is UrlValidationResult.Valid -> Unit
        }

        try {
            val req = Request.Builder()
                .url(rawUrl.trim())
                .header("User-Agent", "GoatXr-Importer/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ImportPreviewResult(
                        sourceLabel = rawUrl,
                        candidates = emptyList(),
                        totalEntries = 0,
                        validEntries = 0,
                        invalidEntries = 0,
                        duplicateEntries = 0,
                        unsupportedEntries = 0,
                        warningMessage = "HTTP ${resp.code}: ${resp.message}"
                    )
                }
                val body = resp.body ?: return@withContext emptyResult(rawUrl, "Empty response")
                if (body.contentLength() > MAX_IMPORT_BYTES) {
                    return@withContext emptyResult(rawUrl, "Remote file exceeds 2 MB limit.")
                }
                val text = body.string().take(MAX_IMPORT_BYTES)
                if (text.trimStart().startsWith("<!DOCTYPE html", true) || text.trimStart().startsWith("<html", true)) {
                    return@withContext emptyResult(
                        rawUrl,
                        "HTML webpage detected instead of raw config/proxy list. Provide a direct raw file URL."
                    )
                }
                parseContent(text, rawUrl, existingKeys)
            }
        } catch (e: Exception) {
            emptyResult(rawUrl, e.localizedMessage ?: "Failed to fetch URL")
        }
    }

    fun parseContent(
        rawContent: String,
        sourceLabel: String,
        existingKeys: Set<String>
    ): ImportPreviewResult {
        val trimmed = rawContent.trim()
        if (trimmed.isEmpty()) {
            return emptyResult(sourceLabel, "File or text input is empty.")
        }

        val candidates = mutableListOf<ImportCandidate>()
        val seenKeys = existingKeys.toMutableSet()

        // 1. Check WireGuard .conf block
        if (trimmed.contains("[Interface]", ignoreCase = true) && trimmed.contains("[Peer]", ignoreCase = true)) {
            candidates.add(parseWireGuardConf(trimmed, sourceLabel, seenKeys))
            return summarize(sourceLabel, candidates)
        }

        // 2. Check OpenVPN .ovpn config
        if (trimmed.contains("remote ", ignoreCase = true) &&
            (trimmed.contains("client", ignoreCase = true) || trimmed.contains("<ca>", ignoreCase = true))
        ) {
            candidates.add(parseOpenVpnConf(trimmed, sourceLabel, seenKeys))
            return summarize(sourceLabel, candidates)
        }

        // 3. Check JSON array/object
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val jsonCandidates = parseJsonConfig(trimmed, sourceLabel, seenKeys)
            if (jsonCandidates.isNotEmpty()) {
                return summarize(sourceLabel, jsonCandidates)
            }
        }

        // 4. Line-by-line URI / host:port / YAML entry parsing
        trimmed.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) {
                return@forEach
            }
            val cleaned = line.removePrefix("- ").trim()
            if (cleaned.isEmpty()) return@forEach
            candidates.add(parseSingleLine(cleaned, sourceLabel, seenKeys))
        }

        return summarize(sourceLabel, candidates)
    }

    private fun parseSingleLine(
        line: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val lower = line.lowercase()
        return when {
            lower.startsWith("tg://proxy") || lower.startsWith("https://t.me/proxy") ->
                parseTelegramUri(line, sourceLabel, seenKeys)
            lower.startsWith("socks5://") || lower.startsWith("socks4://") ||
                lower.startsWith("http://") || lower.startsWith("https://") ->
                parseProxyUri(line, sourceLabel, seenKeys)
            lower.startsWith("vless://") || lower.startsWith("vmess://") || lower.startsWith("trojan://") ->
                parseV2RayUri(line, sourceLabel, seenKeys)
            lower.startsWith("ss://") ->
                parseShadowsocksUri(line, sourceLabel, seenKeys)
            line.contains("://") -> {
                val scheme = line.substringBefore("://")
                ImportCandidate(
                    id = UUID.randomUUID().toString(),
                    name = "Unsupported ($scheme)",
                    protocol = null,
                    rawScheme = scheme,
                    host = "",
                    port = 0,
                    sourceLabel = sourceLabel,
                    isValid = false,
                    isDuplicate = false,
                    isUnsupported = true,
                    validationNote = "Unsupported protocol scheme: $scheme://"
                )
            }
            else -> parseHostPortLine(line, sourceLabel, seenKeys)
        }
    }

    private fun parseProxyUri(
        uriText: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        return try {
            val uri = URI(uriText)
            val proto = when (uri.scheme?.lowercase()) {
                "socks5" -> ProtocolType.SOCKS5
                "socks4" -> ProtocolType.SOCKS4
                "https" -> ProtocolType.HTTPS
                "http" -> ProtocolType.HTTP
                else -> null
            } ?: return unsupportedCandidate(uriText, sourceLabel)

            val host = uri.host.orEmpty()
            val port = uri.port
            if (host.isBlank() || port !in 1..65535) {
                return invalidCandidate(uriText, proto, sourceLabel, "Invalid host or port")
            }

            val userInfo = uri.rawUserInfo.orEmpty()
            val (user, pass) = if (userInfo.contains(":")) {
                val idx = userInfo.indexOf(':')
                URLDecoder.decode(userInfo.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(userInfo.substring(idx + 1), "UTF-8")
            } else {
                URLDecoder.decode(userInfo, "UTF-8") to ""
            }

            val key = "${proto.name}:$host:$port"
            val dup = !seenKeys.add(key)
            val label = uri.fragment?.takeIf { it.isNotBlank() } ?: "${proto.displayName} $host:$port"
            ImportCandidate(
                id = UUID.randomUUID().toString(),
                name = label,
                protocol = proto,
                rawScheme = proto.name,
                host = host,
                port = port,
                username = user,
                password = pass,
                sourceLabel = sourceLabel,
                isValid = true,
                isDuplicate = dup,
                isUnsupported = false,
                validationNote = if (dup) "Duplicate entry" else "Valid ${proto.displayName} URI"
            )
        } catch (_: Exception) {
            invalidCandidate(uriText, null, sourceLabel, "Malformed proxy URI")
        }
    }

    private fun parseHostPortLine(
        line: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val parts = line.split(":")
        if (parts.size != 2 && parts.size != 4) {
            return invalidCandidate(line, null, sourceLabel, "Expected host:port or host:port:user:pass")
        }
        val host = parts[0].trim()
        val port = parts[1].trim().toIntOrNull()
        if (host.isBlank() || port == null || port !in 1..65535) {
            return invalidCandidate(line, null, sourceLabel, "Invalid host or port")
        }
        val user = parts.getOrNull(2)?.trim().orEmpty()
        val pass = parts.getOrNull(3)?.trim().orEmpty()
        val proto = ProtocolType.SOCKS5
        val key = "${proto.name}:$host:$port"
        val dup = !seenKeys.add(key)
        return ImportCandidate(
            id = UUID.randomUUID().toString(),
            name = "Imported $host:$port",
            protocol = proto,
            rawScheme = proto.name,
            host = host,
            port = port,
            username = user,
            password = pass,
            sourceLabel = sourceLabel,
            isValid = true,
            isDuplicate = dup,
            isUnsupported = false,
            validationNote = if (dup) "Duplicate entry" else "Parsed host:port as SOCKS5"
        )
    }

    private fun parseTelegramUri(
        line: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        return try {
            val uri = URI(line)
            val params = parseQueryParams(uri.rawQuery.orEmpty())
            val server = params["server"].orEmpty()
            val port = params["port"]?.toIntOrNull()
            val secret = params["secret"].orEmpty()
            if (server.isBlank() || port == null || port !in 1..65535 || !ProxyTester.isValidMTProtoSecret(secret)) {
                return invalidCandidate(line, ProtocolType.MTPROTO, sourceLabel, "Invalid MTProto server, port, or secret")
            }
            val key = "MTPROTO:$server:$port"
            val dup = !seenKeys.add(key)
            ImportCandidate(
                id = UUID.randomUUID().toString(),
                name = "Telegram $server",
                protocol = ProtocolType.MTPROTO,
                rawScheme = "MTPROTO",
                host = server,
                port = port,
                secret = secret,
                sourceLabel = sourceLabel,
                isValid = true,
                isDuplicate = dup,
                isUnsupported = false,
                validationNote = if (dup) "Duplicate MTProto proxy" else "Valid tg://proxy configuration"
            )
        } catch (_: Exception) {
            invalidCandidate(line, ProtocolType.MTPROTO, sourceLabel, "Malformed tg://proxy URI")
        }
    }

    private fun parseV2RayUri(
        line: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val validated = V2RayConfigHelper.validateAndParseConfig(line)
        val preview = validated.preview
        if (!validated.isValid || preview == null) {
            return invalidCandidate(
                line,
                ProtocolType.V2RAY,
                sourceLabel,
                validated.errors.firstOrNull() ?: "Invalid V2Ray URI"
            )
        }
        val dup = !seenKeys.add("V2RAY:${preview.host}:${preview.port}")
        return ImportCandidate(
            id = UUID.randomUUID().toString(),
            name = preview.profileName,
            protocol = ProtocolType.V2RAY,
            rawScheme = preview.protocolSubtype,
            host = preview.host,
            port = preview.port,
            rawConfig = preview.canonicalConfig,
            sourceLabel = sourceLabel,
            isValid = true,
            isDuplicate = dup,
            isUnsupported = false,
            validationNote = if (dup) "Duplicate V2Ray entry" else "${preview.protocolSubtype} (${preview.transport.uppercase()}, ${preview.tlsInfo}) • ${preview.maskedCredential}"
        )
    }

    private fun parseShadowsocksUri(
        line: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val validated = V2RayConfigHelper.parseShadowsocksUri(line, "")
        val preview = validated.preview
        if (!validated.isValid || preview == null) {
            return invalidCandidate(
                line,
                ProtocolType.SHADOWSOCKS,
                sourceLabel,
                validated.errors.firstOrNull() ?: "Invalid ss:// URI"
            )
        }
        val dup = !seenKeys.add("SS:${preview.host}:${preview.port}")
        return ImportCandidate(
            id = UUID.randomUUID().toString(),
            name = preview.profileName,
            protocol = ProtocolType.SHADOWSOCKS,
            rawScheme = "SHADOWSOCKS",
            host = preview.host,
            port = preview.port,
            rawConfig = preview.canonicalConfig,
            sourceLabel = sourceLabel,
            isValid = true,
            isDuplicate = dup,
            isUnsupported = false,
            validationNote = if (dup) "Duplicate Shadowsocks/Outline entry" else "Outline / Shadowsocks (${preview.tlsInfo}) • ${preview.maskedCredential}"
        )
    }

    private fun parseWireGuardConf(
        conf: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val endpointLine = conf.lineSequence()
            .firstOrNull { it.trim().startsWith("Endpoint", ignoreCase = true) }
        val endpointVal = endpointLine?.substringAfter("=")?.trim().orEmpty()
        val host = endpointVal.substringBeforeLast(":").trim('[', ']')
        val port = endpointVal.substringAfterLast(":", "51820").toIntOrNull() ?: 51820
        val valid = host.isNotBlank() && port in 1..65535 && conf.contains("PrivateKey", ignoreCase = true)
        val dup = valid && !seenKeys.add("WG:$host:$port")
        return ImportCandidate(
            id = UUID.randomUUID().toString(),
            name = if (host.isNotBlank()) "WireGuard $host" else "WireGuard Config",
            protocol = ProtocolType.WIREGUARD,
            rawScheme = "WIREGUARD",
            host = host,
            port = port,
            rawConfig = conf,
            sourceLabel = sourceLabel,
            isValid = valid,
            isDuplicate = dup,
            isUnsupported = false,
            validationNote = when {
                !valid -> "Missing WireGuard PrivateKey or Endpoint"
                dup -> "Duplicate WireGuard endpoint"
                else -> "Valid WireGuard .conf parsed (native WG module required for tunnel)"
            }
        )
    }

    private fun parseOpenVpnConf(
        conf: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): ImportCandidate {
        val remoteLine = conf.lineSequence()
            .firstOrNull { it.trim().startsWith("remote ", ignoreCase = true) }
        val tokens = remoteLine?.trim()?.split(Regex("\\s+")) ?: emptyList()
        val host = tokens.getOrNull(1).orEmpty()
        val port = tokens.getOrNull(2)?.toIntOrNull() ?: 1194
        val valid = host.isNotBlank() && port in 1..65535
        val dup = valid && !seenKeys.add("OVPN:$host:$port")
        return ImportCandidate(
            id = UUID.randomUUID().toString(),
            name = if (host.isNotBlank()) "OpenVPN $host" else "OpenVPN Config",
            protocol = ProtocolType.OPENVPN,
            rawScheme = "OPENVPN",
            host = host,
            port = port,
            rawConfig = conf,
            sourceLabel = sourceLabel,
            isValid = valid,
            isDuplicate = dup,
            isUnsupported = false,
            validationNote = when {
                !valid -> "Missing OpenVPN remote directive"
                dup -> "Duplicate OpenVPN remote"
                else -> "Valid .ovpn parsed (native OpenVPN engine required for tunnel)"
            }
        )
    }

    private fun parseJsonConfig(
        jsonText: String,
        sourceLabel: String,
        seenKeys: MutableSet<String>
    ): List<ImportCandidate> {
        val parsed = runCatching { Json.parseToJsonElement(jsonText) }.getOrNull() ?: return emptyList()

        // Check for V2Ray full client JSON ("outbounds") or single outbound object first
        if (parsed is JsonObject && (parsed.containsKey("outbounds") || (parsed.containsKey("protocol") && parsed.containsKey("settings")))) {
            val res = V2RayConfigHelper.validateAndParseConfig(jsonText)
            val preview = res.preview
            return if (res.isValid && preview != null) {
                val dup = !seenKeys.add("${preview.protocol.name}:${preview.host}:${preview.port}")
                listOf(
                    ImportCandidate(
                        id = UUID.randomUUID().toString(),
                        name = preview.profileName,
                        protocol = preview.protocol,
                        rawScheme = preview.protocolSubtype,
                        host = preview.host,
                        port = preview.port,
                        rawConfig = preview.canonicalConfig,
                        sourceLabel = sourceLabel,
                        isValid = true,
                        isDuplicate = dup,
                        isUnsupported = false,
                        validationNote = if (dup) "Duplicate V2Ray JSON profile" else "${preview.protocolSubtype} (${preview.transport.uppercase()}, ${preview.tlsInfo}) • ${preview.maskedCredential}"
                    )
                )
            } else {
                listOf(
                    invalidCandidate(
                        jsonText,
                        ProtocolType.V2RAY,
                        sourceLabel,
                        res.errors.firstOrNull() ?: "Invalid V2Ray JSON configuration"
                    )
                )
            }
        }

        val arr: JsonArray = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["profiles"] as? JsonArray)
                ?: (parsed["proxies"] as? JsonArray)
                ?: (parsed["servers"] as? JsonArray)
                ?: return emptyList()
            else -> return emptyList()
        }

        val list = mutableListOf<ImportCandidate>()
        for (item in arr) {
            when (item) {
                is JsonPrimitive -> if (item.isString) list.add(parseSingleLine(item.content.trim(), sourceLabel, seenKeys))
                is JsonObject -> {
                    fun jStr(k: String) = (item[k] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                    val host = jStr("host").ifBlank { jStr("ip") }
                    val port = (item["port"] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.toIntOrNull() } ?: 0
                    val protoRaw = jStr("protocol").ifBlank { "SOCKS5" }.uppercase()
                    val proto = enumValues<ProtocolType>().firstOrNull { it.name == protoRaw }
                    val name = jStr("name").ifBlank { "$protoRaw $host" }
                    if (proto == null || proto.isLegacyUnsafe) {
                        list.add(unsupportedCandidate(item.toString(), sourceLabel))
                    } else if (host.isBlank() || port !in 1..65535) {
                        list.add(invalidCandidate(item.toString(), proto, sourceLabel, "Invalid JSON entry"))
                    } else {
                        val dup = !seenKeys.add("${proto.name}:$host:$port")
                        list.add(
                            ImportCandidate(
                                id = UUID.randomUUID().toString(),
                                name = name,
                                protocol = proto,
                                rawScheme = proto.name,
                                host = host,
                                port = port,
                                username = jStr("username"),
                                password = jStr("password"),
                                secret = jStr("secret"),
                                sourceLabel = sourceLabel,
                                isValid = true,
                                isDuplicate = dup,
                                isUnsupported = false,
                                validationNote = if (dup) "Duplicate JSON entry" else "Valid JSON ${proto.displayName} entry"
                            )
                        )
                    }
                }
                else -> Unit
            }
        }
        return list
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
        }.toMap()
    }

    private fun invalidCandidate(raw: String, proto: ProtocolType?, source: String, note: String) = ImportCandidate(
        id = UUID.randomUUID().toString(),
        name = raw.take(32),
        protocol = proto,
        rawScheme = proto?.name ?: "INVALID",
        host = "",
        port = 0,
        sourceLabel = source,
        isValid = false,
        isDuplicate = false,
        isUnsupported = false,
        validationNote = note
    )

    private fun unsupportedCandidate(raw: String, source: String) = ImportCandidate(
        id = UUID.randomUUID().toString(),
        name = raw.take(32),
        protocol = null,
        rawScheme = "UNSUPPORTED",
        host = "",
        port = 0,
        sourceLabel = source,
        isValid = false,
        isDuplicate = false,
        isUnsupported = true,
        validationNote = "Unsupported protocol format"
    )

    private fun emptyResult(source: String, warning: String) = ImportPreviewResult(
        sourceLabel = source,
        candidates = emptyList(),
        totalEntries = 0,
        validEntries = 0,
        invalidEntries = 0,
        duplicateEntries = 0,
        unsupportedEntries = 0,
        warningMessage = warning
    )

    private fun summarize(source: String, candidates: List<ImportCandidate>): ImportPreviewResult {
        return ImportPreviewResult(
            sourceLabel = source,
            candidates = candidates,
            totalEntries = candidates.size,
            validEntries = candidates.count { it.isValid && !it.isDuplicate },
            invalidEntries = candidates.count { !it.isValid && !it.isUnsupported },
            duplicateEntries = candidates.count { it.isDuplicate },
            unsupportedEntries = candidates.count { it.isUnsupported }
        )
    }
}
