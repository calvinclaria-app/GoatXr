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
import com.example.data.model.SmartFailoverEngine
import com.example.data.model.SmartFailoverMode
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

enum class IpRoutingPreference {
    AUTO,
    IPV4_ONLY,
    IPV6_PREFERRED
}

object ConnectionLabDefaults {
    val VALID_MTU_PRESETS = listOf(1280, 1360, 1400, 1420, 1500)
    const val DEFAULT_CONNECT_TIMEOUT_MS = 6000
    const val DEFAULT_READ_TIMEOUT_MS = 7000
    const val DEFAULT_RETRY_COUNT = 2
    const val DEFAULT_RETRY_DELAY_MS = 750
    const val DEFAULT_MTU_PRESET = 1500

    fun sanitizeMtu(value: Int): Int =
        if (value in VALID_MTU_PRESETS) value else DEFAULT_MTU_PRESET
}

data class UserPreferencesSnapshot(
    val language: AppLanguage = AppLanguage.TR,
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
    val monitorIntervalSeconds: Int = 45,
    // V5.0 Connection Laboratory configurable transport & circumvention controls
    val connectTimeoutMs: Int = ConnectionLabDefaults.DEFAULT_CONNECT_TIMEOUT_MS,
    val readTimeoutMs: Int = ConnectionLabDefaults.DEFAULT_READ_TIMEOUT_MS,
    val retryCount: Int = ConnectionLabDefaults.DEFAULT_RETRY_COUNT,
    val retryDelayMs: Int = ConnectionLabDefaults.DEFAULT_RETRY_DELAY_MS,
    val mtuPreset: Int = ConnectionLabDefaults.DEFAULT_MTU_PRESET,
    val ipRoutingPreference: IpRoutingPreference = IpRoutingPreference.AUTO,
    val autoReconnect: Boolean = true,
    val dnsFallbackChainEnabled: Boolean = true,
    // V8.1 Experimental Lab, Hall of Fame, and File Center preferences
    val experimentalDisclosureAccepted: Boolean = false,
    val experimentalModeEnabled: Boolean = false,
    val experimentalAppRoutingMode: AppRoutingMode = AppRoutingMode.INCLUDE_SELECTED,
    val hallOfFameNeutralLabels: Boolean = false,
    val hallOfFameShareNickname: String = "",
    val fileCenterCloudAttachmentEnabled: Boolean = false,
    // V16 Smart Auto Connection & Failover (auto-connect after failure requires explicit opt-in)
    val smartFailoverMode: SmartFailoverMode = SmartFailoverMode.OFF,
    val smartFailoverMaxAttempts: Int = SmartFailoverEngine.DEFAULT_MAX_ATTEMPTS,
    // V22.2 Three-stage cinematic intro completion flag
    val introCompleted: Boolean = false,
    // V32 GoatXR Melissa additive preferences (all automatic/background behaviors default OFF or safe)
    val checkIpAutoFetchEnabled: Boolean = true,
    val otoPlusEnabled: Boolean = false,
    val otoPlusDisclosureAccepted: Boolean = false,
    val otoPlusAutoScanOnStart: Boolean = false,
    val otoPlusAutoReconnect: Boolean = true,
    val otoPlusScanWifi: Boolean = true,
    val otoPlusScanMobile: Boolean = false,
    val otoPlusScanRoaming: Boolean = false,
    val otoPlusPrioritizePurchased: Boolean = true,
    val otoPlusAllowFreeSources: Boolean = false,
    val otoPlusMaxCandidates: Int = 15,
    val otoPlusCandidateTimeoutMs: Int = 4500,
    val otoPlusMaxRetries: Int = 1,
    val otoPlusDailyDataBudgetMb: Int = 10,
    val otoPlusCooldownMinutes: Int = 15,
    val otoPlusPauseOnLowBattery: Boolean = true,
    val webProxyReducedData: Boolean = false,
    val bootAutoStartEnabled: Boolean = false,
    val floatingBubbleEnabled: Boolean = false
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
        val CONNECT_TIMEOUT_MS = intPreferencesKey("connect_timeout_ms")
        val READ_TIMEOUT_MS = intPreferencesKey("read_timeout_ms")
        val RETRY_COUNT = intPreferencesKey("retry_count")
        val RETRY_DELAY_MS = intPreferencesKey("retry_delay_ms")
        val MTU_PRESET = intPreferencesKey("mtu_preset")
        val IP_ROUTING_PREF = stringPreferencesKey("ip_routing_pref")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val DNS_FALLBACK_CHAIN = booleanPreferencesKey("dns_fallback_chain")
        val EXP_DISCLOSURE_ACCEPTED = booleanPreferencesKey("exp_disclosure_accepted")
        val EXP_MODE_ENABLED = booleanPreferencesKey("exp_mode_enabled")
        val EXP_APP_ROUTING_MODE = stringPreferencesKey("exp_app_routing_mode")
        val HOF_NEUTRAL_LABELS = booleanPreferencesKey("hof_neutral_labels")
        val HOF_SHARE_NICKNAME = stringPreferencesKey("hof_share_nickname")
        val FILE_CENTER_CLOUD_ATTACH = booleanPreferencesKey("file_center_cloud_attach")
        val SMART_FAILOVER_MODE = stringPreferencesKey("smart_failover_mode")
        val SMART_FAILOVER_MAX_ATTEMPTS = intPreferencesKey("smart_failover_max_attempts")
        val INTRO_COMPLETED = booleanPreferencesKey("intro_completed_v22")
        // V32 GoatXR Melissa keys
        val CHECK_IP_AUTO_FETCH = booleanPreferencesKey("v32_check_ip_auto_fetch")
        val OTO_PLUS_ENABLED = booleanPreferencesKey("v32_oto_plus_enabled")
        val OTO_PLUS_DISCLOSURE = booleanPreferencesKey("v32_oto_plus_disclosure")
        val OTO_PLUS_AUTO_SCAN_START = booleanPreferencesKey("v32_oto_plus_auto_scan_start")
        val OTO_PLUS_AUTO_RECONNECT = booleanPreferencesKey("v32_oto_plus_auto_reconnect")
        val OTO_PLUS_SCAN_WIFI = booleanPreferencesKey("v32_oto_plus_scan_wifi")
        val OTO_PLUS_SCAN_MOBILE = booleanPreferencesKey("v32_oto_plus_scan_mobile")
        val OTO_PLUS_SCAN_ROAMING = booleanPreferencesKey("v32_oto_plus_scan_roaming")
        val OTO_PLUS_PRIORITIZE_PURCHASED = booleanPreferencesKey("v32_oto_plus_prioritize_purchased")
        val OTO_PLUS_ALLOW_FREE_SOURCES = booleanPreferencesKey("v32_oto_plus_allow_free_sources")
        val OTO_PLUS_MAX_CANDIDATES = intPreferencesKey("v32_oto_plus_max_candidates")
        val OTO_PLUS_TIMEOUT_MS = intPreferencesKey("v32_oto_plus_timeout_ms")
        val OTO_PLUS_MAX_RETRIES = intPreferencesKey("v32_oto_plus_max_retries")
        val OTO_PLUS_DAILY_BUDGET_MB = intPreferencesKey("v32_oto_plus_daily_budget_mb")
        val OTO_PLUS_COOLDOWN_MIN = intPreferencesKey("v32_oto_plus_cooldown_min")
        val OTO_PLUS_PAUSE_LOW_BATTERY = booleanPreferencesKey("v32_oto_plus_pause_low_battery")
        val WEB_PROXY_REDUCED_DATA = booleanPreferencesKey("v32_web_proxy_reduced_data")
        val BOOT_AUTO_START = booleanPreferencesKey("v32_boot_auto_start")
        val FLOATING_BUBBLE_ENABLED = booleanPreferencesKey("v32_floating_bubble_enabled")
    }

    val preferencesFlow: Flow<UserPreferencesSnapshot> = context.goatDataStore.data.map { prefs ->
        val savedLang = AppLanguage.fromCode(prefs[Keys.LANGUAGE_CODE])
        val effectiveLang = savedLang ?: AppLanguage.TR
        val style = enumValues<GoatThemeStyle>()
            .firstOrNull { it.name == prefs[Keys.THEME_STYLE] } ?: GoatThemeStyle.MATERIAL_UI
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
        val ipRouting = enumValues<IpRoutingPreference>()
            .firstOrNull { it.name == prefs[Keys.IP_ROUTING_PREF] } ?: IpRoutingPreference.AUTO
        val expRouting = enumValues<AppRoutingMode>()
            .firstOrNull { it.name == prefs[Keys.EXP_APP_ROUTING_MODE] } ?: AppRoutingMode.INCLUDE_SELECTED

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
            monitorIntervalSeconds = (prefs[Keys.MONITOR_INTERVAL_SEC] ?: 45).coerceIn(30, 60),
            connectTimeoutMs = (prefs[Keys.CONNECT_TIMEOUT_MS] ?: ConnectionLabDefaults.DEFAULT_CONNECT_TIMEOUT_MS).coerceIn(2000, 20000),
            readTimeoutMs = (prefs[Keys.READ_TIMEOUT_MS] ?: ConnectionLabDefaults.DEFAULT_READ_TIMEOUT_MS).coerceIn(2000, 25000),
            retryCount = (prefs[Keys.RETRY_COUNT] ?: ConnectionLabDefaults.DEFAULT_RETRY_COUNT).coerceIn(0, 5),
            retryDelayMs = (prefs[Keys.RETRY_DELAY_MS] ?: ConnectionLabDefaults.DEFAULT_RETRY_DELAY_MS).coerceIn(250, 5000),
            mtuPreset = ConnectionLabDefaults.sanitizeMtu(prefs[Keys.MTU_PRESET] ?: ConnectionLabDefaults.DEFAULT_MTU_PRESET),
            ipRoutingPreference = ipRouting,
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            dnsFallbackChainEnabled = prefs[Keys.DNS_FALLBACK_CHAIN] ?: true,
            experimentalDisclosureAccepted = prefs[Keys.EXP_DISCLOSURE_ACCEPTED] ?: false,
            experimentalModeEnabled = prefs[Keys.EXP_MODE_ENABLED] ?: false,
            experimentalAppRoutingMode = expRouting,
            hallOfFameNeutralLabels = prefs[Keys.HOF_NEUTRAL_LABELS] ?: false,
            hallOfFameShareNickname = prefs[Keys.HOF_SHARE_NICKNAME] ?: "",
            fileCenterCloudAttachmentEnabled = prefs[Keys.FILE_CENTER_CLOUD_ATTACH] ?: false,
            smartFailoverMode = SmartFailoverMode.fromStored(prefs[Keys.SMART_FAILOVER_MODE]),
            smartFailoverMaxAttempts = SmartFailoverEngine.clampMaxAttempts(
                prefs[Keys.SMART_FAILOVER_MAX_ATTEMPTS] ?: SmartFailoverEngine.DEFAULT_MAX_ATTEMPTS
            ),
            introCompleted = prefs[Keys.INTRO_COMPLETED] ?: false,
            checkIpAutoFetchEnabled = prefs[Keys.CHECK_IP_AUTO_FETCH] ?: true,
            otoPlusEnabled = prefs[Keys.OTO_PLUS_ENABLED] ?: false,
            otoPlusDisclosureAccepted = prefs[Keys.OTO_PLUS_DISCLOSURE] ?: false,
            otoPlusAutoScanOnStart = prefs[Keys.OTO_PLUS_AUTO_SCAN_START] ?: false,
            otoPlusAutoReconnect = prefs[Keys.OTO_PLUS_AUTO_RECONNECT] ?: true,
            otoPlusScanWifi = prefs[Keys.OTO_PLUS_SCAN_WIFI] ?: true,
            otoPlusScanMobile = prefs[Keys.OTO_PLUS_SCAN_MOBILE] ?: false,
            otoPlusScanRoaming = prefs[Keys.OTO_PLUS_SCAN_ROAMING] ?: false,
            otoPlusPrioritizePurchased = prefs[Keys.OTO_PLUS_PRIORITIZE_PURCHASED] ?: true,
            otoPlusAllowFreeSources = prefs[Keys.OTO_PLUS_ALLOW_FREE_SOURCES] ?: false,
            otoPlusMaxCandidates = (prefs[Keys.OTO_PLUS_MAX_CANDIDATES] ?: 15).coerceIn(3, 50),
            otoPlusCandidateTimeoutMs = (prefs[Keys.OTO_PLUS_TIMEOUT_MS] ?: 4500).coerceIn(1500, 15000),
            otoPlusMaxRetries = (prefs[Keys.OTO_PLUS_MAX_RETRIES] ?: 1).coerceIn(0, 3),
            otoPlusDailyDataBudgetMb = (prefs[Keys.OTO_PLUS_DAILY_BUDGET_MB] ?: 10).coerceIn(1, 200),
            otoPlusCooldownMinutes = (prefs[Keys.OTO_PLUS_COOLDOWN_MIN] ?: 15).coerceIn(1, 120),
            otoPlusPauseOnLowBattery = prefs[Keys.OTO_PLUS_PAUSE_LOW_BATTERY] ?: true,
            webProxyReducedData = prefs[Keys.WEB_PROXY_REDUCED_DATA] ?: false,
            bootAutoStartEnabled = prefs[Keys.BOOT_AUTO_START] ?: false,
            floatingBubbleEnabled = prefs[Keys.FLOATING_BUBBLE_ENABLED] ?: false
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.goatDataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun ensureInitialLanguagePersisted() {
        context.goatDataStore.edit { prefs ->
            if (prefs[Keys.LANGUAGE_CODE].isNullOrBlank()) {
                prefs[Keys.LANGUAGE_CODE] = AppLanguage.TR.code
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

    suspend fun setConnectTimeoutMs(timeoutMs: Int) {
        context.goatDataStore.edit { it[Keys.CONNECT_TIMEOUT_MS] = timeoutMs.coerceIn(2000, 20000) }
    }

    suspend fun setReadTimeoutMs(timeoutMs: Int) {
        context.goatDataStore.edit { it[Keys.READ_TIMEOUT_MS] = timeoutMs.coerceIn(2000, 25000) }
    }

    suspend fun setRetryCount(count: Int) {
        context.goatDataStore.edit { it[Keys.RETRY_COUNT] = count.coerceIn(0, 5) }
    }

    suspend fun setRetryDelayMs(delayMs: Int) {
        context.goatDataStore.edit { it[Keys.RETRY_DELAY_MS] = delayMs.coerceIn(250, 5000) }
    }

    suspend fun setMtuPreset(mtu: Int) {
        context.goatDataStore.edit { it[Keys.MTU_PRESET] = ConnectionLabDefaults.sanitizeMtu(mtu) }
    }

    suspend fun setIpRoutingPreference(pref: IpRoutingPreference) {
        context.goatDataStore.edit { it[Keys.IP_ROUTING_PREF] = pref.name }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setDnsFallbackChainEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.DNS_FALLBACK_CHAIN] = enabled }
    }

    suspend fun setExperimentalDisclosureAccepted(accepted: Boolean) {
        context.goatDataStore.edit { it[Keys.EXP_DISCLOSURE_ACCEPTED] = accepted }
    }

    suspend fun setExperimentalModeEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.EXP_MODE_ENABLED] = enabled }
    }

    suspend fun setExperimentalAppRoutingMode(mode: AppRoutingMode) {
        context.goatDataStore.edit { it[Keys.EXP_APP_ROUTING_MODE] = mode.name }
    }

    suspend fun setHallOfFameNeutralLabels(neutral: Boolean) {
        context.goatDataStore.edit { it[Keys.HOF_NEUTRAL_LABELS] = neutral }
    }

    suspend fun setHallOfFameShareNickname(nickname: String) {
        context.goatDataStore.edit { it[Keys.HOF_SHARE_NICKNAME] = nickname.trim().take(32) }
    }

    suspend fun setFileCenterCloudAttachmentEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.FILE_CENTER_CLOUD_ATTACH] = enabled }
    }

    suspend fun setSmartFailoverMode(mode: SmartFailoverMode) {
        context.goatDataStore.edit { it[Keys.SMART_FAILOVER_MODE] = mode.name }
    }

    suspend fun setSmartFailoverMaxAttempts(maxAttempts: Int) {
        context.goatDataStore.edit {
            it[Keys.SMART_FAILOVER_MAX_ATTEMPTS] = SmartFailoverEngine.clampMaxAttempts(maxAttempts)
        }
    }

    suspend fun setIntroCompleted(completed: Boolean) {
        context.goatDataStore.edit {
            it[Keys.INTRO_COMPLETED] = completed
        }
    }

    // --- V32 GoatXR Melissa Setters ---
    suspend fun setCheckIpAutoFetchEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.CHECK_IP_AUTO_FETCH] = enabled }
    }

    suspend fun setOtoPlusEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_ENABLED] = enabled }
    }

    suspend fun setOtoPlusDisclosureAccepted(accepted: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_DISCLOSURE] = accepted }
    }

    suspend fun setOtoPlusAutoScanOnStart(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_AUTO_SCAN_START] = enabled }
    }

    suspend fun setOtoPlusAutoReconnect(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_AUTO_RECONNECT] = enabled }
    }

    suspend fun setOtoPlusScanWifi(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_SCAN_WIFI] = enabled }
    }

    suspend fun setOtoPlusScanMobile(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_SCAN_MOBILE] = enabled }
    }

    suspend fun setOtoPlusScanRoaming(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_SCAN_ROAMING] = enabled }
    }

    suspend fun setOtoPlusPrioritizePurchased(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_PRIORITIZE_PURCHASED] = enabled }
    }

    suspend fun setOtoPlusAllowFreeSources(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_ALLOW_FREE_SOURCES] = enabled }
    }

    suspend fun setOtoPlusMaxCandidates(count: Int) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_MAX_CANDIDATES] = count.coerceIn(3, 50) }
    }

    suspend fun setOtoPlusCandidateTimeoutMs(timeoutMs: Int) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_TIMEOUT_MS] = timeoutMs.coerceIn(1500, 15000) }
    }

    suspend fun setOtoPlusMaxRetries(retries: Int) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_MAX_RETRIES] = retries.coerceIn(0, 3) }
    }

    suspend fun setOtoPlusDailyDataBudgetMb(mb: Int) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_DAILY_BUDGET_MB] = mb.coerceIn(1, 200) }
    }

    suspend fun setOtoPlusCooldownMinutes(minutes: Int) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_COOLDOWN_MIN] = minutes.coerceIn(1, 120) }
    }

    suspend fun setOtoPlusPauseOnLowBattery(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.OTO_PLUS_PAUSE_LOW_BATTERY] = enabled }
    }

    suspend fun setWebProxyReducedData(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.WEB_PROXY_REDUCED_DATA] = enabled }
    }

    suspend fun setBootAutoStartEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.BOOT_AUTO_START] = enabled }
    }

    suspend fun setFloatingBubbleEnabled(enabled: Boolean) {
        context.goatDataStore.edit { it[Keys.FLOATING_BUBBLE_ENABLED] = enabled }
    }
}
