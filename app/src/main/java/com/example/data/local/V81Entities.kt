package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "verified_connection_sessions",
    indices = [Index(value = ["sessionToken"], unique = true)]
)
data class VerifiedConnectionSessionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sessionToken: String,
    val profileId: String,
    val profileName: String,
    val protocol: String,
    val startedAtMs: Long,
    val lastHeartbeatMs: Long,
    val endedAtMs: Long? = null,
    val verifiedActiveSeconds: Long = 0L,
    val status: String = "ACTIVE" // ACTIVE, CLOSED, RECOVERED
)

@Entity(tableName = "achievement_progress")
data class AchievementProgressEntity(
    @PrimaryKey val tierId: String,
    val titleKey: String,
    val thresholdSeconds: Long,
    val unlockedAtMs: Long? = null,
    val notified: Boolean = false
)

@Entity(tableName = "app_convert_preferences")
data class AppConvertPreferenceEntity(
    @PrimaryKey val id: String = "singleton",
    val experimentalModeEnabled: Boolean = false,
    val riskAcceptedAtMs: Long? = null,
    val routingMode: String = "INCLUDE_SELECTED",
    val lastUpdatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "selected_applications")
data class SelectedApplicationEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val category: String = "CUSTOM",
    val routingMode: String = "INCLUDE_SELECTED",
    val compatibilityStatus: String = "SCOPED_HTTP_PROXY",
    val selected: Boolean = true,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "file_metadata_local")
data class LocalFileMetadataEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val extension: String,
    val category: String, // CONFIG, DOCUMENT, IMAGE, ARCHIVE
    val mimeType: String,
    val sizeBytes: Long,
    val localSandboxPath: String,
    val encryptedSecretPayload: String = "",
    val redactedSummary: String = "",
    val sha256: String,
    val syncPreference: String = "LOCAL_ONLY", // LOCAL_ONLY, CLOUD_OPT_IN
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "file_upload_metadata")
data class FileUploadMetadataEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val localFileId: String,
    val remoteBucketPath: String = "",
    val uploadStatus: String = "LOCAL_ONLY", // LOCAL_ONLY, PENDING_BLAZE_BILLING, UPLOADED, FAILED
    val statusDetail: String = "",
    val sizeBytes: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_consent_state")
data class UserConsentStateEntity(
    @PrimaryKey val consentKey: String,
    val accepted: Boolean,
    val acceptedVersion: String,
    val acceptedAtMs: Long = System.currentTimeMillis()
)
