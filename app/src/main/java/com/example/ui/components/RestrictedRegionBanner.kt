package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.GoatXrPolicyConstants
import com.example.i18n.AppLanguage
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert

/**
 * Persistent compact top banner for restricted or unverified regions.
 * Keeps the application shell accessible instead of replacing the screen with a full-screen blocker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RestrictedRegionBanner(
    decision: GeoPolicyDecision,
    language: AppLanguage,
    isSignedIn: Boolean,
    isBusy: Boolean,
    onRetry: () -> Unit,
    onConfirmLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (decision !is GeoPolicyDecision.Blocked && decision !is GeoPolicyDecision.VerificationError) return

    val isTr = language == AppLanguage.TR
    val isConfirmedBlocked = decision is GeoPolicyDecision.Blocked
    val accent = if (isConfirmedBlocked) CrimsonAlert else AmberWarn
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showRegionDetailsDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(if (isConfirmedBlocked) "restricted_region_banner" else "uncertain_region_banner"),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isConfirmedBlocked) Icons.Rounded.Block else Icons.Rounded.CloudOff,
                    contentDescription = if (isConfirmedBlocked) "Restricted Region" else "Region Verification Warning",
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isConfirmedBlocked) {
                            GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
                        } else if (isTr) {
                            "Bölge Doğrulaması Bekleniyor"
                        } else {
                            "Region Verification Uncertain"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when (decision) {
                            is GeoPolicyDecision.Blocked -> {
                                val country = "${decision.detectedCountryName} (${decision.detectedCountryCode})"
                                if (isTr) {
                                    "$country • ${GoatXrPolicyConstants.RESTRICTED_REGION_EXPLANATION_TR}"
                                } else {
                                    "$country • Connection services are disabled by policy. Local settings and profiles remain preserved."
                                }
                            }
                            is GeoPolicyDecision.VerificationError -> {
                                if (isTr) {
                                    "${GoatXrPolicyConstants.UNCERTAIN_REGION_WARNING_TR} (${decision.reason})"
                                } else {
                                    "Could not verify region from network (${decision.reason}). Device locale/timezone alone does not confirm restriction."
                                }
                            }
                            else -> ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onRetry,
                    enabled = !isBusy,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("region_banner_retry_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isTr) "Tekrar Doğrula" else "Re-check")
                }

                OutlinedButton(
                    onClick = { showRegionDetailsDialog = true },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("region_banner_details_button")
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isTr) "Politika Detayı" else "Policy Info")
                }

                if (isConfirmedBlocked) {
                    Button(
                        onClick = { showLogoutDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                        modifier = Modifier.testTag("region_banner_logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isTr) "Çıkış Yap" else "Logout")
                    }
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = {
                Text(if (isTr) "Oturumu Kapat" else "Confirm Logout")
            },
            text = {
                Text(
                    if (isTr) {
                        if (isSignedIn) {
                            "Oturumunuz güvenli şekilde kapatılacak. Kayıtlı yerel profilleriniz ve ayarlarınız korunur."
                        } else {
                            "Misafir oturum durumu temizlenecek. Kayıtlı yerel profilleriniz ve ayarlarınız korunur."
                        }
                    } else {
                        "Your session will be safely cleared. Local settings and saved profiles will remain preserved."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onConfirmLogout()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                    modifier = Modifier.testTag("region_logout_confirm_button")
                ) {
                    Text(if (isTr) "Çıkış Yap" else "Logout")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text(if (isTr) "Vazgeç" else "Cancel")
                }
            }
        )
    }

    if (showRegionDetailsDialog) {
        val (countryCode, countryName, policy) = when (decision) {
            is GeoPolicyDecision.Blocked -> Triple(decision.detectedCountryCode, decision.detectedCountryName, decision.policy)
            is GeoPolicyDecision.VerificationError -> Triple("UN", if (isTr) "Doğrulanmadı" else "Unverified", decision.policy)
            else -> Triple("UN", "Unknown", com.example.data.remote.GeoPolicyConfig.DEFAULT_SAFE_POLICY)
        }
        GoatRegionDialog(
            detectedCountryCode = countryCode,
            detectedCountryName = countryName,
            policy = policy,
            isBlocked = isConfirmedBlocked,
            onDismiss = { showRegionDetailsDialog = false }
        )
    }
}
