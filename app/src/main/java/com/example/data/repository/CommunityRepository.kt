package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CommunityFavoriteDoc
import com.example.data.model.CommunityProfileDoc
import com.example.data.model.OperationType
import com.example.data.model.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class CommunityRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Sign in with Google to interact with GoatXr Community.")
    }

    fun observeApprovedProfiles(): Flow<List<CommunityProfileDoc>> {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) return emptyFlow()
        val path = "community_profiles"
        return db.collection(path)
            .whereEqualTo("moderationStatus", "APPROVED")
            .snapshots()
            .map { snap ->
                snap.toObjects(
                    CommunityProfileDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeUserFavorites(userId: String): Flow<List<CommunityFavoriteDoc>> {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return emptyFlow()
        val path = "community_favorites"
        return db.collection(path)
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(
                    CommunityFavoriteDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun submitCommunityProfile(
        name: String,
        protocol: String,
        host: String,
        port: Int,
        countryCode: String,
        countryName: String,
        city: String,
        description: String,
        sourceInfo: String,
        providerInfo: String?
    ): Result<Unit> {
        val docId = UUID.randomUUID().toString().replace("-", "_")
        val docPath = "community_profiles/$docId"
        return try {
            val uid = requireUserId()
            require(name.trim().length in 2..100) { "Profile name must be 2-100 characters." }
            require(host.trim().length in 1..253) { "Valid server host is required." }
            require(port in 1..65535) { "Port must be between 1 and 65535." }
            require(countryCode.trim().length in 2..8) { "Valid country code is required." }

            // Duplicate check among approved profiles
            val existingDup = db.collection("community_profiles")
                .whereEqualTo("moderationStatus", "APPROVED")
                .whereEqualTo("host", host.trim())
                .whereEqualTo("port", port.toLong())
                .get()
                .await()
            if (!existingDup.isEmpty) {
                return Result.failure(IllegalStateException("This server endpoint is already listed in GoatXr Community."))
            }

            val payload = mutableMapOf<String, Any?>(
                "authorId" to uid,
                "name" to name.trim().take(100),
                "protocol" to protocol.uppercase(),
                "host" to host.trim().take(253),
                "port" to port.toLong(),
                "countryCode" to countryCode.trim().uppercase().take(8),
                "countryName" to countryName.trim().ifBlank { "Unknown" }.take(80),
                "city" to city.trim().ifBlank { "Unknown" }.take(80),
                "description" to description.trim().take(400),
                "sourceInfo" to sourceInfo.trim().ifBlank { "User submitted" }.take(120),
                "providerInfo" to providerInfo?.trim()?.takeIf { it.isNotBlank() }?.take(120),
                "moderationStatus" to "APPROVED",
                "lastTestStatus" to "UNCHECKED",
                "ratingSum" to 0L,
                "ratingCount" to 0L,
                "reportCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.collection("community_profiles").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun rateCommunityProfile(profileId: String, stars: Int): Result<Unit> {
        val docPath = "community_profiles/$profileId"
        return try {
            requireUserId()
            require(stars in 1..5) { "Rating must be 1 to 5." }
            val docRef = db.document(docPath)
            docRef.update(
                mapOf(
                    "ratingSum" to FieldValue.increment(stars.toLong()),
                    "ratingCount" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun reportCommunityProfile(
        profileId: String,
        reason: String,
        details: String?,
        currentReportCount: Long
    ): Result<Unit> {
        val reportId = UUID.randomUUID().toString().replace("-", "_")
        val reportPath = "community_reports/$reportId"
        return try {
            val uid = requireUserId()
            require(reason.trim().length in 2..80) { "Report reason must be 2-80 characters." }

            val reportPayload = mutableMapOf<String, Any?>(
                "reporterId" to uid,
                "profileId" to profileId,
                "reason" to reason.trim().take(80),
                "details" to details?.trim()?.takeIf { it.isNotBlank() }?.take(500),
                "status" to "OPEN",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>

            db.document(reportPath).set(reportPayload).await()

            val nextModerationStatus = if (currentReportCount + 1 >= 5) "PENDING_REVIEW" else null
            val profileUpdates = mutableMapOf<String, Any>(
                "reportCount" to FieldValue.increment(1L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (nextModerationStatus != null) {
                profileUpdates["moderationStatus"] = nextModerationStatus
            }
            db.collection("community_profiles").document(profileId).update(profileUpdates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, reportPath)
            Result.failure(e)
        }
    }

    suspend fun updateTestStatus(profileId: String, statusLabel: String): Result<Unit> {
        val docPath = "community_profiles/$profileId"
        return try {
            requireUserId()
            db.document(docPath).update(
                mapOf(
                    "lastTestStatus" to statusLabel.take(40),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(profileId: String, currentlyFavorite: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val favId = "${uid}_$profileId".take(128)
            val docPath = "community_favorites/$favId"
            val ref = db.document(docPath)
            if (currentlyFavorite) {
                ref.delete().await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to profileId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "community_favorites/$profileId")
            Result.failure(e)
        }
    }
}
