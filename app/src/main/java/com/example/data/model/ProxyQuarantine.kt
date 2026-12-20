package com.example.data.model

import com.example.data.local.ProxyProfileEntity
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig

object ProxyQuarantineConstants {
    const val QUARANTINE_TITLE_TR = "Karantina Merkezi"
    const val NO_VERIFIED_SERVER_TR = "Doğrulanmış sunucu bulunamadı."
    const val DEFAULT_FAILURE_THRESHOLD = 3
    const val DEFAULT_SLOW_LATENCY_MS = 1500
}

/**
 * Explicit 13-state proxy health classification for GoatXr V14.
 * Never equates TCP reachability with verified end-to-end tunnel connectivity.
 */
enum class ProxyHealthStatus(val displayLabelTr: String, val isVerifiedUsable: Boolean = false) {
    NEW("Yeni"),
    UNTESTED("Test Edilmedi"),
    REACHABLE("Erişilebilir"),
    TCP_TESTED("TCP Test Edildi"),
    PROTOCOL_VERIFIED("Protokol Doğrulandı", isVerifiedUsable = true),
    TUNNEL_VERIFIED("Tünel Doğrulandı", isVerifiedUsable = true),
    SLOW("Yavaş"),
    TEMPORARY_FAILURE("Geçici Hata"),
    INVALID_CONFIGURATION("Geçersiz Yapılandırma"),
    PROTOCOL_FAILURE("Protokol Hatası"),
    QUARANTINED("Karantinada"),
    RETESTING("Yeniden Test Ediliyor"),
    RESTORED("Geri Yüklendi");

    companion object {
        fun fromStored(raw: String?): ProxyHealthStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: UNTESTED
    }
}

enum class QuarantineCategory(val labelTr: String, val labelEn: String) {
    UNREACHABLE("Erişilemiyor", "Unreachable"),
    TLS_HANDSHAKE_FAILURE("TLS / El Sıkışma Hatası", "TLS / Handshake Failure"),
    INVALID_CONFIGURATION("Geçersiz Yapılandırma", "Invalid Configuration"),
    PROTOCOL_MISMATCH("Protokol Uyuşmazlığı", "Protocol Mismatch"),
    REPEATED_TIMEOUT("Tekrarlanan Zaman Aşımı", "Repeated Timeout"),
    UNKNOWN_FAILURE("Bilinmeyen Hata", "Unknown Failure");

    companion object {
        fun fromStored(raw: String?): QuarantineCategory? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

data class QuarantineEvaluation(
    val nextHealthStatus: ProxyHealthStatus,
    val shouldQuarantine: Boolean,
    val restoredFromQuarantine: Boolean,
    val quarantineCategory: QuarantineCategory?,
    val quarantineReason: String,
    val nextFailureCount: Int,
    val lastFailureAt: Long?,
    val lastSuccessAt: Long?
)

/**
 * Pure, deterministic quarantine policy engine.
 * - Never quarantines on a single timeout / transient error.
 * - Never quarantines on high latency alone.
 * - Quarantines on repeated failures, malformed configuration, or consistent protocol mismatch.
 * - Supports automatic recovery (RESTORED) only when validation genuinely succeeds.
 * - Never silently deletes records.
 */
object QuarantinePolicy {

    fun classifyFailureCategory(
        errorCategory: ConnectionErrorCategory?,
        detail: String
    ): QuarantineCategory {
        val d = detail.lowercase()
        return when (errorCategory) {
            ConnectionErrorCategory.INVALID_PROXY_CONFIG -> QuarantineCategory.INVALID_CONFIGURATION
            ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE -> QuarantineCategory.TLS_HANDSHAKE_FAILURE
            ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE,
            ConnectionErrorCategory.HTTP_CONNECT_FAILURE -> {
                if (d.contains("invalid") || d.contains("non-socks") || d.contains("mismatch") || d.contains("greeting")) {
                    QuarantineCategory.PROTOCOL_MISMATCH
                } else {
                    QuarantineCategory.TLS_HANDSHAKE_FAILURE
                }
            }
            ConnectionErrorCategory.CONNECTION_TIMEOUT -> QuarantineCategory.REPEATED_TIMEOUT
            ConnectionErrorCategory.DNS_RESOLUTION_FAILURE,
            ConnectionErrorCategory.PROXY_UNAVAILABLE -> QuarantineCategory.UNREACHABLE
            else -> when {
                d.contains("tls") || d.contains("ssl") || d.contains("certificate") || d.contains("handshake") ->
                    QuarantineCategory.TLS_HANDSHAKE_FAILURE
                d.contains("invalid host") || d.contains("invalid port") || d.contains("credentials too long") ->
                    QuarantineCategory.INVALID_CONFIGURATION
                d.contains("mismatch") || d.contains("non-socks") || d.contains("invalid socks") ->
                    QuarantineCategory.PROTOCOL_MISMATCH
                d.contains("timed out") || d.contains("timeout") -> QuarantineCategory.REPEATED_TIMEOUT
                d.contains("refused") || d.contains("unreachable") || d.contains("dns") -> QuarantineCategory.UNREACHABLE
                else -> QuarantineCategory.UNKNOWN_FAILURE
            }
        }
    }

    fun evaluateProbe(
        current: ProxyProfileEntity,
        verificationStatus: VerificationStatus,
        errorCategory: ConnectionErrorCategory?,
        latencyMs: Int?,
        detail: String,
        tcpOnlyProbe: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        failureThreshold: Int = ProxyQuarantineConstants.DEFAULT_FAILURE_THRESHOLD,
        slowLatencyThresholdMs: Int = ProxyQuarantineConstants.DEFAULT_SLOW_LATENCY_MS
    ): QuarantineEvaluation {
        val threshold = failureThreshold.coerceAtLeast(2)
        val wasQuarantined = current.isQuarantined ||
            current.healthStatus == ProxyHealthStatus.QUARANTINED.name

        val isConfigInvalid = errorCategory == ConnectionErrorCategory.INVALID_PROXY_CONFIG
        val isProtocolMismatch = (errorCategory == ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE ||
            errorCategory == ConnectionErrorCategory.HTTP_CONNECT_FAILURE) &&
            (detail.lowercase().contains("invalid") ||
                detail.lowercase().contains("non-socks") ||
                detail.lowercase().contains("mismatch") ||
                detail.lowercase().contains("greeting"))

        if (verificationStatus == VerificationStatus.TUNNEL_VERIFIED) {
            val nextStatus = if (wasQuarantined) {
                ProxyHealthStatus.RESTORED
            } else {
                ProxyHealthStatus.TUNNEL_VERIFIED
            }
            return QuarantineEvaluation(
                nextHealthStatus = nextStatus,
                shouldQuarantine = false,
                restoredFromQuarantine = wasQuarantined,
                quarantineCategory = null,
                quarantineReason = "",
                nextFailureCount = 0,
                lastFailureAt = current.lastFailureAt,
                lastSuccessAt = nowMs
            )
        }

        if ((verificationStatus == VerificationStatus.HANDSHAKE_OK ||
                verificationStatus == VerificationStatus.AUTH_OK) &&
            errorCategory == null
        ) {
            val nextStatus = when {
                wasQuarantined -> ProxyHealthStatus.RESTORED
                latencyMs != null && latencyMs >= slowLatencyThresholdMs -> ProxyHealthStatus.SLOW
                else -> ProxyHealthStatus.PROTOCOL_VERIFIED
            }
            return QuarantineEvaluation(
                nextHealthStatus = nextStatus,
                shouldQuarantine = false,
                restoredFromQuarantine = wasQuarantined,
                quarantineCategory = null,
                quarantineReason = "",
                nextFailureCount = 0,
                lastFailureAt = current.lastFailureAt,
                lastSuccessAt = nowMs
            )
        }

        if (verificationStatus == VerificationStatus.PORT_REACHABLE && errorCategory == null) {
            // High latency alone must NEVER quarantine a reachable endpoint.
            // TCP reachability must NEVER be promoted to TUNNEL_VERIFIED or PROTOCOL_VERIFIED.
            val existingHealth = ProxyHealthStatus.fromStored(current.healthStatus)
            val nextStatus = when {
                wasQuarantined -> ProxyHealthStatus.QUARANTINED // TCP alone cannot restore from quarantine
                existingHealth == ProxyHealthStatus.TUNNEL_VERIFIED -> ProxyHealthStatus.TUNNEL_VERIFIED
                existingHealth == ProxyHealthStatus.PROTOCOL_VERIFIED -> ProxyHealthStatus.PROTOCOL_VERIFIED
                latencyMs != null && latencyMs >= slowLatencyThresholdMs -> ProxyHealthStatus.SLOW
                tcpOnlyProbe -> ProxyHealthStatus.TCP_TESTED
                else -> ProxyHealthStatus.REACHABLE
            }
            return QuarantineEvaluation(
                nextHealthStatus = nextStatus,
                shouldQuarantine = wasQuarantined,
                restoredFromQuarantine = false,
                quarantineCategory = if (wasQuarantined) QuarantineCategory.fromStored(current.quarantineCategory) else null,
                quarantineReason = if (wasQuarantined) current.quarantineReason else "",
                nextFailureCount = if (wasQuarantined) current.failureCount else 0,
                lastFailureAt = current.lastFailureAt,
                lastSuccessAt = if (wasQuarantined) current.lastSuccessAt else nowMs
            )
        }

        // Failure branch
        val nextFailures = current.failureCount + 1
        val category = classifyFailureCategory(errorCategory, detail)
        val cleanReason = DiagnosticRedactor.redact(detail).take(220).ifBlank { category.labelTr }

        val shouldQuarantineNow = when {
            isConfigInvalid -> true
            wasQuarantined -> true
            isProtocolMismatch && nextFailures >= 2 -> true
            errorCategory == ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE && nextFailures >= 2 -> true
            nextFailures >= threshold -> true
            else -> false
        }

        val nextStatus = when {
            shouldQuarantineNow -> ProxyHealthStatus.QUARANTINED
            isConfigInvalid -> ProxyHealthStatus.INVALID_CONFIGURATION
            errorCategory == ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE ||
                errorCategory == ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE ||
                errorCategory == ConnectionErrorCategory.HTTP_CONNECT_FAILURE ||
                errorCategory == ConnectionErrorCategory.AUTHENTICATION_FAILURE ->
                ProxyHealthStatus.PROTOCOL_FAILURE
            else -> ProxyHealthStatus.TEMPORARY_FAILURE
        }

        return QuarantineEvaluation(
            nextHealthStatus = nextStatus,
            shouldQuarantine = shouldQuarantineNow,
            restoredFromQuarantine = false,
            quarantineCategory = if (shouldQuarantineNow) category else QuarantineCategory.fromStored(current.quarantineCategory),
            quarantineReason = if (shouldQuarantineNow) cleanReason else current.quarantineReason,
            nextFailureCount = nextFailures,
            lastFailureAt = nowMs,
            lastSuccessAt = current.lastSuccessAt
        )
    }

    fun evaluateTunnelVerified(
        current: ProxyProfileEntity,
        nowMs: Long = System.currentTimeMillis()
    ): QuarantineEvaluation {
        val wasQuarantined = current.isQuarantined ||
            current.healthStatus == ProxyHealthStatus.QUARANTINED.name
        return QuarantineEvaluation(
            nextHealthStatus = if (wasQuarantined) ProxyHealthStatus.RESTORED else ProxyHealthStatus.TUNNEL_VERIFIED,
            shouldQuarantine = false,
            restoredFromQuarantine = wasQuarantined,
            quarantineCategory = null,
            quarantineReason = "",
            nextFailureCount = 0,
            lastFailureAt = current.lastFailureAt,
            lastSuccessAt = nowMs
        )
    }

    fun effectiveHealthStatus(profile: ProxyProfileEntity): ProxyHealthStatus {
        if (profile.isQuarantined) return ProxyHealthStatus.QUARANTINED
        val stored = ProxyHealthStatus.fromStored(profile.healthStatus)
        if (stored != ProxyHealthStatus.UNTESTED && stored != ProxyHealthStatus.NEW) return stored
        return when (profile.verificationStatus) {
            VerificationStatus.TUNNEL_VERIFIED.name -> ProxyHealthStatus.TUNNEL_VERIFIED
            VerificationStatus.AUTH_OK.name,
            VerificationStatus.HANDSHAKE_OK.name -> ProxyHealthStatus.PROTOCOL_VERIFIED
            VerificationStatus.PORT_REACHABLE.name -> ProxyHealthStatus.TCP_TESTED
            VerificationStatus.UNAVAILABLE.name -> ProxyHealthStatus.TEMPORARY_FAILURE
            else -> ProxyHealthStatus.UNTESTED
        }
    }
}

data class ScoredProxyCandidate(
    val profile: ProxyProfileEntity,
    val score: Int,
    val healthStatus: ProxyHealthStatus,
    val eligible: Boolean,
    val reason: String
)

data class SmartSelectionResult(
    val selected: ProxyProfileEntity?,
    val ranked: List<ScoredProxyCandidate>,
    val emptyMessage: String? = null
)

/**
 * Smart server selection engine.
 * Guarantees that a low-ping endpoint with a failed handshake can NEVER outrank a verified working server.
 * Always excludes quarantined and blocked-country (e.g., DE) profiles.
 */
object SmartServerSelector {

    fun rankCandidates(
        proxies: List<ProxyProfileEntity>,
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        providerReliability: Map<String, Double> = emptyMap(),
        preferredProtocol: String? = null
    ): List<ScoredProxyCandidate> {
        return proxies.map { p ->
            val health = QuarantinePolicy.effectiveHealthStatus(p)
            val blockedCountry = GeoAccessService.isCountryBlocked(p.countryCode, blockedExitCountries)
            val quarantined = p.isQuarantined || health == ProxyHealthStatus.QUARANTINED
            val invalidConfig = health == ProxyHealthStatus.INVALID_CONFIGURATION ||
                p.host.isBlank() || p.port !in 1..65535

            if (quarantined || blockedCountry || invalidConfig) {
                val reason = when {
                    quarantined -> "Quarantined"
                    blockedCountry -> "Blocked exit country"
                    else -> "Invalid configuration"
                }
                return@map ScoredProxyCandidate(p, score = -10_000, healthStatus = health, eligible = false, reason = reason)
            }

            // Tier base guarantees verification strictly dominates latency.
            val healthTier = when (health) {
                ProxyHealthStatus.TUNNEL_VERIFIED -> 10_000
                ProxyHealthStatus.RESTORED -> 8_500
                ProxyHealthStatus.PROTOCOL_VERIFIED -> 7_000
                ProxyHealthStatus.SLOW -> 4_000
                ProxyHealthStatus.TCP_TESTED,
                ProxyHealthStatus.REACHABLE -> 2_500
                ProxyHealthStatus.NEW,
                ProxyHealthStatus.UNTESTED,
                ProxyHealthStatus.RETESTING -> 1_000
                ProxyHealthStatus.TEMPORARY_FAILURE -> 200
                ProxyHealthStatus.PROTOCOL_FAILURE -> 50
                ProxyHealthStatus.INVALID_CONFIGURATION,
                ProxyHealthStatus.QUARANTINED -> -10_000
            }

            val protocolBonus = when {
                preferredProtocol != null && p.protocol.equals(preferredProtocol, ignoreCase = true) -> 300
                p.protocol.equals("SOCKS5", ignoreCase = true) -> 220
                p.protocol.equals("HTTPS", ignoreCase = true) -> 180
                p.protocol.equals("HTTP", ignoreCase = true) -> 110
                p.protocol.equals("SOCKS4", ignoreCase = true) -> 80
                else -> 0
            }

            val latency = p.endToEndResponseMs ?: p.handshakeDurationMs ?: p.tcpLatencyMs ?: p.latencyMs
            val latencyScore = if (latency != null && latency > 0) {
                (1000 - latency.coerceIn(1, 1000))
            } else {
                0
            }

            val stabilityPenalty = (p.failureCount.coerceIn(0, 10) * 180)
            val reliabilityBoost = ((providerReliability[p.providerName] ?: 0.5).coerceIn(0.0, 1.0) * 150).toInt()
            val countryVerifiedBonus = if (GeoAccessService.isValidIso2Country(p.countryCode)) 120 else 0
            val favoriteBonus = if (p.favorite) 100 else 0

            val total = healthTier + protocolBonus + latencyScore + reliabilityBoost + countryVerifiedBonus + favoriteBonus - stabilityPenalty
            val eligible = health == ProxyHealthStatus.TUNNEL_VERIFIED ||
                health == ProxyHealthStatus.PROTOCOL_VERIFIED ||
                health == ProxyHealthStatus.RESTORED

            ScoredProxyCandidate(
                profile = p,
                score = total,
                healthStatus = health,
                eligible = eligible,
                reason = health.displayLabelTr
            )
        }.sortedByDescending { it.score }
    }

    fun selectBestVerified(
        proxies: List<ProxyProfileEntity>,
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        providerReliability: Map<String, Double> = emptyMap(),
        preferredProtocol: String? = null
    ): SmartSelectionResult {
        val ranked = rankCandidates(
            proxies = proxies,
            blockedExitCountries = blockedExitCountries,
            providerReliability = providerReliability,
            preferredProtocol = preferredProtocol
        )
        val best = ranked.firstOrNull { it.eligible }?.profile
        return SmartSelectionResult(
            selected = best,
            ranked = ranked,
            emptyMessage = if (best == null) ProxyQuarantineConstants.NO_VERIFIED_SERVER_TR else null
        )
    }
}
