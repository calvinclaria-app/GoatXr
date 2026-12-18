package com.example.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.data.model.MarketplaceInquiryDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.VpsSpecInput
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.StatusBadge
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle

@Composable
fun VpsListingSpecsSection(listing: MarketplaceListingDoc) {
    val strings = LocalGoatStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Dns, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("VPS / VDS Specifications", style = MaterialTheme.typography.titleSmall, color = CyanElectric)
        }
        if (listing.cpuCores > 0 || listing.ramGb > 0 || listing.storageGb > 0) {
            Text(
                text = "${strings.mktCpuLabel}: ${listing.cpuCores} vCPU • ${strings.mktRamLabel}: ${listing.ramGb} GB • ${strings.mktStorageLabel}: ${listing.storageGb} GB ${listing.storageType}",
                style = MonoMetricStyle
            )
        }
        if (listing.networkSpeed.isNotBlank() || listing.trafficAllowance.isNotBlank()) {
            Text(
                text = "${strings.mktBandwidthLabel}: ${listing.networkSpeed} • ${listing.trafficAllowance}",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (listing.datacenterLocation.isNotBlank() || listing.virtualizationType.isNotBlank()) {
            Text(
                text = "${strings.mktDatacenterLabel}: ${listing.datacenterLocation.ifBlank { listing.city }} • ${strings.mktVirtLabel}: ${listing.virtualizationType}",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (listing.availableOs.isNotBlank()) {
            Text(
                text = "${strings.mktOsLabel}: ${listing.availableOs}",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            text = "${strings.mktRootAccessLabel}: ${if (listing.rootAccessIncluded) strings.labYes else strings.labNo} • ${strings.mktBillingLabel}: ${listing.billingPeriod.ifBlank { "Monthly" }}",
            style = MaterialTheme.typography.bodySmall
        )
        if (listing.supportDetails.isNotBlank()) {
            Text("${strings.mktSupportLabel}: ${listing.supportDetails}", style = MaterialTheme.typography.bodySmall)
        }
        if (listing.termsOfService.isNotBlank()) {
            Text("${strings.mktTosLabel}: ${listing.termsOfService}", style = MaterialTheme.typography.bodySmall)
        }
        StatusBadge(
            text = listing.availabilityStatus.ifBlank { "IN_STOCK" },
            color = if (listing.availabilityStatus == "OUT_OF_STOCK") MaterialTheme.colorScheme.error else EmeraldSafe
        )
    }
}

@Composable
fun VpsListingEditorFields(
    value: VpsSpecInput,
    onChange: (VpsSpecInput) -> Unit
) {
    val strings = LocalGoatStrings.current
    var cpuText by remember(value.cpuCores) { mutableStateOf(value.cpuCores.toString()) }
    var ramText by remember(value.ramGb) { mutableStateOf(value.ramGb.toString()) }
    var diskText by remember(value.storageGb) { mutableStateOf(value.storageGb.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = cpuText,
                onValueChange = { raw ->
                    cpuText = raw.filter { it.isDigit() }
                    onChange(value.copy(cpuCores = cpuText.toIntOrNull()?.coerceIn(1, 512) ?: value.cpuCores))
                },
                label = { Text(strings.mktCpuLabel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = ramText,
                onValueChange = { raw ->
                    ramText = raw.filter { it.isDigit() }
                    onChange(value.copy(ramGb = ramText.toIntOrNull()?.coerceIn(1, 4096) ?: value.ramGb))
                },
                label = { Text(strings.mktRamLabel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = diskText,
                onValueChange = { raw ->
                    diskText = raw.filter { it.isDigit() }
                    onChange(value.copy(storageGb = diskText.toIntOrNull()?.coerceIn(5, 100000) ?: value.storageGb))
                },
                label = { Text("GB") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = value.storageType,
                onValueChange = { onChange(value.copy(storageType = it)) },
                label = { Text(strings.mktStorageLabel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = value.virtualizationType,
                onValueChange = { onChange(value.copy(virtualizationType = it)) },
                label = { Text(strings.mktVirtLabel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = value.networkSpeed,
                onValueChange = { onChange(value.copy(networkSpeed = it)) },
                label = { Text(strings.mktBandwidthLabel) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = value.trafficAllowance,
                onValueChange = { onChange(value.copy(trafficAllowance = it)) },
                label = { Text("Traffic") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = value.datacenterLocation,
            onValueChange = { onChange(value.copy(datacenterLocation = it)) },
            label = { Text(strings.mktDatacenterLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = value.availableOs,
            onValueChange = { onChange(value.copy(availableOs = it)) },
            label = { Text(strings.mktOsLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.mktRootAccessLabel, style = MaterialTheme.typography.bodySmall)
            Switch(
                checked = value.rootAccessIncluded,
                onCheckedChange = { onChange(value.copy(rootAccessIncluded = it)) }
            )
        }
        OutlinedTextField(
            value = value.billingPeriod,
            onValueChange = { onChange(value.copy(billingPeriod = it)) },
            label = { Text(strings.mktBillingLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = value.supportDetails,
            onValueChange = { onChange(value.copy(supportDetails = it)) },
            label = { Text(strings.mktSupportLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = value.termsOfService,
            onValueChange = { onChange(value.copy(termsOfService = it)) },
            label = { Text(strings.mktTosLabel) },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun MarketplaceInquiryDialog(
    listing: MarketplaceListingDoc,
    onDismiss: () -> Unit,
    onSend: (subject: String, message: String) -> Unit
) {
    val strings = LocalGoatStrings.current
    var subject by remember { mutableStateOf("Question about ${listing.title}".take(80)) }
    var message by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.MailOutline, contentDescription = null, tint = CyanElectric)
                Spacer(Modifier.width(8.dp))
                Text(strings.mktContactSellerBtn)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(listing.title, style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("inquiry_subject_input")
                )
                OutlinedTextField(
                    value = message,
                    onValueChange = { message = it },
                    label = { Text("Message") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("inquiry_message_input")
                )
            }
        },
        confirmButton = {
            Button(
                enabled = subject.trim().length >= 2 && message.trim().length >= 3,
                onClick = { onSend(subject, message) },
                modifier = Modifier.testTag("send_inquiry_confirm_btn")
            ) {
                Text(strings.mktSendInquiryBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun MarketplaceInquiryReplyDialog(
    inquiry: MarketplaceInquiryDoc,
    onDismiss: () -> Unit,
    onReply: (replyText: String, closeInquiry: Boolean) -> Unit
) {
    val strings = LocalGoatStrings.current
    var replyText by remember { mutableStateOf(inquiry.replyMessage) }
    var closeAfter by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.mktInquiriesTitle}: ${inquiry.subject}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${inquiry.buyerName}: ${inquiry.message}", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    label = { Text("Seller Reply") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = closeAfter, onCheckedChange = { closeAfter = it })
                    Text("Mark inquiry closed", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = replyText.trim().isNotEmpty(),
                onClick = { onReply(replyText, closeAfter) }
            ) { Text(strings.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VpsQuickFilterRow(
    minRamGb: Int,
    onMinRamChange: (Int) -> Unit,
    selectedVirt: String?,
    onVirtChange: (String?) -> Unit
) {
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(0 to "Any RAM", 4 to "4+ GB", 8 to "8+ GB", 16 to "16+ GB").forEach { (gb, label) ->
            FilterChip(
                selected = minRamGb == gb,
                onClick = { onMinRamChange(gb) },
                label = { Text(label) }
            )
        }
        listOf(null to "Any Virt", "KVM" to "KVM", "NVMe" to "NVMe").forEach { (tag, label) ->
            FilterChip(
                selected = selectedVirt == tag,
                onClick = { onVirtChange(tag) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
fun InquiriesLedgerCard(
    inquiries: List<MarketplaceInquiryDoc>,
    isSellerView: Boolean,
    onOpenReply: (MarketplaceInquiryDoc) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val strings = LocalGoatStrings.current
    if (inquiries.isEmpty()) return
    com.example.ui.components.GoatGlassCard(modifier = modifier) {
        Text(strings.mktInquiriesTitle, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        inquiries.forEach { inquiry ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${inquiry.listingTitle} • ${inquiry.subject}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    StatusBadge(
                        text = inquiry.status,
                        color = if (inquiry.status == "REPLIED") EmeraldSafe else CyanElectric
                    )
                }
                Text(
                    text = if (isSellerView) "${inquiry.buyerName}: ${inquiry.message}" else inquiry.message,
                    style = MaterialTheme.typography.bodySmall
                )
                if (inquiry.replyMessage.isNotBlank()) {
                    Text(
                        text = "Reply: ${inquiry.replyMessage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldSafe
                    )
                }
                if (isSellerView && inquiry.status != "CLOSED") {
                    TextButton(
                        onClick = { onOpenReply(inquiry) },
                        modifier = Modifier.testTag("reply_inquiry_${inquiry.id}")
                    ) {
                        Text(strings.edit)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

