package com.example.data.remote

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * GOATXR V28 — Multi-provider Exit IP Intelligence & validation engine.
 *
 * Design rules:
 * - Primary provider: Amazon Check IP (https://checkip.amazonaws.com/)
 * - Fallbacks: IPify (https://api.ipify.org) and Cloudflare Trace (https://www.cloudflare.com/cdn-cgi/trace)
 * - Strictly rejects private, loopback, link-local, multicast, ULA, unspecified, HTML, and malformed responses.
 * - Separates IPv4 and IPv6 so dual-stack responses are never treated as a conflict.
 * - Never masks failures or fabricates IP addresses.
 */
object GoatIpIntelligence {

    const val PROVIDER_AMAZON_NAME = "Amazon Check IP"
    const val PROVIDER_AMAZON_URL = "https://checkip.amazonaws.com/"

    const val PROVIDER_IPIFY_NAME = "IPify"
    const val PROVIDER_IPIFY_URL = "https://api.ipify.org"

    const val PROVIDER_CLOUDFLARE_TRACE_NAME = "Cloudflare Trace"
    const val PROVIDER_CLOUDFLARE_TRACE_URL = "https://www.cloudflare.com/cdn-cgi/trace"

    enum class IpFamily {
        IPV4,
        IPV6
    }

    enum class ExitIpVerificationStatus(val labelTr: String) {
        VERIFIED("Doğrulandı"),
        PARTIAL("Kısmi Doğrulama"),
        UNVERIFIED("Doğrulanmadı"),
        ROUTE_BYPASS_SUSPECTED("Tünel Dışı ROTA Şüphesi"),
        MISMATCH("Sağlayıcı Uyuşmazlığı"),
        FAILED("Doğrulama Başarısız")
    }

    enum class ProviderAgreement(val labelTr: String) {
        AGREED("Uyumlu"),
        DISAGREED("Uyuşmuyor"),
        INSUFFICIENT("Tek/Yetersiz")
    }

    enum class DnsLeakStatus(val labelTr: String) {
        NOT_TESTED("Test Edilmedi"),
        CLEAN("Temiz"),
        POSSIBLE_LEAK("Olası Sızıntı"),
        FAILED("Başarısız")
    }

    data class ProviderSpec(
        val id: String,
        val name: String,
        val url: String,
        val isTraceFormat: Boolean = false
    )

    val DEFAULT_PROVIDERS: List<ProviderSpec> = listOf(
        ProviderSpec(
            id = "amazon_checkip",
            name = PROVIDER_AMAZON_NAME,
            url = PROVIDER_AMAZON_URL,
            isTraceFormat = false
        ),
        ProviderSpec(
            id = "ipify",
            name = PROVIDER_IPIFY_NAME,
            url = PROVIDER_IPIFY_URL,
            isTraceFormat = false
        ),
        ProviderSpec(
            id = "cloudflare_trace",
            name = PROVIDER_CLOUDFLARE_TRACE_NAME,
            url = PROVIDER_CLOUDFLARE_TRACE_URL,
            isTraceFormat = true
        )
    )

    data class ProviderProbeResult(
        val providerId: String,
        val providerName: String,
        val url: String,
        val rawIp: String = "",
        val family: IpFamily? = null,
        val countryIso2: String = "",
        val latencyMs: Long = 0L,
        val success: Boolean = false,
        val errorMessage: String = ""
    )

    data class ExitIpVerificationResult(
        val ipv4: String = "",
        val ipv6: String = "",
        val primaryIp: String = "",
        val countryIso2: String = "",
        val status: ExitIpVerificationStatus = ExitIpVerificationStatus.UNVERIFIED,
        val agreement: ProviderAgreement = ProviderAgreement.INSUFFICIENT,
        val tunnelActive: Boolean = false,
        val dnsLeakStatus: DnsLeakStatus = DnsLeakStatus.NOT_TESTED,
        val providerResults: List<ProviderProbeResult> = emptyList(),
        val checkedAtMs: Long = 0L,
        val summaryMessage: String = ""
    ) {
        val hasVerifiedPublicIp: Boolean
            get() = ipv4.isNotBlank() || ipv6.isNotBlank()
    }

    /**
     * Parses plain-text single-IP responses (e.g., checkip.amazonaws.com, api.ipify.org).
     * Rejects HTML pages, JSON blobs, multi-line junk, and non-public/invalid addresses.
     */
    fun parsePlainIp(rawBody: String?): String? {
        if (rawBody.isNullOrBlank()) return null
        val trimmed = rawBody.trim()
        // Reject obvious HTML/JSON/XML or excessively long bodies
        if (trimmed.length > 64 || trimmed.contains('<') || trimmed.contains('{') || trimmed.contains('\n') || trimmed.contains('\r') || trimmed.contains(' ')) {
            return null
        }
        return if (isPublicRoutableIp(trimmed)) trimmed else null
    }

    /**
     * Parses Cloudflare /cdn-cgi/trace output and extracts the `ip=` field strictly.
     */
    fun parseCloudflareTraceIp(rawBody: String?): String? {
        if (rawBody.isNullOrBlank()) return null
        if (rawBody.contains("<html", ignoreCase = true) || rawBody.contains("<!doctype", ignoreCase = true)) {
            return null
        }
        val ipLine = rawBody.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("ip=") }
            ?: return null
        val candidate = ipLine.substringAfter("ip=", "").trim()
        return parsePlainIp(candidate)
    }

    /**
     * Extracts optional ISO-2 country code from Cloudflare /cdn-cgi/trace (`loc=DE`).
     * Never returns "UN", "XX", "T1", or invalid codes.
     */
    fun parseCloudflareTraceCountry(rawBody: String?): String {
        if (rawBody.isNullOrBlank()) return ""
        val locLine = rawBody.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("loc=") }
            ?: return ""
        val code = locLine.substringAfter("loc=", "").trim().uppercase()
        return sanitizeIso2(code)
    }

    fun sanitizeIso2(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val upper = raw.trim().uppercase()
        if (upper.length != 2 || !upper.all { it in 'A'..'Z' }) return ""
        if (upper == "UN" || upper == "XX" || upper == "ZZ" || upper == "T1") return ""
        return upper
    }

    fun detectFamily(rawIp: String?): IpFamily? {
        val candidate = rawIp?.trim().orEmpty()
        if (candidate.isEmpty()) return null
        if (!isLiteralIpAddress(candidate)) return null
        return if (candidate.contains(':')) IpFamily.IPV6 else IpFamily.IPV4
    }

    /**
     * Checks strictly without performing DNS lookups whether [candidate] is a literal IPv4 or IPv6 address.
     */
    fun isLiteralIpAddress(candidate: String): Boolean {
        val s = candidate.trim()
        if (s.isEmpty() || s.length > 45) return false
        return if (s.contains(':')) {
            isValidIpv6Literal(s)
        } else {
            isValidIpv4Literal(s)
        }
    }

    private fun isValidIpv4Literal(s: String): Boolean {
        val parts = s.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return@all false
            if (part.length > 1 && part.startsWith('0')) return@all false
            val v = part.toIntOrNull() ?: return@all false
            v in 0..255
        }
    }

    private fun isValidIpv6Literal(s: String): Boolean {
        if (s.contains('%') || s.contains(' ') || s.contains('[')) return false
        if (!s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
            return false
        }
        return runCatching {
            val addr = InetAddress.getByName(s)
            addr is Inet6Address
        }.getOrDefault(false)
    }

    /**
     * Returns true ONLY if [rawIp] is a valid literal public globally routable IPv4 or IPv6 address.
     * Rejects:
     * - RFC 1918 private (10/8, 172.16/12, 192.168/16)
     * - Loopback (127/8, ::1)
     * - Link-local (169.254/16, fe80::/10)
     * - Multicast (224/4, ff00::/8)
     * - Unspecified (0.0.0.0, ::)
     * - CGNAT / Shared Address Space (100.64.0.0/10)
     * - Documentation / TEST-NET (192.0.2/24, 198.51.100/24, 203.0.113/24, 2001:db8::/32)
     * - IPv6 ULA (fc00::/7)
     */
    fun isPublicRoutableIp(rawIp: String?): Boolean {
        val candidate = rawIp?.trim().orEmpty()
        if (!isLiteralIpAddress(candidate)) return false
        val addr = runCatching { InetAddress.getByName(candidate) }.getOrNull() ?: return false
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return false
        }
        return when (addr) {
            is Inet4Address -> {
                val b = addr.address
                val o0 = b[0].toInt() and 0xFF
                val o1 = b[1].toInt() and 0xFF
                val o2 = b[2].toInt() and 0xFF
                when {
                    o0 == 0 -> false // 0.0.0.0/8
                    o0 == 10 -> false // 10.0.0.0/8
                    o0 == 100 && o1 in 64..127 -> false // CGNAT 100.64.0.0/10
                    o0 == 127 -> false // Loopback
                    o0 == 169 && o1 == 254 -> false // Link-local
                    o0 == 172 && o1 in 16..31 -> false // 172.16.0.0/12
                    o0 == 192 && o1 == 0 && o2 == 0 -> false // IETF protocol assignments
                    o0 == 192 && o1 == 0 && o2 == 2 -> false // TEST-NET-1
                    o0 == 192 && o1 == 168 -> false // 192.168.0.0/16
                    o0 == 198 && o1 in 18..19 -> false // Benchmarking
                    o0 == 198 && o1 == 51 && o2 == 100 -> false // TEST-NET-2
                    o0 == 203 && o1 == 0 && o2 == 113 -> false // TEST-NET-3
                    o0 >= 224 -> false // Multicast + Reserved
                    else -> true
                }
            }
            is Inet6Address -> {
                val b = addr.address
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                val b2 = b[2].toInt() and 0xFF
                val b3 = b[3].toInt() and 0xFF
                when {
                    (b0 and 0xFE) == 0xFC -> false // ULA fc00::/7
                    b0 == 0xFE && (b1 and 0xC0) == 0x80 -> false // Link-local fe80::/10
                    b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8 -> false // 2001:db8::/32 doc
                    b0 == 0xFF -> false // Multicast
                    else -> true
                }
            }
            else -> false
        }
    }

    /**
     * Evaluates provider probe results with strict IPv4/IPv6 separation.
     * - IPv4 and IPv6 returned by different providers do NOT conflict.
     * - Two providers disagreeing within the same IP family => DISAGREED / MISMATCH.
     * - If [expectedTunnelActive] is true and [tunnelDataPlaneReady] is false => ROUTE_BYPASS_SUSPECTED.
     * - Single successful valid public IP => PARTIAL / INSUFFICIENT (honest!).
     * - Two or more agreeing providers within same family => VERIFIED / AGREED.
     */
    fun evaluateProviders(
        results: List<ProviderProbeResult>,
        expectedTunnelActive: Boolean,
        tunnelDataPlaneReady: Boolean = expectedTunnelActive,
        directBaselineIpv4: String = "",
        dnsLeakStatus: DnsLeakStatus = DnsLeakStatus.NOT_TESTED,
        checkedAtMs: Long = System.currentTimeMillis()
    ): ExitIpVerificationResult {
        val valid = results.filter { it.success && isPublicRoutableIp(it.rawIp) }
        if (valid.isEmpty()) {
            return ExitIpVerificationResult(
                status = ExitIpVerificationStatus.FAILED,
                agreement = ProviderAgreement.INSUFFICIENT,
                tunnelActive = expectedTunnelActive && tunnelDataPlaneReady,
                dnsLeakStatus = dnsLeakStatus,
                providerResults = results,
                checkedAtMs = checkedAtMs,
                summaryMessage = "Hiçbir doğrulama sağlayıcısından geçerli genel çıkış IP alınamadı."
            )
        }

        val v4Results = valid.filter { detectFamily(it.rawIp) == IpFamily.IPV4 }
        val v6Results = valid.filter { detectFamily(it.rawIp) == IpFamily.IPV6 }

        val uniqueV4 = v4Results.map { it.rawIp.trim() }.distinct()
        val uniqueV6 = v6Results.map { it.rawIp.trim().lowercase() }.distinct()

        val v4Conflict = uniqueV4.size > 1
        val v6Conflict = uniqueV6.size > 1
        val hasConflict = v4Conflict || v6Conflict

        val agreedV4 = uniqueV4.firstOrNull().orEmpty()
        val agreedV6 = v6Results.firstOrNull()?.rawIp?.trim().orEmpty()
        val primaryIp = agreedV4.ifBlank { agreedV6 }
        val country = valid.map { sanitizeIso2(it.countryIso2) }.firstOrNull { it.isNotEmpty() }.orEmpty()

        val agreement = when {
            hasConflict -> ProviderAgreement.DISAGREED
            v4Results.size >= 2 || v6Results.size >= 2 -> ProviderAgreement.AGREED
            else -> ProviderAgreement.INSUFFICIENT
        }

        val bypassSuspected = expectedTunnelActive && (
            !tunnelDataPlaneReady ||
                (directBaselineIpv4.isNotBlank() && agreedV4.isNotBlank() && directBaselineIpv4 == agreedV4)
            )

        val status = when {
            hasConflict -> ExitIpVerificationStatus.MISMATCH
            bypassSuspected -> ExitIpVerificationStatus.ROUTE_BYPASS_SUSPECTED
            agreement == ProviderAgreement.AGREED -> ExitIpVerificationStatus.VERIFIED
            else -> ExitIpVerificationStatus.PARTIAL
        }

        val summary = when (status) {
            ExitIpVerificationStatus.VERIFIED ->
                "${v4Results.size.coerceAtLeast(v6Results.size)} sağlayıcı aynı çıkış IP üzerinde uzlaştı."
            ExitIpVerificationStatus.PARTIAL ->
                "Tek sağlayıcı yanıt verdi; çapraz doğrulama tamamlanmadı."
            ExitIpVerificationStatus.MISMATCH ->
                "Sağlayıcılar aynı IP ailesinde farklı çıkış adresleri döndürdü."
            ExitIpVerificationStatus.ROUTE_BYPASS_SUSPECTED ->
                "Tünel etkin görünse de çıkış IP doğrudan ağla aynı veya veri yolu hazır değil."
            ExitIpVerificationStatus.FAILED ->
                "Çıkış IP doğrulanamadı."
            ExitIpVerificationStatus.UNVERIFIED ->
                "Henüz çıkış IP doğrulaması çalıştırılmadı."
        }

        return ExitIpVerificationResult(
            ipv4 = agreedV4,
            ipv6 = agreedV6,
            primaryIp = primaryIp,
            countryIso2 = country,
            status = status,
            agreement = agreement,
            tunnelActive = expectedTunnelActive && tunnelDataPlaneReady && !bypassSuspected,
            dnsLeakStatus = dnsLeakStatus,
            providerResults = results,
            checkedAtMs = checkedAtMs,
            summaryMessage = summary
        )
    }
}
