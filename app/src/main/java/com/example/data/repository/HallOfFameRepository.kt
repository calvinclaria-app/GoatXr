package com.example.data.repository

import android.content.Context
import com.example.data.local.AchievementProgressEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.VerifiedConnectionSessionEntity
import com.example.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.UUID

data class HallOfFameTierSpec(
    val id: String,
    val title: String,
    val neutralTitleTr: String,
    val neutralTitleEn: String,
    val subtitleTr: String,
    val subtitleEn: String,
    val thresholdSeconds: Long,
    val badgeHexColor: Long
) {
    fun resolveDisplayTitle(useNeutral: Boolean, language: AppLanguage): String {
        if (!useNeutral) return title
        return if (language == AppLanguage.TR) neutralTitleTr else neutralTitleEn
    }

    fun resolveSubtitle(language: AppLanguage): String {
        return if (language == AppLanguage.TR) subtitleTr else subtitleEn
    }
}

data class AchievementTierState(
    val spec: HallOfFameTierSpec,
    val unlocked: Boolean,
    val unlockedAtMs: Long?,
    val progressFraction: Float,
    val remainingSeconds: Long
)

data class HallOfFameSummary(
    val totalVerifiedSeconds: Long = 0L,
    val verifiedSessionCount: Int = 0,
    val tiers: List<AchievementTierState> = emptyList(),
    val highestUnlocked: AchievementTierState? = null,
    val nextLocked: AchievementTierState? = null
)

object HallOfFameCatalog {
    val TIERS: List<HallOfFameTierSpec> = listOf(
        HallOfFameTierSpec(
            id = "ARPA_CIRAGI",
            title = "Arpa Çırağı",
            neutralTitleTr = "İlk Doğrulanmış Bağlantı",
            neutralTitleEn = "First Verified Connection",
            subtitleTr = "1. doğrulanmış aktif VPN bağlantısı",
            subtitleEn = "1st verified active VPN connection",
            thresholdSeconds = 1L,
            badgeHexColor = 0xFF38BDF8L
        ),
        HallOfFameTierSpec(
            id = "SARAP_USTASI",
            title = "Şarap Ustası",
            neutralTitleTr = "2 Saatlik Kaşif",
            neutralTitleEn = "2-Hour Navigator",
            subtitleTr = "Toplam 2 saat doğrulanmış bağlantı süresi",
            subtitleEn = "2 hours cumulative verified tunnel time",
            thresholdSeconds = 2L * 3600L,
            badgeHexColor = 0xFFC084FCL
        ),
        HallOfFameTierSpec(
            id = "VISKI_LORDU",
            title = "Viski Lordu",
            neutralTitleTr = "5 Saatlik Muhafız",
            neutralTitleEn = "5-Hour Sentinel",
            subtitleTr = "Toplam 5 saat doğrulanmış bağlantı süresi",
            subtitleEn = "5 hours cumulative verified tunnel time",
            thresholdSeconds = 5L * 3600L,
            badgeHexColor = 0xFFF59E0BL
        ),
        HallOfFameTierSpec(
            id = "SUPER_AYYAS_KAHRAMANI",
            title = "Süper Ayyaş Kahramanı",
            neutralTitleTr = "10 Saatlik Şampiyon",
            neutralTitleEn = "10-Hour Champion",
            subtitleTr = "Toplam 10 saat doğrulanmış bağlantı süresi",
            subtitleEn = "10 hours cumulative verified tunnel time",
            thresholdSeconds = 10L * 3600L,
            badgeHexColor = 0xFF2DD4BFL
        ),
        HallOfFameTierSpec(
            id = "MUPTEZELLO",
            title = "Müptezello",
            neutralTitleTr = "50 Saatlik Usta",
            neutralTitleEn = "50-Hour Veteran",
            subtitleTr = "Toplam 50 saat doğrulanmış bağlantı süresi",
            subtitleEn = "50 hours cumulative verified tunnel time",
            thresholdSeconds = 50L * 3600L,
            badgeHexColor = 0xFFFB7185L
        ),
        HallOfFameTierSpec(
            id = "GOATXR_EFSANESI",
            title = "GoatXr Efsanesi",
            neutralTitleTr = "150 Saatlik Efsane",
            neutralTitleEn = "150-Hour Legend",
            subtitleTr = "Toplam 150 saat doğrulanmış bağlantı süresi",
            subtitleEn = "150 hours cumulative verified tunnel time",
            thresholdSeconds = 150L * 3600L,
            badgeHexColor = 0xFF10B981L
        ),
        HallOfFameTierSpec(
            id = "BOYNUZLU_EFSANE",
            title = "Boynuzlu Efsane",
            neutralTitleTr = "500 Saatlik Zirve",
            neutralTitleEn = "500-Hour Apex",
            subtitleTr = "Toplam 500 saat doğrulanmış bağlantı süresi",
            subtitleEn = "500 hours cumulative verified tunnel time",
            thresholdSeconds = 500L * 3600L,
            badgeHexColor = 0xFFEAB308L
        )
    )

    fun evaluateAchievements(
        totalVerifiedSeconds: Long,
        verifiedSessionCount: Int,
        persistedProgress: Map<String, AchievementProgressEntity>
    ): HallOfFameSummary {
        val safeSeconds = totalVerifiedSeconds.coerceAtLeast(0L)
        val states = TIERS.map { spec ->
            val unlockedByTime = if (spec.id == "ARPA_CIRAGI") {
                verifiedSessionCount >= 1 && safeSeconds >= 1L
            } else {
                safeSeconds >= spec.thresholdSeconds
            }
            val saved = persistedProgress[spec.id]
            val unlocked = unlockedByTime || (saved?.unlockedAtMs != null)
            val progress = if (unlocked) {
                1f
            } else if (spec.thresholdSeconds <= 1L) {
                0f
            } else {
                (safeSeconds.toDouble() / spec.thresholdSeconds.toDouble()).toFloat().coerceIn(0f, 1f)
            }
            val remaining = if (unlocked) 0L else (spec.thresholdSeconds - safeSeconds).coerceAtLeast(0L)
            AchievementTierState(
                spec = spec,
                unlocked = unlocked,
                unlockedAtMs = saved?.unlockedAtMs,
                progressFraction = progress,
                remainingSeconds = remaining
            )
        }
        return HallOfFameSummary(
            totalVerifiedSeconds = safeSeconds,
            verifiedSessionCount = verifiedSessionCount,
            tiers = states,
            highestUnlocked = states.lastOrNull { it.unlocked },
            nextLocked = states.firstOrNull { !it.unlocked }
        )
    }

    fun formatDurationHoursMinutes(totalSeconds: Long, language: AppLanguage): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val mins = (safe % 3600L) / 60L
        val secs = safe % 60L
        return if (language == AppLanguage.TR) {
            if (hours > 0) "${hours} sa ${mins} dk" else if (mins > 0) "${mins} dk ${secs} sn" else "${secs} sn"
        } else {
            if (hours > 0) "${hours}h ${mins}m" else if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
        }
    }
}

class HallOfFameRepository(private val db: GoatXrDatabase) {
    constructor(context: Context) : this(GoatXrDatabase.getInstance(context))

    fun observeSummary(): Flow<HallOfFameSummary> {
        return combine(
            db.verifiedConnectionSessionDao().observeTotalVerifiedSeconds(),
            db.verifiedConnectionSessionDao().observeVerifiedSessionCount(),
            db.achievementProgressDao().observeAll()
        ) { totalSeconds, sessionCount, savedList ->
            val persisted = savedList.associateBy { it.tierId }
            HallOfFameCatalog.evaluateAchievements(
                totalVerifiedSeconds = totalSeconds,
                verifiedSessionCount = sessionCount,
                persistedProgress = persisted
            )
        }
    }

    fun observeSessions(): Flow<List<VerifiedConnectionSessionEntity>> {
        return db.verifiedConnectionSessionDao().observeAll()
    }

    suspend fun recoverOrphanedSessionsOnStartup(nowMs: Long = System.currentTimeMillis()): Int {
        val recovered = db.verifiedConnectionSessionDao().recoverOrphanedSessions(nowMs)
        syncUnlockedAchievements(nowMs)
        return recovered
    }

    suspend fun beginVerifiedSession(
        sessionToken: String,
        profileId: String,
        profileName: String,
        protocol: String,
        startedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (sessionToken.isBlank()) return false
        val rowId = db.verifiedConnectionSessionDao().insertIgnore(
            VerifiedConnectionSessionEntity(
                id = UUID.randomUUID().toString(),
                sessionToken = sessionToken,
                profileId = profileId,
                profileName = profileName,
                protocol = protocol,
                startedAtMs = startedAtMs,
                lastHeartbeatMs = startedAtMs,
                endedAtMs = null,
                verifiedActiveSeconds = 1L,
                status = "ACTIVE"
            )
        )
        if (rowId != -1L) {
            syncUnlockedAchievements(startedAtMs)
            return true
        }
        return false
    }

    suspend fun recordSessionHeartbeat(
        sessionToken: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val existing = db.verifiedConnectionSessionDao().getByToken(sessionToken) ?: return
        if (existing.status != "ACTIVE") return
        val elapsedSec = ((nowMs - existing.startedAtMs) / 1000L).coerceAtLeast(1L)
        db.verifiedConnectionSessionDao().updateHeartbeat(
            token = sessionToken,
            heartbeatMs = maxOf(nowMs, existing.lastHeartbeatMs),
            activeSeconds = maxOf(elapsedSec, existing.verifiedActiveSeconds)
        )
        syncUnlockedAchievements(nowMs)
    }

    suspend fun finishVerifiedSession(
        sessionToken: String,
        endedAtMs: Long = System.currentTimeMillis(),
        status: String = "CLOSED"
    ) {
        val existing = db.verifiedConnectionSessionDao().getByToken(sessionToken) ?: return
        if (existing.status != "ACTIVE") return
        val elapsedSec = ((endedAtMs - existing.startedAtMs) / 1000L).coerceAtLeast(1L)
        db.verifiedConnectionSessionDao().closeSession(
            token = sessionToken,
            endedAtMs = maxOf(endedAtMs, existing.startedAtMs),
            activeSeconds = maxOf(elapsedSec, existing.verifiedActiveSeconds),
            status = status
        )
        syncUnlockedAchievements(endedAtMs)
    }

    suspend fun syncUnlockedAchievements(nowMs: Long = System.currentTimeMillis()) {
        val totalSeconds = db.verifiedConnectionSessionDao().getTotalVerifiedSecondsOnce()
        val sessionCount = db.verifiedConnectionSessionDao().getVerifiedSessionCountOnce()
        val existingMap = db.achievementProgressDao().getAllOnce().associateBy { it.tierId }

        val updated = HallOfFameCatalog.TIERS.map { spec ->
            val prev = existingMap[spec.id]
            val met = if (spec.id == "ARPA_CIRAGI") {
                sessionCount >= 1 && totalSeconds >= 1L
            } else {
                totalSeconds >= spec.thresholdSeconds
            }
            AchievementProgressEntity(
                tierId = spec.id,
                titleKey = spec.title,
                thresholdSeconds = spec.thresholdSeconds,
                unlockedAtMs = prev?.unlockedAtMs ?: if (met) nowMs else null,
                notified = prev?.notified ?: false
            )
        }
        db.achievementProgressDao().upsertAll(updated)
    }
}
