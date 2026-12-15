package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppRoutingMode
import com.example.data.model.CityBackgroundMode
import com.example.data.model.LauncherIconOption
import com.example.i18n.AppLanguage
import com.example.ui.theme.GoatAccent
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.InterfaceDensity
import com.example.ui.theme.ThemeConfiguration
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.goatDataStore: DataStore<Preferences> by preferencesDataStore(name = "goatxr_prefs")

data class UserPreferencesSnapshot(
    val language: AppLanguage = AppLanguage.detectFromDevice(),
    val languageExplicitlySelected: Boolean = false,
    val themeConfig: ThemeConfiguration = ThemeConfiguration(),
    val launcherIcon: LauncherIconOption = LauncherIconOption.ORIGINAL,
    val cityBackgroundMode: CityBackgroundMode = CityBackgroundMode.CAPITAL_CITY,
    val appRoutingMode: AppRoutingMode = AppRoutingMode.BYPASS_SELECTED,
    val dnsLeakProtection: Boolean = true,
    val autoBackupEnabled: Boolean = false,
    val cloudSyncEnabled: Boolean = true,
    val lastBackupEpochMs: Long = 0L,
    val activeProfileId: String? = null,
    val activeProfileKind: String? = null, // PROXY or VPN
    val guestModeEntered: Boolean = true,
    val autoMonitorEnabled: Boolean = true,
    val monitorIntervalSeconds: Int = 45
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val ACCENT = stringPreferencesKey("accent")
        val CARD_COLOR = stringPreferencesKey("card_color")
        val ANIMATIONS = booleanPreferencesKey("animations")
        val BLUR_INTENSITY = floatPreferencesKey("blur_intensity")
        val DENSITY = stringPreferencesKey("density")
        val LAUNCHER_ICON = stringPreferencesKey("launcher_icon")
        val CITY_BG_MODE = stringPreferencesKey("city_bg_mode")
        val APP_ROUTING_MODE = stringPreferencesKey("app_routing_mode")
        val DNS_LEAK_PROTECTION = booleanPreferencesKey("dns_leak_protection")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val CLOUD_SYNC = booleanPreferencesKey("cloud_sync")
        val LAST_BACKUP = longPreferencesKey("last_backup")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val ACTIVE_PROFILE_KIND = stringPreferencesKey("active_profile_kind")
        val GUEST_ENTERED = booleanPreferencesKey("guest_entered")
        val AUTO_MONITOR_ENABLED = booleanPreferencesKey("auto_monitor_enabled")
        val MONITOR_INTERVAL_SEC = intPreferencesKey("monitor_interval_sec")
    }

    val preferencesFlow: Flow<UserPreferencesSnapshot> = context.goatDataStore.data.map { prefs ->
        val savedLang = AppLanguage.fromCode(prefs[Keys.LANGUAGE_CODE])
        val effectiveLang = savedLang ?: AppLanguage.detectFromDevice()
        val style = enumValues<GoatThemeStyle>()
            .firstOrNull { it.name == prefs[Keys.THEME_STYLE] } ?: GoatThemeStyle.IOS
        val themeMode = enumValues<ThemeMode>()
            .firstOrNull { it.name == prefs[Keys.THEME_MODE] }
            ?: if (prefs[Keys.DARK_MODE] == false) ThemeMode.LIGHT else ThemeMode.DARK
        val accent = enumValues<GoatAccent>()
            .firstOrNull { it.name == prefs[Keys.ACCENT] } ?: GoatAccent.CYAN
        val cardColor = enumValues<GoatCardColor>()
            .firstOrNull { it.name == prefs[Keys.CARD_COLOR] } ?: GoatCardColor.DEFAULT
        val density = enumValues<InterfaceDensity>()
            .firstOrNull { it.name == prefs[Keys.DENSITY] } ?: InterfaceDensity.COMFORTABLE
        val icon = enumValues<LauncherIconOption>()
            .firstOrNull { it.id == prefs[Keys.LAUNCHER_ICON] } ?: LauncherIconOption.ORIGINAL
        val bgMode = enumValues<CityBackgroundMode>()
            .firstOrNull { it.name == prefs[Keys.CITY_BG_MODE] } ?: CityBackgroundMode.CAPITAL_CITY
        val routingMode = enumValues<AppRoutingMode>()
            .firstOrNull { it.name == prefs[Keys.APP_ROUTING_MODE] } ?: AppRoutingMode.BYPASS_SELECTED

        UserPreferencesSnapshot(
            language = effectiveLang,
            languageExplicitlySelected = savedLang != null,
            themeConfig = ThemeConfiguration(
                themeStyle = style,
                themeMode = themeMode,
                darkMode = prefs[Keys.DARK_MODE] ?: true,
                accent = accent,
                cardColor = cardColor,
                animationsEnabled = prefs[Keys.ANIMATIONS] ?: true,
                blurIntensity = prefs[Keys.BLUR_INTENSITY] ?: 0.72f,
                density = density
            ),
            launcherIcon = icon,
            cityBackgroundMode = bgMode,
            appRoutingMode = routingMode,
            dnsLeakProtection = prefs[Keys.DNS_LEAK_PROTECTION] ?: true,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: false,
            cloudSyncEnabled = prefs[Keys.CLOUD_SYNC] ?: true,
            lastBackupEpochMs = prefs[Keys.LAST_BACKUP] ?: 0L,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID],
            activeProfileKind = prefs[Keys.ACTIVE_PROFILE_KIND],
            guestModeEntered = prefs[Keys.GUEST_ENTERED] ?: true,
            autoMonitorEnabled = prefs[Keys.AUTO_MONITOR_ENABLED] ?: true,
            monitorIntervalSeconds = (prefs[Keys.MONITOR_INTERVAL_SEC] ?: 45).coerceIn(30, 60)
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.goatDataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun ensureInitialLanguagePersisted() {
        context.goatDataStore.edit { prefs ->
            if (prefs[Keys.LANGUAGE_CODE].isNullOrBlank()) {
                prefs[Keys.LANGUAGE_CODE] = AppLanguage.detectFromDevice().code
            }
        }
    }

    suspend fun updateThemeConfig(config: ThemeConfiguration) {
        context.goatDataStore.edit { prefs ->
            prefs[Keys.THEME_STYLE] = config.themeStyle.name
            prefs[Keys.THEME_MODE] = config.themeMode.name
            prefs[Keys.DARK_MODE] = config.darkMode
            prefs[Keys.ACCENT] = config.accent.name
            prefs[Keys.CARD_COLOR] = config.cardColor.name
            prefs[Keys.ANIMATIONS] = config.animationsEnabled
            prefs[Keys.BLUR_INTENSITY] = config.blurIntensity
            prefs[Keys.DENSITY] = config.density.name
        }
    }

    suspend fun setLauncherIcon(icon: LauncherIconOption) {
        context.goatDataStore.edit { it[Keys.LAUNCHER_ICON] = icon.id }
    }

    suspend fun setCityBackgroundMode(mode: CityBackgroundMode) {
        context.goatDataStore.edit { it[Keys.CITY_BG_MODE] = mode.name }
    }

    suspend fun setAppRoutingMode(mode: AppRoutingMode) {
        context.goatDataStore.edit { it[Keys.APP_ROUTING_MODE] = mode.name }
    }

    suspend fun setDnsLeakProtection(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.DNS_LEAK_PROTECTION] = enabled }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
    }

    suspend fun setCloudSyncEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.CLOUD_SYNC] = enabled }
    }

    suspend fun setLastBackupTimestamp(epochMs: Long) {
        context.goatDataStore.edit { it[Keys.LAST_BACKUP] = epochMs }
    }

    suspend fun setActiveProfile(profileId: String?, profileKind: String?) {
        context.goatDataStore.edit { prefs ->
            if (profileId == null) prefs.remove(Keys.ACTIVE_PROFILE_ID) else prefs[Keys.ACTIVE_PROFILE_ID] = profileId
            if (profileKind == null) prefs.remove(Keys.ACTIVE_PROFILE_KIND) else prefs[Keys.ACTIVE_PROFILE_KIND] = profileKind
        }
    }

    suspend fun setAutoMonitorEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.AUTO_MONITOR_ENABLED] = enabled }
    }

    suspend fun setMonitorIntervalSeconds(seconds: Int) {
        context.goatDataStore.edit { it[Keys.MONITOR_INTERVAL_SEC] = seconds.coerceIn(30, 60) }
    }
}
