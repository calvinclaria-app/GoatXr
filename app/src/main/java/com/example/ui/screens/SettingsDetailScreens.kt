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
import com.example.R
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.LauncherIconOption
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.security.KeystoreCryptoManager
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
                    title = "Local & Google Drive Encrypted File (.gxbackup)",
                    subtitle = "Export/Restore AES-256-GCM encrypted archives via Android Storage Access Framework (includes Google Drive when installed)"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExportFile, modifier = Modifier.testTag("export_gxbackup_button")) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export .gxbackup")
                    }
                    OutlinedButton(onClick = onImportFile, modifier = Modifier.testTag("import_gxbackup_button")) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restore File")
                    }
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Encrypted Firestore Cloud Sync",
                    subtitle = if (prefs.lastBackupEpochMs > 0L) {
                        "Last backup: ${DateFormat.format("yyyy-MM-dd HH:mm", Date(prefs.lastBackupEpochMs))}"
                    } else {
                        "No cloud backup uploaded yet"
                    }
                )
                Spacer(Modifier.height(8.dp))
                if (currentUser == null) {
                    Text(
                        text = "Sign in with Google to enable encrypted per-user Firestore backup across devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onSignInGoogle) {
                        Text("Sign in with Google")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Periodic Background Sync (WorkManager)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Syncs encrypted settings metadata daily on unmetered/connected network",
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
                            Text("Sync Now")
                        }
                        OutlinedButton(onClick = { confirmCloudRestore = true }, enabled = !isBusy) {
                            Text("Restore from Cloud")
                        }
                    }
                }
            }
        }

        if (backupHistory.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text("Backup Activity Log", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    backupHistory.take(6).forEach { b ->
                        Text(
                            text = "${b.label} • ${b.profileCount} items • Encrypted AES-GCM",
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
            title = { Text("Restore Encrypted Cloud Backup?") },
            text = { Text("This merges backed-up profiles, MTProto endpoints, and custom DNS rules into your local GoatXr library.") },
            confirmButton = {
                Button(onClick = {
                    confirmCloudRestore = false
                    onRestoreCloud()
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmCloudRestore = false }) { Text("Cancel") } }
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
                    subtitle = "WCAG AA Contrast: ${String.format("%.1f", contrastRatio)}:1"
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ThemeMode.entries) { mode ->
                        val label = when (mode) {
                            ThemeMode.SYSTEM -> strings.settingsThemeSystem
                            ThemeMode.DARK -> strings.settingsThemeDark
                            ThemeMode.LIGHT -> strings.settingsThemeLight
                            ThemeMode.COLORED_CARDS -> strings.settingsThemeColored
                        }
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
                                text = colorOpt.label,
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
                SectionHeader(title = "Visual Theme Engine", subtitle = "5 selectable interfaces rendered live")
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
                                    Text(style.displayName, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                                    Text(
                                        text = style.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = tokens.cardSecondaryContentColor
                                    )
                                }
                                if (active) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Active theme", tint = EmeraldSafe)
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
                    Text("Smooth Pulse & Glass Animations", style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Switch(
                        checked = config.animationsEnabled,
                        onCheckedChange = { onUpdate(config.copy(animationsEnabled = it)) }
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("Accent Color", style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GoatAccent.entries) { acc ->
                        FilterChip(
                            selected = config.accent == acc,
                            onClick = { onUpdate(config.copy(accent = acc)) },
                            label = { Text(acc.label) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Glass Blur Intensity (${(config.blurIntensity * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Slider(
                    value = config.blurIntensity,
                    onValueChange = { onUpdate(config.copy(blurIntensity = it)) },
                    valueRange = 0.2f..1.0f
                )
                Spacer(Modifier.height(6.dp))
                Text("Interface Density", style = MaterialTheme.typography.labelLarge, color = tokens.cardContentColor)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    InterfaceDensity.entries.forEach { d ->
                        FilterChip(
                            selected = config.density == d,
                            onClick = { onUpdate(config.copy(density = d)) },
                            label = { Text(d.label) }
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
                    title = "Selectable Android Launcher Icons",
                    subtitle = "Switches active Android launcher activity-alias without losing saved data"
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
                            contentDescription = option.label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.label, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = option.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSelected) {
                        StatusBadge(text = "ACTIVE", color = EmeraldSafe)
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
    isSignedIn: Boolean
) {
    val keystoreReady = remember { KeystoreCryptoManager.isHardwareBackedAvailable() }
    val activeDns = dnsConfigs.firstOrNull { it.active }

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
                    Text("Live Security Telemetry", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "• Keystore AES-256-GCM Master Key: ${if (keystoreReady) "Active" else "Unavailable"}\n" +
                        "• Tunnel State: ${telemetry.state.label}\n" +
                        "• Transport Encryption: ${telemetry.encryptionSummary}\n" +
                        "• Server Origin: ${telemetry.sourceType?.label ?: "None"}\n" +
                        "• Active DNS: ${activeDns?.name ?: "Default"} (${activeDns?.primaryDns ?: "1.1.1.1"})",
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Transparent Privacy Summary", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "GoatXr never logs or uploads browsing payloads, never injects ads or tracking SDKs, and strips all private credentials before publishing any Community profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onClearHistory) {
                        Text("Clear History ($historyCount)")
                    }
                    OutlinedButton(onClick = onClearFreeCache) {
                        Text("Clear Free Proxy Cache")
                    }
                }
                if (isSignedIn) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onDeleteAccount,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete Cloud Account")
                    }
                }
            }
        }
    }
}

@Composable
fun AboutGoatXrSubScreen() {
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
                    contentDescription = "GoatXr Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                )
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GoatXrLogo(size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("GoatXr VPN & Proxy", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Your Network. Your Rules. Bağlan. Özgürleş. Kontrol sende.",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanElectric
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Built on radical honesty: zero ads, zero forced subscriptions for basic connectivity, zero fabricated servers, and crystal-clear distinction between verified tunnels, proxy relays, Telegram MTProto handoffs, and config-ready VPN cores.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
