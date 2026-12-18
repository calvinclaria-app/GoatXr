package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditEventDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplaceReportDoc
import com.example.data.remote.GeoPolicyConfig
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.LocaleFormatters
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle

@Composable
fun AdminModerationScreen(
    language: AppLanguage,
    geoPolicy: GeoPolicyConfig,
    listings: List<MarketplaceListingDoc>,
    reports: List<MarketplaceReportDoc>,
    auditEvents: List<AuditEventDoc>,
    isPaymentBackendConfigured: Boolean,
    isBusy: Boolean,
    onSaveGeoPolicy: (blockedAccessCsv: String, blockedExitCsv: String, platformFeeBps: Long) -> Unit,
    onModerateListing: (listingId: String, status: String, active: Boolean) -> Unit,
    onResolveReport: (reportId: String, nextStatus: String) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current

    var blockedAccessInput by remember(geoPolicy) {
        mutableStateOf(geoPolicy.blockedAccessCountries.joinToString(", "))
    }
    var blockedExitInput by remember(geoPolicy) {
        mutableStateOf(geoPolicy.blockedExitCountries.joinToString(", "))
    }
    var feeBpsInput by remember(geoPolicy) {
        mutableStateOf(geoPolicy.platformFeeBps.toString())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.adminPanelTitle,
                    subtitle = "${geoPolicy.policySource} • Role-gated via Firestore users/{uid}.role == 'ADMIN'"
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(
                        text = if (isPaymentBackendConfigured) strings.adminPaymentReady else strings.adminPaymentUnset,
                        color = if (isPaymentBackendConfigured) EmeraldSafe else AmberWarn
                    )
                    StatusBadge(
                        text = String.format(strings.adminLanguagesActiveFormat, AppLanguage.entries.size),
                        color = CyanElectric
                    )
                }
            }
        }

        // Geo Access & Exit Policy + Commission Editor
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(strings.adminPolicyEditor, style = MaterialTheme.typography.titleMedium, color = tokens.cardContentColor)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = blockedAccessInput,
                    onValueChange = { blockedAccessInput = it },
                    label = { Text(strings.adminBlockedAccessLabel) },
                    modifier = Modifier.fillMaxWidth().testTag("admin_blocked_access_input"),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = blockedExitInput,
                    onValueChange = { blockedExitInput = it },
                    label = { Text(strings.adminBlockedExitLabel) },
                    modifier = Modifier.fillMaxWidth().testTag("admin_blocked_exit_input"),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = feeBpsInput,
                    onValueChange = { feeBpsInput = it },
                    label = { Text(strings.adminCommissionLabel) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        val fee = feeBpsInput.trim().toLongOrNull() ?: 1000L
                        onSaveGeoPolicy(blockedAccessInput, blockedExitInput, fee)
                    },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("admin_save_policy_button")
                ) {
                    Text(strings.adminSavePolicy)
                }
            }
        }

        // Open Reports Queue
        if (reports.isNotEmpty()) {
            item {
                Column(modifier = Modifier.widthIn(max = 640.dp)) {
                    SectionHeader(title = "${strings.adminModerationQueue} (${reports.count { it.status == "OPEN" }})")
                }
            }
            items(reports, key = { it.id }) { report ->
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(report.reason, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                            Text(
                                text = "Listing: ${report.listingId} • ${report.details.orEmpty()}",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.cardSecondaryContentColor
                            )
                        }
                        StatusBadge(
                            text = report.status,
                            color = if (report.status == "OPEN") CrimsonAlert else EmeraldSafe
                        )
                    }
                    if (report.status == "OPEN") {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onResolveReport(report.id, "RESOLVED") }) {
                                Text(strings.adminResolveBtn)
                            }
                            OutlinedButton(onClick = { onModerateListing(report.listingId, "REMOVED", false) }) {
                                Text(strings.adminRemoveListingBtn, color = CrimsonAlert)
                            }
                        }
                    }
                }
            }
        }

        // All Marketplace Listings Moderation
        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = String.format(strings.adminAllListingsFormat, listings.size))
            }
        }
        items(listings, key = { it.id }) { listing ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(listing.title, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                        Text(
                            text = "${listing.sellerName} • ${listing.protocol} • ${String.format(strings.adminReportsCountFormat, listing.reportCount)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    StatusBadge(
                        text = listing.moderationStatus,
                        color = when (listing.moderationStatus) {
                            "APPROVED" -> EmeraldSafe
                            "PENDING_REVIEW" -> AmberWarn
                            else -> CrimsonAlert
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onModerateListing(listing.id, "APPROVED", true) }) {
                        Text(strings.adminApproveBtn)
                    }
                    Button(
                        onClick = { onModerateListing(listing.id, "REMOVED", false) },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert)
                    ) {
                        Text(strings.adminRemoveBtn)
                    }
                }
            }
        }

        // Audit Events Log
        if (auditEvents.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.adminAuditEvents, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Spacer(Modifier.height(6.dp))
                    auditEvents.sortedByDescending { it.createdAt?.seconds ?: 0L }.take(10).forEach { ev ->
                        val ts = ev.createdAt?.toDate()?.time?.let { LocaleFormatters.formatDateTime(it, language) } ?: "—"
                        Text(
                            text = "[$ts] ${ev.action} • ${ev.targetCollection}/${ev.targetId.take(10)} • ${ev.summary}",
                            style = MonoMetricStyle,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                }
            }
        }
    }
}
