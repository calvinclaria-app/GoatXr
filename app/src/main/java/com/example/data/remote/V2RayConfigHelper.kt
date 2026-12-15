package com.example.data.remote

import com.example.data.model.ProtocolType
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class ValidatedV2RayPreview(
    val profileName: String,
    val protocol: ProtocolType,
    val protocolSubtype: String,
    val host: String,
    val port: Int,
    val transport: String,
    val tlsInfo: String,
    val maskedCredential: String,
    val canonicalConfig: String
)

data class V2RayValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val preview: ValidatedV2RayPreview? = null
)

/**
 * Pure Kotlin parser, formatter, validator, and secret-masking helper for
 * V2Ray JSON (outbounds), VLESS, VMess, Trojan, Shadowsocks/Outline, WireGuard, and OpenVPN configs.
 * Uses kotlinx.serialization.json so validation & formatting work identically on Android and JVM tests.
 */
object V2RayConfigHelper {

    @OptIn(ExperimentalSerializationApi::class)
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.intVal(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.let { p -> p.intOrNull ?: p.contentOrNull?.toIntOrNull() } ?: default

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    fun maskSecret(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "—"
        return when {
            clean.length <= 4 -> "••••"
            clean.length <= 8 -> "${clean.take(2)}••••"
            else -> "${clean.take(4)}••••${clean.takeLast(4)}"
        }
    }

    fun formatJsonIfValid(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Editor is empty."))
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return Result.failure(IllegalArgumentException("Input is not a JSON object or array."))
        }
        return try {
            val elem = Json.parseToJsonElement(trimmed)
            Result.success(prettyJson.encodeToString(JsonElement.serializer(), elem))
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid JSON syntax: ${e.message ?: "malformed JSON"}"))
        }
    }

    fun validateAndParseConfig(
        raw: String,
        suggestedName: String = ""
    ): V2RayValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return V2RayValidationResult(
                isValid = false,
                errors = listOf("Configuration text is empty. Paste V2Ray JSON, URI, WireGuard .conf, or OpenVPN .ovpn.")
            )
        }

        val lower = trimmed.lowercase()
        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> parseAndValidateJson(trimmed, suggestedName)
            lower.startsWith("vless://") -> parseVlessUri(trimmed, suggestedName)
            lower.startsWith("vmess://") -> parseVmessUri(trimmed, suggestedName)
            lower.startsWith("trojan://") -> parseTrojanUri(trimmed, suggestedName)
            lower.startsWith("ss://") -> parseShadowsocksUri(trimmed, suggestedName)
            trimmed.contains("[Interface]", ignoreCase = true) && trimmed.contains("[Peer]", ignoreCase = true) ->
                parseWireGuardConf(trimmed, suggestedName)
            trimmed.contains("remote ", ignoreCase = true) &&
                (trimmed.contains("client", ignoreCase = true) ||
                    trimmed.contains("<ca>", ignoreCase = true) ||
                    trimmed.contains("dev tun", ignoreCase = true)) ->
                parseOpenVpnConf(trimmed, suggestedName)
            trimmed.contains("://") -> {
                val scheme = trimmed.substringBefore("://").lowercase()
                val msg = if (scheme == "pptp") {
                    "PPTP is legacy/unsafe and disabled in GoatXr."
                } else {
                    "Unsupported VPN config URI scheme: $scheme://"
                }
                V2RayValidationResult(isValid = false, errors = listOf(msg))
            }
            else -> V2RayValidationResult(
                isValid = false,
                errors = listOf(
                    "Unrecognized configuration format. Supported: V2Ray JSON, vless://, vmess://, trojan://, ss://, WireGuard .conf, OpenVPN .ovpn."
                )
            )
        }
    }

    private fun parseAndValidateJson(jsonText: String, suggestedName: String): V2RayValidationResult {
        val parsedElement: JsonElement = try {
            Json.parseToJsonElement(jsonText)
        } catch (e: Exception) {
            return V2RayValidationResult(
                isValid = false,
                errors = listOf("JSON syntax error: ${e.message ?: "Malformed JSON"}")
            )
        }

        val rootObj: JsonObject = when (parsedElement) {
            is JsonArray -> {
                if (parsedElement.isEmpty()) {
                    return V2RayValidationResult(false, listOf("JSON array is empty."))
                }
                when (val first = parsedElement[0]) {
                    is JsonPrimitive -> if (first.isString) return validateAndParseConfig(first.content, suggestedName)
                    else return V2RayValidationResult(false, listOf("Unsupported JSON array entry."))
                    is JsonObject -> first
                    else -> return V2RayValidationResult(false, listOf("Unsupported JSON array entry."))
                }
            }
            is JsonObject -> parsedElement
            else -> return V2RayValidationResult(false, listOf("Top-level JSON must be an object or array."))
        }

        val formattedJson = prettyJson.encodeToString(JsonObject.serializer(), rootObj)

        // 1. Standard V2Ray client config with "outbounds"
        val outbounds = rootObj.arr("outbounds")
        if (outbounds != null) {
            if (outbounds.isEmpty()) {
                return V2RayValidationResult(false, listOf("V2Ray 'outbounds' array is empty."))
            }
            var chosen: JsonObject? = null
            for (elem in outbounds) {
                val item = elem as? JsonObject ?: continue
                val p = item.str("protocol").lowercase()
                if (p !in setOf("freedom", "blackhole", "dns", "")) {
                    chosen = item
                    break
                }
            }
            if (chosen == null) {
                return V2RayValidationResult(
                    isValid = false,
                    errors = listOf("No proxy outbound found in 'outbounds' (only freedom/blackhole/dns present).")
                )
            }
            val baseName = rootObj.str("remarks").ifBlank { suggestedName }
            return parseV2RayOutboundObject(chosen, baseName, formattedJson)
        }

        // 2. Single outbound object directly
        if (rootObj.containsKey("protocol") && (rootObj.containsKey("settings") || rootObj.containsKey("streamSettings"))) {
            val baseName = rootObj.str("tag").ifBlank { suggestedName }
            return parseV2RayOutboundObject(rootObj, baseName, formattedJson)
        }

        // 3. Flat VMess-style JSON payload (add, port, id)
        if (rootObj.containsKey("add") && rootObj.containsKey("port")) {
            return validateVmessJsonObject(rootObj, suggestedName, formattedJson)
        }

        // 4. Flat generic JSON entry (host/ip + port + protocol)
        val host = rootObj.str("host").ifBlank { rootObj.str("ip") }
        val port = rootObj.intVal("port", 0)
        val protoRaw = rootObj.str("protocol").uppercase()
        if (protoRaw == "PPTP") {
            return V2RayValidationResult(false, listOf("PPTP is legacy/unsafe and disabled."))
        }
        val proto = enumValues<ProtocolType>().firstOrNull { it.name == protoRaw }
        if (host.isBlank() || port !in 1..65535 || proto == null) {
            val errors = mutableListOf<String>()
            if (proto == null) errors.add("Missing or unsupported 'protocol' (expected V2RAY/SHADOWSOCKS/WIREGUARD/OPENVPN or V2Ray outbounds JSON).")
            if (host.isBlank()) errors.add("Missing server 'host' / 'address'.")
            if (port !in 1..65535) errors.add("Missing or invalid 'port' (1–65535).")
            return V2RayValidationResult(false, errors)
        }

        val secret = rootObj.str("uuid").ifBlank { rootObj.str("password").ifBlank { rootObj.str("secret") } }
        val name = suggestedName.trim().ifBlank { rootObj.str("name").ifBlank { "${proto.displayName} $host" } }
        return V2RayValidationResult(
            isValid = true,
            preview = ValidatedV2RayPreview(
                profileName = name,
                protocol = proto,
                protocolSubtype = proto.name,
                host = host,
                port = port,
                transport = rootObj.str("transport").ifBlank { "tcp" }.lowercase(),
                tlsInfo = rootObj.str("security").ifBlank { "Unknown" },
                maskedCredential = if (secret.isNotBlank()) maskSecret(secret) else "None",
                canonicalConfig = formattedJson
            )
        )
    }

    private fun parseV2RayOutboundObject(
        outbound: JsonObject,
        suggestedName: String,
        canonicalJson: String
    ): V2RayValidationResult {
        val rawProto = outbound.str("protocol").lowercase()
        val settings = outbound.obj("settings")
        val stream = outbound.obj("streamSettings")
        val network = stream?.str("network")?.ifBlank { "tcp" } ?: "tcp"
        val security = stream?.str("security")?.ifBlank { "none" } ?: "none"
        val sni = stream?.obj("tlsSettings")?.str("serverName").orEmpty()
            .ifBlank { stream?.obj("realitySettings")?.str("serverName").orEmpty() }
        val tlsLabel = buildTlsLabel(security, sni)

        val errors = mutableListOf<String>()
        when (rawProto) {
            "vless", "vmess" -> {
                val vnext = settings?.arr("vnext")?.firstOrNull() as? JsonObject
                if (vnext == null) {
                    errors.add("Missing 'settings.vnext[0]' server object for $rawProto.")
                    return V2RayValidationResult(false, errors)
                }
                val address = vnext.str("address")
                val port = vnext.intVal("port", 0)
                val user = vnext.arr("users")?.firstOrNull() as? JsonObject
                val uuid = user?.str("id").orEmpty()
                if (address.isBlank()) errors.add("Missing server 'address' in vnext[0].")
                if (port !in 1..65535) errors.add("Invalid or missing 'port' (1–65535) in vnext[0].")
                if (uuid.isBlank()) errors.add("Missing user 'id' (UUID) in vnext[0].users[0].")
                if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

                val name = suggestedName.trim()
                    .ifBlank { outbound.str("tag").takeIf { it.isNotBlank() && it != "proxy" }.orEmpty() }
                    .ifBlank { "${rawProto.uppercase()} $address" }
                return V2RayValidationResult(
                    isValid = true,
                    preview = ValidatedV2RayPreview(
                        profileName = name,
                        protocol = ProtocolType.V2RAY,
                        protocolSubtype = rawProto.uppercase(),
                        host = address,
                        port = port,
                        transport = network.lowercase(),
                        tlsInfo = tlsLabel,
                        maskedCredential = "UUID: ${maskSecret(uuid)}",
                        canonicalConfig = canonicalJson
                    )
                )
            }
            "trojan", "shadowsocks" -> {
                val server = settings?.arr("servers")?.firstOrNull() as? JsonObject
                if (server == null) {
                    errors.add("Missing 'settings.servers[0]' object for $rawProto.")
                    return V2RayValidationResult(false, errors)
                }
                val address = server.str("address")
                val port = server.intVal("port", 0)
                val password = server.str("password")
                if (address.isBlank()) errors.add("Missing server 'address' in servers[0].")
                if (port !in 1..65535) errors.add("Invalid or missing 'port' (1–65535) in servers[0].")
                if (password.isBlank()) errors.add("Missing 'password' in servers[0].")
                if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

                val mappedProto = if (rawProto == "shadowsocks") ProtocolType.SHADOWSOCKS else ProtocolType.V2RAY
                val cipher = server.str("method").takeIf { it.isNotBlank() }
                val effectiveTls = if (rawProto == "shadowsocks") {
                    cipher?.let { "AEAD ($it)" } ?: "AEAD"
                } else {
                    tlsLabel
                }
                val name = suggestedName.trim()
                    .ifBlank { outbound.str("tag").takeIf { it.isNotBlank() && it != "proxy" }.orEmpty() }
                    .ifBlank { "${rawProto.uppercase()} $address" }
                return V2RayValidationResult(
                    isValid = true,
                    preview = ValidatedV2RayPreview(
                        profileName = name,
                        protocol = mappedProto,
                        protocolSubtype = rawProto.uppercase(),
                        host = address,
                        port = port,
                        transport = network.lowercase(),
                        tlsInfo = effectiveTls,
                        maskedCredential = "Password: ${maskSecret(password)}",
                        canonicalConfig = canonicalJson
                    )
                )
            }
            else -> {
                return V2RayValidationResult(
                    isValid = false,
                    errors = listOf("Unsupported outbound protocol '$rawProto'. Supported: vless, vmess, trojan, shadowsocks.")
                )
            }
        }
    }

    private fun parseVlessUri(uriStr: String, suggestedName: String): V2RayValidationResult {
        return try {
            val uri = URI(uriStr)
            val uuid = uri.userInfo.orEmpty().trim()
            val host = uri.host.orEmpty().trim()
            val port = uri.port
            val errors = mutableListOf<String>()
            if (uuid.isBlank()) errors.add("VLESS URI missing UUID before '@'.")
            if (host.isBlank()) errors.add("VLESS URI missing server host.")
            if (port !in 1..65535) errors.add("VLESS URI missing or invalid port (1–65535).")
            if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

            val query = parseQueryParams(uri.rawQuery.orEmpty())
            val transport = query["type"]?.ifBlank { "tcp" } ?: "tcp"
            val security = query["security"]?.ifBlank { "none" } ?: "none"
            val sni = query["sni"].orEmpty().ifBlank { query["host"].orEmpty() }
            val fragName = uri.fragment?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }?.trim()
            val name = suggestedName.trim().ifBlank { fragName.orEmpty() }.ifBlank { "VLESS $host" }

            V2RayValidationResult(
                isValid = true,
                preview = ValidatedV2RayPreview(
                    profileName = name,
                    protocol = ProtocolType.V2RAY,
                    protocolSubtype = "VLESS",
                    host = host,
                    port = port,
                    transport = transport.lowercase(),
                    tlsInfo = buildTlsLabel(security, sni),
                    maskedCredential = "UUID: ${maskSecret(uuid)}",
                    canonicalConfig = uriStr
                )
            )
        } catch (e: Exception) {
            V2RayValidationResult(false, listOf("Malformed VLESS URI: ${e.message ?: "parse failure"}"))
        }
    }

    private fun parseVmessUri(uriStr: String, suggestedName: String): V2RayValidationResult {
        return try {
            val payload = uriStr.removePrefix("vmess://").substringBefore("#").trim()
            val decoded = String(decodeBase64Flexible(payload), StandardCharsets.UTF_8)
            val obj = Json.parseToJsonElement(decoded) as? JsonObject
                ?: return V2RayValidationResult(false, listOf("VMess Base64 payload is not a JSON object."))
            validateVmessJsonObject(obj, suggestedName, uriStr)
        } catch (e: Exception) {
            V2RayValidationResult(false, listOf("Malformed VMess Base64/JSON URI: ${e.message ?: "decode error"}"))
        }
    }

    private fun validateVmessJsonObject(
        obj: JsonObject,
        suggestedName: String,
        canonical: String
    ): V2RayValidationResult {
        val host = obj.str("add")
        val port = obj.intVal("port", 0)
        val uuid = obj.str("id")
        val errors = mutableListOf<String>()
        if (host.isBlank()) errors.add("VMess config missing server 'add' host.")
        if (port !in 1..65535) errors.add("VMess config invalid or missing 'port' (1–65535).")
        if (uuid.isBlank()) errors.add("VMess config missing client 'id' (UUID).")
        if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

        val net = obj.str("net").ifBlank { "tcp" }
        val tls = obj.str("tls").ifBlank { "none" }
        val sni = obj.str("sni").ifBlank { obj.str("host") }
        val ps = obj.str("ps")
        val name = suggestedName.trim().ifBlank { ps }.ifBlank { "VMess $host" }

        return V2RayValidationResult(
            isValid = true,
            preview = ValidatedV2RayPreview(
                profileName = name,
                protocol = ProtocolType.V2RAY,
                protocolSubtype = "VMESS",
                host = host,
                port = port,
                transport = net.lowercase(),
                tlsInfo = buildTlsLabel(tls, sni),
                maskedCredential = "UUID: ${maskSecret(uuid)}",
                canonicalConfig = canonical
            )
        )
    }

    private fun parseTrojanUri(uriStr: String, suggestedName: String): V2RayValidationResult {
        return try {
            val uri = URI(uriStr)
            val password = uri.userInfo.orEmpty().trim()
            val host = uri.host.orEmpty().trim()
            val port = uri.port
            val errors = mutableListOf<String>()
            if (password.isBlank()) errors.add("Trojan URI missing password before '@'.")
            if (host.isBlank()) errors.add("Trojan URI missing server host.")
            if (port !in 1..65535) errors.add("Trojan URI missing or invalid port (1–65535).")
            if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

            val query = parseQueryParams(uri.rawQuery.orEmpty())
            val transport = query["type"]?.ifBlank { "tcp" } ?: "tcp"
            val security = query["security"]?.ifBlank { "tls" } ?: "tls"
            val sni = query["sni"].orEmpty().ifBlank { query["host"].orEmpty() }
            val fragName = uri.fragment?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }?.trim()
            val name = suggestedName.trim().ifBlank { fragName.orEmpty() }.ifBlank { "Trojan $host" }

            V2RayValidationResult(
                isValid = true,
                preview = ValidatedV2RayPreview(
                    profileName = name,
                    protocol = ProtocolType.V2RAY,
                    protocolSubtype = "TROJAN",
                    host = host,
                    port = port,
                    transport = transport.lowercase(),
                    tlsInfo = buildTlsLabel(security, sni),
                    maskedCredential = "Password: ${maskSecret(password)}",
                    canonicalConfig = uriStr
                )
            )
        } catch (e: Exception) {
            V2RayValidationResult(false, listOf("Malformed Trojan URI: ${e.message ?: "parse failure"}"))
        }
    }

    fun parseShadowsocksUri(uriStr: String, suggestedName: String): V2RayValidationResult {
        return try {
            val noScheme = uriStr.removePrefix("ss://").removePrefix("SS://").trim()
            val fragPart = noScheme.substringAfter("#", "")
            val bodyNoFrag = noScheme.substringBefore("#")
            val queryPart = bodyNoFrag.substringAfter("?", "")
            val corePart = bodyNoFrag.substringBefore("?")

            val decodedCore = if (corePart.contains("@")) {
                val userInfo = corePart.substringBefore("@")
                val hostPort = corePart.substringAfter("@")
                val userPlain = if (userInfo.contains(":")) userInfo else {
                    String(decodeBase64Flexible(userInfo), StandardCharsets.UTF_8)
                }
                "$userPlain@$hostPort"
            } else {
                String(decodeBase64Flexible(corePart), StandardCharsets.UTF_8)
            }

            if (!decodedCore.contains("@")) {
                return V2RayValidationResult(false, listOf("Shadowsocks URI missing host separator '@'."))
            }
            val creds = decodedCore.substringBefore("@")
            val hostPort = decodedCore.substringAfter("@").removeSuffix("/")
            val method = creds.substringBefore(":", "")
            val password = creds.substringAfter(":", "")

            val (host, port) = parseHostPortPair(hostPort)
            val errors = mutableListOf<String>()
            if (method.isBlank()) errors.add("Shadowsocks URI missing cipher method.")
            if (password.isBlank()) errors.add("Shadowsocks URI missing password.")
            if (host.isBlank()) errors.add("Shadowsocks URI missing server host.")
            if (port !in 1..65535) errors.add("Shadowsocks URI invalid port (1–65535).")
            if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

            val query = parseQueryParams(queryPart)
            val plugin = query["plugin"]?.substringBefore(";")?.takeIf { it.isNotBlank() }
            val fragDecoded = fragPart.takeIf { it.isNotBlank() }
                ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                ?.trim()
            val name = suggestedName.trim().ifBlank { fragDecoded.orEmpty() }.ifBlank { "Outline/SS $host" }

            V2RayValidationResult(
                isValid = true,
                preview = ValidatedV2RayPreview(
                    profileName = name,
                    protocol = ProtocolType.SHADOWSOCKS,
                    protocolSubtype = "SHADOWSOCKS",
                    host = host,
                    port = port,
                    transport = plugin ?: "tcp+udp",
                    tlsInfo = "Cipher: $method",
                    maskedCredential = "Key: ${maskSecret(password)}",
                    canonicalConfig = uriStr
                )
            )
        } catch (e: Exception) {
            V2RayValidationResult(false, listOf("Malformed ss:// URI: ${e.message ?: "decode error"}"))
        }
    }

    private fun parseWireGuardConf(conf: String, suggestedName: String): V2RayValidationResult {
        val privLine = conf.lineSequence().firstOrNull { it.trim().startsWith("PrivateKey", ignoreCase = true) }
        val privKey = privLine?.substringAfter("=")?.trim().orEmpty()
        val endpointLine = conf.lineSequence().firstOrNull { it.trim().startsWith("Endpoint", ignoreCase = true) }
        val endpointVal = endpointLine?.substringAfter("=")?.trim().orEmpty()
        val (host, port) = parseHostPortPair(endpointVal, defaultPort = 51820)

        val errors = mutableListOf<String>()
        if (privKey.isBlank()) errors.add("WireGuard config missing 'PrivateKey'.")
        if (host.isBlank()) errors.add("WireGuard config missing 'Endpoint' host.")
        if (port !in 1..65535) errors.add("WireGuard config invalid 'Endpoint' port.")
        if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

        val name = suggestedName.trim().ifBlank { "WireGuard $host" }
        return V2RayValidationResult(
            isValid = true,
            preview = ValidatedV2RayPreview(
                profileName = name,
                protocol = ProtocolType.WIREGUARD,
                protocolSubtype = "WIREGUARD",
                host = host,
                port = port,
                transport = "udp",
                tlsInfo = "Noise_IKpsk2 (ChaCha20-Poly1305)",
                maskedCredential = "PrivateKey: ${maskSecret(privKey)}",
                canonicalConfig = conf
            )
        )
    }

    private fun parseOpenVpnConf(conf: String, suggestedName: String): V2RayValidationResult {
        val remoteLine = conf.lineSequence().firstOrNull { it.trim().startsWith("remote ", ignoreCase = true) }
        val tokens = remoteLine?.trim()?.split(Regex("\\s+")).orEmpty()
        val host = tokens.getOrNull(1).orEmpty()
        val port = tokens.getOrNull(2)?.toIntOrNull() ?: 1194
        val protoLine = conf.lineSequence().firstOrNull { it.trim().startsWith("proto ", ignoreCase = true) }
        val transport = protoLine?.trim()?.split(Regex("\\s+"))?.getOrNull(1)?.lowercase() ?: "udp"
        val hasInlineCreds = conf.contains("<key>", ignoreCase = true) || conf.contains("<cert>", ignoreCase = true)

        val errors = mutableListOf<String>()
        if (host.isBlank()) errors.add("OpenVPN config missing 'remote <host> [port]'.")
        if (port !in 1..65535) errors.add("OpenVPN remote port must be between 1 and 65535.")
        if (errors.isNotEmpty()) return V2RayValidationResult(false, errors)

        val name = suggestedName.trim().ifBlank { "OpenVPN $host" }
        return V2RayValidationResult(
            isValid = true,
            preview = ValidatedV2RayPreview(
                profileName = name,
                protocol = ProtocolType.OPENVPN,
                protocolSubtype = "OPENVPN",
                host = host,
                port = port,
                transport = transport,
                tlsInfo = "OpenVPN TLS Control Channel",
                maskedCredential = if (hasInlineCreds) "Embedded <cert>/<key> (masked)" else "Auth/Config Ready",
                canonicalConfig = conf
            )
        )
    }

    private fun parseHostPortPair(raw: String, defaultPort: Int = 0): Pair<String, Int> {
        val clean = raw.trim()
        if (clean.startsWith("[")) {
            val endBracket = clean.indexOf(']')
            if (endBracket > 0) {
                val host = clean.substring(1, endBracket)
                val after = clean.substring(endBracket + 1)
                val port = after.removePrefix(":").toIntOrNull() ?: defaultPort
                return host to port
            }
        }
        val lastColon = clean.lastIndexOf(':')
        return if (lastColon > 0) {
            val host = clean.substring(0, lastColon).trim()
            val port = clean.substring(lastColon + 1).trim().toIntOrNull() ?: defaultPort
            host to port
        } else {
            clean to defaultPort
        }
    }

    private fun buildTlsLabel(security: String, sni: String): String {
        val sec = security.trim().lowercase()
        val label = when (sec) {
            "", "none" -> "None"
            "tls" -> "TLS"
            "reality" -> "REALITY"
            "xtls" -> "XTLS"
            else -> sec.uppercase()
        }
        return if (sni.isNotBlank() && label != "None") "$label (SNI: $sni)" else label
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else runCatching {
                URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }.getOrNull()
        }.toMap()
    }

    /**
     * Pure Kotlin RFC 4648 + URL-safe Base64 decoder (works identically on Android API 24+ and JVM unit tests).
     */
    fun decodeBase64Flexible(input: String): ByteArray {
        val cleaned = input.trim()
            .replace('-', '+')
            .replace('_', '/')
            .filter { !it.isWhitespace() }
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        val table = IntArray(256) { -1 }
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        alphabet.forEachIndexed { idx, ch -> table[ch.code] = idx }

        val out = ArrayList<Byte>(padded.length * 3 / 4)
        var i = 0
        while (i + 3 < padded.length) {
            val c0 = table[padded[i].code.coerceIn(0, 255)]
            val c1 = table[padded[i + 1].code.coerceIn(0, 255)]
            val c2 = if (padded[i + 2] == '=') -2 else table[padded[i + 2].code.coerceIn(0, 255)]
            val c3 = if (padded[i + 3] == '=') -2 else table[padded[i + 3].code.coerceIn(0, 255)]
            require(c0 >= 0 && c1 >= 0) { "Invalid Base64 character" }
            out.add(((c0 shl 2) or (c1 shr 4)).toByte())
            if (c2 >= 0) {
                out.add((((c1 and 0x0F) shl 4) or (c2 shr 2)).toByte())
                if (c3 >= 0) {
                    out.add((((c2 and 0x03) shl 6) or c3).toByte())
                }
            }
            i += 4
        }
        return out.toByteArray()
    }
}
