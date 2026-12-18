package com.example.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.i18n.AppLanguage

data class PlayGamesSyncStatus(
    val sdkConfigured: Boolean,
    val appIdPresent: Boolean,
    val statusTitle: String,
    val statusDetail: String
)

/**
 * Honest optional Play Games capability adapter.
 * Detects whether a Google Play Games App ID metadata entry exists in the AndroidManifest
 * without fabricating achievement syncs when unconfigured.
 */
object PlayGamesSyncAdapter {
    fun inspectCapability(context: Context, language: AppLanguage): PlayGamesSyncStatus {
        val metaData = runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    context.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            }
            appInfo.metaData
        }.getOrNull()

        val gamesAppId = metaData?.getString("com.google.android.gms.games.APP_ID").orEmpty().trim()
        val hasAppId = gamesAppId.isNotBlank()
        return if (hasAppId) {
            PlayGamesSyncStatus(
                sdkConfigured = true,
                appIdPresent = true,
                statusTitle = if (language == AppLanguage.TR) "Play Games Kimliği Yapılandırıldı" else "Play Games App ID Configured",
                statusDetail = if (language == AppLanguage.TR) {
                    "Play Console başarımları için kimlik mevcut; eşitleme isteğe bağlıdır."
                } else {
                    "App ID metadata found for optional Play Console achievement sync."
                }
            )
        } else {
            PlayGamesSyncStatus(
                sdkConfigured = false,
                appIdPresent = false,
                statusTitle = if (language == AppLanguage.TR) "İsteğe Bağlı Play Games Yapılandırılmadı" else "Optional Play Games Not Configured",
                statusDetail = if (language == AppLanguage.TR) {
                    "Play Games App ID ayarlı değil. Tüm Hall of Fame rozetleri yerel Room veritabanında güvenle izlenir ve paylaşım kartı üretir."
                } else {
                    "Play Games App ID is not configured in this build. All Hall of Fame badges track reliably in local Room storage and export local PNG cards."
                }
            )
        }
    }
}
