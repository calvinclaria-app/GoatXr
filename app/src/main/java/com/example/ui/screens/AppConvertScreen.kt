package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.data.local.SelectedApplicationEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.model.AppCategoryGroup
import com.example.data.model.AppRoutingMode
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.localized
import com.example.i18n.localizedDesc
import com.example.i18n.localizedLabel
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.util.DevicePackageHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppConvertScreen(
    prefs: UserPreferencesSnapshot,
    selectedApps: List<SelectedApplicationEntity>,
    onRefreshApps: () -> Unit,
    onToggleApp: (SelectedApplicationEntity) -> Unit,
    onSetRoutingMode: (AppRoutingMode) -> Unit,
    onSetExperimentalModeEnabled: (Boolean) -> Unit,
    onAcceptDisclosureAndEnable: () -> Unit,
    onUseStandardProxyInstead: () -> Unit,
    onAddManualPackage: (String) -> Unit = {},
    onSetFloatingBubbleEnabled: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val isTr = prefs.language == AppLanguage.TR
    var query by remember { mutableStateOf("") }
    var manualPackage by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<AppCategoryGroup?>(null) }
    var showDisclosureDialog by remember { mutableStateOf(false) }

    val isEffectivelyEnabled = prefs.experimentalModeEnabled && prefs.experimentalDisclosureAccepted

    LaunchedEffect(Unit) {
        if (selectedApps.isEmpty()) {
            onRefreshApps()
        }
    }

    val filteredApps = remember(selectedApps, query, selectedCategory) {
        selectedApps.filter { app ->
            val matchesQ = query.isBlank() ||
                app.appLabel.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val matchesCat = selectedCategory == null || app.category == selectedCategory?.name
            matchesQ && matchesCat
        }
    }
    val selectedCount = remember(selectedApps) { selectedApps.count { it.selected } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("app_convert_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = if (isEffectivelyEnabled) CyanElectric else AmberWarn.copy(alpha = 0.45f)
            ) {
                SectionHeader(
                    title = "App-only Tunnel",
                    subtitle = if (isTr) {
                        "Yalnızca seçili uygulamaları GoatXR Melissa tünelinden yönlendirin"
                    } else {
                        "Route only selected apps through the GoatXR Melissa tunnel"
                    },
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.Science,
                            contentDescription = "App-only Tunnel",
                            tint = if (isEffectivelyEnabled) CyanElectric else AmberWarn
                        )
                    }
                )
                Spacer(Modifier.height(6.dp))
                StatusBadge(
                    text = if (isEffectivelyEnabled && prefs.experimentalAppRoutingMode == AppRoutingMode.INCLUDE_SELECTED) {
                        if (isTr) "Diğer uygulamalar normal ağı kullanır" else "Other apps use normal network"
                    } else if (isEffectivelyEnabled) {
                        if (isTr) "Seçilenler dışındaki uygulamalar tünelde" else "Apps except selected use tunnel"
                    } else {
                        if (isTr) "Cihaz Geneli / Standart Mod" else "Device-Wide / Standard Mode"
                    },
                    color = if (isEffectivelyEnabled) CyanElectric else AmberWarn
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.v81.expModeEnabledLabel, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = strings.v81.expModeEnabledSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEffectivelyEnabled,
                        onCheckedChange = { wantEnabled ->
                            if (wantEnabled && !prefs.experimentalDisclosureAccepted) {
                                showDisclosureDialog = true
                            } else {
                                onSetExperimentalModeEnabled(wantEnabled)
                            }
                        },
                        modifier = Modifier.testTag("app_convert_enable_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadge(
                        text = if (isEffectivelyEnabled) "EXPERIMENTAL ROUTING ACTIVE" else "STANDARD PROXY MODE",
                        color = if (isEffectivelyEnabled) EmeraldSafe else AmberWarn
                    )
                    if (prefs.experimentalDisclosureAccepted) {
                        StatusBadge(text = "DISCLOSURE ACCEPTED", color = CyanElectric)
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDisclosureDialog = true },
                        modifier = Modifier.testTag("app_convert_view_disclosure_btn")
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.v81.expViewDisclosureBtn)
                    }
                    if (isEffectivelyEnabled) {
                        OutlinedButton(onClick = onUseStandardProxyInstead) {
                            Text(strings.v81.expBtnUseStandard)
                        }
                    }
                }
            }
        }

        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Text(
                    text = strings.v81.expNoApkPatchNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.v81.expBatteryLatencyNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = AmberWarn
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isTr) "İsteğe Bağlı Durum Balonu (Varsayılan Kapalı)" else "Optional Status Bubble (OFF by default)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = if (isTr) {
                                "Tünel çalışması için ekran üstü izin gerekmez. Uygulama enjeksiyonu yapılmaz."
                            } else {
                                "Overlay permission is NOT required for tunneling. Zero app injection."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.floatingBubbleEnabled,
                        onCheckedChange = onSetFloatingBubbleEnabled,
                        modifier = Modifier.testTag("app_only_bubble_switch")
                    )
                }
            }
        }

        // Manual package entry (zero QUERY_ALL_PACKAGES requirement)
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(
                    text = if (isTr) "Paket Adı ile Ekle (İsteğe Bağlı)" else "Add by Package Name (Optional)",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isTr) {
                        "Geniş QUERY_ALL_PACKAGES izni kullanılmaz; paket PackageManager ile doğrulanır."
                    } else {
                        "Does not use QUERY_ALL_PACKAGES; package is validated via PackageManager."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualPackage,
                        onValueChange = {
                            manualPackage = it
                            manualError = null
                        },
                        modifier = Modifier.weight(1f).testTag("app_only_manual_pkg_input"),
                        label = { Text("com.example.app") },
                        singleLine = true,
                        isError = manualError != null
                    )
                    Button(
                        onClick = {
                            val clean = manualPackage.trim()
                            val validFormat = clean.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$"))
                            if (!validFormat) {
                                manualError = if (isTr) "Geçersiz paket adı." else "Invalid package name."
                            } else {
                                onAddManualPackage(clean)
                                manualPackage = ""
                                manualError = null
                            }
                        },
                        modifier = Modifier.testTag("app_only_manual_pkg_add_btn")
                    ) {
                        Text(if (isTr) "Ekle" else "Add")
                    }
                }
                manualError?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.v81.expRoutingModeLabel,
                    subtitle = prefs.experimentalAppRoutingMode.localizedDesc(strings),
                    trailing = {
                        IconButton(onClick = onRefreshApps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = strings.refresh)
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppRoutingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.experimentalAppRoutingMode == mode,
                            onClick = { onSetRoutingMode(mode) },
                            label = { Text(mode.localizedLabel(strings)) },
                            modifier = Modifier.testTag("app_convert_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = String.format(strings.v81.expSelectedAppsCountFormat, selectedCount),
                    style = MonoMetricStyle,
                    color = CyanElectric
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(strings.appFilterSearchHint) },
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text("${strings.locFilterAll} (${selectedApps.size})") }
                        )
                    }
                    items(AppCategoryGroup.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.localized(strings)) }
                        )
                    }
                }
            }
        }

        items(filteredApps, key = { it.packageName }) { item ->
            val iconDrawable = remember(item.packageName) { DevicePackageHelper.loadAppIcon(context, item.packageName) }
            val bitmap = remember(iconDrawable) { iconDrawable?.toBitmap(72, 72)?.asImageBitmap() }
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                onClick = { onToggleApp(item) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = item.appLabel,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.appLabel, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = item.packageName,
                            style = MonoMetricStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        StatusBadge(
                            text = item.compatibilityStatus,
                            color = if (item.compatibilityStatus == "SCOPED_HTTP_PROXY") CyanElectric else AmberWarn
                        )
                    }
                    Checkbox(
                        checked = item.selected,
                        onCheckedChange = { onToggleApp(item) }
                    )
                }
            }
        }
    }

    if (showDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            title = { Text(strings.v81.expDisclosureTitle) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.v81.expDisclosureExactText,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (prefs.language != AppLanguage.EN) {
                        Text(
                            text = strings.v81.expDisclosureLocalizedSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWarn
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclosureDialog = false
                        onAcceptDisclosureAndEnable()
                    },
                    modifier = Modifier.testTag("app_convert_accept_btn")
                ) {
                    Text(strings.v81.expBtnIUnderstand)
                }
            },
            dismissButton = {
                Column(horizontalAlignment = Alignment.End) {
                    OutlinedButton(
                        onClick = {
                            showDisclosureDialog = false
                            onUseStandardProxyInstead()
                        },
                        modifier = Modifier.testTag("app_convert_standard_btn")
                    ) {
                        Text(strings.v81.expBtnUseStandard)
                    }
                    TextButton(
                        onClick = { showDisclosureDialog = false },
                        modifier = Modifier.testTag("app_convert_cancel_btn")
                    ) {
                        Text(strings.v81.expBtnCancel)
                    }
                }
            }
        )
    }
}
