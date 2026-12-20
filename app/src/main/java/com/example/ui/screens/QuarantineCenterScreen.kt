package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProxyHealthStatus
import com.example.data.model.ProxyQuarantineConstants
import com.example.data.model.QuarantineCategory
import com.example.data.model.QuarantinePolicy
import com.example.data.remote.GeoAccessService
import com.example.ui.components.CountryFlag
import com.example.ui.components.GoatGlassCard
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class QuarantineSortMode(val labelTr: String) {
    LAST_TEST_DESC("Son Test (Yeni)"),
    LAST_TEST_ASC("Son Test (Eski)"),
    FAILURE_COUNT_DESC("En Çok Hata")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuarantineCenterScreen(
    quarantinedProxies: List<ProxyProfileEntity>,
    testingIds: Set<String>,
    onTestAgain: (ProxyProfileEntity) -> Unit,
    onRestoreRequest: (ProxyProfileEntity) -> Unit,
    onDeletePermanently: (String) -> Unit
) {
    val tokens = LocalGoatTokens.current
    var selectedProvider by rememberSaveable { mutableStateOf("ALL") }
    var selectedProtocol by rememberSaveable { mutableStateOf("ALL") }
    var selectedCountry by rememberSaveable { mutableStateOf("ALL") }
    var selectedCategory by rememberSaveable { mutableStateOf("ALL") }
    var sortMode by rememberSaveable { mutableStateOf(QuarantineSortMode.LAST_TEST_DESC) }

    var confirmDeleteProxy by remember { mutableStateOf<ProxyProfileEntity?>(null) }
    var diagnosticsProxy by remember { mutableStateOf<ProxyProfileEntity?>(null) }

    val providers = remember(quarantinedProxies) {
        listOf("ALL") + quarantinedProxies.map { it.providerName.ifBlank { it.sourceType } }.distinct().sorted()
    }
    val protocols = remember(quarantinedProxies) {
        listOf("ALL") + quarantinedProxies.map { it.protocol.ifBlank { "UNKNOWN" } }.distinct().sorted()
    }
    val countries = remember(quarantinedProxies) {
        listOf("ALL") + quarantinedProxies.map {
            if (GeoAccessService.isValidIso2Country(it.countryCode)) it.countryCode.uppercase() else "UN"
        }.distinct().sorted()
    }

    val filtered = remember(
        quarantinedProxies,
        selectedProvider,
        selectedProtocol,
        selectedCountry,
        selectedCategory,
        sortMode
    ) {
        quarantinedProxies.filter { p ->
            val pProvider = p.providerName.ifBlank { p.sourceType }
            val pCountry = if (GeoAccessService.isValidIso2Country(p.countryCode)) p.countryCode.uppercase() else "UN"
            val pCat = QuarantineCategory.fromStored(p.quarantineCategory) ?: QuarantineCategory.UNKNOWN_FAILURE

            (selectedProvider == "ALL" || pProvider == selectedProvider) &&
                (selectedProtocol == "ALL" || p.protocol.equals(selectedProtocol, ignoreCase = true)) &&
                (selectedCountry == "ALL" || pCountry == selectedCountry) &&
                (selectedCategory == "ALL" || pCat.name == selectedCategory)
        }.let { list ->
            when (sortMode) {
                QuarantineSortMode.LAST_TEST_DESC -> list.sortedByDescending { it.lastTestedAt ?: it.lastFailureAt ?: 0L }
                QuarantineSortMode.LAST_TEST_ASC -> list.sortedBy { it.lastTestedAt ?: it.lastFailureAt ?: Long.MAX_VALUE }
                QuarantineSortMode.FAILURE_COUNT_DESC -> list.sortedByDescending { it.failureCount }
            }
        }
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("quarantine_center_screen"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 680.dp),
                highlightBorder = CrimsonAlert.copy(alpha = 0.45f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = CrimsonAlert,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = ProxyQuarantineConstants.QUARANTINE_TITLE_TR,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = tokens.cardContentColor
                            )
                            Text(
                                text = "Tekrarlanan hatalar, protokol uyuşmazlığı veya geçersiz yapılandırma nedeniyle izole edildi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.cardSecondaryContentColor
                            )
                        }
                    }
                    Surface(
                        color = CrimsonAlert.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "${quarantinedProxies.size}",
                            style = MonoMetricStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            color = CrimsonAlert,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (quarantinedProxies.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Sıralama ve Kategori Filtreleri",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(QuarantineSortMode.entries) { mode ->
                            FilterChip(
                                selected = sortMode == mode,
                                onClick = { sortMode = mode },
                                label = { Text(mode.labelTr, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory == "ALL",
                                onClick = { selectedCategory = "ALL" },
                                label = { Text("Tümü", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                        items(QuarantineCategory.entries) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat.name,
                                onClick = { selectedCategory = cat.name },
                                label = { Text(cat.labelTr, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }
                    if (providers.size > 2 || protocols.size > 2 || countries.size > 2) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(protocols) { proto ->
                                FilterChip(
                                    selected = selectedProtocol == proto,
                                    onClick = { selectedProtocol = proto },
                                    label = { Text(if (proto == "ALL") "Protokol: Tümü" else proto, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                            items(countries) { cc ->
                                FilterChip(
                                    selected = selectedCountry == cc,
                                    onClick = { selectedCountry = cc },
                                    label = {
                                        Text(
                                            when (cc) {
                                                "ALL" -> "Ülke: Tümü"
                                                "UN" -> "Unknown"
                                                else -> cc
                                            },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                            items(providers) { prov ->
                                FilterChip(
                                    selected = selectedProvider == prov,
                                    onClick = { selectedProvider = prov },
                                    label = { Text(if (prov == "ALL") "Kaynak: Tümü" else prov, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 680.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldSafe,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (quarantinedProxies.isEmpty()) {
                                "Karantinada proxy bulunmuyor."
                            } else {
                                "Seçili filtrelere uyan karantina kaydı yok."
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.cardContentColor
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Başarısız proxy sunucuları sessizce silinmez; doğrulama başarısızlıkları burada güvenle saklanır ve yeniden test edilebilir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { proxy ->
                val isRetesting = proxy.id in testingIds
                val category = QuarantineCategory.fromStored(proxy.quarantineCategory)
                    ?: QuarantineCategory.UNKNOWN_FAILURE
                val status = if (isRetesting) ProxyHealthStatus.RETESTING else QuarantinePolicy.effectiveHealthStatus(proxy)
                val countryVerified = GeoAccessService.isValidIso2Country(proxy.countryCode)
                val lastTestMs = proxy.lastTestedAt ?: proxy.lastFailureAt
                val lastTestStr = lastTestMs?.let { dateFormatter.format(Date(it)) } ?: "Test edilmedi"
                val lastPing = proxy.endToEndResponseMs ?: proxy.handshakeDurationMs ?: proxy.tcpLatencyMs ?: proxy.latencyMs

                GoatGlassCard(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .testTag("quarantine_item_${proxy.id}"),
                    highlightBorder = CrimsonAlert.copy(alpha = 0.35f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            CountryFlag(countryCode = if (countryVerified) proxy.countryCode else "UN", size = 22.dp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "${proxy.host}:${proxy.port}",
                                    style = MonoMetricStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    color = tokens.cardContentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${proxy.providerName.ifBlank { proxy.sourceType }} • ${if (countryVerified) { if (proxy.countryName.isNotBlank() && !proxy.countryName.equals("Unknown", ignoreCase = true)) "${proxy.countryName} (${proxy.countryCode.uppercase()})" else proxy.countryCode.uppercase() } else "Unknown"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.cardSecondaryContentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        QuarantineBadge(
                            text = status.displayLabelTr,
                            color = if (isRetesting) CyanElectric else CrimsonAlert
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        QuarantineBadge(text = proxy.protocol.ifBlank { "UNKNOWN" }, color = VioletAura)
                        QuarantineBadge(text = category.labelTr, color = AmberWarn)
                        QuarantineBadge(text = "Hata: ${proxy.failureCount}", color = CrimsonAlert)
                        QuarantineBadge(
                            text = if (lastPing != null) "${lastPing} ms" else "Ping: Yok",
                            color = if (lastPing != null) CyanElectric else tokens.cardSecondaryContentColor
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Neden: ${DiagnosticRedactor.redact(proxy.quarantineReason).ifBlank { category.labelTr }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Son test: $lastTestStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor.copy(alpha = 0.85f)
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Block,
                            contentDescription = null,
                            tint = CrimsonAlert,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Bağlantı engelli — önce doğrulama geçmelidir.",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonAlert
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = { onTestAgain(proxy) },
                            enabled = !isRetesting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quarantine_retest_${proxy.id}")
                        ) {
                            if (isRetesting) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text("Tekrar Test Et", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { onRestoreRequest(proxy) },
                            enabled = !isRetesting,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quarantine_restore_${proxy.id}")
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Doğrula ve Geri Yükle", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { diagnosticsProxy = proxy },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quarantine_diag_${proxy.id}")
                        ) {
                            Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Tanılama", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = { confirmDeleteProxy = proxy },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("quarantine_delete_${proxy.id}")
                        ) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Kalıcı Sil", maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    confirmDeleteProxy?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteProxy = null },
            title = { Text("Kalıcı Olarak Sil?") },
            text = {
                Text("${target.host}:${target.port} (${target.protocol}) kaydı kalıcı olarak silinecek. Bu işlem geri alınamaz.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePermanently(target.id)
                        confirmDeleteProxy = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier.testTag("confirm_permanent_delete_button")
                ) {
                    Text("Kalıcı Sil")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteProxy = null }) { Text("İptal") }
            }
        )
    }

    diagnosticsProxy?.let { target ->
        val category = QuarantineCategory.fromStored(target.quarantineCategory) ?: QuarantineCategory.UNKNOWN_FAILURE
        val mappedError = when (category) {
            QuarantineCategory.INVALID_CONFIGURATION -> ConnectionErrorCategory.INVALID_PROXY_CONFIG
            QuarantineCategory.TLS_HANDSHAKE_FAILURE -> ConnectionErrorCategory.TLS_CERTIFICATE_FAILURE
            QuarantineCategory.PROTOCOL_MISMATCH -> ConnectionErrorCategory.SOCKS_HANDSHAKE_FAILURE
            QuarantineCategory.REPEATED_TIMEOUT -> ConnectionErrorCategory.CONNECTION_TIMEOUT
            QuarantineCategory.UNREACHABLE -> ConnectionErrorCategory.PROXY_UNAVAILABLE
            QuarantineCategory.UNKNOWN_FAILURE -> ConnectionErrorCategory.PROXY_UNAVAILABLE
        }
        val report = DiagnosticRedactor.buildTechnicalReport(
            state = ProxyHealthStatus.QUARANTINED.name,
            errorCategory = mappedError,
            serverHost = target.host,
            serverPort = target.port,
            protocol = target.protocol,
            countryCode = target.countryCode,
            exitVerified = GeoAccessService.isValidIso2Country(target.countryCode),
            detail = "provider=${target.providerName.ifBlank { target.sourceType }} | failures=${target.failureCount} | category=${category.labelEn} | reason=${target.quarantineReason}"
        )
        AlertDialog(
            onDismissRequest = { diagnosticsProxy = null },
            title = { Text("Karantina Tanılaması") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Kimlik bilgileri güvenlik nedeniyle maskelenmiştir.",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = report,
                            style = MonoMetricStyle.copy(fontSize = 11.sp),
                            color = tokens.cardContentColor,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { diagnosticsProxy = null }) { Text("Kapat") }
            }
        )
    }
}

@Composable
private fun QuarantineBadge(text: String, color: Color) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(0.8.dp, color.copy(alpha = 0.44f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
