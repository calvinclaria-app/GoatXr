package com.example.vpn

import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot

/**
 * GoatXR Melissa V32 — Oto Plus Automatic Proxy Management Engine.
 *
 * Pure, testable selection, filtering, scoring, and safety-guard logic.
 * - OFF by default and requires explicit user disclosure acceptance.
 * - Strictly excludes legacy/insecure PPTP profiles.
 * - Respects user-owned/purchased-first priority and never silently falls back to free sources.
 * - Free public sources are strictly gated behind [UserPreferencesSnapshot.otoPlusAllowFreeSources].
 * - Never exposes raw credentials or secrets in diagnostic logs or UI summaries.
 */
object OtoPlusEngine {

    enum class OtoPlusRunState(val labelTr: String, val labelEn: String) {
        IDLE("Hazır", "Idle"),
        SCANNING("Taranıyor", "Scanning"),
        PAUSED("Duraklatıldı", "Paused"),
        STOPPED("Durduruldu", "Stopped"),
        COMPLETED("Tamamlandı", "Completed"),
        BLOCKED("Engellendi", "Blocked")
    }

    enum class CandidateSourceTier(val labelTr: String, val labelEn: String) {
        PURCHASED_OR_OWNED("Satın Alınan / Özel", "Purchased / Owned"),
        USER_IMPORTED("Kullanıcı İçe Aktarımı", "User Imported"),
        FREE_PUBLIC("Ücretsiz Açık Kaynak", "Free Public Source")
    }

    data class OtoPlusScoreBreakdown(
        val latencyPoints: Int,
        val protocolPoints: Int,
        val udpPoints: Int,
        val tlsPoints: Int,
        val reliabilityPoints: Int,
        val sourcePriorityPoints: Int,
        val exitVerifiedPoints: Int
    ) {
        val total: Int
            get() = (latencyPoints + protocolPoints + udpPoints + tlsPoints +
                reliabilityPoints + sourcePriorityPoints + exitVerifiedPoints).coerceIn(0, 100)
    }

    data class OtoPlusCandidateResult(
        val profileId: String,
        val displayName: String,
        val maskedEndpoint: String,
        val protocol: String,
        val sourceTier: CandidateSourceTier,
        val countryIso2: String,
        val reachable: Boolean,
        val exitIpVerified: Boolean,
        val udpSupported: Boolean,
        val tlsProtected: Boolean,
        val latencyMs: Long?,
        val score: OtoPlusScoreBreakdown,
        val statusMessage: String,
        val testedAtMs: Long
    )

    data class OtoPlusScanState(
        val runState: OtoPlusRunState = OtoPlusRunState.IDLE,
        val totalCandidates: Int = 0,
        val testedCount: Int = 0,
        val elapsedMs: Long = 0L,
        val estimatedBytesUsed: Long = 0L,
        val currentCandidateLabel: String = "",
        val blockedReason: String = "",
        val rankedResults: List<OtoPlusCandidateResult> = emptyList(),
        val bestCandidateId: String? = null,
        val lastScanAtMs: Long = 0L
    ) {
        val remainingCount: Int get() = (totalCandidates - testedCount).coerceAtLeast(0)
    }

    data class GuardCheckResult(
        val allowed: Boolean,
        val reasonTr: String = "",
        val reasonEn: String = ""
    )

    private val EXCLUDED_PROTOCOLS = setOf("PPTP")
    private val PURCHASED_SOURCE_MARKERS = setOf("PURCHASED", "MARKETPLACE", "USER_OWNED", "WEBSHARE", "PRIVATE")
    private val FREE_SOURCE_MARKERS = setOf("FREE", "PROXMINT", "PUBLIC", "COMMUNITY", "STARTER")

    fun classifySourceTier(profile: ProxyProfileEntity): CandidateSourceTier {
        val src = profile.sourceType.trim().uppercase()
        val provider = profile.providerName.trim().uppercase()
        return when {
            FREE_SOURCE_MARKERS.any { src.contains(it) || provider.contains(it) } ->
                CandidateSourceTier.FREE_PUBLIC
            PURCHASED_SOURCE_MARKERS.any { src.contains(it) || provider.contains(it) } ->
                CandidateSourceTier.PURCHASED_OR_OWNED
            else -> CandidateSourceTier.USER_IMPORTED
        }
    }

    fun isProtocolAllowed(protocol: String?): Boolean {
        val upper = protocol?.trim()?.uppercase().orEmpty()
        return upper.isNotEmpty() && upper !in EXCLUDED_PROTOCOLS
    }

    fun maskHost(host: String): String {
        val clean = host.trim()
        if (clean.isEmpty()) return "—"
        if (clean.contains(':')) {
            val prefix = clean.substringBefore(':').take(4)
            return "$prefix::•••"
        }
        val parts = clean.split('.')
        return if (parts.size == 4 && parts.all { p -> p.toIntOrNull() != null }) {
            "${parts[0]}.${parts[1]}.•.${parts[3]}"
        } else if (clean.length > 6) {
            "${clean.take(3)}•••${clean.takeLast(3)}"
        } else {
            "•••"
        }
    }

    fun checkScanGuards(
        prefs: UserPreferencesSnapshot,
        isWifiConnected: Boolean,
        isMobileConnected: Boolean,
        isRoaming: Boolean,
        batteryPercent: Int,
        isPowerSaveMode: Boolean,
        estimatedBytesUsedToday: Long,
        lastScanCompletedAtMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): GuardCheckResult {
        if (!prefs.otoPlusDisclosureAccepted) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Oto Plus risk bilgilendirmesi henüz kabul edilmedi.",
                reasonEn = "Oto Plus disclosure has not been accepted yet."
            )
        }
        if (!prefs.otoPlusEnabled) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Oto Plus şu anda kapalı. Başlatmadan önce etkinleştirin.",
                reasonEn = "Oto Plus is currently OFF. Enable it before scanning."
            )
        }
        if (isRoaming && !prefs.otoPlusScanRoaming) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Dolaşım (roaming) ağında otomatik tarama devre dışı.",
                reasonEn = "Scanning on roaming networks is disabled."
            )
        }
        if (isWifiConnected && !prefs.otoPlusScanWifi) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Wi-Fi üzerinde Oto Plus taraması kullanıcı ayarında kapalı.",
                reasonEn = "Oto Plus scanning on Wi-Fi is disabled in settings."
            )
        }
        if (!isWifiConnected && isMobileConnected && !prefs.otoPlusScanMobile) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Mobil veri tasarrufu için hücresel ağda tarama kapalı.",
                reasonEn = "Mobile data scanning is disabled to save data."
            )
        }
        if (!isWifiConnected && !isMobileConnected) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Etkin bir ağ bağlantısı algılanmadı.",
                reasonEn = "No active network connection detected."
            )
        }
        if (prefs.otoPlusPauseOnLowBattery && (isPowerSaveMode || batteryPercent in 0..19)) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Düşük pil veya pil tasarrufu nedeniyle tarama duraklatıldı.",
                reasonEn = "Scan paused due to low battery or power-saver mode."
            )
        }
        val budgetBytes = prefs.otoPlusDailyDataBudgetMb.coerceIn(1, 200).toLong() * 1024L * 1024L
        if (estimatedBytesUsedToday >= budgetBytes) {
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Günlük Oto Plus veri bütçesi (${prefs.otoPlusDailyDataBudgetMb} MB) doldu.",
                reasonEn = "Daily Oto Plus data budget (${prefs.otoPlusDailyDataBudgetMb} MB) reached."
            )
        }
        val cooldownMs = prefs.otoPlusCooldownMinutes.coerceIn(1, 120).toLong() * 60_000L
        if (lastScanCompletedAtMs > 0L && (nowMs - lastScanCompletedAtMs) in 0 until cooldownMs) {
            val remainingMin = ((cooldownMs - (nowMs - lastScanCompletedAtMs)) / 60_000L) + 1L
            return GuardCheckResult(
                allowed = false,
                reasonTr = "Bekleme süresi aktif ($remainingMin dk kaldı).",
                reasonEn = "Cooldown active ($remainingMin min remaining)."
            )
        }
        return GuardCheckResult(allowed = true)
    }

    /**
     * Filters, deduplicates, strictly excludes PPTP and disallowed free sources,
     * orders purchased/owned profiles first (when configured), and caps to [maxCandidates].
     */
    fun selectCandidates(
        profiles: List<ProxyProfileEntity>,
        prefs: UserPreferencesSnapshot,
        blockedExitCountries: Set<String> = emptySet()
    ): List<ProxyProfileEntity> {
        val blockedUpper = blockedExitCountries.map { it.trim().uppercase() }.toSet()
        val seenKeys = mutableSetOf<String>()

        val filtered = profiles.filter { p ->
            if (p.host.isBlank() || p.port !in 1..65535) return@filter false
            if (!isProtocolAllowed(p.protocol)) return@filter false
            if (p.isQuarantined) return@filter false
            val cc = p.countryCode.trim().uppercase()
            if (cc.isNotEmpty() && cc != "UN" && cc in blockedUpper) return@filter false

            val tier = classifySourceTier(p)
            if (tier == CandidateSourceTier.FREE_PUBLIC && !prefs.otoPlusAllowFreeSources) {
                return@filter false
            }

            val dedupeKey = "${p.protocol.uppercase()}:${p.host.trim().lowercase()}:${p.port}"
            seenKeys.add(dedupeKey)
        }

        val sorted = if (prefs.otoPlusPrioritizePurchased) {
            filtered.sortedWith(
                compareBy<ProxyProfileEntity> {
                    when (classifySourceTier(it)) {
                        CandidateSourceTier.PURCHASED_OR_OWNED -> 0
                        CandidateSourceTier.USER_IMPORTED -> 1
                        CandidateSourceTier.FREE_PUBLIC -> 2
                    }
                }.thenByDescending { it.favorite }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE }
            )
        } else {
            filtered.sortedWith(
                compareByDescending<ProxyProfileEntity> { it.favorite }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE }
            )
        }

        return sorted.take(prefs.otoPlusMaxCandidates.coerceIn(3, 50))
    }

    /**
     * Explainable, deterministic 0–100 scoring for a probed candidate.
     * Never exposes credentials or fabricates measurements.
     */
    fun computeScore(
        protocol: String,
        sourceTier: CandidateSourceTier,
        reachable: Boolean,
        latencyMs: Long?,
        exitIpVerified: Boolean,
        udpSupported: Boolean,
        tlsProtected: Boolean,
        failureCount: Int
    ): OtoPlusScoreBreakdown {
        if (!reachable) {
            return OtoPlusScoreBreakdown(
                latencyPoints = 0,
                protocolPoints = 0,
                udpPoints = 0,
                tlsPoints = 0,
                reliabilityPoints = 0,
                sourcePriorityPoints = 0,
                exitVerifiedPoints = 0
            )
        }
        val latencyPoints = when {
            latencyMs == null || latencyMs <= 0L -> 8
            latencyMs <= 120L -> 30
            latencyMs <= 250L -> 24
            latencyMs <= 450L -> 18
            latencyMs <= 800L -> 11
            else -> 5
        }
        val protocolPoints = when (protocol.trim().uppercase()) {
            "SOCKS5" -> 15
            "HTTPS" -> 14
            "HTTP" -> 9
            "SOCKS4" -> 6
            else -> 0
        }
        val udpPoints = if (udpSupported) 10 else 0
        val tlsPoints = if (tlsProtected || protocol.equals("HTTPS", ignoreCase = true)) 10 else 0
        val reliabilityPoints = (10 - (failureCount.coerceAtLeast(0) * 3)).coerceIn(0, 10)
        val sourcePriorityPoints = when (sourceTier) {
            CandidateSourceTier.PURCHASED_OR_OWNED -> 10
            CandidateSourceTier.USER_IMPORTED -> 7
            CandidateSourceTier.FREE_PUBLIC -> 3
        }
        val exitVerifiedPoints = if (exitIpVerified) 15 else 0

        return OtoPlusScoreBreakdown(
            latencyPoints = latencyPoints,
            protocolPoints = protocolPoints,
            udpPoints = udpPoints,
            tlsPoints = tlsPoints,
            reliabilityPoints = reliabilityPoints,
            sourcePriorityPoints = sourcePriorityPoints,
            exitVerifiedPoints = exitVerifiedPoints
        )
    }

    /** Formats a safe log/UI string guaranteed not to contain usernames, passwords, or tokens. */
    fun formatSafeSummary(result: OtoPlusCandidateResult): String {
        val latency = result.latencyMs?.let { "${it} ms" } ?: "—"
        return "${result.protocol} ${result.maskedEndpoint} • ${result.sourceTier.labelTr} • $latency • Skor ${result.score.total}/100"
    }
}
