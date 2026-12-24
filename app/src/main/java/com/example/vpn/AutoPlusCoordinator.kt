package com.example.vpn

import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ProtocolType
import com.example.data.model.ProxyHealthStatus
import com.example.data.model.ServerSourceType
import com.example.data.remote.GeoAccessService

data class AutoPlusFailoverPlan(
    val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS,
    val baseBackoffMs: Long = 1_200L,
    val maxBackoffMs: Long = 8_000L,
    val cooldownMs: Long = 60_000L,
    val allowFreePublicFallback: Boolean = false,
    val allowPrivateOrPurchasedOptIn: Boolean = false
) {
    companion object {
        const val DEFAULT_MAX_ATTEMPTS = 5
    }
}

data class AutoPlusAttemptState(
    val active: Boolean = false,
    val attemptNumber: Int = 0,
    val maxAttempts: Int = AutoPlusFailoverPlan.DEFAULT_MAX_ATTEMPTS,
    val currentProfileId: String = "",
    val currentCandidateLabel: String = "",
    val triedProfileIds: Set<String> = emptySet(),
    val lastReasonTr: String = ""
)

/**
 * Controlled V32.1 Auto Plus failover coordinator.
 *
 * Strict guarantees:
 * - Tries the user's selected profile first.
 * - Never tries the same candidate twice inside a single failover cycle.
 * - Strictly caps attempts at [AutoPlusFailoverPlan.maxAttempts] (default 5).
 * - Skips non-retryable failures (permission denied/revoked, region restriction, missing native core, invalid credentials).
 * - Never silently uses purchased/private proxies without explicit opt-in.
 * - Never silently switches an already-connected session.
 * - Provides deterministic exponential backoff and per-candidate cooldown.
 */
class AutoPlusCoordinator(
    private val plan: AutoPlusFailoverPlan = AutoPlusFailoverPlan(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val cooldownUntilByProfileId = mutableMapOf<String, Long>()
    private val triedInCurrentCycle = linkedSetOf<String>()
    private var currentAttemptCount = 0
    private var cancelled = false

    fun beginNewCycle(initialProfileId: String) {
        cancelled = false
        triedInCurrentCycle.clear()
        currentAttemptCount = 1
        triedInCurrentCycle.add(initialProfileId)
    }

    fun cancelCycle() {
        cancelled = true
        triedInCurrentCycle.clear()
        currentAttemptCount = 0
    }

    fun isCancelled(): Boolean = cancelled

    fun currentAttempt(): Int = currentAttemptCount

    fun triedIds(): Set<String> = triedInCurrentCycle.toSet()

    fun markFailed(profileId: String) {
        if (profileId.isNotBlank()) {
            cooldownUntilByProfileId[profileId] = clockMs() + plan.cooldownMs
        }
    }

    fun isInCooldown(profileId: String): Boolean {
        val until = cooldownUntilByProfileId[profileId] ?: return false
        return clockMs() < until
    }

    fun computeBackoffMs(
        attemptNumber: Int,
        jitterRatio: Double = 0.0,
        randomUnit: () -> Double = { Math.random() }
    ): Long {
        val exp = (attemptNumber - 1).coerceIn(0, 4)
        val base = (plan.baseBackoffMs * (1L shl exp)).coerceAtMost(plan.maxBackoffMs)
        val clampedRatio = jitterRatio.coerceIn(0.0, 0.5)
        if (clampedRatio == 0.0) return base
        val sample = randomUnit().coerceIn(0.0, 1.0)
        val delta = ((sample * 2.0 - 1.0) * clampedRatio * base).toLong()
        return (base + delta).coerceIn(plan.baseBackoffMs / 2L, plan.maxBackoffMs)
    }

    fun shouldFailoverAfterError(
        category: ConnectionErrorCategory?,
        isCurrentlyConnected: Boolean
    ): Boolean {
        if (cancelled) return false
        // Never silently hijack or switch an already-connected session.
        if (isCurrentlyConnected) return false
        if (currentAttemptCount >= plan.maxAttempts) return false
        if (category == null) return false
        return isRetryableForFailover(category)
    }

    fun selectNextCandidate(
        allProfiles: List<ProxyProfileEntity>,
        blockedExitCountries: Set<String>,
        supportedProtocols: Set<ProtocolType> = setOf(
            ProtocolType.SOCKS5,
            ProtocolType.SOCKS4,
            ProtocolType.HTTPS,
            ProtocolType.HTTP
        )
    ): ProxyProfileEntity? {
        if (cancelled || currentAttemptCount >= plan.maxAttempts) return null
        val next = allProfiles
            .asSequence()
            .filter { it.id !in triedInCurrentCycle }
            .filter { !isInCooldown(it.id) }
            .filter { !it.isQuarantined && it.healthStatus != ProxyHealthStatus.QUARANTINED.name }
            .filter { it.host.isNotBlank() && it.port in 1..65535 }
            .filter { proxy ->
                val proto = enumValues<ProtocolType>().firstOrNull { it.name == proxy.protocol }
                proto != null && proto in supportedProtocols
            }
            .filter { proxy ->
                !GeoAccessService.isCountryBlocked(proxy.countryCode, blockedExitCountries.toList())
            }
            .filter { proxy ->
                val src = enumValues<ServerSourceType>().firstOrNull { it.name == proxy.sourceType }
                when (src) {
                    ServerSourceType.WEBSHARE -> plan.allowPrivateOrPurchasedOptIn
                    ServerSourceType.FREE_PROXY_API -> plan.allowFreePublicFallback
                    else -> true
                }
            }
            .sortedWith(
                compareByDescending<ProxyProfileEntity> {
                    it.verificationStatus == "TUNNEL_VERIFIED"
                }.thenByDescending { it.favorite }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE }
            )
            .firstOrNull() ?: return null

        triedInCurrentCycle.add(next.id)
        currentAttemptCount += 1
        return next
    }

    fun formatCandidateLabel(profile: ProxyProfileEntity): String {
        val cc = profile.countryCode.trim().uppercase().takeIf { it.length == 2 && it != "UN" } ?: "—"
        return "$cc / ${profile.protocol}"
    }

    companion object {
        private val NON_RETRYABLE_CATEGORIES = setOf(
            ConnectionErrorCategory.VPN_PERMISSION_DENIED,
            ConnectionErrorCategory.VPN_PERMISSION_REVOKED,
            ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
            ConnectionErrorCategory.UNSUPPORTED_PROTOCOL,
            ConnectionErrorCategory.AUTHENTICATION_FAILURE,
            ConnectionErrorCategory.INVALID_PROXY_CONFIG,
            ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE,
            ConnectionErrorCategory.UDP_NOT_SUPPORTED,
            ConnectionErrorCategory.NETWORK_UNAVAILABLE
        )

        fun isRetryableForFailover(category: ConnectionErrorCategory): Boolean =
            category !in NON_RETRYABLE_CATEGORIES && category.retryable
    }
}
