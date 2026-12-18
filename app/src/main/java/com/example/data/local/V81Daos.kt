package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VerifiedConnectionSessionDao {
    @Query("SELECT * FROM verified_connection_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<VerifiedConnectionSessionEntity>>

    @Query("SELECT * FROM verified_connection_sessions ORDER BY startedAtMs DESC")
    suspend fun getAllOnce(): List<VerifiedConnectionSessionEntity>

    @Query("SELECT COALESCE(SUM(verifiedActiveSeconds), 0) FROM verified_connection_sessions")
    fun observeTotalVerifiedSeconds(): Flow<Long>

    @Query("SELECT COALESCE(SUM(verifiedActiveSeconds), 0) FROM verified_connection_sessions")
    suspend fun getTotalVerifiedSecondsOnce(): Long

    @Query("SELECT COUNT(*) FROM verified_connection_sessions WHERE verifiedActiveSeconds > 0")
    fun observeVerifiedSessionCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM verified_connection_sessions WHERE verifiedActiveSeconds > 0")
    suspend fun getVerifiedSessionCountOnce(): Int

    @Query("SELECT * FROM verified_connection_sessions WHERE sessionToken = :token LIMIT 1")
    suspend fun getByToken(token: String): VerifiedConnectionSessionEntity?

    @Query("SELECT * FROM verified_connection_sessions WHERE status = 'ACTIVE'")
    suspend fun getActiveSessionsOnce(): List<VerifiedConnectionSessionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: VerifiedConnectionSessionEntity): Long

    @Query(
        """
        UPDATE verified_connection_sessions
        SET lastHeartbeatMs = :heartbeatMs,
            verifiedActiveSeconds = :activeSeconds
        WHERE sessionToken = :token AND status = 'ACTIVE'
        """
    )
    suspend fun updateHeartbeat(token: String, heartbeatMs: Long, activeSeconds: Long)

    @Query(
        """
        UPDATE verified_connection_sessions
        SET lastHeartbeatMs = :endedAtMs,
            endedAtMs = :endedAtMs,
            verifiedActiveSeconds = :activeSeconds,
            status = :status
        WHERE sessionToken = :token AND status = 'ACTIVE'
        """
    )
    suspend fun closeSession(token: String, endedAtMs: Long, activeSeconds: Long, status: String = "CLOSED")

    @Transaction
    suspend fun recoverOrphanedSessions(recoveryTimeMs: Long): Int {
        val active = getActiveSessionsOnce()
        var recoveredCount = 0
        active.forEach { session ->
            val lastSeen = maxOf(session.lastHeartbeatMs, session.startedAtMs)
            val derivedSeconds = ((lastSeen - session.startedAtMs) / 1000L).coerceAtLeast(session.verifiedActiveSeconds)
            closeSession(
                token = session.sessionToken,
                endedAtMs = minOf(lastSeen, recoveryTimeMs),
                activeSeconds = derivedSeconds,
                status = "RECOVERED"
            )
            recoveredCount++
        }
        return recoveredCount
    }
}

@Dao
interface AchievementProgressDao {
    @Query("SELECT * FROM achievement_progress ORDER BY thresholdSeconds ASC")
    fun observeAll(): Flow<List<AchievementProgressEntity>>

    @Query("SELECT * FROM achievement_progress ORDER BY thresholdSeconds ASC")
    suspend fun getAllOnce(): List<AchievementProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AchievementProgressEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: AchievementProgressEntity)
}

@Dao
interface AppConvertPreferenceDao {
    @Query("SELECT * FROM app_convert_preferences WHERE id = 'singleton' LIMIT 1")
    fun observe(): Flow<AppConvertPreferenceEntity?>

    @Query("SELECT * FROM app_convert_preferences WHERE id = 'singleton' LIMIT 1")
    suspend fun getOnce(): AppConvertPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: AppConvertPreferenceEntity)
}

@Dao
interface SelectedApplicationDao {
    @Query("SELECT * FROM selected_applications ORDER BY selected DESC, appLabel ASC")
    fun observeAll(): Flow<List<SelectedApplicationEntity>>

    @Query("SELECT * FROM selected_applications WHERE selected = 1")
    suspend fun getSelectedOnce(): List<SelectedApplicationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SelectedApplicationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SelectedApplicationEntity>)

    @Query("DELETE FROM selected_applications WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}

@Dao
interface LocalFileMetadataDao {
    @Query("SELECT * FROM file_metadata_local ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<LocalFileMetadataEntity>>

    @Query("SELECT * FROM file_metadata_local ORDER BY updatedAtMs DESC")
    suspend fun getAllOnce(): List<LocalFileMetadataEntity>

    @Query("SELECT * FROM file_metadata_local WHERE sha256 = :sha256 LIMIT 1")
    suspend fun findBySha256(sha256: String): LocalFileMetadataEntity?

    @Query("SELECT * FROM file_metadata_local WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalFileMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalFileMetadataEntity)

    @Query("UPDATE file_metadata_local SET displayName = :newName, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun renameById(id: String, newName: String, updatedAtMs: Long)

    @Query("DELETE FROM file_metadata_local WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FileUploadMetadataDao {
    @Query("SELECT * FROM file_upload_metadata ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<FileUploadMetadataEntity>>

    @Query("SELECT * FROM file_upload_metadata WHERE localFileId = :localFileId LIMIT 1")
    suspend fun getByLocalFileId(localFileId: String): FileUploadMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FileUploadMetadataEntity)

    @Query("DELETE FROM file_upload_metadata WHERE localFileId = :localFileId")
    suspend fun deleteByLocalFileId(localFileId: String)
}

@Dao
interface UserConsentStateDao {
    @Query("SELECT * FROM user_consent_state")
    fun observeAll(): Flow<List<UserConsentStateEntity>>

    @Query("SELECT * FROM user_consent_state WHERE consentKey = :key LIMIT 1")
    suspend fun getByKey(key: String): UserConsentStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UserConsentStateEntity)
}
