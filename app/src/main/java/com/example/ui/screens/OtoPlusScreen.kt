package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.UserPreferencesSnapshot
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.vpn.OtoPlusEngine

/**
 * GoatXR Melissa V32 — Oto Plus Automatic Proxy Management Screen.
 *
 * - OFF by default behind an explicit risk/behavior disclosure dialog.
 * - Bounded scan (candidate cap, timeout, retries, daily data budget, cooldown, low-battery pause).
 * - Strictly excludes legacy PPTP; free public sources are opt-in and OFF by default.
 * - Purchased/owned servers are prioritized first and never silently downgraded to free proxies.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OtoPlusScreen(
    prefs: UserPreferencesSnapshot,
    scanState: OtoPlusEngine.OtoPlusScanState,
    isTurkish: Boolean,
    onAcceptDisclosureAndEnable: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetAutoScanOnStart: (Boolean) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetScanWifi: (Boolean) -> Unit,
    onSetScanMobile: (Boolean) -> Unit,
    onSetScanRoaming: (Boolean) -> Unit,
    onSetPrioritizePurchased: (Boolean) -> Unit,
    onSetAllowFreeSources: (Boolean) -> Unit,
    onSetMaxCandidates: (Int) -> Unit,
    onSetTimeoutMs: (Int) -> Unit,
    onSetMaxRetries: (Int) -> Unit,
    onSetDailyBudgetMb: (Int) -> Unit,
    onSetCooldownMinutes: (Int) -> Unit,
    onSetPauseOnLowBattery: (Boolean) -> Unit,
    onStartScan: () -> Unit,
    onPauseScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectCandidate: (String) -> Unit
) {
    val tokens = LocalGoatTokens.current
    var showDisclosure by remember { mutableStateOf(false) }
    val isActive = prefs.otoPlusEnabled && prefs.otoPlusDisclosureAccepted
    val isScanning = scanState.runState == OtoPlusEngine.OtoPlusRunState.SCANNING

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("oto_plus_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Hero Enable Card
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = if (isActive) CyanElectric else AmberWarn.copy(alpha = 0.45f)
            ) {
                SectionHeader(
                    title = "Oto Plus",
                    subtitle = if (isTurkish) {
                        "Sınırlı, açıklanabilir otomatik proxy tarama ve sıralama"
                    } else {
                        "Bounded, explainable automatic proxy scanning & ranking"
                    },
                    trailing = {
                        Icon(
                            Icons.Rounded.AutoMode,
                            contentDescription = "Oto Plus",
                            tint = if (isActive) CyanElectric else AmberWarn
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isTurkish) "Oto Plus Etkin" else "Oto Plus Enabled",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isTurkish) {
                                "Varsayılan olarak kapalıdır. PPTP dışlanır; şifreler günlüğe yazılmaz."
                            } else {
                                "OFF by default. PPTP excluded; credentials are never logged."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    Switch(
                        checked = isActive,
                        onCheckedChange = { want ->
                            if (want && !prefs.otoPlusDisclosureAccepted) {
                                showDisclosure = true
                            } else {
                                onSetEnabled(want)
                            }
                        },
                        modifier = Modifier.testTag("oto_plus_enable_switch")
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadge(
                        text = if (isTurkish) scanState.runState.labelTr else scanState.runState.labelEn,
                        color = when (scanState.runState) {
                            OtoPlusEngine.OtoPlusRunState.SCANNING -> CyanElectric
                            OtoPlusEngine.OtoPlusRunState.COMPLETED -> EmeraldSafe
                            OtoPlusEngine.OtoPlusRunState.BLOCKED -> CrimsonAlert
                            OtoPlusEngine.OtoPlusRunState.PAUSED -> AmberWarn
                            else -> tokens.cardSecondaryContentColor
                        }
                    )
                    if (!prefs.otoPlusAllowFreeSources) {
                        StatusBadge(
                            text = if (isTurkish) "Yalnızca Özel/İçe Aktarılan" else "Owned/Imported Only",
                            color = EmeraldSafe
                        )
                    }
                }
                if (scanState.blockedReason.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = scanState.blockedReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarn
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!prefs.otoPlusDisclosureAccepted) showDisclosure = true
                            else onStartScan()
                        },
                        enabled = !isScanning,
                        modifier = Modifier.weight(1f).testTag("oto_plus_start_btn")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTurkish) "Tara" else "Scan")
                    }
                    OutlinedButton(
                        onClick = onPauseScan,
                        enabled = isScanning,
                        modifier = Modifier.testTag("oto_plus_pause_btn")
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTurkish) "Duraklat" else "Pause")
                    }
                    OutlinedButton(
                        onClick = onStopScan,
                        enabled = isScanning || scanState.runState == OtoPlusEngine.OtoPlusRunState.PAUSED,
                        modifier = Modifier.testTag("oto_plus_stop_btn")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTurkish) "Durdur" else "Stop")
                    }
                }
            }
        }

        // Progress Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                val fraction = if (scanState.totalCandidates > 0) {
                    (scanState.testedCount.toFloat() / scanState.totalCandidates.toFloat()).coerceIn(0f, 1f)
                } else 0f
                SectionHeader(
                    title = if (isTurkish) "Tarama İlerlemesi" else "Scan Progress",
                    subtitle = scanState.currentCandidateLabel.ifBlank {
                        if (isTurkish) "Henüz aktif tarama yok" else "No active scan"
                    }
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = CyanElectric
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "${if (isTurkish) "Test Edilen" else "Tested"}: ${scanState.testedCount}/${scanState.totalCandidates}",
                        style = MonoMetricStyle,
                        color = tokens.cardContentColor
                    )
                    Text(
                        "${if (isTurkish) "Kalan" else "Remaining"}: ${scanState.remainingCount}",
                        style = MonoMetricStyle,
                        color = tokens.cardSecondaryContentColor
                    )
                    Text(
                        "${if (isTurkish) "Süre" else "Elapsed"}: ${scanState.elapsedMs / 1000L}s",
                        style = MonoMetricStyle,
                        color = TurquoiseVivid
                    )
                    Text(
                        "${if (isTurkish) "Bütçe" else "Est."}: ${scanState.estimatedBytesUsed / 1024L} KB",
                        style = MonoMetricStyle,
                        color = AmberWarn
                    )
                }
            }
        }

        // Ranked Results
        if (scanState.rankedResults.isNotEmpty()) {
            item {
                androidx.compose.foundation.layout.Box(modifier = Modifier.widthIn(max = 640.dp)) {
                    SectionHeader(
                        title = if (isTurkish) "Sıralanmış Adaylar" else "Ranked Candidates",
                        subtitle = if (isTurkish) {
                            "Açıklanabilir 0–100 puanlama (gecikme, protokol, UDP, TLS, kaynak, çıkış doğrulama)"
                        } else {
                            "Explainable 0–100 scoring (latency, protocol, UDP, TLS, tier, exit check)"
                        }
                    )
                }
            }
            items(scanState.rankedResults, key = { it.profileId }) { item ->
                val isBest = item.profileId == scanState.bestCandidateId
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = if (isBest) EmeraldSafe.copy(alpha = 0.7f) else tokens.cardBorder
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.protocol} • ${item.maskedEndpoint} • ${item.countryIso2.ifBlank { "—" }}",
                                style = MonoMetricStyle,
                                color = tokens.cardSecondaryContentColor
                            )
                        }
                        StatusBadge(
                            text = "${item.score.total}/100",
                            color = if (item.reachable && item.score.total >= 60) EmeraldSafe
                            else if (item.reachable) AmberWarn else CrimsonAlert
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        StatusBadge(
                            text = if (isTurkish) item.sourceTier.labelTr else item.sourceTier.labelEn,
                            color = if (item.sourceTier == OtoPlusEngine.CandidateSourceTier.PURCHASED_OR_OWNED) EmeraldSafe else CyanElectric
                        )
                        StatusBadge(
                            text = item.latencyMs?.let { "${it} ms" } ?: "—",
                            color = TurquoiseVivid
                        )
                        if (item.exitIpVerified) {
                            StatusBadge(text = if (isTurkish) "Çıkış IP Doğrulandı" else "Exit Verified", color = EmeraldSafe)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isTurkish) {
                            "Gecikme: ${item.score.latencyPoints} • Protokol: ${item.score.protocolPoints} • UDP: ${item.score.udpPoints} • TLS: ${item.score.tlsPoints} • Güven: ${item.score.reliabilityPoints} • Kaynak: ${item.score.sourcePriorityPoints} • IP: ${item.score.exitVerifiedPoints}"
                        } else {
                            "Latency: ${item.score.latencyPoints} • Proto: ${item.score.protocolPoints} • UDP: ${item.score.udpPoints} • TLS: ${item.score.tlsPoints} • Rel: ${item.score.reliabilityPoints} • Tier: ${item.score.sourcePriorityPoints} • IP: ${item.score.exitVerifiedPoints}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    if (item.reachable) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { onConnectCandidate(item.profileId) }) {
                            Text(if (isTurkish) "Bu Sunucuya Bağlan" else "Connect This Server")
                        }
                    }
                }
            }
        }

        // Controls Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = if (isTurkish) "Güvenlik ve Pil Sınırları" else "Safety & Battery Limits",
                    subtitle = if (isTurkish) "Ağ türü, kaynak önceliği ve veri bütçesi" else "Network rules, source priority & data budget"
                )
                Spacer(Modifier.height(8.dp))
                OtoToggleRow(
                    title = if (isTurkish) "Satın Alınan / Özel Önceliği" else "Prioritize Purchased / Owned",
                    subtitle = if (isTurkish) "Kendi sunucularınız her zaman önce taranır; ücretsizlere sessizce geçilmez." else "Your owned servers scan first; never silently downgraded to free.",
                    checked = prefs.otoPlusPrioritizePurchased,
                    onCheckedChange = onSetPrioritizePurchased
                )
                OtoToggleRow(
                    title = if (isTurkish) "Ücretsiz Açık Kaynaklara İzin Ver" else "Allow Free Public Sources",
                    subtitle = if (isTurkish) "Varsayılan kapalıdır. Açıldığında halka açık proxyler de havuza dahil edilir." else "OFF by default. When enabled, public proxy sources are included.",
                    checked = prefs.otoPlusAllowFreeSources,
                    onCheckedChange = onSetAllowFreeSources
                )
                OtoToggleRow(
                    title = if (isTurkish) "Wi-Fi Üzerinde Tara" else "Scan on Wi-Fi",
                    subtitle = if (isTurkish) "Kablosuz ağlarda taramaya izin ver" else "Allow scanning while on Wi-Fi",
                    checked = prefs.otoPlusScanWifi,
                    onCheckedChange = onSetScanWifi
                )
                OtoToggleRow(
                    title = if (isTurkish) "Mobil Veride Tara" else "Scan on Mobile Data",
                    subtitle = if (isTurkish) "Varsayılan kapalı (veri tasarrufu)" else "OFF by default to save cellular data",
                    checked = prefs.otoPlusScanMobile,
                    onCheckedChange = onSetScanMobile
                )
                OtoToggleRow(
                    title = if (isTurkish) "Dolaşımda (Roaming) Tara" else "Scan on Roaming",
                    subtitle = if (isTurkish) "Varsayılan kapalı" else "OFF by default",
                    checked = prefs.otoPlusScanRoaming,
                    onCheckedChange = onSetScanRoaming
                )
                OtoToggleRow(
                    title = if (isTurkish) "Düşük Pilde Duraklat" else "Pause on Low Battery",
                    subtitle = if (isTurkish) "Pil ≤ %20 veya güç tasarrufunda taramayı durdur" else "Stop scanning at ≤20% battery or power-saver",
                    checked = prefs.otoPlusPauseOnLowBattery,
                    onCheckedChange = onSetPauseOnLowBattery
                )
                OtoToggleRow(
                    title = if (isTurkish) "Uygulama Açılışında Tara" else "Auto-Scan on Start",
                    subtitle = if (isTurkish) "Varsayılan kapalı" else "OFF by default",
                    checked = prefs.otoPlusAutoScanOnStart,
                    onCheckedChange = onSetAutoScanOnStart
                )
                OtoToggleRow(
                    title = if (isTurkish) "Otomatik Yeniden Bağlan" else "Auto-Reconnect",
                    subtitle = if (isTurkish) "Doğrulanan en iyi aday koparsa yeniden dene" else "Retry verified best candidate after drop",
                    checked = prefs.otoPlusAutoReconnect,
                    onCheckedChange = onSetAutoReconnect
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (isTurkish) "Maks. Aday Sayısı: ${prefs.otoPlusMaxCandidates}" else "Max Candidates: ${prefs.otoPlusMaxCandidates}",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 15, 25, 40).forEach { cap ->
                        FilterChip(
                            selected = prefs.otoPlusMaxCandidates == cap,
                            onClick = { onSetMaxCandidates(cap) },
                            label = { Text("$cap") }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isTurkish) "Günlük Veri Bütçesi: ${prefs.otoPlusDailyDataBudgetMb} MB" else "Daily Data Budget: ${prefs.otoPlusDailyDataBudgetMb} MB",
                    style = MaterialTheme.typography.labelMedium
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 25, 50).forEach { mb ->
                        FilterChip(
                            selected = prefs.otoPlusDailyDataBudgetMb == mb,
                            onClick = { onSetDailyBudgetMb(mb) },
                            label = { Text("$mb MB") }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (isTurkish) "Bekleme Süresi: ${prefs.otoPlusCooldownMinutes} dk • Zaman Aşımı: ${prefs.otoPlusCandidateTimeoutMs} ms • Tekrar: ${prefs.otoPlusMaxRetries}"
                    else "Cooldown: ${prefs.otoPlusCooldownMinutes}m • Timeout: ${prefs.otoPlusCandidateTimeoutMs}ms • Retries: ${prefs.otoPlusMaxRetries}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.cardSecondaryContentColor
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 15, 30).forEach { min ->
                        FilterChip(
                            selected = prefs.otoPlusCooldownMinutes == min,
                            onClick = { onSetCooldownMinutes(min) },
                            label = { Text("${min}m") }
                        )
                    }
                    listOf(3000, 4500, 8000).forEach { ms ->
                        FilterChip(
                            selected = prefs.otoPlusCandidateTimeoutMs == ms,
                            onClick = { onSetTimeoutMs(ms) },
                            label = { Text("${ms / 1000.0}s") }
                        )
                    }
                    listOf(0, 1, 2).forEach { r ->
                        FilterChip(
                            selected = prefs.otoPlusMaxRetries == r,
                            onClick = { onSetMaxRetries(r) },
                            label = { Text("x$r") }
                        )
                    }
                }
            }
        }
    }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberWarn) },
            title = { Text(if (isTurkish) "Oto Plus Bilgilendirmesi" else "Oto Plus Disclosure") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isTurkish) {
                            "Oto Plus, seçtiğiniz sınırlar içinde kayıtlı proxy sunucularını yoklayıp puanlar. " +
                                "Kullanıcı adları, parolalar ve anahtarlar hiçbir zaman günlüğe yazılmaz. " +
                                "PPTP güvenlik nedeniyle her zaman dışlanır. Ücretsiz halka açık kaynaklar varsayılan olarak kapalıdır " +
                                "ve yalnızca siz açarsanız taranır. Üçüncü taraf ücretsiz proxyler trafiğinizi görebilir; hassas işlemler için önerilmez."
                        } else {
                            "Oto Plus probes and ranks saved proxy servers within strict user-defined limits. " +
                                "Usernames, passwords, and tokens are never logged. Legacy PPTP is always excluded. " +
                                "Free public proxy sources are OFF by default and only scanned when explicitly enabled. " +
                                "Third-party free proxies can observe traffic and are not recommended for sensitive activity."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisclosure = false
                        onAcceptDisclosureAndEnable()
                    },
                    modifier = Modifier.testTag("oto_plus_accept_disclosure_btn")
                ) {
                    Text(if (isTurkish) "Anladım ve Etkinleştir" else "Understand & Enable")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosure = false }) {
                    Text(if (isTurkish) "Vazgeç" else "Cancel")
                }
            }
        )
    }
}

@Composable
private fun OtoToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = LocalGoatTokens.current.cardSecondaryContentColor
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
