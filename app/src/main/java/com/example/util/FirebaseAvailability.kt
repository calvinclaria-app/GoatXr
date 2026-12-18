package com.example.util

import android.content.Context
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Safely checks whether Google Sign-In and Firebase cloud services are both enabled by build
 * configuration and initialized via FirebaseApp, preventing startup/runtime crashes in Guest Mode.
 */
object FirebaseAvailability {
    fun isGoogleSignInEnabled(): Boolean = BuildConfig.GOOGLE_SIGN_IN_ENABLED

    fun isFirebaseAppAvailable(context: Context): Boolean {
        return runCatching {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        }.getOrDefault(false)
    }

    fun isFirebaseInitialized(): Boolean {
        return runCatching {
            FirebaseApp.getInstance()
            true
        }.getOrDefault(false)
    }

    fun isCloudAuthAndSyncAvailable(context: Context): Boolean {
        return BuildConfig.GOOGLE_SIGN_IN_ENABLED && isFirebaseAppAvailable(context)
    }

    fun resolveFirestoreDatabaseId(context: Context): String? {
        val resId = context.resources.getIdentifier(
            "firestore_database_id",
            "string",
            context.packageName
        )
        if (resId == 0) return null
        return runCatching { context.getString(resId) }
            .getOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }

    fun safeFirestore(context: Context): FirebaseFirestore? {
        if (!isCloudAuthAndSyncAvailable(context)) return null
        return runCatching {
            val dbId = resolveFirestoreDatabaseId(context)
            if (dbId != null) FirebaseFirestore.getInstance(dbId)
            else FirebaseFirestore.getInstance()
        }.getOrNull()
    }

    fun safeAuth(context: Context): FirebaseAuth? {
        if (!isCloudAuthAndSyncAvailable(context)) return null
        return runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }
}
