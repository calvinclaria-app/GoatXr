package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.AuditEventDoc
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceInquiryDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplacePurchaseDoc
import com.example.data.model.MarketplaceReportDoc
import com.example.data.model.MarketplaceSortOrder
import com.example.data.model.PaymentProvider
import com.example.data.model.SellerPayoutDoc
import com.example.data.model.SellerProfileDoc
import com.example.data.model.VpsSpecInput
import com.example.data.remote.GeoPolicyConfig
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.i18n.LocaleFormatters
import com.example.i18n.localized
import com.example.ui.components.CircularFlagBadge
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.TurquoiseVivid
import com.example.ui.theme.VioletAura
import com.example.util.GuestModeUiCopy
import com.google.firebase.auth.FirebaseUser

enum class MarketplaceTab {
    BROWSE, SELLER, BUYER, ADMIN
}

@Composable
fun MarketplaceScreen(
    language: AppLanguage,
    currentUser: FirebaseUser?,
    isAdmin: Boolean,
    publicListings: List<MarketplaceListingDoc>,
    featuredSellers: List<SellerProfileDoc>,
    sellerProfile: SellerProfileDoc?,
    sellerListings: List<MarketplaceListingDoc>,
    buyerPurchases: List<MarketplacePurchaseDoc>,
    sellerPurchases: List<MarketplacePurchaseDoc>,
    sellerPayouts: List<SellerPayoutDoc>,
    buyerInquiries: List<MarketplaceInquiryDoc>,
    sellerInquiries: List<MarketplaceInquiryDoc>,
    favoriteIds: Set<String>,
    adminListings: List<MarketplaceListingDoc>,
    adminReports: List<MarketplaceReportDoc>,
    auditEvents: List<AuditEventDoc>,
    geoPolicy: GeoPolicyConfig,
    isPaymentBackendConfigured: Boolean,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onSaveListing: (
        existingId: String?,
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
    ) -> Unit,
    onSendInquiry: (MarketplaceListingDoc, String, String) -> Unit,
    onReplyInquiry: (MarketplaceInquiryDoc, String, Boolean) -> Unit,
    onToggleListingActive: (MarketplaceListingDoc) -> Unit,
    onDeleteListing: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onPurchaseListing: (MarketplaceListingDoc, PaymentProvider) -> Unit,
    onDeliverPurchase: (MarketplacePurchaseDoc) -> Unit,
    onRequestRefundOrDispute: (String, String) -> Unit,
    onSubmitReview: (MarketplacePurchaseDoc, Int, String) -> Unit,
    onReportListing: (MarketplaceListingDoc, String, String) -> Unit,
    onRequestStripeOnboarding: () -> Unit,
    onAdminSaveGeoPolicy: (String, String, Long) -> Unit,
    onAdminModerateListing: (String, String, Boolean) -> Unit,
    onAdminResolveReport: (String, String) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    var activeTab by remember { mutableStateOf(MarketplaceTab.BROWSE) }

    var detailListing by remember { mutableStateOf<MarketplaceListingDoc?>(null) }
    var editingListing by remember { mutableStateOf<MarketplaceListingDoc?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<MarketplaceListingDoc?>(null) }
    var inquiryTarget by remember { mutableStateOf<MarketplaceListingDoc?>(null) }
    var replyInquiryTarget by remember { mutableStateOf<MarketplaceInquiryDoc?>(null) }
    var reviewTarget by remember { mutableStateOf<MarketplacePurchaseDoc?>(null) }
    var disputeTarget by remember { mutableStateOf<MarketplacePurchaseDoc?>(null) }

    val visibleTabs = remember(isAdmin) {
        if (isAdmin) MarketplaceTab.entries else listOf(MarketplaceTab.BROWSE, MarketplaceTab.SELLER, MarketplaceTab.BUYER)
    }
    if (activeTab == MarketplaceTab.ADMIN && !isAdmin) {
        activeTab = MarketplaceTab.BROWSE
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Text(
                text = strings.marketTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = strings.marketSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        ScrollableTabRow(
            selectedTabIndex = visibleTabs.indexOf(activeTab).coerceAtLeast(0),
            edgePadding = 12.dp,
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        ) {
            visibleTabs.forEach { tab ->
                val label = when (tab) {
                    MarketplaceTab.BROWSE -> strings.marketTabBrowse
                    MarketplaceTab.SELLER -> strings.marketTabSeller
                    MarketplaceTab.BUYER -> strings.marketTabBuyer
                    MarketplaceTab.ADMIN -> strings.marketTabAdmin
                }
                Tab(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    text = {
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("market_tab_${tab.name.lowercase()}")
                )
            }
        }

        when (activeTab) {
            MarketplaceTab.BROWSE -> BrowseMarketplaceTab(
                language = language,
                currentUser = currentUser,
                listings = publicListings,
                featuredSellers = featuredSellers,
                favoriteIds = favoriteIds,
                onSignInGoogle = onSignInGoogle,
                onOpenDetail = { detailListing = it },
                onToggleFavorite = { l ->
                    if (currentUser == null) onSignInGoogle()
                    else onToggleFavorite(l.id, l.id in favoriteIds)
                }
            )

            MarketplaceTab.SELLER -> SellerHubTab(
                language = language,
                currentUser = currentUser,
                sellerProfile = sellerProfile,
                sellerListings = sellerListings,
                sellerPurchases = sellerPurchases,
                sellerPayouts = sellerPayouts,
                sellerInquiries = sellerInquiries,
                isBusy = isBusy,
                onSignInGoogle = onSignInGoogle,
                onOpenCreate = {
                    editingListing = null
                    showCreateEditor = true
                },
                onEditListing = {
                    editingListing = it
                    showCreateEditor = true
                },
                onToggleActive = onToggleListingActive,
                onDeleteListing = onDeleteListing,
                onStripeOnboard = onRequestStripeOnboarding,
                onOpenInquiryReply = { replyInquiryTarget = it }
            )

            MarketplaceTab.BUYER -> BuyerHubTab(
                language = language,
                currentUser = currentUser,
                purchases = buyerPurchases,
                buyerInquiries = buyerInquiries,
                isBusy = isBusy,
                onSignInGoogle = onSignInGoogle,
                onDeliverPurchase = onDeliverPurchase,
                onOpenReview = { reviewTarget = it },
                onOpenDispute = { disputeTarget = it }
            )

            MarketplaceTab.ADMIN -> if (isAdmin) {
                AdminModerationScreen(
                    language = language,
                    geoPolicy = geoPolicy,
                    listings = adminListings,
                    reports = adminReports,
                    auditEvents = auditEvents,
                    isPaymentBackendConfigured = isPaymentBackendConfigured,
                    isBusy = isBusy,
                    onSaveGeoPolicy = onAdminSaveGeoPolicy,
                    onModerateListing = onAdminModerateListing,
                    onResolveReport = onAdminResolveReport
                )
            }
        }
    }

    detailListing?.let { item ->
        MarketplaceListingDetailDialog(
            language = language,
            listing = item,
            currentUser = currentUser,
            isPaymentBackendConfigured = isPaymentBackendConfigured,
            isBusy = isBusy,
            onDismiss = { detailListing = null },
            onSignInGoogle = onSignInGoogle,
            onPurchase = { provider ->
                onPurchaseListing(item, provider)
                detailListing = null
            },
            onReport = {
                detailListing = null
                reportTarget = item
            },
            onContactSeller = {
                detailListing = null
                inquiryTarget = item
            }
        )
    }

    if (showCreateEditor) {
        MarketplaceListingEditorDialog(
            existing = editingListing,
            isBusy = isBusy,
            onDismiss = { showCreateEditor = false },
            onSave = { title, desc, cat, proto, cc, cn, city, priceCents, curr, free, active, attested, rawSecret, vpsSpecs ->
                onSaveListing(
                    editingListing?.id, title, desc, cat, proto, cc, cn, city,
                    priceCents, curr, free, active, attested, rawSecret, vpsSpecs
                )
                showCreateEditor = false
            }
        )
    }

    inquiryTarget?.let { target ->
        MarketplaceInquiryDialog(
            listing = target,
            onDismiss = { inquiryTarget = null },
            onSend = { subject, msg ->
                onSendInquiry(target, subject, msg)
                inquiryTarget = null
            }
        )
    }

    replyInquiryTarget?.let { inquiry ->
        MarketplaceInquiryReplyDialog(
            inquiry = inquiry,
            onDismiss = { replyInquiryTarget = null },
            onReply = { replyText, closeAfter ->
                onReplyInquiry(inquiry, replyText, closeAfter)
                replyInquiryTarget = null
            }
        )
    }

    reportTarget?.let { target ->
        MarketplaceReportDialog(
            listing = target,
            onDismiss = { reportTarget = null },
            onSubmit = { reason, details ->
                onReportListing(target, reason, details)
                reportTarget = null
            }
        )
    }

    reviewTarget?.let { purchase ->
        MarketplaceReviewDialog(
            purchase = purchase,
            onDismiss = { reviewTarget = null },
            onSubmit = { stars, comment ->
                onSubmitReview(purchase, stars, comment)
                reviewTarget = null
            }
        )
    }

    disputeTarget?.let { purchase ->
        MarketplaceDisputeDialog(
            purchase = purchase,
            onDismiss = { disputeTarget = null },
            onSubmit = { reason ->
                onRequestRefundOrDispute(purchase.id, reason)
                disputeTarget = null
            }
        )
    }
}

@Composable
private fun BrowseMarketplaceTab(
    language: AppLanguage,
    currentUser: FirebaseUser?,
    listings: List<MarketplaceListingDoc>,
    featuredSellers: List<SellerProfileDoc>,
    favoriteIds: Set<String>,
    onSignInGoogle: () -> Unit,
    onOpenDetail: (MarketplaceListingDoc) -> Unit,
    onToggleFavorite: (MarketplaceListingDoc) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MarketplaceCategory?>(null) }
    var freeFilter by remember { mutableStateOf<Boolean?>(null) } // null = All, true = Free, false = Paid
    var sortOrder by remember { mutableStateOf(MarketplaceSortOrder.NEWEST) }
    var minRamGb by remember { mutableStateOf(0) }
    var selectedVirt by remember { mutableStateOf<String?>(null) }

    val filtered = remember(listings, query, selectedCategory, freeFilter, sortOrder, minRamGb, selectedVirt) {
        listings.filter { item ->
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.countryName.contains(query, ignoreCase = true) ||
                item.city.contains(query, ignoreCase = true) ||
                item.protocol.contains(query, ignoreCase = true) ||
                item.datacenterLocation.contains(query, ignoreCase = true)
            val matchesCat = selectedCategory == null || item.category == selectedCategory?.name
            val matchesPrice = when (freeFilter) {
                null -> true
                true -> item.isFree || item.priceCents == 0L
                false -> !item.isFree && item.priceCents > 0L
            }
            val matchesVps = if (selectedCategory == MarketplaceCategory.VPS_VDS) {
                val ramOk = minRamGb == 0 || item.ramGb >= minRamGb
                val virtOk = selectedVirt == null ||
                    item.virtualizationType.contains(selectedVirt!!, ignoreCase = true) ||
                    item.storageType.contains(selectedVirt!!, ignoreCase = true)
                ramOk && virtOk
            } else true
            matchesQuery && matchesCat && matchesPrice && matchesVps
        }.let { list ->
            when (sortOrder) {
                MarketplaceSortOrder.NEWEST -> list.sortedByDescending { it.createdAt?.seconds ?: 0L }
                MarketplaceSortOrder.POPULAR -> list.sortedByDescending { it.salesCount }
                MarketplaceSortOrder.PRICE_LOW -> list.sortedBy { if (it.isFree) 0L else it.priceCents }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (currentUser == null) {
            item {
                GoatGlassCard(
                    modifier = Modifier.widthIn(max = 640.dp),
                    highlightBorder = AmberWarn.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                                strings.marketGuestNotice
                            } else {
                                GuestModeUiCopy.marketplaceBrowseGuestNote(language)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor,
                            modifier = Modifier.weight(1f)
                        )
                        if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = onSignInGoogle, modifier = Modifier.testTag("market_guest_signin_btn")) {
                                Text(strings.settingsSignInGoogle, maxLines = 1)
                            }
                        } else {
                            Spacer(Modifier.width(8.dp))
                            StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                        }
                    }
                }
            }
        }

        // Search, Category, Price & Sort Controls
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("marketplace_search_input"),
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text(strings.marketSearchPlaceholder) },
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text(strings.marketFilterAll) }
                        )
                    }
                    items(MarketplaceCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat.localized(strings)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = freeFilter == null,
                            onClick = { freeFilter = null },
                            label = { Text(strings.marketFilterAll) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = freeFilter == true,
                            onClick = { freeFilter = true },
                            label = { Text(strings.marketFilterFree) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = freeFilter == false,
                            onClick = { freeFilter = false },
                            label = { Text(strings.marketFilterPaid) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = sortOrder == MarketplaceSortOrder.NEWEST,
                            onClick = { sortOrder = MarketplaceSortOrder.NEWEST },
                            label = { Text(strings.marketSortNewest) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = sortOrder == MarketplaceSortOrder.POPULAR,
                            onClick = { sortOrder = MarketplaceSortOrder.POPULAR },
                            label = { Text(strings.marketSortPopular) }
                        )
                    }
                    item {
                        FilterChip(
                            selected = sortOrder == MarketplaceSortOrder.PRICE_LOW,
                            onClick = { sortOrder = MarketplaceSortOrder.PRICE_LOW },
                            label = { Text(strings.marketSortPriceLow) }
                        )
                    }
                }
                if (selectedCategory == MarketplaceCategory.VPS_VDS) {
                    VpsQuickFilterRow(
                        minRamGb = minRamGb,
                        onMinRamChange = { minRamGb = it },
                        selectedVirt = selectedVirt,
                        onVirtChange = { selectedVirt = it }
                    )
                }
            }
        }

        if (featuredSellers.isNotEmpty()) {
            item {
                Column(modifier = Modifier.widthIn(max = 640.dp)) {
                    SectionHeader(title = strings.marketFeaturedSellers)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(featuredSellers.take(8), key = { it.id }) { seller ->
                            GoatGlassCard(
                                modifier = Modifier.width(190.dp),
                                contentPadding = 12.dp
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = seller.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = tokens.cardContentColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (seller.verifiedSeller) {
                                        Icon(
                                            Icons.Rounded.Verified,
                                            contentDescription = strings.marketVerified,
                                            tint = EmeraldSafe,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                val avg = if (seller.ratingCount > 0) seller.ratingSum.toDouble() / seller.ratingCount else 0.0
                                Text(
                                    text = "★ ${LocaleFormatters.formatDecimal(avg, language)} (${seller.ratingCount}) • ${String.format(strings.marketFeaturedSalesFormat, seller.completedSales)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.cardSecondaryContentColor
                                )
                            }
                        }
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(
                        text = strings.marketTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.cardContentColor
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                            strings.marketSecretsLockedNotice
                        } else {
                            GuestModeUiCopy.marketplaceEmptyGuestNote(language)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.cardSecondaryContentColor
                    )
                }
            }
        }

        items(filtered, key = { it.id }) { item ->
            val isFav = item.id in favoriteIds
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("marketplace_listing_${item.id}"),
                onClick = { onOpenDetail(item) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularFlagBadge(countryCode = item.countryCode, size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.cardContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val cityLabel = if (item.city.isBlank() || item.city.equals("Unknown", ignoreCase = true)) strings.valueUnknown else item.city
                        val countryLabel = if (item.countryName.isBlank() || item.countryName.equals("Unknown", ignoreCase = true)) strings.valueUnknown else item.countryName
                        Text(
                            text = "${item.protocol} • $cityLabel, $countryLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(item) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings.locFilterFavorites,
                            tint = if (isFav) CrimsonAlert else tokens.cardSecondaryContentColor
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardSecondaryContentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.category == MarketplaceCategory.VPS_VDS.name && (item.cpuCores > 0 || item.ramGb > 0)) {
                    Spacer(Modifier.height(6.dp))
                    StatusBadge(
                        text = "${item.cpuCores} vCPU • ${item.ramGb}GB RAM • ${item.storageGb}GB ${item.storageType}",
                        color = CyanElectric
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge(
                            text = if (item.isFree || item.priceCents == 0L) {
                                strings.marketFilterFree
                            } else {
                                LocaleFormatters.formatCurrency(item.priceCents, item.currency, language)
                            },
                            color = if (item.isFree) EmeraldSafe else CyanElectric
                        )
                        StatusBadge(
                            text = if (item.verifiedEndpoint) strings.marketVerified else strings.marketUnverified,
                            color = if (item.verifiedEndpoint) TurquoiseVivid else AmberWarn
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Star,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "${LocaleFormatters.formatDecimal(item.sellerRatingAvg, language)} • ${item.salesCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SellerHubTab(
    language: AppLanguage,
    currentUser: FirebaseUser?,
    sellerProfile: SellerProfileDoc?,
    sellerListings: List<MarketplaceListingDoc>,
    sellerPurchases: List<MarketplacePurchaseDoc>,
    sellerPayouts: List<SellerPayoutDoc>,
    sellerInquiries: List<MarketplaceInquiryDoc>,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onOpenCreate: () -> Unit,
    onEditListing: (MarketplaceListingDoc) -> Unit,
    onToggleActive: (MarketplaceListingDoc) -> Unit,
    onDeleteListing: (String) -> Unit,
    onStripeOnboard: () -> Unit,
    onOpenInquiryReply: (MarketplaceInquiryDoc) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current

    if (currentUser == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            GoatGlassCard(modifier = Modifier.widthIn(max = 520.dp)) {
                Icon(Icons.Rounded.Storefront, contentDescription = null, tint = CyanElectric, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                    Text(strings.marketSignInRequired, style = MaterialTheme.typography.titleMedium, color = tokens.cardContentColor)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onSignInGoogle, modifier = Modifier.testTag("seller_signin_button")) {
                        Text(strings.settingsSignInGoogle)
                    }
                } else {
                    StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = GuestModeUiCopy.marketplaceSellerGuestNote(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.cardContentColor
                    )
                }
            }
        }
        return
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
                    title = strings.marketSellerStatsTitle,
                    subtitle = sellerProfile?.displayName ?: currentUser.displayName ?: strings.marketSellerDefault,
                    trailing = {
                        Button(
                            onClick = onOpenCreate,
                            modifier = Modifier.testTag("create_marketplace_listing_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.marketCreateListing, maxLines = 1)
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                val activeCount = sellerListings.count { it.active }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketTotalListings,
                        value = sellerListings.size.toString()
                    )
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketActiveListings,
                        value = activeCount.toString()
                    )
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketSalesCount,
                        value = (sellerProfile?.completedSales ?: sellerPurchases.count { it.paymentStatus == "PAID" }.toLong()).toString()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketTotalRevenue,
                        value = LocaleFormatters.formatCurrency(sellerProfile?.totalRevenueCents ?: 0L, "USD", language)
                    )
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketPendingPayout,
                        value = LocaleFormatters.formatCurrency(sellerProfile?.pendingBalanceCents ?: 0L, "USD", language)
                    )
                    StatMiniBox(
                        modifier = Modifier.weight(1f),
                        label = strings.marketAvailableBalance,
                        value = LocaleFormatters.formatCurrency(sellerProfile?.availableBalanceCents ?: 0L, "USD", language)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.marketPayoutSetup, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                        Text(
                            text = "Stripe: ${sellerProfile?.stripeConnectStatus ?: "NOT_CONNECTED"} • PayPal: ${sellerProfile?.paypalMerchantStatus ?: "NOT_CONNECTED"}",
                            style = MonoMetricStyle,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    OutlinedButton(onClick = onStripeOnboard, enabled = !isBusy) {
                        Text(strings.marketStripeConnectBtn, maxLines = 1)
                    }
                }
            }
        }

        items(sellerListings, key = { it.id }) { listing ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(listing.title, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                        Text(
                            text = "${listing.protocol} • ${if (listing.isFree) strings.marketFilterFree else LocaleFormatters.formatCurrency(listing.priceCents, listing.currency, language)} • ${listing.moderationStatus}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                    StatusBadge(
                        text = if (listing.active) strings.marketActive else strings.marketPaused,
                        color = if (listing.active) EmeraldSafe else AmberWarn
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onEditListing(listing) }) {
                        Text(strings.edit)
                    }
                    OutlinedButton(onClick = { onToggleActive(listing) }) {
                        Icon(
                            if (listing.active) Icons.Rounded.PauseCircle else Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (listing.active) strings.marketPaused else strings.marketActive)
                    }
                    IconButton(onClick = { onDeleteListing(listing.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = strings.delete, tint = CrimsonAlert)
                    }
                }
            }
        }

        if (sellerInquiries.isNotEmpty()) {
            item {
                InquiriesLedgerCard(
                    inquiries = sellerInquiries,
                    isSellerView = true,
                    onOpenReply = onOpenInquiryReply,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }

        if (sellerPayouts.isNotEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.marketPayoutLedger, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Spacer(Modifier.height(6.dp))
                    sellerPayouts.forEach { p ->
                        Text(
                            text = "${p.provider} • ${LocaleFormatters.formatCurrency(p.amountCents, p.currency, language)} • ${p.status}",
                            style = MonoMetricStyle,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BuyerHubTab(
    language: AppLanguage,
    currentUser: FirebaseUser?,
    purchases: List<MarketplacePurchaseDoc>,
    buyerInquiries: List<MarketplaceInquiryDoc>,
    isBusy: Boolean,
    onSignInGoogle: () -> Unit,
    onDeliverPurchase: (MarketplacePurchaseDoc) -> Unit,
    onOpenReview: (MarketplacePurchaseDoc) -> Unit,
    onOpenDispute: (MarketplacePurchaseDoc) -> Unit
) {
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current

    if (currentUser == null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            GoatGlassCard(modifier = Modifier.widthIn(max = 520.dp)) {
                Icon(Icons.Rounded.ShoppingBag, contentDescription = null, tint = TurquoiseVivid, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(8.dp))
                if (BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
                    Text(strings.marketSignInRequired, style = MaterialTheme.typography.titleMedium, color = tokens.cardContentColor)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = onSignInGoogle) {
                        Text(strings.settingsSignInGoogle)
                    }
                } else {
                    StatusBadge(text = strings.accGuestBadge, color = AmberWarn)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = GuestModeUiCopy.marketplaceBuyerGuestNote(language),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.cardContentColor
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = strings.marketPurchasedProfiles)
            }
        }

        if (purchases.isEmpty()) {
            item {
                GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                    Text(strings.marketPurchasedProfiles, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                    Spacer(Modifier.height(4.dp))
                    Text(strings.marketSecretsLockedNotice, style = MaterialTheme.typography.bodySmall, color = tokens.cardSecondaryContentColor)
                }
            }
        }

        items(purchases, key = { it.id }) { purchase ->
            val statusLabel = when (purchase.paymentStatus) {
                "PAID" -> strings.payOrderPaid
                "PENDING" -> strings.payOrderPending
                "FAILED" -> strings.payOrderFailed
                "CANCELED" -> strings.payOrderCanceled
                "REFUNDED" -> strings.payOrderRefunded
                "DISPUTED" -> strings.payOrderDisputed
                else -> purchase.paymentStatus
            }
            val badgeColor = when (purchase.paymentStatus) {
                "PAID" -> EmeraldSafe
                "PENDING" -> AmberWarn
                "REFUNDED", "CANCELED" -> VioletAura
                else -> CrimsonAlert
            }
            val unlocked = purchase.paymentStatus == "PAID" && purchase.deliveryStatus == "DELIVERED"

            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        CircularFlagBadge(countryCode = purchase.countryCode, size = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(purchase.listingTitle, style = MaterialTheme.typography.titleSmall, color = tokens.cardContentColor)
                            Text(
                                text = "${purchase.protocol} • ${purchase.paymentProvider} • ${if (purchase.amountCents == 0L) strings.marketFilterFree else LocaleFormatters.formatCurrency(purchase.amountCents, purchase.currency, language)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.cardSecondaryContentColor
                            )
                        }
                    }
                    StatusBadge(text = statusLabel, color = badgeColor)
                }

                Spacer(Modifier.height(10.dp))
                if (unlocked) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onDeliverPurchase(purchase) },
                            enabled = !isBusy,
                            modifier = Modifier.testTag("deliver_purchase_${purchase.id}")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.marketDeliverToGoatXr, maxLines = 1)
                        }
                        if (!purchase.reviewed) {
                            OutlinedButton(onClick = { onOpenReview(purchase) }) {
                                Text(strings.marketLeaveReview)
                            }
                        }
                        if (purchase.amountCents > 0L) {
                            OutlinedButton(onClick = { onOpenDispute(purchase) }) {
                                Text(strings.marketRequestRefund)
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.marketSecretsLockedNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.cardSecondaryContentColor
                        )
                    }
                }
            }
        }

        if (buyerInquiries.isNotEmpty()) {
            item {
                InquiriesLedgerCard(
                    inquiries = buyerInquiries,
                    isSellerView = false,
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }
    }
}

@Composable
private fun StatMiniBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String
) {
    val tokens = LocalGoatTokens.current
    Column(modifier = modifier.padding(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.cardSecondaryContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MonoMetricStyle.copy(fontWeight = FontWeight.Bold),
            color = tokens.cardContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
