package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConnectionReport
import com.example.data.model.IpLocationSourceStatus
import com.example.data.model.LatencyBand
import com.example.data.model.LatencyColorThresholds
import com.example.data.model.NetworkPerformanceSample
import com.example.data.model.classifyLatencyBand
import com.example.data.remote.SmartIpStrings
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Unified Live Connection Report card replacing the 3 small telemetry rows on the Dashboard.
 * - Driven exclusively by real NetworkPerformanceSample readings (never random animations).
 * - Displays [COUNTRY FLAG] | [REGION] | [EXIT IP ADDRESS] in the responsive footer.
 * - Displays neutral "Smart IP Recognition" label with zero third-party provider branding.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveConnectionReportCard(
    report: ConnectionReport,
    thresholds: LatencyColorThresholds = LatencyColorThresholds(),
    modifier: Modifier = Modifier
) {
    val tokens = LocalGoatTokens.current
    val latestSample = report.samples.lastOrNull()
    val band = classifyLatencyBand(latestSample, report.connected, thresholds)

    val waveColor = when (band) {
        LatencyBand.GREEN -> EmeraldSafe
        LatencyBand.AMBER -> AmberWarn
        LatencyBand.RED, LatencyBand.LOSS -> CrimsonAlert
        LatencyBand.INACTIVE -> tokens.cardSecondaryContentColor.copy(alpha = 0.45f)
    }

    val statusText = if (report.connected) "Bağlı" else "Bağlı Değil"
    val statusColor = if (report.connected) waveColor else tokens.cardSecondaryContentColor
    val lastTimestamp = if (report.connected && report.lastUpdatedMs > 0L) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(report.lastUpdatedMs))
    } else {
        "—"
    }

    GoatGlassCard(
        modifier = modifier
            .widthIn(max = 640.dp)
            .testTag("live_connection_report_card"),
        highlightBorder = if (report.connected) waveColor.copy(alpha = 0.45f) else tokens.cardBorder
    ) {
        // TOP SECTION: Status | Protocol | RTT | Stability
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = "Canlı Bağlantı Raporu",
                    tint = if (report.connected) CyanElectric else tokens.cardSecondaryContentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
                Column {
                    Text(
                        text = "Canlı Bağlantı Raporu",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.cardContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${report.protocolLabel}${if (report.isTcpOnly && report.protocolLabel != "—") " • TCP-only" else ""} • ${report.stabilityLabelTr}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (report.connected && report.currentRttMs != null) {
                        "${report.currentRttMs} ms"
                    } else if (report.connected && latestSample?.packetLost == true) {
                        "Kayıp"
                    } else {
                        "—"
                    },
                    style = MonoMetricStyle.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    color = statusColor
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = statusColor
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // CENTER SECTION: Real-Measurement Waveform Visualizer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            VioletAura.copy(alpha = 0.08f)
                        )
                    )
                )
                .border(0.8.dp, tokens.cardBorder.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!report.connected || report.samples.isEmpty()) {
                Text(
                    text = if (!report.connected) SmartIpStrings.DISCONNECTED_TR else "Gerçek ölçüm bekleniyor...",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardSecondaryContentColor
                )
            } else {
                LiveLatencyWaveform(
                    samples = report.samples,
                    waveColor = waveColor,
                    thresholds = thresholds,
                    modifier = Modifier.fillMaxWidth().height(68.dp)
                )
            }
        }

        if (report.connected && report.packetLossPercent > 0) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(14.dp))
                Text(
                    text = "Paket kaybı tespit edildi (%${report.packetLossPercent}) — eksik ölçümler 0 ms olarak gösterilmez.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = AmberWarn
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Real Metrics Strip
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ReportMetricChip(label = "Ort", value = report.averageMs?.let { "${it} ms" } ?: "—", color = CyanElectric)
            ReportMetricChip(label = "Min", value = report.minMs?.let { "${it} ms" } ?: "—", color = EmeraldSafe)
            ReportMetricChip(label = "Maks", value = report.maxMs?.let { "${it} ms" } ?: "—", color = AmberWarn)
            ReportMetricChip(label = "Jitter", value = report.jitterMs?.let { "${it} ms" } ?: "—", color = VioletAura)
            ReportMetricChip(
                label = "Kayıp",
                value = if (report.connected && report.samples.isNotEmpty()) "%${report.packetLossPercent}" else "Ölçülmedi",
                color = if (report.connected && report.samples.isNotEmpty() && report.packetLossPercent > 0) CrimsonAlert else TurquoiseVivid
            )
            ReportMetricChip(label = "Saat", value = lastTimestamp, color = tokens.cardSecondaryContentColor)
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.35f))
        Spacer(Modifier.height(8.dp))

        // BOTTOM SECTION: Mandatory [COUNTRY FLAG] | [REGION] | [EXIT IP ADDRESS]
        val loc = report.ipLocation
        val regionText = when {
            !report.connected -> SmartIpStrings.DISCONNECTED_TR
            loc.verified -> "${loc.formattedRegionOrUnknown()} (IP tahmini)"
            else -> SmartIpStrings.LOOKUP_FAILED_TR
        }
        val ipText = when {
            !report.connected -> "—"
            loc.ipAddress.isNotBlank() -> loc.ipAddress
            else -> SmartIpStrings.UNKNOWN_TR
        }
        val flagCode = if (report.connected && loc.verified && !loc.isUnknownCountry) loc.countryCode else "UN"

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = SmartIpStrings.FEATURE_NAME,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = CyanElectric
            )
            if (loc.sourceStatus == IpLocationSourceStatus.CACHED) {
                Text(
                    text = "Önbellek",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = AmberWarn
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("connection_report_footer"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (flagCode != "UN") {
                    CountryFlag(countryCode = flagCode, size = 20.dp)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = SmartIpStrings.UNKNOWN_TR,
                        tint = tokens.cardSecondaryContentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text("|", color = tokens.cardBorder, style = MaterialTheme.typography.labelMedium)
            Text(
                text = regionText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.cardContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text("|", color = tokens.cardBorder, style = MaterialTheme.typography.labelMedium)
            Text(
                text = ipText,
                style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                color = if (report.connected && loc.ipAddress.isNotBlank()) TurquoiseVivid else tokens.cardSecondaryContentColor
            )
        }
    }
}

@Composable
private fun ReportMetricChip(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = LocalGoatTokens.current.cardSecondaryContentColor
        )
        Text(
            text = value,
            style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}

@Composable
private fun LiveLatencyWaveform(
    samples: List<NetworkPerformanceSample>,
    waveColor: Color,
    thresholds: LatencyColorThresholds,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (samples.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val baseline = h * 0.85f
        val maxVal = (samples.mapNotNull { it.rttMs }.maxOrNull() ?: thresholds.amberMaxMs)
            .coerceAtLeast(thresholds.amberMaxMs).toFloat()

        // Subtle reference grid line at amber threshold
        val greenY = baseline - ((thresholds.greenMaxMs / maxVal) * (h * 0.72f)).coerceIn(0f, h * 0.75f)
        drawLine(
            color = EmeraldSafe.copy(alpha = 0.25f),
            start = Offset(0f, greenY),
            end = Offset(w, greenY),
            strokeWidth = 1f
        )

        val stepX = if (samples.size <= 1) w else w / (samples.size - 1).toFloat()
        val linePath = Path()
        val fillPath = Path()
        var started = false
        var lastX = 0f

        samples.forEachIndexed { idx, s ->
            val x = idx * stepX
            if (s.packetLost || s.rttMs == null) {
                // Draw packet loss marker without pretending RTT is 0 ms
                drawCircle(
                    color = CrimsonAlert,
                    radius = 4f,
                    center = Offset(x, h * 0.16f)
                )
                return@forEachIndexed
            }
            val norm = (s.rttMs.toFloat() / maxVal).coerceIn(0.05f, 1f)
            val y = baseline - (norm * (h * 0.72f))
            if (!started) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, baseline)
                fillPath.lineTo(x, y)
                started = true
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            lastX = x
        }

        if (started) {
            fillPath.lineTo(lastX, baseline)
            fillPath.close()
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(waveColor.copy(alpha = 0.28f), waveColor.copy(alpha = 0.02f))
                )
            )
            drawPath(
                path = linePath,
                color = waveColor,
                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
