package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplacePurchaseDoc
import com.example.data.model.PaymentProvider
import com.example.data.model.VpsSpecInput
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.LocaleFormatters
import com.example.i18n.localized
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.util.GuestModeUiCopy
import com.google.firebase.auth.FirebaseUser

@Composable
fun MarketplaceListingDetailDialog(
    language: AppLanguage,
    listing: MarketplaceListingDoc,
    currentUser: FirebaseUser?,
    isPaymentBackendConfigured: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSignInGoogle: () -> Unit,
    onPurchase: (PaymentProvider) -> Unit,
    onReport: () -> Unit,
    onContactSeller: () -> Unit = {}
) {
    val strings = LocalGoatStrings.current
    var selectedProvider by remember { mutableStateOf(PaymentProvider.STRIPE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularFlagBadge(countryCode = listing.countryCode, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(listing.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${listing.protocol} • ${listing.city}, ${listing.countryName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(
                        text = if (listing.isFree || listing.priceCents == 0L) {
                            strings.marketFilterFree
                        } else {
                            LocaleFormatters.formatCurrency(listing.priceCents, listing.currency, language)
                        },
                        color = if (listing.isFree) EmeraldSafe else CyanElectric
                    )
                    StatusBadge(
                        text = if (listing.verifiedEndpoint) strings.marketVerified else strings.marketUnverified,
                        color = if (listing.verifiedEndpoint) EmeraldSafe else AmberWarn
                    )
                }

                Text(listing.description, style = MaterialTheme.typography.bodySmall)
                Text(
                    text = "${listing.sellerName} • ★ ${LocaleFormatters.formatDecimal(listing.sellerRatingAvg, language)} (${listing.sellerRatingCount})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strings.marketSecretsLockedNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (listing.category == MarketplaceCategory.VPS_VDS.name) {
                    VpsListingSpecsSection(listing)
                }

                if (currentUser != null && currentUser.uid != listing.sellerId) {
                    OutlinedButton(
                        onClick = onContactSeller,
                        modifier = Modifier.fillMaxWidth().testTag("contact_seller_btn")
                    ) {
                        Text(strings.mktContactSellerBtn)
                    }
                }

                if (!listing.isFree && listing.priceCents > 0L) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedProvider == PaymentProvider.STRIPE,
                            onClick = { selectedProvider = PaymentProvider.STRIPE },
                            label = { Text(strings.payStripeTitle) }
                        )
                        FilterChip(
                            selected = selectedProvider == PaymentProvider.PAYPAL,
                            onClick = { selectedProvider = PaymentProvider.PAYPAL },
                            label = { Text(strings.payPayPalTitle) }
                        )
                    }
                    if (!isPaymentBackendConfigured) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.payBackendNotConfigured,
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarn
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (currentUser == null) {
                if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                    Button(onClick = onSignInGoogle) {
                        Text(strings.settingsSignInGoogle)
                    }
                } else {
                    OutlinedButton(onClick = {}, enabled = false) {
                        Text(GuestModeUiCopy.signInDisabledButtonLabel(language))
                    }
                }
            } else if (listing.isFree || listing.priceCents == 0L) {
                Button(
                    onClick = { onPurchase(PaymentProvider.FREE) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("claim_free_listing_btn")
                ) {
                    Text(strings.marketClaimFree)
                }
            } else {
                Button(
                    onClick = { onPurchase(selectedProvider) },
                    enabled = !isBusy,
                    modifier = Modifier.testTag("checkout_paid_listing_btn")
                ) {
                    Text(strings.marketBuyNow)
                }
            }
        },
        dismissButton = {
            Row {
                if (currentUser != null) {
                    TextButton(onClick = onReport) {
                        Icon(Icons.Rounded.Flag, contentDescription = null, tint = CrimsonAlert, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.marketReportListing, color = CrimsonAlert)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(strings.cancel)
                }
            }
        }
    )
}

@Composable
fun MarketplaceListingEditorDialog(
    existing: MarketplaceListingDoc?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        description: String,
        category: MarketplaceCategory,
        protocol: String,
        countryCode: String,
        countryName: String,
        city: String,
        priceCents: Long,
        currency: String,
        isFree: Boolean,
        active: Boolean,
        ownershipAttested: Boolean,
        secretConfigRaw: String,
        vpsSpecs: VpsSpecInput?
    ) -> Unit
) {
    val strings = LocalGoatStrings.current
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var category by remember {
        mutableStateOf(
            enumValues<MarketplaceCategory>().firstOrNull { it.name == existing?.category }
                ?: MarketplaceCategory.SOCKS
        )
    }
    var protocol by remember { mutableStateOf(existing?.protocol ?: category.protocols.first()) }
    var countryCode by remember { mutableStateOf(existing?.countryCode ?: "TR") }
    var countryName by remember { mutableStateOf(existing?.countryName ?: "Türkiye") }
    var city by remember { mutableStateOf(existing?.city ?: "Istanbul") }
    var isFree by remember { mutableStateOf(existing?.isFree ?: true) }
    var priceText by remember {
        mutableStateOf(
            if (existing != null && !existing.isFree) String.format("%.2f", existing.priceCents / 100.0)
            else "2.99"
        )
    }
    var currency by remember { mutableStateOf(existing?.currency ?: "USD") }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    var attested by remember { mutableStateOf(existing?.ownershipAttested ?: false) }
    var secretRaw by remember { mutableStateOf("") }
    var vpsSpecs by remember {
        mutableStateOf(
            VpsSpecInput(
                cpuCores = existing?.cpuCores?.takeIf { it > 0 } ?: 2,
                ramGb = existing?.ramGb?.takeIf { it > 0 } ?: 4,
                storageGb = existing?.storageGb?.takeIf { it > 0 } ?: 60,
                storageType = existing?.storageType?.ifBlank { "NVMe" } ?: "NVMe",
                networkSpeed = existing?.networkSpeed?.ifBlank { "1 Gbps" } ?: "1 Gbps",
                trafficAllowance = existing?.trafficAllowance?.ifBlank { "Unlimited" } ?: "Unlimited",
                datacenterLocation = existing?.datacenterLocation.orEmpty(),
                virtualizationType = existing?.virtualizationType?.ifBlank { "KVM" } ?: "KVM",
                availableOs = existing?.availableOs?.ifBlank { "Ubuntu 24.04 / Debian 12" } ?: "Ubuntu 24.04 / Debian 12",
                rootAccessIncluded = existing?.rootAccessIncluded ?: true,
                billingPeriod = existing?.billingPeriod?.ifBlank { "Monthly" } ?: "Monthly",
                supportDetails = existing?.supportDetails.orEmpty(),
                termsOfService = existing?.termsOfService.orEmpty(),
                availabilityStatus = existing?.availabilityStatus?.ifBlank { "IN_STOCK" } ?: "IN_STOCK"
            )
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) strings.marketCreateListing else strings.edit) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errorMsg = null },
                    label = { Text(strings.marketListingTitleField) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("seller_listing_title_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; errorMsg = null },
                    label = { Text(strings.marketListingDescField) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MarketplaceCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                protocol = cat.protocols.first()
                            },
                            label = { Text(cat.localized(strings)) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = countryCode,
                        onValueChange = { countryCode = it.uppercase().take(2) },
                        label = { Text("ISO") },
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    OutlinedTextField(
                        value = countryName,
                        onValueChange = { countryName = it },
                        label = { Text(strings.marketListingCountryField) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text(strings.marketListingCityField) },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.marketFilterFree)
                    Switch(checked = isFree, onCheckedChange = { isFree = it })
                }
                if (!isFree) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it },
                            label = { Text(strings.marketListingPriceField) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = currency,
                            onValueChange = { currency = it.uppercase().take(3) },
                            label = { Text(strings.marketListingCurrencyField) },
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                }
                if (category == MarketplaceCategory.VPS_VDS) {
                    VpsListingEditorFields(value = vpsSpecs, onChange = { vpsSpecs = it })
                }
                OutlinedTextField(
                    value = secretRaw,
                    onValueChange = { secretRaw = it; errorMsg = null },
                    label = {
                        Text(
                            if (existing == null) strings.marketListingSecretField
                            else strings.marketReplacePayloadOpt
                        )
                    },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("seller_listing_secret_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = attested, onCheckedChange = { attested = it })
                    Text(strings.marketOwnershipAttestation, style = MaterialTheme.typography.bodySmall)
                }
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    val priceCents = if (isFree) 0L else {
                        ((priceText.toDoubleOrNull() ?: 0.0) * 100.0).toLong()
                    }
                    when {
                        title.trim().length < 3 -> errorMsg = strings.marketTitleValidationErr
                        !attested -> errorMsg = strings.marketOwnershipAttestation
                        existing == null && secretRaw.trim().length < 6 -> errorMsg = strings.marketSecretValidationErr
                        !isFree && priceCents < 50L -> errorMsg = strings.marketPriceValidationErr
                        else -> onSave(
                            title, description.ifBlank { "$protocol configuration" },
                            category, protocol, countryCode, countryName, city,
                            priceCents, currency, isFree, active, attested, secretRaw,
                            if (category == MarketplaceCategory.VPS_VDS) vpsSpecs else null
                        )
                    }
                },
                modifier = Modifier.testTag("seller_listing_save_btn")
            ) {
                Text(strings.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
fun MarketplaceReportDialog(
    listing: MarketplaceListingDoc,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit
) {
    val strings = LocalGoatStrings.current
    var reason by remember { mutableStateOf("Broken / Unreachable Endpoint") }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.marketReportListing}: ${listing.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text(strings.marketListingReasonField) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text(strings.marketListingDetailsField) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(reason, details) }) {
                Text(strings.marketReportListing)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}

@Composable
fun MarketplaceReviewDialog(
    purchase: MarketplacePurchaseDoc,
    onDismiss: () -> Unit,
    onSubmit: (stars: Int, comment: String) -> Unit
) {
    val strings = LocalGoatStrings.current
    var stars by remember { mutableIntStateOf(5) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.marketLeaveReview}: ${purchase.listingTitle}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    (1..5).forEach { s ->
                        IconButton(onClick = { stars = s }) {
                            Icon(
                                Icons.Rounded.Star,
                                contentDescription = "$s stars",
                                tint = if (s <= stars) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it },
                    label = { Text(strings.marketListingReviewField) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(stars, comment) }) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}

@Composable
fun MarketplaceDisputeDialog(
    purchase: MarketplacePurchaseDoc,
    onDismiss: () -> Unit,
    onSubmit: (reason: String) -> Unit
) {
    val strings = LocalGoatStrings.current
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${strings.marketRequestRefund}: ${purchase.listingTitle}") },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text(strings.marketListingReasonField) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = {
                if (reason.isNotBlank()) onSubmit(reason)
            }) { Text(strings.save) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
