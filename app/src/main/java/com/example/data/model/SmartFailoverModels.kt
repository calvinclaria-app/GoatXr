package com.example.data.model

import com.example.data.local.ProxyProfileEntity
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.ProxMintRowMetadata

/**
 * User setting: "Başarısız bağlantıda otomatik sunucu değiştir"
 * Auto-connecting after failure requires explicit user opt-in.
 */
enum class SmartFailoverMode(val labelTr: String, val descTr: String) {
    OFF(
        labelTr = "Kapalı",
        descTr = "Başarısız bağlantıda yalnızca hata gösterilir."
    ),
    SMART_RETRY(
        labelTr = "Akıllı Yeniden Deneme",
        descTr = "Uyumlu alternatif sunucular test edilir ve önerilir."
    ),
    SMART_RETRY_AUTO_CONNECT(
        labelTr = "Akıllı Yeniden Deneme + Otomatik Bağlan",
        descTr = "Doğrulanan ilk uyumlu alternatife otomatik geçiş yapılır (en fazla limit kadar)."
    );

    companion object {
        fun fromStored(raw: String?): SmartFailoverMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OFF
    }
}

enum class FailoverAttemptOutcome(val labelTr: String) {
    PENDING("Bekliyor"),
    CHECKING("Kontrol ediliyor"),
    HANDSHAKE_OK("El sıkışma başarılı"),
    VERIFYING_TUNNEL("Tünel doğrulanıyor"),
    VERIFIED("Bağlantı doğrulandı."),
    FAILED("Başarısız"),
    SKIPPED("Atlandı")
}

data class FailoverAttemptRecord(
    val attemptNumber: Int,
    val profileId: String,
    val profileName: String,
    val countryCode: String,
    val protocol: String,
    val outcome: FailoverAttemptOutcome,
    val detail: String = ""
)

data class SmartFailoverState(
    val active: Boolean = false,
    val mode: SmartFailoverMode = SmartFailoverMode.OFF,
    val maxAttempts: Int = SmartFailoverEngine.DEFAULT_MAX_ATTEMPTS,
    val currentAttempt: Int = 0,
    val currentCandidateName: String = "",
    val currentStage: String = "",
    val lastFailureReason: String = "",
    val nextCandidateName: String = "",
    val completed: Boolean = false,
    val verifiedConnected: Boolean = false,
    val history: List<FailoverAttemptRecord> = emptyList()
) {
    val remainingAttempts: Int
        get() = (maxAttempts - currentAttempt).coerceAtLeast(0)

    val bannerTitleTr: String
        get() = when {
            verifiedConnected -> "Bağlantı doğrulandı."
            active -> "Akıllı Bağlantı Devrede"
            completed -> "Akıllı Bağlantı Tamamlandı"
            else -> ""
        }
}

data class RankedFailoverCandidate(
    val profile: ProxyProfileEntity,
    val score: Int,
    val healthStatus: ProxyHealthStatus,
    val eligible: Boolean,
    val reason: String
)

/**
 * Intelligent candidate ranking and bounded failover engine for GoatXr V16.
 * - Real local verification strictly outweighs provider-supplied latency/score/uptime.
 * - Never selects quarantined endpoints, blocked countries, or already-failed endpoints in a cycle.
 * - Never enters infinite retry loops (default max 5 distinct candidates).
 */
object SmartFailoverEngine {
    const val DEFAULT_MAX_ATTEMPTS = 5
    const val MIN_MAX_ATTEMPTS = 1
    const val MAX_CONFIGURABLE_ATTEMPTS = 10

    fun clampMaxAttempts(value: Int): Int =
        value.coerceIn(MIN_MAX_ATTEMPTS, MAX_CONFIGURABLE_ATTEMPTS)

    fun rankFailoverCandidates(
        candidates: List<ProxyProfileEntity>,
        excludeProfileIds: Set<String> = emptySet(),
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        providerMetadata: Map<String, ProxMintRowMetadata> = emptyMap(),
        preferredProtocol: String? = null,
        jitterById: Map<String, Int> = emptyMap(),
        packetLossPctById: Map<String, Int> = emptyMap()
    ): List<RankedFailoverCandidate> {
        return candidates
            .filterNot { it.id in excludeProfileIds }
            .distinctBy { "${it.protocol.uppercase()}:${it.host.trim().lowercase()}:${it.port}" }
            .map { p ->
                val health = QuarantinePolicy.effectiveHealthStatus(p)
                val isBlocked = GeoAccessService.isCountryBlocked(p.countryCode, blockedExitCountries)
                val isQuarantined = p.isQuarantined || health == ProxyHealthStatus.QUARANTINED
                val isInvalid = health == ProxyHealthStatus.INVALID_CONFIGURATION ||
                    p.host.isBlank() || p.port !in 1..65535

                if (isBlocked || isQuarantined || isInvalid) {
                    val reason = when {
                        isQuarantined -> "Karantinada"
                        isBlocked -> "Engelli ülke"
                        else -> "Geçersiz yapılandırma"
                    }
                    return@map RankedFailoverCandidate(
                        profile = p,
                        score = -100_000,
                        healthStatus = health,
                        eligible = false,
                        reason = reason
                    )
                }

                // Real verification tier dominates everything else.
                val verificationTier = when (health) {
                    ProxyHealthStatus.TUNNEL_VERIFIED -> 50_000
                    ProxyHealthStatus.RESTORED -> 40_000
                    ProxyHealthStatus.PROTOCOL_VERIFIED -> 30_000
                    ProxyHealthStatus.SLOW -> 15_000
                    ProxyHealthStatus.TCP_TESTED,
                    ProxyHealthStatus.REACHABLE -> 8_000
                    ProxyHealthStatus.NEW,
                    ProxyHealthStatus.UNTESTED,
                    ProxyHealthStatus.RETESTING -> 3_000
                    ProxyHealthStatus.TEMPORARY_FAILURE -> 500
                    ProxyHealthStatus.PROTOCOL_FAILURE -> 100
                    ProxyHealthStatus.INVALID_CONFIGURATION,
                    ProxyHealthStatus.QUARANTINED -> -100_000
                }

                val localRtt = p.endToEndResponseMs ?: p.handshakeDurationMs ?: p.tcpLatencyMs ?: p.latencyMs
                val rttScore = if (localRtt != null && localRtt > 0) (1500 - localRtt.coerceIn(1, 1500)) else 0
                val jitterPenalty = (jitterById[p.id] ?: 0).coerceIn(0, 500) * 2
                val lossPenalty = (packetLossPctById[p.id] ?: 0).coerceIn(0, 100) * 15
                val failurePenalty = p.failureCount.coerceIn(0, 10) * 400

                val protocolBonus = when {
                    preferredProtocol != null && p.protocol.equals(preferredProtocol, ignoreCase = true) -> 500
                    p.protocol.equals("SOCKS5", ignoreCase = true) -> 350
                    p.protocol.equals("HTTPS", ignoreCase = true) -> 280
                    p.protocol.equals("HTTP", ignoreCase = true) -> 180
                    p.protocol.equals("SOCKS4", ignoreCase = true) -> 120
                    else -> 0
                }

                // Provider-supplied metadata is strictly secondary (max +250 combined).
                val meta = providerMetadata[p.id]
                val providerScoreBonus = ((meta?.providerScore ?: 0.0).coerceIn(0.0, 100.0) * 1.5).toInt()
                val providerUptimeBonus = (meta?.uptimePct ?: 0.0).coerceIn(0.0, 100.0).toInt()
                val countryBonus = if (GeoAccessService.isValidIso2Country(p.countryCode)) 150 else 0
                val favoriteBonus = if (p.favorite) 120 else 0

                val total = verificationTier + rttScore + protocolBonus + countryBonus + favoriteBonus +
                    providerScoreBonus + providerUptimeBonus - jitterPenalty - lossPenalty - failurePenalty

                RankedFailoverCandidate(
                    profile = p,
                    score = total,
                    healthStatus = health,
                    eligible = true,
                    reason = health.displayLabelTr
                )
            }
            .sortedByDescending { it.score }
    }

    fun selectBoundedPlan(
        failedProfileId: String,
        allProfiles: List<ProxyProfileEntity>,
        maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
        alreadyAttemptedIds: Set<String> = emptySet(),
        blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
        providerMetadata: Map<String, ProxMintRowMetadata> = emptyMap(),
        preferredProtocol: String? = null
    ): List<RankedFailoverCandidate> {
        val budget = clampMaxAttempts(maxAttempts)
        return rankFailoverCandidates(
            candidates = allProfiles,
            excludeProfileIds = alreadyAttemptedIds + failedProfileId,
            blockedExitCountries = blockedExitCountries,
            providerMetadata = providerMetadata,
            preferredProtocol = preferredProtocol
        )
            .filter { it.eligible }
            .take(budget)
    }
}
