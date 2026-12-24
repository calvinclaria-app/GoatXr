package com.example.util

import com.example.BuildConfig

/**
 * Single authoritative product identity and version source driven by Gradle BuildConfig.
 *
 * V98 branding rule:
 * - Main visible product identity is "GoatXR Vanilla" (never displays "V98" in the main header).
 * - Technical versionName/versionCode/applicationId remain dynamically sourced from BuildConfig
 *   for Settings > About, diagnostics, and release metadata.
 */
object AppVersionInfo {
    const val PRODUCT_NAME: String = "GoatXR Vanilla"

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

    /** Primary visible header brand name — strictly "GoatXR Melissa". */
    fun headerBrandLabel(): String = PRODUCT_NAME

    /** Technical label for About / Diagnostics / Release metadata. */
    fun technicalVersionLabel(rawVersionName: String = versionName, code: Int = versionCode): String =
        "$PRODUCT_NAME ${displayVersionLabel(rawVersionName)} ($code)"
}
