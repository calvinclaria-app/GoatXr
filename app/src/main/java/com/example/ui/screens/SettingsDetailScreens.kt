package com.example.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.LauncherIconOption
import com.example.data.model.SmartFailoverEngine
import com.example.data.model.SmartFailoverMode
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
import com.example.i18n.localizedDesc
import com.example.i18n.localizedLabel
import com.example.i18n.localizedName
import com.example.i18n.localizedSubtitle
import com.example.security.KeystoreCryptoManager
import com.example.util.GuestModeUiCopy
import com.example.ui.components.CountryFlag
import com.example.ui.components.CountryFlagUtils
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.GoatXrLogo
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.ContrastUtils
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.GoatAccent
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.InterfaceDensity
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.ThemeConfiguration
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import com.google.firebase.auth.FirebaseUser
import java.util.Date

@Composable
fun LanguageSubScreen(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.settingsLanguageTitle,
                    subtitle = strings.settingsLanguageSubtitle
                )
            }
        }
        items(AppLanguage.entries, key = { it.code }) { lang ->
            val isSelected = lang == selected
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("lang_option_${lang.code}"),
                highlightBorder = if (isSelected) CyanElectric else null,
                onClick = { onSelect(lang) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(lang.nativeName, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                        Text(
                            text = "${lang.englishName} (${lang.code})${if (lang.isRtl) " • RTL" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    if (isSelected) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = lang.nativeName, tint = EmeraldSafe)
                    }
                }
            }
        }
    }
}

@Composable
fun BackupSyncSubScreen(
    currentUser: FirebaseUser?,
    prefs: UserPreferencesSnapshot,
    backupHistory: List<BackupMetadataEntity>,
    isBusy: Boolean,
    onExportFile: () -> Unit,
    onImportFile: () -> Unit,
    onUploadCloud: () -> Unit,
    onRestoreCloud: () -> Unit,
    onSetAutoBackup: (Boolean) -> Unit,
    onSignInGoogle: () -> Unit
) {
    val strings = LocalGoatStrings.current
    var confirmCloudRestore by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.backupLocalTitle,
                    subtitle = strings.backupLocalSubtitle
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExportFile, modifier = Modifier.testTag("export_gxbackup_button")) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.backupExportBtn)
                    }
                    OutlinedButton(onClick = onImportFile, modifier = Modifier.testTag("import_gxbackup_button")) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.backupRestoreBtn)
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.backupCloudTitle,
                    subtitle = if (prefs.lastBackupEpochMs > 0L) {
                        "${DateFormat.format("yyyy-MM-dd HH:mm", Date(prefs.lastBackupEpochMs))}"
                    } else {
                        strings.backupNoCloudYet
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (currentUser == null) {
                    if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                        Text(
                            text = strings.backupSignInHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onSignInGoogle) {
                            Text(strings.settingsSignInGoogle)
                        }
                    } else {
                        StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = GuestModeUiCopy.cloudBackupDisabledNote(prefs.language),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.backupAutoSyncTitle, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = strings.backupAutoSyncSub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = prefs.autoBackupEnabled, onCheckedChange = onSetAutoBackup)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onUploadCloud, enabled = !isBusy) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.backupSyncNow)
                        }
                        OutlinedButton(onClick = { confirmCloudRestore = true }, enabled = !isBusy) {
                            Text(strings.backupRestoreCloud)
                        }
                    }
                }
            }
        }

        if (backupHistory.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.backupLogTitle, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    backupHistory.take(6).forEach { b ->
                        Text(
                            text = "${b.label} • ${b.profileCount} • AES-GCM",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (confirmCloudRestore) {
        AlertDialog(
            onDismissRequest = { confirmCloudRestore = false },
            title = { Text(strings.backupRestoreCloud) },
            text = { Text(strings.backupLocalSubtitle) },
            confirmButton = {
                Button(onClick = {
                    confirmCloudRestore = false
                    onRestoreCloud()
                }) { Text(strings.backupRestoreCloud) }
            },
            dismissButton = { TextButton(onClick = { confirmCloudRestore = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun AppearanceSubScreen(
    config: ThemeConfiguration,
    onUpdate: (ThemeConfiguration) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    val contrastRatio = remember(tokens.cardTint, tokens.cardContentColor) {
        ContrastUtils.contrastRatio(tokens.cardContentColor, tokens.cardTint)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Theme Mode (System / Dark / Light / Colored Cards)
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.settingsThemeModeTitle,
                    subtitle = "WCAG AA: ${String.format("%.1f", contrastRatio)}:1"
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ThemeMode.entries) { mode ->
                        val label = mode.localized(strings)
                        FilterChip(
                            selected = config.themeMode == mode,
                            onClick = {
                                onUpdate(
                                    config.copy(
                                        themeMode = mode,
                                        darkMode = when (mode) {
                                            ThemeMode.DARK -> true
                                            ThemeMode.LIGHT -> false
                                            else -> config.darkMode
                                        },
                                        cardColor = if (mode == ThemeMode.COLORED_CARDS && config.cardColor == GoatCardColor.DEFAULT) {
                                            GoatCardColor.CYAN
                                        } else config.cardColor
                                    )
                                )
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("theme_mode_${mode.id}")
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(strings.settingsCardColorTitle, style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GoatCardColor.entries) { colorOpt ->
                        val selected = config.cardColor == colorOpt
                        val previewBg = if (tokens.effectiveDark) colorOpt.darkFill else colorOpt.lightFill
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) CyanElectric else MaterialTheme.colorScheme.outline,
                                    shape = RoundedCornerShape(50)
                                )
                                .clickable {
                                    onUpdate(
                                        config.copy(
                                            cardColor = colorOpt,
                                            themeMode = if (colorOpt != GoatCardColor.DEFAULT) ThemeMode.COLORED_CARDS else config.themeMode
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("card_color_${colorOpt.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(previewBg)
                                    .border(1.dp, colorOpt.borderColor, CircleShape)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = colorOpt.localized(strings),
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.cardContentColor
                            )
                        }
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = strings.appearVisualEngineTitle, subtitle = strings.appearVisualEngineSub)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoatThemeStyle.entries.forEach { style ->
                        val active = config.themeStyle == style
                        GoatGlassCard(
                            onClick = { onUpdate(config.copy(themeStyle = style)) },
                            highlightBorder = if (active) CyanElectric else null
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(style.localizedName(strings), style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                                    Text(
                                        text = style.localizedSubtitle(strings),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.cardSecondaryContentColor
                                    )
                                }
                                if (active) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = strings.dnsActiveBadge, tint = EmeraldSafe)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.settingsThemeDark, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Switch(
                        checked = tokens.effectiveDark,
                        onCheckedChange = {
                            onUpdate(
                                config.copy(
                                    darkMode = it,
                                    themeMode = if (it) ThemeMode.DARK else ThemeMode.LIGHT
                                )
                            )
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.appearAnimationsLabel, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Switch(
                        checked = config.animationsEnabled,
                        onCheckedChange = { onUpdate(config.copy(animationsEnabled = it)) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(strings.appearAccentLabel, style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GoatAccent.entries) { acc ->
                        FilterChip(
                            selected = config.accent == acc,
                            onClick = { onUpdate(config.copy(accent = acc)) },
                            label = { Text(acc.localized(strings)) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = String.format(strings.appearBlurLabel, (config.blurIntensity * 100).toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.cardContentColor
                )
                Slider(
                    value = config.blurIntensity,
                    onValueChange = { onUpdate(config.copy(blurIntensity = it)) },
                    valueRange = 0.2f..1.0f
                )
                Spacer(Modifier.height(6.dp))
                Text(strings.appearDensityLabel, style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InterfaceDensity.entries.forEach { d ->
                        FilterChip(
                            selected = config.density == d,
                            onClick = { onUpdate(config.copy(density = d)) },
                            label = { Text(d.localized(strings)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppIconSubScreen(
    selected: LauncherIconOption,
    onSelect: (LauncherIconOption) -> Unit
) {
    val strings = LocalGoatStrings.current
    val iconPreviews = mapOf(
        LauncherIconOption.ORIGINAL to R.drawable.goatxr_launcher_fg_1797297112128,
        LauncherIconOption.MINIMAL to R.drawable.ic_launcher_minimal_fg,
        LauncherIconOption.NEON to R.drawable.ic_launcher_neon_fg,
        LauncherIconOption.DARK_PREMIUM to R.drawable.ic_launcher_dark_fg,
        LauncherIconOption.VIP_EDITION to R.drawable.ic_launcher_vip_fg
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.iconPickerTitle,
                    subtitle = strings.iconPickerSubtitle
                )
            }
        }
        items(LauncherIconOption.entries, key = { it.id }) { option ->
            val isSelected = selected == option
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("launcher_icon_${option.id}"),
                highlightBorder = if (isSelected) CyanElectric else null,
                onClick = { onSelect(option) }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(iconPreviews[option] ?: R.drawable.goatxr_launcher_fg_1797297112128),
                            contentDescription = option.localizedLabel(strings),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.localizedLabel(strings), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = option.localizedDesc(strings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSelected) {
                        StatusBadge(text = strings.dnsActiveBadge, color = EmeraldSafe)
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityPrivacySubScreen(
    telemetry: ConnectionTelemetry,
    dnsConfigs: List<DnsConfigurationEntity>,
    historyCount: Int,
    onClearHistory: () -> Unit,
    onClearFreeCache: () -> Unit,
    onDeleteAccount: () -> Unit,
    isSignedIn: Boolean,
    smartFailoverMode: SmartFailoverMode = SmartFailoverMode.OFF,
    smartFailoverMaxAttempts: Int = SmartFailoverEngine.DEFAULT_MAX_ATTEMPTS,
    onSetSmartFailoverMode: (SmartFailoverMode) -> Unit = {},
    onSetSmartFailoverMaxAttempts: (Int) -> Unit = {},
    checkIpAutoFetchEnabled: Boolean = true,
    onSetCheckIpAutoFetchEnabled: (Boolean) -> Unit = {},
    bootAutoStartEnabled: Boolean = false,
    onSetBootAutoStartEnabled: (Boolean) -> Unit = {},
    onClearWebProxySession: () -> Unit = {}
) {
    val strings = LocalGoatStrings.current
    val keystoreReady = remember { KeystoreCryptoManager.isHardwareBackedAvailable() }
    val activeDns = dnsConfigs.firstOrNull { it.active }
    val exitCountryLabel = if (CountryFlagUtils.isValidIsoCode(telemetry.countryCode) && telemetry.countryName.isNotBlank()) {
        "${telemetry.countryName} (${telemetry.countryCode.uppercase()})"
    } else {
        strings.valueUnknown
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldSafe)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.secTelemetryTitle, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CountryFlag(
                        countryCode = telemetry.countryCode,
                        size = 28.dp,
                        contentDescription = exitCountryLabel
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${strings.secExitCountryLabel}: $exitCountryLabel",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "• Keystore AES-256-GCM: ${if (keystoreReady) strings.dnsActiveBadge else strings.verifyUnavailable}\n" +
                        "• ${strings.detailNetworkStatus}: ${telemetry.state.localized(strings)}\n" +
                        "• ${strings.labelTunnelSecurity}: ${telemetry.encryptionSummary}\n" +
                        "• ${strings.detailSource}: ${telemetry.sourceType?.localized(strings) ?: strings.valueUnknown}\n" +
                        "• ${strings.labelDnsResolver}: ${activeDns?.name ?: strings.dnsSystemDefault} (${activeDns?.primaryDns ?: "1.1.1.1"})",
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(
                    text = "Başarısız bağlantıda otomatik sunucu değiştir",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Varsayılan kapalıdır (OFF). Etkinleştirildiğinde yerel doğrulama skoru yüksek, karantinada olmayan ve engelli ülke dışındaki en fazla $smartFailoverMaxAttempts farklı aday denenir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SmartFailoverMode.entries) { mode ->
                        FilterChip(
                            selected = smartFailoverMode == mode,
                            onClick = { onSetSmartFailoverMode(mode) },
                            label = { Text(mode.labelTr) },
                            modifier = Modifier.testTag("smart_failover_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = smartFailoverMode.descTr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (smartFailoverMode != SmartFailoverMode.OFF) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Maksimum farklı aday: $smartFailoverMaxAttempts",
                        style = MaterialTheme.typography.labelMedium
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(3, 5, 7, 10)) { count ->
                            FilterChip(
                                selected = smartFailoverMaxAttempts == count,
                                onClick = { onSetSmartFailoverMaxAttempts(count) },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("smart_failover_max_$count")
                            )
                        }
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(strings.secPrivacyTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.secPrivacyBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onClearHistory) {
                        Text(String.format(strings.secClearHistory, historyCount))
                    }
                    OutlinedButton(onClick = onClearFreeCache) {
                        Text(strings.secClearFreeCache)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onClearWebProxySession,
                    modifier = Modifier.testTag("settings_clear_web_proxy_btn")
                ) {
                    Text(if (strings.languageCode == "tr") "Web Proxy Oturumunu Temizle" else "Clear Web Proxy Session")
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (strings.languageCode == "tr") "Otomatik Check IP (VPN Öncesi)" else "Auto Check IP (Pre-VPN)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = if (strings.languageCode == "tr") "Yalnızca mevcut internet IP'sini göstermek için kullanılır; geçmişe yazılmaz." else "Only used to display current internet IP; never saved to history.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = checkIpAutoFetchEnabled,
                        onCheckedChange = onSetCheckIpAutoFetchEnabled,
                        modifier = Modifier.testTag("settings_check_ip_autofetch_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = if (strings.languageCode == "tr") "Açılışta Yeniden Bağlantı Hatırlatıcısı" else "Boot Reconnect Reminder",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = if (strings.languageCode == "tr") "Varsayılan kapalıdır. Android VPN iznini atlamaz; açılışta bildirim gösterir." else "OFF by default. Never bypasses VPN consent; posts a notification after boot.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = bootAutoStartEnabled,
                        onCheckedChange = onSetBootAutoStartEnabled,
                        modifier = Modifier.testTag("settings_boot_autostart_switch")
                    )
                }
                if (isSignedIn) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onDeleteAccount,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.accDeleteAccountBtn)
                    }
                }
            }
        }
    }
}

@Composable
fun AboutGoatXrSubScreen(
    onOpenOpenSource: () -> Unit = {},
    onReplayIntro: () -> Unit = {}
) {
    val strings = LocalGoatStrings.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp), contentPadding = 0.dp) {
                Image(
                    painter = painterResource(R.drawable.img_goatxr_banner_1797297112532),
                    contentDescription = strings.aboutTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                )
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoatXrLogo(size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(com.example.util.AppVersionInfo.PRODUCT_NAME, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = strings.setRouteAboutSub,
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanElectric
                            )
                            Text(
                                text = strings.secondarySlogan,
                                style = MaterialTheme.typography.labelSmall,
                                color = TurquoiseVivid
                            )
                        }
                        StatusBadge(
                            text = "v${com.example.BuildConfig.VERSION_NAME}",
                            color = EmeraldSafe
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = strings.aboutBody,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = if (strings.languageCode == "tr") "Uygulama Bilgileri" else "App Information",
                    subtitle = com.example.util.AppVersionInfo.technicalVersionLabel()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (strings.languageCode == "tr") {
                        "Ürün: ${com.example.util.AppVersionInfo.PRODUCT_NAME}\n" +
                            "Sürüm: ${com.example.util.AppVersionInfo.versionName}\n" +
                            "Sürüm Kodu: ${com.example.util.AppVersionInfo.versionCode}\n" +
                            "Paket ID: ${com.example.util.AppVersionInfo.applicationId}"
                    } else {
                        "Product: ${com.example.util.AppVersionInfo.PRODUCT_NAME}\n" +
                            "Version: ${com.example.util.AppVersionInfo.versionName}\n" +
                            "Version Code: ${com.example.util.AppVersionInfo.versionCode}\n" +
                            "Package ID: ${com.example.util.AppVersionInfo.applicationId}"
                    },
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.setRouteOpenSourceTitle,
                    subtitle = OpenSourceRegistry.REPOSITORY_URL
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(
                        text = strings.openSourceLicenseUndeclared,
                        color = AmberWarn
                    )
                    OutlinedButton(
                        onClick = onOpenOpenSource,
                        modifier = Modifier.testTag("about_open_source_button")
                    ) {
                        Text(strings.setRouteOpenSourceTitle)
                    }
                }
            }
        }
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("GoatXR Tanıtım", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Üç aşamalı ilk kurulum deneyimini yeniden izle",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onReplayIntro,
                        modifier = Modifier.testTag("about_replay_intro_button")
                    ) {
                        Text("Tanıtımı İzle")
                    }
                }
            }
        }
    }
}
