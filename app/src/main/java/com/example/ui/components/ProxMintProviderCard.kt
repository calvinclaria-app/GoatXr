package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.remote.ProxMintAnonymityFilter
import com.example.data.remote.ProxMintPageResult
import com.example.data.remote.ProxMintProvider
import com.example.data.remote.ProxMintQuery
import com.example.data.remote.ProxMintSortOption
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProxMintProviderCard(
    query: ProxMintQuery,
    lastResult: ProxMintPageResult?,
    isLoading: Boolean,
    validatedCount: Int,
    failedCount: Int,
    onQueryChange: (ProxMintQuery) -> Unit,
    onRefresh: (force: Boolean) -> Unit,
    onImportCurrent: () -> Unit,
    onTestImported: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tokens = LocalGoatTokens.current
    val statusText = when {
        isLoading -> "Yükleniyor"
        lastResult == null -> "Hazır"
        lastResult.error != null -> "Hata"
        lastResult.fromCache -> "Önbellekten"
        else -> "Yüklendi"
    }
    val statusColor = when {
        isLoading -> CyanElectric
        lastResult?.error != null -> CrimsonAlert
        lastResult != null -> EmeraldSafe
        else -> VioletAura
    }
    val updatedStr = lastResult?.fetchedAtMs?.takeIf { it > 0L }?.let {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(it))
    } ?: "—"

    GoatGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 640.dp)
            .testTag("proxmint_provider_card"),
        highlightBorder = CyanElectric.copy(alpha = 0.45f)
    ) {
        SectionHeader(
            title = "PROXMINT FREE PROXY",
            subtitle = "Bağımsız kaynak • CC BY 4.0 • 60 istek/dk korumalı",
            trailing = { StatusBadge(text = statusText, color = statusColor) }
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(14.dp))
            Text(
                text = ProxMintProvider.SECURITY_WARNING_TR,
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarn
            )
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Toplam: ${lastResult?.total ?: 0}", style = MonoMetricStyle, color = tokens.cardContentColor)
            Text("Ülke: ${lastResult?.countryCoverage?.size ?: 0}", style = MonoMetricStyle, color = CyanElectric)
            Text("Son: $updatedStr", style = MonoMetricStyle, color = tokens.cardSecondaryContentColor)
            Text("Doğrulanan: $validatedCount", style = MonoMetricStyle, color = EmeraldSafe)
            Text("Başarısız: $failedCount", style = MonoMetricStyle, color = CrimsonAlert)
        }
        if (lastResult?.error != null) {
            Spacer(Modifier.height(4.dp))
            Text(lastResult.error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
        }

        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("socks5", "socks4", "http", "https").forEach { proto ->
                FilterChip(
                    selected = query.protocol.equals(proto, ignoreCase = true),
                    onClick = { onQueryChange(query.copy(protocol = proto, page = 1)) },
                    label = { Text(proto.uppercase()) }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ProxMintSortOption.entries.forEach { s ->
                FilterChip(
                    selected = query.sort == s,
                    onClick = { onQueryChange(query.copy(sort = s, page = 1)) },
                    label = { Text(s.labelTr) }
                )
            }
            ProxMintAnonymityFilter.entries.forEach { a ->
                FilterChip(
                    selected = query.anonymity == a,
                    onClick = { onQueryChange(query.copy(anonymity = a, page = 1)) },
                    label = { Text(a.labelTr) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(
                onClick = { onRefresh(true) },
                enabled = !isLoading,
                modifier = Modifier.testTag("proxmint_refresh_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Yenile")
            }
            OutlinedButton(
                onClick = onImportCurrent,
                enabled = !isLoading && (lastResult?.proxies?.isNotEmpty() == true),
                modifier = Modifier.testTag("proxmint_import_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("İçe Aktar")
            }
            OutlinedButton(onClick = onTestImported, enabled = !isLoading) {
                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Test Et")
            }
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ProxMintProvider.DOCS_URL)))
                }
            }) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Kaynağı Gör")
            }
        }

        if (lastResult != null && (lastResult.hasPreviousPage || lastResult.hasNextPage)) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = lastResult.hasPreviousPage && !isLoading,
                    onClick = { onQueryChange(query.copy(page = (query.page - 1).coerceAtLeast(1))) }
                ) { Text("Önceki") }
                Text("Sayfa ${lastResult.page}", style = MonoMetricStyle)
                OutlinedButton(
                    enabled = lastResult.hasNextPage && !isLoading,
                    onClick = { onQueryChange(query.copy(page = query.page + 1)) }
                ) { Text("Sonraki") }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = ProxMintProvider.ATTRIBUTION_TEXT_TR,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.cardSecondaryContentColor
        )
    }
}
