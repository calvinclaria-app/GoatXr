package com.example.security

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

sealed class UrlValidationResult {
    data class Valid(val normalizedUrl: String, val isHttps: Boolean) : UrlValidationResult()
    data class RequiresHttpConsent(val url: String) : UrlValidationResult()
    data class Invalid(val reason: String) : UrlValidationResult()
}

object UrlSecurityValidator {
    private val githubHtmlRegex = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$", RegexOption.IGNORE_CASE)

    fun validateRemoteUrl(
        rawUrl: String,
        allowInsecureHttp: Boolean = false
    ): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlValidationResult.Invalid("URL cannot be empty.")
        if (trimmed.length > 2048) return UrlValidationResult.Invalid("URL exceeds maximum length.")

        val parsed = trimmed.toHttpUrlOrNull()
            ?: return UrlValidationResult.Invalid("Malformed HTTP/HTTPS URL.")

        val scheme = parsed.scheme.lowercase()
        if (scheme != "https" && scheme != "http") {
            return UrlValidationResult.Invalid("Only HTTPS or HTTP URLs are permitted.")
        }

        val host = parsed.host.lowercase()
        if (isPrivateOrLocalHost(host)) {
            return UrlValidationResult.Invalid("Localhost and private-network destinations are blocked.")
        }

        if (scheme == "http" && !allowInsecureHttp) {
            return UrlValidationResult.RequiresHttpConsent(parsed.toString())
        }

        return UrlValidationResult.Valid(parsed.toString(), isHttps = scheme == "https")
    }

    fun detectGitHubHtmlUrl(url: String): String? {
        val match = githubHtmlRegex.matchEntire(url.trim()) ?: return null
        val user = match.groupValues[1]
        val repo = match.groupValues[2]
        val rest = match.groupValues[3]
        return "https://raw.githubusercontent.com/$user/$repo/$rest"
    }

    fun isPrivateOrLocalHost(host: String): Boolean {
        val clean = host.trim().lowercase().trim('[', ']')
        if (clean == "localhost" || clean.endsWith(".local") || clean.endsWith(".internal")) {
            return true
        }
        return try {
            val addr = InetAddress.getByName(clean)
            addr.isLoopbackAddress ||
                addr.isSiteLocalAddress ||
                addr.isLinkLocalAddress ||
                addr.isAnyLocalAddress ||
                addr.isMulticastAddress ||
                isCarrierGradeNat(addr)
        } catch (_: Exception) {
            // Hostname not numeric; allow public DNS unless obviously local
            false
        }
    }

    private fun isCarrierGradeNat(addr: InetAddress): Boolean {
        if (addr is Inet4Address) {
            val b = addr.address
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            if (first == 100 && second in 64..127) return true
            if (first == 0) return true
        } else if (addr is Inet6Address) {
            val b = addr.address
            val first = b[0].toInt() and 0xFF
            if ((first and 0xFE) == 0xFC) return true // fc00::/7 ULA
        }
        return false
    }
}
