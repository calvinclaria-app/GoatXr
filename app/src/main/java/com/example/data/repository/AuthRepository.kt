package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.BuildConfig
import com.example.data.local.ProxyProfileDao
import com.example.data.model.FirestoreUserAccount
import com.example.data.model.OperationType
import com.example.data.model.handleFirestoreError
import com.example.util.FirebaseAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class AuthRepository(
    private val db: FirebaseFirestore?,
    private val proxyDao: ProxyProfileDao,
    private val auth: FirebaseAuth?
) {
    constructor(context: Context, proxyDao: ProxyProfileDao) : this(
        db = FirebaseAvailability.safeFirestore(context),
        proxyDao = proxyDao,
        auth = FirebaseAvailability.safeAuth(context)
    )

    private fun resolveGoogleWebClientId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return runCatching { context.getString(resId) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    fun observeAuthUser(): Flow<FirebaseUser?> {
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firebaseAuth == null) {
            return flowOf(null)
        }
        return callbackFlow {
            val listener = FirebaseAuth.AuthStateListener { stateAuth ->
                trySend(stateAuth.currentUser)
            }
            firebaseAuth.addAuthStateListener(listener)
            awaitClose { firebaseAuth.removeAuthStateListener(listener) }
        }
    }

    suspend fun attemptSilentAutoSignIn(context: Context) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) return
        val firebaseAuth = auth ?: return
        if (firebaseAuth.currentUser != null) return
        val activity = context.findActivity() ?: return
        val clientId = resolveGoogleWebClientId(context) ?: return
        val credentialManager = CredentialManager.create(context)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                ensureUserAccountDocument()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Silent auto sign-in fallback to Guest Mode cleanly
        }
    }

    suspend fun signInWithGoogleInteractive(context: Context): Result<FirebaseUser> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        }
        val firebaseAuth = auth
            ?: return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to launch Google Sign-In without an Activity."))
        val clientId = resolveGoogleWebClientId(context)
            ?: return Result.failure(IllegalStateException("Google Sign-In configuration missing in this build."))

        val credentialManager = CredentialManager.create(context)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        return try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = firebaseAuth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                val user = authResult.user
                    ?: return Result.failure(IllegalStateException("Firebase sign-in returned no user."))
                ensureUserAccountDocument()
                Result.success(user)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned."))
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun ensureUserAccountDocument(preferredLanguageCode: String = "tr"): Result<FirestoreUserAccount> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        }
        val firestore = db
            ?: return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        val user = auth?.currentUser
            ?: return Result.failure(IllegalStateException("User not signed in."))
        val docPath = "users/${user.uid}"
        return try {
            val docRef = firestore.document(docPath)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val displayName = (user.displayName ?: "GoatXr User").take(80).ifBlank { "GoatXr User" }
                val payload = mapOf(
                    "userId" to user.uid,
                    "displayName" to displayName,
                    "role" to "USER",
                    "preferredLanguage" to preferredLanguageCode.take(12),
                    "syncEnabled" to true,
                    "vipStatus" to "FREE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                val created = docRef.get().await()
                val account = created.toObject(
                    FirestoreUserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: FirestoreUserAccount(userId = user.uid, displayName = displayName)
                Result.success(account)
            } else {
                val existing = snap.toObject(
                    FirestoreUserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: FirestoreUserAccount(userId = user.uid, displayName = user.displayName ?: "GoatXr User")
                Result.success(existing)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferredLanguage(languageCode: String) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) return
        val firestore = db ?: return
        val uid = auth?.currentUser?.uid ?: return
        runCatching {
            firestore.collection("users").document(uid).update(
                mapOf(
                    "preferredLanguage" to languageCode.take(12),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    /**
     * Guest-to-Google migration: uploads local user-owned non-secret proxy metadata to Firestore.
     */
    suspend fun migrateGuestProfilesToAccount(): Result<Int> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        }
        val firestore = db
            ?: return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        val uid = auth?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google first to migrate profiles."))
        val basePath = "users/$uid/profiles"
        return try {
            val localOwned = proxyDao.getAllOnce().filter { it.sourceType == "USER_OWNED" || it.favorite }
            var migrated = 0
            for (profile in localOwned) {
                val safeId = profile.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
                val docRef = firestore.collection("users").document(uid).collection("profiles").document(safeId)
                val existing = docRef.get().await()
                val payload = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "name" to profile.name.take(100).ifBlank { "Profile" },
                    "protocol" to profile.protocol.take(30),
                    "host" to profile.host.take(253),
                    "port" to profile.port.toLong(),
                    "favorite" to profile.favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (profile.countryCode.isNotBlank()) payload["countryCode"] = profile.countryCode.take(8)
                if (profile.countryName.isNotBlank()) payload["countryName"] = profile.countryName.take(80)
                if (profile.city.isNotBlank()) payload["city"] = profile.city.take(80)

                if (!existing.exists()) {
                    payload["createdAt"] = FieldValue.serverTimestamp()
                    docRef.set(payload).await()
                } else {
                    payload.remove("userId")
                    docRef.update(payload).await()
                }
                migrated++
            }
            Result.success(migrated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, basePath)
            Result.failure(e)
        }
    }

    suspend fun signOut(context: Context) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || auth == null) return
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                auth.signOut()
            }
        }
    }

    suspend fun deleteAccount(context: Context): Result<Unit> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        }
        val firestore = db
            ?: return Result.failure(IllegalStateException(GUEST_MODE_UNAVAILABLE_MSG))
        val user = auth?.currentUser
            ?: return Result.failure(IllegalStateException("No signed-in account."))
        val uid = user.uid
        return try {
            val profileDocs = firestore.collection("users").document(uid).collection("profiles").get().await()
            profileDocs.documents.forEach { it.reference.delete().await() }
            val backupDocs = firestore.collection("users").document(uid).collection("backups").get().await()
            backupDocs.documents.forEach { it.reference.delete().await() }
            firestore.collection("users").document(uid).delete().await()
            user.delete().await()
            signOut(context)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "AuthRepository"
        private const val GUEST_MODE_UNAVAILABLE_MSG =
            "Google Sign-In is disabled in Guest Mode."
    }
}
