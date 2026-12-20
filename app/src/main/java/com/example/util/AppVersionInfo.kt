package com.example.util

import com.example.BuildConfig

/**
 * Single authoritative application version source driven directly by Gradle build configuration.
 * Never hardcode release labels independently in UI components.
 */
object AppVersionInfo {
    val versionName: String
        get() = BuildConfig.VERSION_NAME

    val versionCode: Int
        get() = BuildConfig.VERSION_CODE

    val applicationId: String
        get() = BuildConfig.APPLICATION_ID

    fun displayVersionLabel(rawVersionName: String = versionName): String {
        val clean = rawVersionName.trim().removePrefix("v").removePrefix("V")
        return if (clean.isBlank()) "V?" else "V$clean"
    }

    fun headerBrandLabel(rawVersionName: String = versionName): String =
        "GoatXr ${displayVersionLabel(rawVersionName)}"
}
