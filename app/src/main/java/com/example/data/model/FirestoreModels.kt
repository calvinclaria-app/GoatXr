package com.example.data.model

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = if (com.example.BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
        runCatching { FirebaseAuth.getInstance() }.getOrNull()
    } else {
        null
    }
    val currentUser = auth?.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class FirestoreUserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val role: String = "USER",
    val preferredLanguage: String = "tr",
    val syncEnabled: Boolean = true,
    val vipStatus: String = "FREE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSyncedProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val protocol: String = "",
    val host: String = "",
    val port: Long = 0L,
    val countryCode: String? = null,
    val countryName: String? = null,
    val city: String? = null,
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreEncryptedBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val encryptedPayload: String = "",
    val profileCount: Long = 0L,
    val checksum: String = "",
    val appVersion: String = "1.0",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityProfileDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val name: String = "",
    val protocol: String = "",
    val host: String = "",
    val port: Long = 0L,
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val city: String = "Unknown",
    val description: String = "",
    val sourceInfo: String = "User submitted",
    val providerInfo: String? = null,
    val moderationStatus: String = "APPROVED",
    val lastTestStatus: String = "UNCHECKED",
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    val reportCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityReportDoc(
    @DocumentId val id: String = "",
    val reporterId: String = "",
    val profileId: String = "",
    val reason: String = "",
    val details: String? = null,
    val status: String = "OPEN",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityFavoriteDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
