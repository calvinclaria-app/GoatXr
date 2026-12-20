package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.LatencyColorThresholds
import com.example.diagnostics.AdvancedPingLab
import com.example.diagnostics.PingMeasurementEvent
import com.example.diagnostics.PingTargetConfig
import com.example.diagnostics.PingTestMethod
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedPingLabScreen(
    onShowMessage: (String) -> Unit
) {
    val tokens = LocalGoatTokens.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var ipInput by remember { mutableStateOf("1.1.1.1") }
    var webInput by remember { mutableStateOf("") }
    var portInput by remember { mutableStateOf("443") }
    var selectedMethod by remember { mutableStateOf(PingTestMethod.TCP_CONNECT) }
    var intervalSec by remember { mutableIntStateOf(2) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val events = remember { mutableStateListOf<PingMeasurementEvent>() }
    var monitorJob by remember { mutableStateOf<Job?>(null) }
    val isMonitoring = monitorJob?.isActive == true
    val thresholds = remember { LatencyColorThresholds(greenMaxMs = 80, amberMaxMs = 150) }
    val stats = remember(events.size) { AdvancedPingLab.computeStats(events) }

    fun stopMonitoring() {
        monitorJob?.cancel()
        monitorJob = null
    }

    DisposableEffect(Unit) {
        onDispose { stopMonitoring() }
    }

    fun buildTarget(): PingTargetConfig? {
        val port = portInput.trim().toIntOrNull() ?: -1
        val cfg = PingTargetConfig(ipAddress = ipInput.trim(), webAddress = webInput.trim(), port = port)
        val v = AdvancedPingLab.validateTarget(cfg)
        validationError = if (v.valid) null else v.errorTr
        return if (v.valid) cfg else null
    }

    fun startSingleProbe() {
        val target = buildTarget() ?: return
        scope.launch {
            val ev = AdvancedPingLab.runProbe(target, selectedMethod)
            events.add(ev)
            if (events.size > AdvancedPingLab.MAX_HISTORY_EVENTS) events.removeAt(0)
        }
    }

    fun startContinuous() {
        val target = buildTarget() ?: return
        stopMonitoring()
        monitorJob = scope.launch {
            while (isActive) {
                val ev = AdvancedPingLab.runProbe(target, selectedMethod)
                events.add(ev)
                if (events.size > AdvancedPingLab.MAX_HISTORY_EVENTS) events.removeAt(0)
                delay(intervalSec.coerceAtLeast(1) * 1000L)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("advanced_ping_lab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = "Gelişmiş Ping Laboratuvarı",
                    subtitle = "Gerçek TCP, HTTP/HTTPS, ICMP ve SOCKS ölçümleri (ProxMint API taranmaz).",
                    trailing = {
                        StatusBadge(
                            text = if (isMonitoring) "Aktif (${intervalSec} sn)" else "Hazır",
                            color = if (isMonitoring) EmeraldSafe else CyanElectric
                        )
                    }
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ipInput,
                    onValueChange = { ipInput = it; validationError = null },
                    label = { Text("IP ADRES (IPv4 / IPv6)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ping_ip_input")
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = webInput,
                    onValueChange = { webInput = it; validationError = null },
                    label = { Text("WEB ADRES (alan adı)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ping_web_input")
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { portInput = it.filter(Char::isDigit).take(5); validationError = null },
                    label = { Text("PORT (1–65535)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ping_port_input")
                )
                if (validationError != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(validationError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
                }

                Spacer(Modifier.height(10.dp))
                Text("Test Yöntemi", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PingTestMethod.entries.forEach { method ->
                        FilterChip(
                            selected = selectedMethod == method,
                            onClick = { selectedMethod = method },
                            label = { Text(method.label) }
                        )
                    }
                }
                Text(selectedMethod.descTr, style = MaterialTheme.typography.labelSmall, color = tokens.cardSecondaryContentColor)

                Spacer(Modifier.height(8.dp))
                Text("Aralık (Saniye)", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AdvancedPingLab.AVAILABLE_INTERVALS_SEC.forEach { sec ->
                        FilterChip(
                            selected = intervalSec == sec,
                            onClick = { intervalSec = sec },
                            label = { Text("${sec}s") }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { startSingleProbe() },
                        enabled = !isMonitoring,
                        modifier = Modifier.testTag("ping_single_button")
                    ) { Text("Tek Test") }
                    if (!isMonitoring) {
                        Button(
                            onClick = { startContinuous() },
                            modifier = Modifier.testTag("ping_start_monitor_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sürekli İzle")
                        }
                    } else {
                        Button(
                            onClick = { stopMonitoring() },
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                            modifier = Modifier.testTag("ping_stop_monitor_button")
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("İzlemeyi Durdur")
                        }
                    }
                    OutlinedButton(onClick = { events.clear() }) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Temizle")
                    }
                }
            }
        }

        // Performance Chart + Stats
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Canlı Gecikme Grafiği", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (events.isEmpty()) {
                        Text("Gerçek ölçüm bekleniyor...", style = MaterialTheme.typography.bodySmall, color = tokens.cardSecondaryContentColor)
                    } else {
                        PingLabChart(events = events.takeLast(40), thresholds = thresholds, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PingMetric("Toplam", "${stats.totalTests}", tokens.cardContentColor)
                    PingMetric("Başarı", "%${stats.successPct}", EmeraldSafe)
                    PingMetric("Kayıp", "%${stats.packetLossPct}", if (stats.packetLossPct > 0) CrimsonAlert else CyanElectric)
                    PingMetric("Ort", stats.averageMs?.let { "$it ms" } ?: "—", CyanElectric)
                    PingMetric("Min", stats.minMs?.let { "$it ms" } ?: "—", EmeraldSafe)
                    PingMetric("Maks", stats.maxMs?.let { "$it ms" } ?: "—", AmberWarn)
                    PingMetric("Jitter", stats.jitterMs?.let { "$it ms" } ?: "—", VioletAura)
                    PingMetric("Zaman Aşımı", "${stats.timeoutCount}", AmberWarn)
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(AdvancedPingLab.exportCsv(events)))
                        onShowMessage("CSV raporu kopyalandı.")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("CSV")
                    }
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(AdvancedPingLab.exportJson(events, thresholds)))
                        onShowMessage("JSON raporu kopyalandı.")
                    }) { Text("JSON") }
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(AdvancedPingLab.exportTextReport(events)))
                        onShowMessage("Metin raporu kopyalandı.")
                    }) { Text("Metin Raporu") }
                }
            }
        }

        // Live expert terminal
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text("Canlı Tanılama Terminali", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (events.isEmpty()) {
                        Text("Henüz ölçüm kaydı yok.", style = MonoMetricStyle, color = tokens.cardSecondaryContentColor)
                    } else {
                        events.takeLast(16).reversed().forEach { ev ->
                            val c = when {
                                !ev.success -> CrimsonAlert
                                (ev.rttMs ?: 0) <= thresholds.greenMaxMs -> EmeraldSafe
                                (ev.rttMs ?: 0) <= thresholds.amberMaxMs -> AmberWarn
                                else -> CrimsonAlert
                            }
                            Text(
                                text = AdvancedPingLab.formatTerminalLine(ev),
                                style = MonoMetricStyle,
                                color = c
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PingLabChart(
    events: List<PingMeasurementEvent>,
    thresholds: LatencyColorThresholds,
    modifier: Modifier = Modifier
) {
    val maxVal = (events.mapNotNull { it.rttMs }.maxOrNull() ?: 100).coerceAtLeast(100).toFloat()
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stepX = if (events.size > 1) w / (events.size - 1) else w
        val path = Path()
        var started = false
        events.forEachIndexed { idx, ev ->
            val x = if (events.size > 1) idx * stepX else w / 2f
            val rtt = ev.rttMs
            if (ev.success && rtt != null) {
                val y = h - ((rtt.toFloat() / maxVal).coerceIn(0f, 1f) * (h - 10f)) - 5f
                if (!started) { path.moveTo(x, y); started = true } else { path.lineTo(x, y) }
                val dotColor = when {
                    rtt <= thresholds.greenMaxMs -> EmeraldSafe
                    rtt <= thresholds.amberMaxMs -> AmberWarn
                    else -> CrimsonAlert
                }
                drawCircle(color = dotColor, radius = 4f, center = Offset(x, y))
            } else {
                drawLine(color = CrimsonAlert, start = Offset(x, 4f), end = Offset(x, h - 4f), strokeWidth = 2f)
            }
        }
        if (started) {
            drawPath(path, color = CyanElectric, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun PingMetric(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalGoatTokens.current.cardSecondaryContentColor)
        Text(value, style = MonoMetricStyle.copy(fontWeight = FontWeight.Bold), color = color)
    }
}
