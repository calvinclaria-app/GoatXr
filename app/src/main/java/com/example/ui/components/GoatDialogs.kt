package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.RegionScope
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe

/** V28 unified dialog variants for GoatXr shared modal design system. */
enum class GoatDialogType {
    CONFIRMATION,
    ERROR,
    WARNING,
    INFORMATION
}

/**
 * Reusable GoatXr dialog with the PG-13 compliant stylized horned Goat-Man mascot
 * (no tobacco/cigarette imagery), adaptive top/side layout, API 31+ soft blur + scrim fallback,
 * double-tap guard, and Back-button dismissal.
 *
 * Never imitates an Android OS VPN permission dialog.
 */
@Composable
fun GoatConfirmDialog(
    title: String,
    satireMessage: String,
    factualDetails: String,
    confirmLabel: String = "Anladım",
    dismissLabel: String = "Kapat",
    badgeText: String? = null,
    badgeColor: Color = CyanElectric,
    type: GoatDialogType = GoatDialogType.CONFIRMATION,
    details: String? = null,
    destructive: Boolean = false,
    dismissible: Boolean = true,
    isLoading: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val accentColor = when {
        destructive || type == GoatDialogType.ERROR -> CrimsonAlert
        type == GoatDialogType.WARNING -> AmberWarn
        type == GoatDialogType.CONFIRMATION -> CyanElectric
        else -> CyanElectric
    }
    val headerIcon = when (type) {
        GoatDialogType.ERROR -> Icons.Rounded.ErrorOutline
        GoatDialogType.WARNING -> Icons.Rounded.WarningAmber
        GoatDialogType.CONFIRMATION -> Icons.Rounded.HelpOutline
        GoatDialogType.INFORMATION -> Icons.Rounded.Info
    }
    var detailsExpanded by remember { mutableStateOf(false) }
    var lastActionAt by remember { mutableLongStateOf(0L) }
    fun guardDoubleTap(action: () -> Unit) {
        val now = System.currentTimeMillis()
        if (now - lastActionAt > 400L) {
            lastActionAt = now
            action()
        }
    }

    Dialog(
        onDismissRequest = { if (dismissible && !isLoading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissible && !isLoading,
            dismissOnClickOutside = dismissible && !isLoading,
            usePlatformDefaultWidth = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("goat_confirm_dialog"),
            contentAlignment = Alignment.Center
        ) {
            // Scrim background (soft blur layer on API 31+ with dark translucent fallback below)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(18.dp)
                        } else {
                            Modifier
                        }
                    )
                    .background(Color(0xCC040914))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { if (dismissible && !isLoading) guardDoubleTap(onDismiss) }
                    )
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                val isWide = maxWidth >= 520.dp
                Surface(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = Color(0xF20B152A),
                    border = BorderStroke(
                        1.dp,
                        Brush.linearGradient(
                            listOf(
                                accentColor.copy(alpha = 0.65f),
                                Color(0x4442A5F5),
                                accentColor.copy(alpha = 0.25f)
                            )
                        )
                    ),
                    tonalElevation = 8.dp
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = headerIcon,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (dismissible && !isLoading) {
                                IconButton(
                                    onClick = { guardDoubleTap(onDismiss) },
                                    modifier = Modifier.testTag("goat_dialog_close_icon")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = dismissLabel,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (!badgeText.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = badgeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        val scrollState = rememberScrollState()
                        if (isWide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 380.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                GoatMascotPortrait(
                                    modifier = Modifier
                                        .size(168.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .verticalScroll(scrollState),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    GoatDialogCopy(satireMessage, factualDetails)
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 460.dp)
                                    .verticalScroll(scrollState),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GoatMascotPortrait(
                                    modifier = Modifier
                                        .size(144.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                GoatDialogCopy(satireMessage, factualDetails)
                            }
                        }

                        if (!details.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            TextButton(
                                onClick = { detailsExpanded = !detailsExpanded },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("goat_dialog_details_toggle")
                            ) {
                                Icon(
                                    imageVector = if (detailsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (detailsExpanded) "Teknik Detayları Gizle" else "Teknik Detaylar")
                            }
                            if (detailsExpanded) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF071022),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = details,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                        ) {
                            if (dismissible) {
                                OutlinedButton(
                                    enabled = !isLoading,
                                    onClick = { guardDoubleTap(onDismiss) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("goat_dialog_dismiss_button")
                                ) {
                                    Text(dismissLabel)
                                }
                            }
                            Button(
                                enabled = !isLoading,
                                onClick = { guardDoubleTap(onConfirm) },
                                colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("goat_dialog_confirm_button")
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = if (destructive) Color.White else Color(0xFF04101E)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    confirmLabel,
                                    color = if (destructive || type == GoatDialogType.ERROR) Color.White else Color(0xFF04101E),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoatMascotPortrait(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.45f)),
        color = Color(0xFF071022)
    ) {
        Image(
            painter = painterResource(id = R.drawable.goat_man_dialog_mascot_1797938544192),
            contentDescription = "GoatXr keçi adam maskotu",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun GoatDialogCopy(
    satireMessage: String,
    factualDetails: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFF101F3A),
            border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = satireMessage,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(12.dp)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Text(
            text = factualDetails,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Region Policy transparency dialog combining the requested witty satire note with factual
 * EU (EU) 2018/302 compliance details, policy version, and clear separation between
 * user network region, exit egress IP, and selected VPN server location.
 */
@Composable
fun GoatRegionDialog(
    detectedCountryCode: String,
    detectedCountryName: String,
    policy: GeoPolicyConfig,
    isBlocked: Boolean,
    onDismiss: () -> Unit
) {
    val activeStatus = if (policy.isEnforcementActive()) "ETKİN" else "PASİF (Güvenli Varsayılan)"
    val statusColor = if (isBlocked) AmberWarn else EmeraldSafe
    val satireCopy = if (isBlocked) {
        "“Hey kanka, bir soluklan… Harita şu an biraz naz yapıyor. Keçi adam diyor ki: " +
            "bölge politikası aktif ama yerel ayarların güvende, panik yok.”"
    } else {
        "“Harita çizgileri şimdilik sakin. Keçi adamın gözlüğü açık: ne gizli SIM takibi var " +
            "ne de kör Almanya engeli.”"
    }
    val factual = buildString {
        appendLine("Politika Durumu: $activeStatus")
        appendLine("Politika Sürümü: ${policy.policyVersion}")
        if (policy.effectiveDate.isNotBlank()) {
            appendLine("Yürürlük Tarihi: ${policy.effectiveDate}")
        }
        appendLine("Kaynak: ${policy.policySource}")
        appendLine("Hukuk/Operatör Onayı: ${if (policy.legalReviewApproved) "Var" else "Yok (Onay Bekliyor)"}")
        appendLine("Algılanan Bölge (${RegionScope.USER_NETWORK.labelTr}): $detectedCountryName ($detectedCountryCode)")
        appendLine("Not: ${RegionScope.EXIT_EGRESS.labelTr} ve ${RegionScope.VPN_SERVER.labelTr} ayrı değerlendirilir; ham IP saklanmaz.")
        if (policy.supportContact.isNotBlank()) {
            appendLine("Destek: ${policy.supportContact}")
        }
        appendLine()
        append(policy.euGeoBlockingNotice)
    }

    GoatConfirmDialog(
        title = if (isBlocked) "Bölge Politikası Bildirimi" else "Şeffaf Bölge Politikası",
        satireMessage = satireCopy,
        factualDetails = factual,
        confirmLabel = "Anladım",
        dismissLabel = "Kapat",
        badgeText = if (isBlocked) "POLICY: ${policy.policyVersion}" else "EU 2018/302 ŞEFFAF",
        badgeColor = statusColor,
        onConfirm = onDismiss,
        onDismiss = onDismiss
    )
}
