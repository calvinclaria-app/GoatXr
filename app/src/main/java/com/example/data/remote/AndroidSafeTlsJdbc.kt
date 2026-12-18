package com.example.data.remote

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSession

/**
 * Android-safe strict TLS HostnameVerifier delegating to platform Conscrypt/HttpsURLConnection
 * without touching desktop-only javax.naming.ldap.LdapName (missing on Android).
 * Must have a public zero-arg constructor for JDBC driver reflection instantiation.
 */
class AndroidDefaultHostnameVerifier : HostnameVerifier {
    override fun verify(hostname: String?, session: SSLSession?): Boolean {
        if (hostname.isNullOrBlank() || session == null) return false
        return HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
    }
}

enum class DbOperationSafety {
    SAFE_READ,
    MUTATION_REQUIRES_UNLOCK,
    DESTRUCTIVE_REQUIRES_CONFIRM
}

data class SqlValidationResult(
    val normalizedSql: String,
    val safety: DbOperationSafety,
    val isSingleStatement: Boolean,
    val boundedSql: String,
    val errorReason: String? = null
)

/**
 * Syntax-aware SQL & MongoDB safety validator.
 * Enforces read-only defaults, bounded SELECT pagination, identifier quoting,
 * and destructive operation confirmation gates.
 */
object DatabaseQueryGuard {
    private val IDENTIFIER_REGEX = Regex("^[A-Za-z_][A-Za-z0-9_]{0,63}$")
    private val LIMIT_REGEX = Regex("""\bLIMIT\s+(\d+)\b""", RegexOption.IGNORE_CASE)

    fun validateIdentifier(name: String): String {
        val trimmed = name.trim()
        require(IDENTIFIER_REGEX.matches(trimmed)) {
            "Invalid SQL identifier '$name'. Only alphanumeric characters and underscores are permitted."
        }
        return trimmed
    }

    fun inspectSql(rawSql: String, defaultLimit: Int = 100): SqlValidationResult {
        val trimmed = rawSql.trim().removeSuffix(";").trim()
        if (trimmed.isEmpty()) {
            return SqlValidationResult(trimmed, DbOperationSafety.SAFE_READ, false, trimmed, "SQL query cannot be empty")
        }
        if (trimmed.none { it == '\u0000' }.not()) {
            return SqlValidationResult(trimmed, DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM, false, trimmed, "Null byte not allowed")
        }
        // Block stacked multi-statement injection outside quoted strings
        if (containsUnquotedSemicolon(trimmed)) {
            return SqlValidationResult(
                normalizedSql = trimmed,
                safety = DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM,
                isSingleStatement = false,
                boundedSql = trimmed,
                errorReason = "Multiple semicolon-separated SQL statements are not allowed in one execution"
            )
        }

        val upper = trimmed.uppercase()
        val firstKeyword = upper.split(Regex("\\s+")).firstOrNull().orEmpty()
        val safety = when {
            firstKeyword in setOf("DROP", "TRUNCATE", "ALTER", "DELETE", "GRANT", "REVOKE") ->
                DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM
            firstKeyword == "UPDATE" && !Regex("""\bWHERE\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed) ->
                DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM
            firstKeyword in setOf("INSERT", "UPDATE", "REPLACE", "CREATE") ->
                DbOperationSafety.MUTATION_REQUIRES_UNLOCK
            firstKeyword in setOf("SELECT", "SHOW", "DESCRIBE", "DESC", "EXPLAIN", "WITH") -> {
                if (Regex("""\b(DELETE|DROP|TRUNCATE|INSERT|UPDATE|ALTER)\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
                    DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM
                } else {
                    DbOperationSafety.SAFE_READ
                }
            }
            else -> DbOperationSafety.MUTATION_REQUIRES_UNLOCK
        }

        val bounded = if (firstKeyword == "SELECT" || firstKeyword == "WITH") {
            applyBoundedSelectLimit(trimmed, defaultLimit.coerceIn(1, 100))
        } else {
            trimmed
        }

        return SqlValidationResult(
            normalizedSql = trimmed,
            safety = safety,
            isSingleStatement = true,
            boundedSql = bounded
        )
    }

    fun applyBoundedSelectLimit(sql: String, maxRows: Int = 100): String {
        val capped = maxRows.coerceIn(1, 100)
        val match = LIMIT_REGEX.find(sql)
        return if (match != null) {
            val requested = match.groupValues[1].toIntOrNull() ?: capped
            if (requested > capped) {
                LIMIT_REGEX.replaceFirst(sql, "LIMIT $capped")
            } else {
                sql
            }
        } else {
            "$sql LIMIT $capped"
        }
    }

    fun validateMongoFilterJson(filterJson: String): String {
        val trimmed = filterJson.trim().ifBlank { "{}" }
        val parsed = runCatching { org.bson.Document.parse(trimmed) }.getOrElse { err ->
            throw IllegalArgumentException("Invalid MongoDB filter JSON: ${err.localizedMessage}")
        }
        return parsed.toJson()
    }

    private fun containsUnquotedSemicolon(sql: String): Boolean {
        var inSingle = false
        var inDouble = false
        var escaped = false
        for (ch in sql) {
            if (escaped) {
                escaped = false
                continue
            }
            when (ch) {
                '\\' -> escaped = true
                '\'' -> if (!inDouble) inSingle = !inSingle
                '"' -> if (!inSingle) inDouble = !inDouble
                ';' -> if (!inSingle && !inDouble) return true
            }
        }
        return false
    }
}

/**
 * Resolves mongodb+srv:// URIs via HTTPS DNS-over-HTTPS JSON without using desktop JNDI
 * (javax.naming is absent on Android) and enforces TLS=true.
 */
object MongoSrvDoHResolver {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    fun resolveIfSrv(rawUri: String): String {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("mongodb+srv://", ignoreCase = true)) {
            return enforceTlsInStandardUri(trimmed)
        }

        val withoutScheme = trimmed.substring("mongodb+srv://".length)
        val atIdx = withoutScheme.indexOf('@')
        val authPart = if (atIdx >= 0) withoutScheme.substring(0, atIdx) else ""
        val afterAuth = if (atIdx >= 0) withoutScheme.substring(atIdx + 1) else withoutScheme
        val slashIdx = afterAuth.indexOf('/')
        val hostPart = (if (slashIdx >= 0) afterAuth.substring(0, slashIdx) else afterAuth.substringBefore('?')).trim()
        val pathAndQuery = if (slashIdx >= 0) afterAuth.substring(slashIdx) else ""

        require(hostPart.isNotBlank()) { "Invalid mongodb+srv:// URI host" }

        val srvHosts = queryDnsJson("_mongodb._tcp.$hostPart", "SRV")
            .mapNotNull { data ->
                // SRV data format: "priority weight port target"
                val parts = data.trim().split(Regex("\\s+"))
                if (parts.size >= 4) {
                    val port = parts[2].toIntOrNull() ?: 27017
                    val target = parts[3].trimEnd('.')
                    "$target:$port"
                } else null
            }

        require(srvHosts.isNotEmpty()) {
            "No SRV records resolved for _mongodb._tcp.$hostPart over DoH. Provide a standard mongodb:// URI with explicit host:port if behind split DNS."
        }

        val txtParams = queryDnsJson(hostPart, "TXT")
            .flatMap { raw -> raw.replace("\"", "").split("&") }
            .filter { it.contains("=") }

        val existingPath = pathAndQuery.substringBefore('?')
        val existingQuery = pathAndQuery.substringAfter('?', "")
        val queryList = mutableListOf<String>()
        queryList.addAll(txtParams)
        if (existingQuery.isNotBlank()) {
            queryList.addAll(existingQuery.split("&").filter { it.isNotBlank() })
        }
        val queryMap = linkedMapOf<String, String>()
        for (pair in queryList) {
            val k = pair.substringBefore('=').trim()
            val v = pair.substringAfter('=', "").trim()
            if (k.isNotEmpty()) queryMap[k] = v
        }
        queryMap["tls"] = "true"

        val authPrefix = if (authPart.isNotEmpty()) "$authPart@" else ""
        val dbPath = if (existingPath.isNotBlank()) existingPath else "/"
        val finalQuery = queryMap.entries.joinToString("&") { "${it.key}=${it.value}" }
        return "mongodb://$authPrefix${srvHosts.joinToString(",")}$dbPath?$finalQuery"
    }

    private fun enforceTlsInStandardUri(uri: String): String {
        if (!uri.startsWith("mongodb://", ignoreCase = true)) return uri
        return when {
            uri.contains("tls=false", ignoreCase = true) -> uri.replace("tls=false", "tls=true", ignoreCase = true)
            uri.contains("ssl=false", ignoreCase = true) -> uri.replace("ssl=false", "ssl=true", ignoreCase = true)
            uri.contains("tls=", ignoreCase = true) || uri.contains("ssl=", ignoreCase = true) -> uri
            uri.contains('?') -> "$uri&tls=true"
            else -> "$uri?tls=true"
        }
    }

    private fun queryDnsJson(name: String, type: String): List<String> {
        val encodedName = URLEncoder.encode(name, "UTF-8")
        val endpoints = listOf(
            "https://dns.google/resolve?name=$encodedName&type=$type",
            "https://cloudflare-dns.com/dns-json?name=$encodedName&type=$type"
        )
        for (url in endpoints) {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/dns-json")
                .build()
            val result = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList<String>()
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val answers = json.optJSONArray("Answer") ?: return@use emptyList()
                    (0 until answers.length()).mapNotNull { idx ->
                        answers.optJSONObject(idx)?.optString("data")?.takeIf { it.isNotBlank() }
                    }
                }
            }.getOrNull()
            if (!result.isNullOrEmpty()) return result
        }
        return emptyList()
    }
}
