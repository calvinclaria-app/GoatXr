package com.example.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.example.data.local.ApplicationFilterEntity
import com.example.data.model.AppCategoryGroup
import com.example.data.model.LauncherIconOption
import java.net.URLEncoder

object DevicePackageHelper {
    private val telegramPackages = listOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.thunderdog.challegram"
    )

    fun isTelegramInstalled(context: Context): Boolean {
        val pm = context.packageManager
        val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse("tg://proxy?server=1.1.1.1&port=443&secret=00000000000000000000000000000000"))
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(uriIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(uriIntent, 0)
        }
        if (resolved.isNotEmpty()) return true
        return telegramPackages.any { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.isSuccess
        }
    }

    fun buildTelegramProxyUri(server: String, port: Int, secret: String): String {
        val s = URLEncoder.encode(server.trim(), "UTF-8")
        val sec = URLEncoder.encode(secret.trim(), "UTF-8")
        return "tg://proxy?server=$s&port=$port&secret=$sec"
    }

    fun openTelegramProxy(context: Context, server: String, port: Int, secret: String): Result<Unit> {
        return try {
            val uri = Uri.parse(buildTelegramProxyUri(server, port, secret))
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun queryLaunchableApps(context: Context, selectedPackages: Set<String>): List<ApplicationFilterEntity> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                ApplicationFilterEntity(
                    packageName = pkg,
                    appName = label,
                    categoryGroup = categorizePackage(pkg, label).name,
                    selected = pkg in selectedPackages
                )
            }
            .distinctBy { it.packageName }
            .sortedWith(compareByDescending<ApplicationFilterEntity> { it.selected }.thenBy { it.appName.lowercase() })
    }

    fun loadAppIcon(context: Context, packageName: String): Drawable? {
        return runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
    }

    fun filterInstalledPackages(
        context: Context,
        candidatePackages: Collection<String>,
        excludeSelf: Boolean = true
    ): List<String> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        return candidatePackages
            .map { it.trim() }
            .filter { pkg -> pkg.isNotBlank() && (!excludeSelf || pkg != selfPkg) }
            .distinct()
            .filter { pkg ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                    true
                }.getOrDefault(false)
            }
    }

    fun switchLauncherIcon(context: Context, selected: LauncherIconOption) {
        val pm = context.packageManager
        LauncherIconOption.entries.forEach { option ->
            val state = if (option == selected) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            pm.setComponentEnabledSetting(
                ComponentName(context, option.aliasClassName),
                state,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    private fun categorizePackage(pkg: String, label: String): AppCategoryGroup {
        val p = pkg.lowercase()
        val l = label.lowercase()
        return when {
            p.contains("netflix") || p.contains("youtube") || p.contains("twitch") ||
                p.contains("spotify") || p.contains("disney") || l.contains("video") -> AppCategoryGroup.STREAMING
            p.contains("instagram") || p.contains("twitter") || p.contains("tiktok") ||
                p.contains("reddit") || p.contains("facebook") || p.contains("snapchat") -> AppCategoryGroup.SOCIAL_MEDIA
            p.contains("telegram") || p.contains("whatsapp") || p.contains("discord") ||
                p.contains("signal") || p.contains("messenger") -> AppCategoryGroup.MESSAGING
            p.contains("chrome") || p.contains("firefox") || p.contains("brave") ||
                p.contains("opera") || p.contains("edge") || l.contains("browser") -> AppCategoryGroup.BROWSER
            p.contains("pubg") || p.contains("roblox") || p.contains("minecraft") ||
                p.contains("supercell") || l.contains("game") -> AppCategoryGroup.GAMING
            else -> AppCategoryGroup.CUSTOM
        }
    }
}
