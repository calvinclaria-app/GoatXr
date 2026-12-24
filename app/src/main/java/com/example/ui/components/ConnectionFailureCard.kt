package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.DiagnosticRedactor
import com.example.data.remote.GoatXrPolicyConstants
import com.example.i18n.AppLanguage
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle

/**
 * Modern V8.5 connection failure diagnostic panel replacing generic failure text.
 * Provides clear classification, verified server/country details, 4 explicit recovery actions,
 * and an expandable secret-redacted technical diagnostics section.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionFailureCard(
    telemetry: ConnectionTelemetry,
    language: AppLanguage,
    onRetry: () -> Unit,
    onChangeServer: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onReturnHome: () -> Unit,
    modifier: Modifier = Modifier,
    onTestEndpoint: (() -> Unit)? = null,
    onAskAi: (() -> Unit)? = null
) {
    val tokens = LocalGoatTokens.current
    var showTechnical by remember { mutableStateOf(false) }

    val isTr = language == AppLanguage.TR
    val isBlockedProfile = telemetry.state == ConnectionState.PROFILE_BLOCKED || telemetry.isExitCountryRestriction
    val isRegionRestricted = telemetry.state == ConnectionState.REGION_RESTRICTED
    val category = telemetry.errorCategory
    val accentColor = when {
        isBlockedProfile || isRegionRestricted -> AmberWarn
        else -> CrimsonAlert
    }

    val isNativeLoaded = telemetry.protocol?.let {
        com.example.vpn.TunEngineAdapter.inspectCoreStatus(it).isLoaded
    } ?: false
    val engineCode = if (!isBlockedProfile && !isRegionRestricted) {
        com.example.vpn.TunEngineAdapter.resolveEngineErrorCode(
            category = category,
            detail = telemetry.statusDetail,
            isNativeLoaded = isNativeLoaded
        )
    } else null
    val isMissingCore = engineCode == com.example.data.model.EngineErrorCode.CORE_NOT_FOUND ||
        engineCode == com.example.data.model.EngineErrorCode.ABI_NOT_SUPPORTED ||
        (category == null && engineCode == com.example.data.model.EngineErrorCode.CORE_INITIALIZATION_FAILED)

    val title = when {
        isBlockedProfile -> if (isTr) "Sunucu Politikası Engeli" else "Blocked Server Profile"
        isRegionRestricted -> if (isTr) "Bölgesel Erişim Kısıtlaması" else "Region Restricted"
        isMissingCore && engineCode != null -> engineCode.title(language)
        category != null -> category.localizedTitle(language)
        engineCode != null -> engineCode.title(language)
        else -> if (isTr) "Bağlantı Kurulamadı" else "Connection Failed"
    }

    val explanation = when {
        isBlockedProfile -> if (isTr) {
            GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR
        } else {
            "This server's exit country is unavailable due to the current connection policy."
        }
        isRegionRestricted -> if (isTr) {
            GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
        } else {
            "Connection services are unavailable in your detected region."
        }
        isMissingCore && engineCode != null -> engineCode.explanation(language)
        telemetry.statusDetail.isNotBlank() -> DiagnosticRedactor.redact(telemetry.statusDetail)
        category != null -> category.localizedExplanation(language, isExitRestriction = telemetry.isExitCountryRestriction)
        engineCode != null -> engineCode.explanation(language)
        else -> if (isTr) "Uzak sunucuyla güvenli bağlantı doğrulanamadı." else "Could not verify a secure connection to the remote server."
    }

    val countryCode = telemetry.countryCode.trim().uppercase().takeIf {
        it.length == 2 && it != "UN" && it != "XX"
    } ?: "UN"
    val countryDisplay = if (countryCode != "UN") {
        val label = telemetry.countryName.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: countryCode
        if (telemetry.exitIpVerified) label else "$label (${if (isTr) "doğrulanmadı" else "unverified"})"
    } else {
        if (isTr) "Bilinmiyor" else "Unknown"
    }

    val technicalReport = remember(telemetry, category) {
        DiagnosticRedactor.buildTechnicalReport(
            state = telemetry.state.name,
            errorCategory = category,
            serverHost = telemetry.serverHost,
            serverPort = telemetry.serverPort,
            protocol = telemetry.protocol?.displayName ?: "Unknown",
            countryCode = countryCode,
            exitVerified = telemetry.exitIpVerified,
            detail = telemetry.statusDetail
        )
    }

    GoatGlassCard(
        modifier = modifier
            .widthIn(max = 640.dp)
            .testTag("connection_diagnostic_card"),
        highlightBorder = accentColor.copy(alpha = 0.70f)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isBlockedProfile || isRegionRestricted) Icons.Rounded.Block else Icons.Rounded.Warning,
                contentDescription = title,
                tint = accentColor,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
                val codeBadge = engineCode?.name ?: category?.v8DiagnosticCode
                if (codeBadge != null) {
                    Text(
                        text = "${category?.localizedLayer(language) ?: "VPN Motoru"} • $codeBadge",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.cardSecondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Text(
            text = explanation,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.cardContentColor
        )

        Spacer(Modifier.height(12.dp))

        // Server / Country / Protocol metadata box
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DiagnosticMetaRow(
                label = if (isTr) "Seçili Sunucu" else "Selected Server",
                value = if (telemetry.activeProfileName.isNotBlank()) {
                    telemetry.activeProfileName
                } else {
                    if (isTr) "Seçilmedi" else "Not Selected"
                }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isTr) "Doğrulanmış Ülke" else "Verified Country",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.cardSecondaryContentColor
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (countryCode != "UN") {
                        CountryFlag(countryCode = countryCode, size = 16.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = countryDisplay,
                            tint = tokens.cardSecondaryContentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Text(
                        text = countryDisplay,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.cardContentColor
                    )
                }
            }
            DiagnosticMetaRow(
                label = if (isTr) "Protokol" else "Protocol",
                value = telemetry.protocol?.displayName ?: "Unknown"
            )
            if (telemetry.serverHost.isNotBlank() && telemetry.serverPort > 0) {
                DiagnosticMetaRow(
                    label = if (isTr) "Uç Nokta" else "Endpoint",
                    value = "${telemetry.serverHost}:${telemetry.serverPort}",
                    mono = true
                )
            }
            val failedStageLabel = when {
                isMissingCore -> "STAGE_4_ENGINE • Motor & ABI"
                telemetry.tunnelVerificationStage.isNotBlank() -> telemetry.tunnelVerificationStage
                else -> "STAGE_5_VPN_TUN"
            }
            DiagnosticMetaRow(
                label = if (isTr) "Başarısız Aşama" else "Failed Stage",
                value = failedStageLabel,
                mono = true
            )
        }

        if (category != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${if (isTr) "Öneri" else "Recommended"}: ${category.localizedRecommendedAction(language)}",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.cardSecondaryContentColor
            )
        }

        Spacer(Modifier.height(14.dp))

        // Responsive action buttons (min 48.dp touch targets enforced by M3 Button)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val canRetry = !isBlockedProfile && !isRegionRestricted &&
                (category?.retryable != false) &&
                (engineCode?.retryable != false)
            if (canRetry) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                    modifier = Modifier.testTag("diagnostic_retry_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isTr) "Tekrar Dene" else "Retry")
                }
            }
            OutlinedButton(
                onClick = onChangeServer,
                modifier = Modifier.testTag("diagnostic_change_server_button")
            ) {
                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isTr) "Sunucu Değiştir" else "Change Server")
            }
            OutlinedButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier.testTag("diagnostic_open_lab_button")
            ) {
                Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isTr) "Tanılamayı Aç" else "Open Diagnostics")
            }
            if (onTestEndpoint != null) {
                OutlinedButton(
                    onClick = onTestEndpoint,
                    modifier = Modifier.testTag("diagnostic_test_endpoint_button")
                ) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isTr) "Uç Noktayı Test Et" else "Test Endpoint")
                }
            }
            if (onAskAi != null) {
                OutlinedButton(
                    onClick = onAskAi,
                    modifier = Modifier.testTag("diagnostic_ask_ai_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isTr) "AI'a Sor" else "Ask AI")
                }
            }
            TextButton(
                onClick = onReturnHome,
                modifier = Modifier.testTag("diagnostic_return_home_button")
            ) {
                Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isTr) "Ana Sayfaya Dön" else "Return to Home")
            }
        }

        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = tokens.cardBorder.copy(alpha = 0.35f))

        // Expandable Redacted Technical Diagnostics
        TextButton(
            onClick = { showTechnical = !showTechnical },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("diagnostic_expand_technical_button")
        ) {
            Text(
                text = if (isTr) "Teknik Tanılama (Maskelenmiş)" else "Technical Diagnostics (Redacted)",
                style = MaterialTheme.typography.labelMedium,
                color = CyanElectric,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (showTechnical) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (showTechnical) "Collapse" else "Expand",
                tint = CyanElectric
            )
        }

        AnimatedVisibility(visible = showTechnical) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f))
                    .padding(10.dp)
            ) {
                Text(
                    text = technicalReport,
                    style = MonoMetricStyle,
                    color = tokens.cardSecondaryContentColor
                )
            }
        }
    }
}

@Composable
private fun DiagnosticMetaRow(
    label: String,
    value: String,
    mono: Boolean = false
) {
    val tokens = LocalGoatTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.cardSecondaryContentColor
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = if (mono) MonoMetricStyle else MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.cardContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
