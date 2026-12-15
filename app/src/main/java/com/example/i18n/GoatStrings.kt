package com.example.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

@Immutable
data class GoatStrings(
    val languageCode: String,
    val slogan: String,
    val noAdsPromise: String,
    // Bottom navigation & tabs
    val navHome: String,
    val navLocations: String,
    val navMarketplace: String,
    val navProxy: String,
    val navProtocols: String,
    val navSettings: String,
    // Connection states & dashboard
    val stateDisconnected: String,
    val stateConnecting: String,
    val stateConnected: String,
    val stateReconnecting: String,
    val stateDisconnecting: String,
    val stateError: String,
    val btnConnect: String,
    val btnDisconnect: String,
    val btnConnecting: String,
    val btnChangeServer: String,
    val noServerSelected: String,
    val selectProfilePrompt: String,
    val labelDuration: String,
    val labelPublicIp: String,
    val labelTunnelSecurity: String,
    val labelDownloadSpeed: String,
    val labelUploadSpeed: String,
    val labelSessionActivity: String,
    val labelDnsResolver: String,
    val valueUnknown: String,
    val valueIdle: String,
    val recentVerifiedSessions: String,
    val quickAccessTitle: String,
    val connectedToFormat: String,
    val vpnExitBadge: String,
    val physicalVsExitNote: String,
    val freeTierBadge: String,
    // Geo Access Policy
    val geoBlockedTitle: String,
    val geoBlockedMessage: String,
    val geoBlockedFootnote: String,
    val geoErrorTitle: String,
    val geoErrorMessage: String,
    val geoRetryButton: String,
    val geoAppealTitle: String,
    val geoAppealHint: String,
    val geoAppealSubmit: String,
    val geoAppealSubmitted: String,
    val geoCheckingRegion: String,
    val geoExitBlockedError: String,
    // Marketplace
    val marketTitle: String,
    val marketSubtitle: String,
    val marketTabBrowse: String,
    val marketTabSeller: String,
    val marketTabBuyer: String,
    val marketTabAdmin: String,
    val marketSearchPlaceholder: String,
    val marketFilterAll: String,
    val marketFilterFree: String,
    val marketFilterPaid: String,
    val marketSortNewest: String,
    val marketSortPopular: String,
    val marketSortPriceLow: String,
    val marketFeaturedSellers: String,
    val marketCreateListing: String,
    val marketSignInRequired: String,
    val marketGuestNotice: String,
    val marketBuyNow: String,
    val marketClaimFree: String,
    val marketReportListing: String,
    val marketActive: String,
    val marketPaused: String,
    val marketVerified: String,
    val marketUnverified: String,
    val marketSecretsLockedNotice: String,
    val marketOwnershipAttestation: String,
    val marketSellerStatsTitle: String,
    val marketTotalListings: String,
    val marketActiveListings: String,
    val marketSalesCount: String,
    val marketTotalRevenue: String,
    val marketPendingPayout: String,
    val marketAvailableBalance: String,
    val marketPayoutSetup: String,
    val marketPurchasedProfiles: String,
    val marketDeliverToGoatXr: String,
    val marketLeaveReview: String,
    val marketRequestRefund: String,
    // Payments & Admin
    val payStripeTitle: String,
    val payPayPalTitle: String,
    val payBackendNotConfigured: String,
    val payOrderPending: String,
    val payOrderPaid: String,
    val payOrderFailed: String,
    val payOrderCanceled: String,
    val payOrderRefunded: String,
    val payOrderDisputed: String,
    val adminPanelTitle: String,
    val adminPolicyEditor: String,
    val adminBlockedAccessLabel: String,
    val adminBlockedExitLabel: String,
    val adminCommissionLabel: String,
    val adminSavePolicy: String,
    val adminAuditEvents: String,
    val adminModerationQueue: String,
    // Settings & Theme
    val settingsTitle: String,
    val settingsSubtitle: String,
    val settingsLanguageTitle: String,
    val settingsLanguageSubtitle: String,
    val settingsAppearanceTitle: String,
    val settingsThemeModeTitle: String,
    val settingsThemeSystem: String,
    val settingsThemeDark: String,
    val settingsThemeLight: String,
    val settingsThemeColored: String,
    val settingsCardColorTitle: String,
    val settingsGuestLabel: String,
    val settingsGoogleLinked: String,
    val settingsSignInGoogle: String,
    val settingsSignOut: String,
    val settingsBack: String,
    // General & Errors
    val cancel: String,
    val save: String,
    val delete: String,
    val edit: String,
    val test: String,
    val refresh: String,
    val loading: String,
    val offlineError: String,
    val vpnNotifTitle: String,
    val vpnNotifConnecting: String,
    val vpnNotifConnectedPrefix: String
)

val LocalGoatStrings = staticCompositionLocalOf { GoatStringsRegistry.resolve(AppLanguage.TR) }

object GoatStringsRegistry {
    fun resolve(language: AppLanguage): GoatStrings {
        val raw = when (language) {
            AppLanguage.TR -> trStrings()
            AppLanguage.EN -> enStrings()
            AppLanguage.DE -> deStrings()
            AppLanguage.FR -> frStrings()
            AppLanguage.ES -> esStrings()
            AppLanguage.PT -> ptStrings()
            AppLanguage.RU -> ruStrings()
            AppLanguage.AR -> arStrings()
            AppLanguage.HI -> hiStrings()
            AppLanguage.ID -> idStrings()
            AppLanguage.ZH_CN -> zhCnStrings()
        }
        return raw
    }

    /**
     * Controlled fallback lookup: target -> EN -> TR.
     */
    fun fallbackText(primary: String?, enFallback: String?, trFallback: String): String {
        return primary?.takeIf { it.isNotBlank() }
            ?: enFallback?.takeIf { it.isNotBlank() }
            ?: trFallback
    }
}
