package com.example.i18n

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

@Immutable
data class GoatStringsCore(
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
    val offlineError: String
)

@Immutable
data class GoatStringsProxyNet(
    val vpnNotifTitle: String,
    val vpnNotifConnecting: String,
    val vpnNotifConnectedPrefix: String,
    // Proxy Hub & Auto-Ping
    val proxyTabFree: String,
    val proxyTabManual: String,
    val proxyTabMtproto: String,
    val proxyTabWebshare: String,
    val proxyTabImportExport: String,
    val proxyTabCommunity: String,
    val proxyWarningTitle: String,
    val proxyWarningBody: String,
    val proxySourcesTitle: String,
    val proxyRefreshAll: String,
    val proxyRefreshSingle: String,
    val proxyFilterSearchHint: String,
    val proxyFilterAll: String,
    val proxyFilterTcpReachable: String,
    val proxyFilterVerifiedUsable: String,
    val proxySortLowestPing: String,
    val proxySortVerifiedFirst: String,
    val proxySortFavoritesFirst: String,
    val proxyPingIdle: String,
    val proxyPingPinging: String,
    val proxyPingTimeout: String,
    val proxyPingFailed: String,
    val proxyEmptyTitle: String,
    val proxyEmptyBody: String,
    val proxySourceLabel: String,
    val proxyAnonymityLabel: String,
    val verifyUnchecked: String,
    val verifyPortReachable: String,
    val verifyHandshakeOk: String,
    val verifyAuthOk: String,
    val verifyTunnelVerified: String,
    val verifyUnavailable: String,
    val manualTitle: String,
    val manualSubtitle: String,
    val manualCreate: String,
    val manualEmptyTitle: String,
    val manualEmptyBody: String,
    val manualDialogCreateTitle: String,
    val manualDialogEditPrefix: String,
    val manualProfileName: String,
    val manualHostIp: String,
    val manualPort: String,
    val manualUsernameOpt: String,
    val manualPasswordOpt: String,
    val manualSock4UserOpt: String,
    val manualSock4NoUdpNote: String,
    val manualCustomDnsOpt: String,
    val manualSocks5UdpCheck: String,
    val manualTlsVerifyCheck: String,
    val manualNotesLabel: String,
    val manualCopiedUriFormat: String,
    val webshareTitle: String,
    val webshareSubtitle: String,
    val webshareProfileLabel: String,
    val webshareTokenLabel: String,
    val webshareSaveAndSync: String,
    val webshareProxiesSuffix: String,
    // Locations & Server Detail
    val locTitle: String,
    val locSubtitleFormat: String,
    val locLiveMonitorActive: String,
    val locLiveMonitorPaused: String,
    val locAutoCheckHint: String,
    val locLastSweepPrefix: String,
    val locIntervalLabel: String,
    val locSearchHint: String,
    val locAllCountries: String,
    val locAllSources: String,
    val locNoMatchTitle: String,
    val locNoMatchBody: String,
    val locOpenProxyHub: String,
    val locResetFilters: String,
    val locTestingBadge: String,
    val locFilterAll: String,
    val locFilterOnline: String,
    val locFilterOffline: String,
    val locFilterFavorites: String,
    val locSortDefault: String,
    val locSortLowestPing: String,
    val locSortHighestPing: String,
    val locSortRecent: String,
    val detailEndpointHost: String,
    val detailPort: String,
    val detailProtocol: String,
    val detailSource: String,
    val detailMeasuredPing: String,
    val detailReachability: String,
    val detailNetworkStatus: String,
    val detailProbeOnlyNote: String,
    val detailLastTested: String,
    val detailNotTestedYet: String,
    val detailPptpDisabled: String,
    val detailVpnNativeNotice: String,
    val detailRetest: String,
    val detailTesting: String,
    val detailEngineNa: String
)

@Immutable
data class GoatStringsProtoSettings(
    // Protocols & V2Ray Editor
    val protoTabVpnEngines: String,
    val protoTabProxyTypes: String,
    val protoTabTransport: String,
    val protoTabLegacy: String,
    val protoHonestTitle: String,
    val protoHonestBody: String,
    val protoSavedTitle: String,
    val protoSavedSubtitleFormat: String,
    val protoAddConfig: String,
    val protoConfigProbeReady: String,
    val protoProbePort: String,
    val protoVerifyEngine: String,
    val protoIntegratedTitle: String,
    val protoIntegratedSubtitle: String,
    val protoOpenProfiles: String,
    val protoTcpTitle: String,
    val protoTcpDesc: String,
    val protoUdpTitle: String,
    val protoUdpDesc: String,
    val protoLegacyBadge: String,
    val protoPptpTitle: String,
    val protoPptpDesc: String,
    val protoPptpRec: String,
    val editorCreateTitle: String,
    val editorEditPrefix: String,
    val editorSubtitle: String,
    val editorProfileNameOpt: String,
    val editorPaste: String,
    val editorImportFile: String,
    val editorFormatJson: String,
    val editorValidate: String,
    val editorClear: String,
    val editorSaveProfile: String,
    val editorValidationErrorsTitle: String,
    val editorValidatedPreviewTitle: String,
    val editorSecretsEncryptedNote: String,
    val editorNotesOpt: String,
    // MTProto & Import/Export & Community
    val mtprotoTitle: String,
    val mtprotoSubtitle: String,
    val mtprotoAdd: String,
    val mtprotoKeystoreNote: String,
    val mtprotoUriHint: String,
    val mtprotoParse: String,
    val mtprotoEmptyTitle: String,
    val mtprotoEmptyBody: String,
    val mtprotoSecretEncrypted: String,
    val mtprotoSecretMissing: String,
    val mtprotoOpenTelegram: String,
    val mtprotoNotInstalled: String,
    val mtprotoCreateTitle: String,
    val mtprotoEditTitle: String,
    val importTitle: String,
    val importSubtitle: String,
    val importExportJson: String,
    val importUrlTitle: String,
    val importAllowHttpConsent: String,
    val importUrlFetchBtn: String,
    val importGithubHtmlNotice: String,
    val importGithubConvertBtn: String,
    val importPasteTitle: String,
    val importValidatePasteBtn: String,
    val importReviewTitle: String,
    val importSelectValid: String,
    val importDropDuplicates: String,
    val importSaveSelectedFormat: String,
    val importHistoryTitle: String,
    val commTitle: String,
    val commSubtitle: String,
    val commShareBtn: String,
    val commGuestTitle: String,
    val commGuestBody: String,
    val commSearchHint: String,
    val commSyncError: String,
    val commEmptyTitle: String,
    val commEmptyBody: String,
    val commImportLocal: String,
    val commAcceptContinue: String,
    val commViewDetails: String,
    val commHideDetails: String,
    val commReportTitlePrefix: String,
    val commRateTitlePrefix: String,
    val commPublishTitle: String,
    val commPublishBtn: String,
    // Settings Routes & Subscreens
    val setRouteLanguageTitle: String,
    val setRouteLanguageSub: String,
    val setRouteAccountTitle: String,
    val setRouteAccountSub: String,
    val setRouteVipTitle: String,
    val setRouteVipSub: String,
    val setRouteDnsTitle: String,
    val setRouteDnsSub: String,
    val setRouteAppFilterTitle: String,
    val setRouteAppFilterSub: String,
    val setRouteApiTitle: String,
    val setRouteApiSub: String,
    val setRouteWebshareTitle: String,
    val setRouteWebshareSub: String,
    val setRouteBackupTitle: String,
    val setRouteBackupSub: String,
    val setRouteAppearanceTitle: String,
    val setRouteAppearanceSub: String,
    val setRouteAppIconTitle: String,
    val setRouteAppIconSub: String,
    val setRouteSecurityTitle: String,
    val setRouteSecuritySub: String,
    val setRouteAdminTitle: String,
    val setRouteAdminSub: String,
    val setRouteAboutTitle: String,
    val setRouteAboutSub: String,
    val accGuestBadge: String,
    val accGuestSessionTitle: String,
    val accGuestSessionBody: String,
    val accSyncGuestBtn: String,
    val accDeleteAccountBtn: String,
    val accDeleteConfirmTitle: String,
    val accDeleteConfirmBody: String,
    val vipAlwaysFreeBadge: String,
    val vipFreeTierTitle: String,
    val vipFreeTierBullets: String,
    val vipSupporterBadge: String,
    val vipInactiveTitle: String,
    val vipInactiveBody: String,
    val dnsLeakGuardTitle: String,
    val dnsLeakGuardBody: String,
    val dnsAddCustom: String,
    val dnsTestBtn: String,
    val dnsActiveBadge: String,
    val dnsCustomDialogTitle: String,
    val dnsPrimaryIp: String,
    val dnsSecondaryIpOpt: String,
    val appFilterModeTitle: String,
    val appFilterSearchHint: String,
    val apiManagerTitle: String,
    val apiManagerSubtitle: String,
    val apiAddBtn: String,
    val apiTestFetch: String,
    val backupLocalTitle: String,
    val backupLocalSubtitle: String,
    val backupExportBtn: String,
    val backupRestoreBtn: String,
    val backupCloudTitle: String,
    val backupNoCloudYet: String,
    val backupSignInHint: String,
    val backupAutoSyncTitle: String,
    val backupAutoSyncSub: String,
    val backupSyncNow: String,
    val backupRestoreCloud: String,
    val backupLogTitle: String,
    val appearVisualEngineTitle: String,
    val appearVisualEngineSub: String,
    val appearAnimationsLabel: String,
    val appearAccentLabel: String,
    val appearBlurLabel: String,
    val appearDensityLabel: String,
    val iconPickerTitle: String,
    val iconPickerSubtitle: String,
    val secTelemetryTitle: String,
    val secPrivacyTitle: String,
    val secPrivacyBody: String,
    val secClearHistory: String,
    val secClearFreeCache: String,
    val secExitCountryLabel: String,
    val aboutTitle: String,
    val aboutBody: String
)

@Immutable
data class GoatStringsMessages(
    val marketListingTitleField: String,
    val marketListingDescField: String,
    val marketListingCountryField: String,
    val marketListingCityField: String,
    val marketListingPriceField: String,
    val marketListingCurrencyField: String,
    val marketListingSecretField: String,
    val marketListingReasonField: String,
    val marketListingDetailsField: String,
    val marketListingReviewField: String,
    val marketPayoutLedger: String,
    val marketStripeConnectBtn: String,
    val adminPaymentReady: String,
    val adminPaymentUnset: String,
    val adminLanguagesActiveFormat: String,
    val adminResolveBtn: String,
    val adminRemoveListingBtn: String,
    val adminApproveBtn: String,
    val adminRemoveBtn: String,
    val adminAllListingsFormat: String,
    // VPN Permission / ViewModel Banners & Diagnostics
    val msgVpnPermDenied: String,
    val msgSelectProfileFirst: String,
    val msgSwitchedToGuest: String,
    val msgAccountDeleted: String,
    val msgActiveDnsUpdated: String,
    val msgSavedDnsConfig: String,
    val msgHistoryCleared: String,
    val msgFreeProxyCacheCleared: String,
    val msgCommunityPublished: String,
    val msgReportSubmitted: String,
    val msgReviewSubmitted: String,
    val msgDisputeLogged: String,
    val msgListingPublished: String,
    val msgListingUpdated: String,
    val msgListingDeleted: String,
    val msgFreeUnlocked: String,
    val diagRecoveryActionLabel: String,
    val diagHonestRelayBadge: String,
    // Extra MTProto / Import / Community / ViewModel strings
    val mtprotoParsedNote: String,
    val mtprotoCopiedUri: String,
    val mtprotoSecretLabel: String,
    val mtprotoCityDefault: String,
    val importFileTooLarge: String,
    val importExportSuccess: String,
    val importClipboardEmpty: String,
    val importNotJson: String,
    val importPreviewCountsFormat: String,
    val importHistoryRowFormat: String,
    val commReportReasonOffline: String,
    val commReportReasonMalicious: String,
    val commReportReasonSpam: String,
    val commSubmitReport: String,
    val commSubmitRating: String,
    val commSourceFooterFormat: String,
    val commPublicPreviewNote: String,
    val commSourceInfoLabel: String,
    val commProviderOptLabel: String,
    val msgSignedInAsFormat: String,
    val msgMigratedProfilesFormat: String,
    val msgImportedProfilesFormat: String,
    val msgImportedCommunityFormat: String,
    val msgRatedFormat: String,
    val msgSavedProfileFormat: String,
    val msgDuplicatedProfileFormat: String,
    val msgSavedApiSourceFormat: String,
    val msgRestoredBackupFormat: String,
    val msgSyncedBackupFormat: String,
    val msgLauncherIconUpdatedFormat: String,
    val msgGeoPolicySaved: String,
    val msgModerationUpdatedFormat: String,
    val msgReportMarkedFormat: String,
    val msgMonitorCooldown: String,
    val msgSelectedVpnNoticeFormat: String,
    val msgExportedBackupFormat: String,
    val msgBackupEmptyOrUnreadable: String,
    val msgCheckoutBrowserError: String,
    val statusDefaultSelectPrompt: String,
    val dnsSystemDefault: String,
    val marketFeaturedSalesFormat: String,
    val marketSellerDefault: String,
    val marketTitleValidationErr: String,
    val marketSecretValidationErr: String,
    val marketPriceValidationErr: String,
    val marketReplacePayloadOpt: String,
    val adminReportsCountFormat: String
)

@Immutable
data class GoatStringsServerLab(
    val navServers: String,
    val secondarySlogan: String,
    val setRouteLabTitle: String,
    val setRouteLabSub: String,
    val setRouteOpenSourceTitle: String,
    val setRouteOpenSourceSub: String,
    val labTitle: String,
    val labSubtitle: String,
    val labNetworkStatus: String,
    val labPermissionStatus: String,
    val labActiveEngineTitle: String,
    val labTuningTitle: String,
    val labConnectTimeoutLabel: String,
    val labReadTimeoutLabel: String,
    val labRetryCountLabel: String,
    val labRetryDelayLabel: String,
    val labMtuPresetLabel: String,
    val labIpRoutingLabel: String,
    val labAutoReconnectLabel: String,
    val labDnsFallbackLabel: String,
    val labTestConnectionBtn: String,
    val labTestDnsBtn: String,
    val labTestProxyBtn: String,
    val labTestTunnelBtn: String,
    val labRecheckPermBtn: String,
    val labCopyReportBtn: String,
    val labGuideTitle: String,
    val labGuideBody: String,
    val labResultWhatFailed: String,
    val labResultLayer: String,
    val labResultRetryable: String,
    val labResultRecommendedAction: String,
    val labYes: String,
    val labNo: String,
    val labPermissionGranted: String,
    val labPermissionNeeded: String,
    val labReportCopied: String,
    val openSourceSectionTitle: String,
    val openSourceVersionFormat: String,
    val openSourceLicenseStatusTitle: String,
    val openSourceLicenseUndeclared: String,
    val openSourceLicenseNote: String,
    val openSourceSourceAccess: String,
    val openSourceReleaseNotes: String,
    val openSourceContribInfo: String,
    val openSourceIssueLink: String,
    val openSourceSecurityContact: String,
    val openSourceThirdPartyTitle: String
)

@Immutable
data class GoatStringsEcosystem(
    val hubTitle: String,
    val hubSubtitle: String,
    val hubTabProfiles: String,
    val hubTabTerminal: String,
    val hubTabFiles: String,
    val hubTabRdp: String,
    val hubTabDatabase: String,
    val hubTabHosting: String,
    val srvAddProfile: String,
    val srvEmptyTitle: String,
    val srvEmptyBody: String,
    val srvPlainFtpWarning: String,
    val srvSftpPreferred: String,
    val srvTofuPromptTitle: String,
    val srvTofuChangedBlockedTitle: String,
    val srvTofuChangedBlockedBody: String,
    val srvTrustFingerprint: String,
    val srvRejectHostKey: String,
    val termCommandHint: String,
    val termRunBtn: String,
    val termDisconnectBtn: String,
    val termSudoNotice: String,
    val termConfirmDestructiveTitle: String,
    val termLinuxInfoBtn: String,
    val termClearHistory: String,
    val filesUploadBtn: String,
    val filesNewFolderBtn: String,
    val filesNewFileBtn: String,
    val filesRefreshBtn: String,
    val filesTransferHistory: String,
    val filesCancelTransfer: String,
    val rdpTitle: String,
    val rdpNotAvailableBadge: String,
    val rdpNotAvailableBody: String,
    val rdpSavedProfiles: String,
    val rdpResolutionLabel: String,
    val dbTitle: String,
    val dbSubtitle: String,
    val dbAddProfile: String,
    val dbReadOnlyBadge: String,
    val dbWriteUnlockedBadge: String,
    val dbUnlockWriteToggle: String,
    val dbConfirmDestructiveTitle: String,
    val dbTlsEnforcedBadge: String,
    val dbSshTunnelLabel: String,
    val dbQueryEditorLabel: String,
    val dbRunQueryBtn: String,
    val dbTablesLabel: String,
    val dbCollectionsLabel: String,
    val dbDocumentsLabel: String,
    val dbInsertDocBtn: String,
    val dbPageInfoFormat: String,
    val hostTitle: String,
    val hostSubtitle: String,
    val hostRemoteNotice: String,
    val hostLocalPreviewNotice: String,
    val hostInspectServerBtn: String,
    val hostProposePlanBtn: String,
    val hostExecuteApprovedBtn: String,
    val hostBackupNotice: String,
    val hostServicesTitle: String,
    val hostVhostsTitle: String,
    val hostLogsTitle: String,
    val hostEditorTitle: String,
    val hostPreviewHtmlBtn: String,
    val mktCpuLabel: String,
    val mktRamLabel: String,
    val mktStorageLabel: String,
    val mktBandwidthLabel: String,
    val mktDatacenterLabel: String,
    val mktVirtLabel: String,
    val mktOsLabel: String,
    val mktRootAccessLabel: String,
    val mktBillingLabel: String,
    val mktSupportLabel: String,
    val mktTosLabel: String,
    val mktContactSellerBtn: String,
    val mktSendInquiryBtn: String,
    val mktInquiriesTitle: String
)

/**
 * Partitioned into 6 immutable sub-blocks so every constructor and `.copy()` remains
 * well under the JVM 255-parameter method signature limit while keeping every flat
 * property accessor unchanged across the codebase.
 */
@Immutable
data class GoatStrings(
    val core: GoatStringsCore,
    val proxyNet: GoatStringsProxyNet,
    val protoSettings: GoatStringsProtoSettings,
    val messages: GoatStringsMessages,
    val serverLab: GoatStringsServerLab,
    val ecosystem: GoatStringsEcosystem,
    val v81: GoatStringsV81
) {
    fun copyCore(transform: GoatStringsCore.() -> GoatStringsCore): GoatStrings =
        copy(core = core.transform())

    // Core delegations
    val languageCode: String get() = core.languageCode
    val slogan: String get() = core.slogan
    val noAdsPromise: String get() = core.noAdsPromise
    val navHome: String get() = core.navHome
    val navLocations: String get() = core.navLocations
    val navMarketplace: String get() = core.navMarketplace
    val navProxy: String get() = core.navProxy
    val navProtocols: String get() = core.navProtocols
    val navSettings: String get() = core.navSettings
    val stateDisconnected: String get() = core.stateDisconnected
    val stateConnecting: String get() = core.stateConnecting
    val stateConnected: String get() = core.stateConnected
    val stateReconnecting: String get() = core.stateReconnecting
    val stateDisconnecting: String get() = core.stateDisconnecting
    val stateError: String get() = core.stateError
    val btnConnect: String get() = core.btnConnect
    val btnDisconnect: String get() = core.btnDisconnect
    val btnConnecting: String get() = core.btnConnecting
    val btnChangeServer: String get() = core.btnChangeServer
    val noServerSelected: String get() = core.noServerSelected
    val selectProfilePrompt: String get() = core.selectProfilePrompt
    val labelDuration: String get() = core.labelDuration
    val labelPublicIp: String get() = core.labelPublicIp
    val labelTunnelSecurity: String get() = core.labelTunnelSecurity
    val labelDownloadSpeed: String get() = core.labelDownloadSpeed
    val labelUploadSpeed: String get() = core.labelUploadSpeed
    val labelSessionActivity: String get() = core.labelSessionActivity
    val labelDnsResolver: String get() = core.labelDnsResolver
    val valueUnknown: String get() = core.valueUnknown
    val valueIdle: String get() = core.valueIdle
    val recentVerifiedSessions: String get() = core.recentVerifiedSessions
    val quickAccessTitle: String get() = core.quickAccessTitle
    val connectedToFormat: String get() = core.connectedToFormat
    val vpnExitBadge: String get() = core.vpnExitBadge
    val physicalVsExitNote: String get() = core.physicalVsExitNote
    val freeTierBadge: String get() = core.freeTierBadge
    val geoBlockedTitle: String get() = core.geoBlockedTitle
    val geoBlockedMessage: String get() = core.geoBlockedMessage
    val geoBlockedFootnote: String get() = core.geoBlockedFootnote
    val geoErrorTitle: String get() = core.geoErrorTitle
    val geoErrorMessage: String get() = core.geoErrorMessage
    val geoRetryButton: String get() = core.geoRetryButton
    val geoAppealTitle: String get() = core.geoAppealTitle
    val geoAppealHint: String get() = core.geoAppealHint
    val geoAppealSubmit: String get() = core.geoAppealSubmit
    val geoAppealSubmitted: String get() = core.geoAppealSubmitted
    val geoCheckingRegion: String get() = core.geoCheckingRegion
    val geoExitBlockedError: String get() = core.geoExitBlockedError
    val marketTitle: String get() = core.marketTitle
    val marketSubtitle: String get() = core.marketSubtitle
    val marketTabBrowse: String get() = core.marketTabBrowse
    val marketTabSeller: String get() = core.marketTabSeller
    val marketTabBuyer: String get() = core.marketTabBuyer
    val marketTabAdmin: String get() = core.marketTabAdmin
    val marketSearchPlaceholder: String get() = core.marketSearchPlaceholder
    val marketFilterAll: String get() = core.marketFilterAll
    val marketFilterFree: String get() = core.marketFilterFree
    val marketFilterPaid: String get() = core.marketFilterPaid
    val marketSortNewest: String get() = core.marketSortNewest
    val marketSortPopular: String get() = core.marketSortPopular
    val marketSortPriceLow: String get() = core.marketSortPriceLow
    val marketFeaturedSellers: String get() = core.marketFeaturedSellers
    val marketCreateListing: String get() = core.marketCreateListing
    val marketSignInRequired: String get() = core.marketSignInRequired
    val marketGuestNotice: String get() = core.marketGuestNotice
    val marketBuyNow: String get() = core.marketBuyNow
    val marketClaimFree: String get() = core.marketClaimFree
    val marketReportListing: String get() = core.marketReportListing
    val marketActive: String get() = core.marketActive
    val marketPaused: String get() = core.marketPaused
    val marketVerified: String get() = core.marketVerified
    val marketUnverified: String get() = core.marketUnverified
    val marketSecretsLockedNotice: String get() = core.marketSecretsLockedNotice
    val marketOwnershipAttestation: String get() = core.marketOwnershipAttestation
    val marketSellerStatsTitle: String get() = core.marketSellerStatsTitle
    val marketTotalListings: String get() = core.marketTotalListings
    val marketActiveListings: String get() = core.marketActiveListings
    val marketSalesCount: String get() = core.marketSalesCount
    val marketTotalRevenue: String get() = core.marketTotalRevenue
    val marketPendingPayout: String get() = core.marketPendingPayout
    val marketAvailableBalance: String get() = core.marketAvailableBalance
    val marketPayoutSetup: String get() = core.marketPayoutSetup
    val marketPurchasedProfiles: String get() = core.marketPurchasedProfiles
    val marketDeliverToGoatXr: String get() = core.marketDeliverToGoatXr
    val marketLeaveReview: String get() = core.marketLeaveReview
    val marketRequestRefund: String get() = core.marketRequestRefund
    val payStripeTitle: String get() = core.payStripeTitle
    val payPayPalTitle: String get() = core.payPayPalTitle
    val payBackendNotConfigured: String get() = core.payBackendNotConfigured
    val payOrderPending: String get() = core.payOrderPending
    val payOrderPaid: String get() = core.payOrderPaid
    val payOrderFailed: String get() = core.payOrderFailed
    val payOrderCanceled: String get() = core.payOrderCanceled
    val payOrderRefunded: String get() = core.payOrderRefunded
    val payOrderDisputed: String get() = core.payOrderDisputed
    val adminPanelTitle: String get() = core.adminPanelTitle
    val adminPolicyEditor: String get() = core.adminPolicyEditor
    val adminBlockedAccessLabel: String get() = core.adminBlockedAccessLabel
    val adminBlockedExitLabel: String get() = core.adminBlockedExitLabel
    val adminCommissionLabel: String get() = core.adminCommissionLabel
    val adminSavePolicy: String get() = core.adminSavePolicy
    val adminAuditEvents: String get() = core.adminAuditEvents
    val adminModerationQueue: String get() = core.adminModerationQueue
    val settingsTitle: String get() = core.settingsTitle
    val settingsSubtitle: String get() = core.settingsSubtitle
    val settingsLanguageTitle: String get() = core.settingsLanguageTitle
    val settingsLanguageSubtitle: String get() = core.settingsLanguageSubtitle
    val settingsAppearanceTitle: String get() = core.settingsAppearanceTitle
    val settingsThemeModeTitle: String get() = core.settingsThemeModeTitle
    val settingsThemeSystem: String get() = core.settingsThemeSystem
    val settingsThemeDark: String get() = core.settingsThemeDark
    val settingsThemeLight: String get() = core.settingsThemeLight
    val settingsThemeColored: String get() = core.settingsThemeColored
    val settingsCardColorTitle: String get() = core.settingsCardColorTitle
    val settingsGuestLabel: String get() = core.settingsGuestLabel
    val settingsGoogleLinked: String get() = core.settingsGoogleLinked
    val settingsSignInGoogle: String get() = core.settingsSignInGoogle
    val settingsSignOut: String get() = core.settingsSignOut
    val settingsBack: String get() = core.settingsBack
    val cancel: String get() = core.cancel
    val save: String get() = core.save
    val delete: String get() = core.delete
    val edit: String get() = core.edit
    val test: String get() = core.test
    val refresh: String get() = core.refresh
    val loading: String get() = core.loading
    val offlineError: String get() = core.offlineError

    // Proxy & Network delegations
    val vpnNotifTitle: String get() = proxyNet.vpnNotifTitle
    val vpnNotifConnecting: String get() = proxyNet.vpnNotifConnecting
    val vpnNotifConnectedPrefix: String get() = proxyNet.vpnNotifConnectedPrefix
    val proxyTabFree: String get() = proxyNet.proxyTabFree
    val proxyTabManual: String get() = proxyNet.proxyTabManual
    val proxyTabMtproto: String get() = proxyNet.proxyTabMtproto
    val proxyTabWebshare: String get() = proxyNet.proxyTabWebshare
    val proxyTabImportExport: String get() = proxyNet.proxyTabImportExport
    val proxyTabCommunity: String get() = proxyNet.proxyTabCommunity
    val proxyWarningTitle: String get() = proxyNet.proxyWarningTitle
    val proxyWarningBody: String get() = proxyNet.proxyWarningBody
    val proxySourcesTitle: String get() = proxyNet.proxySourcesTitle
    val proxyRefreshAll: String get() = proxyNet.proxyRefreshAll
    val proxyRefreshSingle: String get() = proxyNet.proxyRefreshSingle
    val proxyFilterSearchHint: String get() = proxyNet.proxyFilterSearchHint
    val proxyFilterAll: String get() = proxyNet.proxyFilterAll
    val proxyFilterTcpReachable: String get() = proxyNet.proxyFilterTcpReachable
    val proxyFilterVerifiedUsable: String get() = proxyNet.proxyFilterVerifiedUsable
    val proxySortLowestPing: String get() = proxyNet.proxySortLowestPing
    val proxySortVerifiedFirst: String get() = proxyNet.proxySortVerifiedFirst
    val proxySortFavoritesFirst: String get() = proxyNet.proxySortFavoritesFirst
    val proxyPingIdle: String get() = proxyNet.proxyPingIdle
    val proxyPingPinging: String get() = proxyNet.proxyPingPinging
    val proxyPingTimeout: String get() = proxyNet.proxyPingTimeout
    val proxyPingFailed: String get() = proxyNet.proxyPingFailed
    val proxyEmptyTitle: String get() = proxyNet.proxyEmptyTitle
    val proxyEmptyBody: String get() = proxyNet.proxyEmptyBody
    val proxySourceLabel: String get() = proxyNet.proxySourceLabel
    val proxyAnonymityLabel: String get() = proxyNet.proxyAnonymityLabel
    val verifyUnchecked: String get() = proxyNet.verifyUnchecked
    val verifyPortReachable: String get() = proxyNet.verifyPortReachable
    val verifyHandshakeOk: String get() = proxyNet.verifyHandshakeOk
    val verifyAuthOk: String get() = proxyNet.verifyAuthOk
    val verifyTunnelVerified: String get() = proxyNet.verifyTunnelVerified
    val verifyUnavailable: String get() = proxyNet.verifyUnavailable
    val manualTitle: String get() = proxyNet.manualTitle
    val manualSubtitle: String get() = proxyNet.manualSubtitle
    val manualCreate: String get() = proxyNet.manualCreate
    val manualEmptyTitle: String get() = proxyNet.manualEmptyTitle
    val manualEmptyBody: String get() = proxyNet.manualEmptyBody
    val manualDialogCreateTitle: String get() = proxyNet.manualDialogCreateTitle
    val manualDialogEditPrefix: String get() = proxyNet.manualDialogEditPrefix
    val manualProfileName: String get() = proxyNet.manualProfileName
    val manualHostIp: String get() = proxyNet.manualHostIp
    val manualPort: String get() = proxyNet.manualPort
    val manualUsernameOpt: String get() = proxyNet.manualUsernameOpt
    val manualPasswordOpt: String get() = proxyNet.manualPasswordOpt
    val manualSock4UserOpt: String get() = proxyNet.manualSock4UserOpt
    val manualSock4NoUdpNote: String get() = proxyNet.manualSock4NoUdpNote
    val manualCustomDnsOpt: String get() = proxyNet.manualCustomDnsOpt
    val manualSocks5UdpCheck: String get() = proxyNet.manualSocks5UdpCheck
    val manualTlsVerifyCheck: String get() = proxyNet.manualTlsVerifyCheck
    val manualNotesLabel: String get() = proxyNet.manualNotesLabel
    val manualCopiedUriFormat: String get() = proxyNet.manualCopiedUriFormat
    val webshareTitle: String get() = proxyNet.webshareTitle
    val webshareSubtitle: String get() = proxyNet.webshareSubtitle
    val webshareProfileLabel: String get() = proxyNet.webshareProfileLabel
    val webshareTokenLabel: String get() = proxyNet.webshareTokenLabel
    val webshareSaveAndSync: String get() = proxyNet.webshareSaveAndSync
    val webshareProxiesSuffix: String get() = proxyNet.webshareProxiesSuffix
    val locTitle: String get() = proxyNet.locTitle
    val locSubtitleFormat: String get() = proxyNet.locSubtitleFormat
    val locLiveMonitorActive: String get() = proxyNet.locLiveMonitorActive
    val locLiveMonitorPaused: String get() = proxyNet.locLiveMonitorPaused
    val locAutoCheckHint: String get() = proxyNet.locAutoCheckHint
    val locLastSweepPrefix: String get() = proxyNet.locLastSweepPrefix
    val locIntervalLabel: String get() = proxyNet.locIntervalLabel
    val locSearchHint: String get() = proxyNet.locSearchHint
    val locAllCountries: String get() = proxyNet.locAllCountries
    val locAllSources: String get() = proxyNet.locAllSources
    val locNoMatchTitle: String get() = proxyNet.locNoMatchTitle
    val locNoMatchBody: String get() = proxyNet.locNoMatchBody
    val locOpenProxyHub: String get() = proxyNet.locOpenProxyHub
    val locResetFilters: String get() = proxyNet.locResetFilters
    val locTestingBadge: String get() = proxyNet.locTestingBadge
    val locFilterAll: String get() = proxyNet.locFilterAll
    val locFilterOnline: String get() = proxyNet.locFilterOnline
    val locFilterOffline: String get() = proxyNet.locFilterOffline
    val locFilterFavorites: String get() = proxyNet.locFilterFavorites
    val locSortDefault: String get() = proxyNet.locSortDefault
    val locSortLowestPing: String get() = proxyNet.locSortLowestPing
    val locSortHighestPing: String get() = proxyNet.locSortHighestPing
    val locSortRecent: String get() = proxyNet.locSortRecent
    val detailEndpointHost: String get() = proxyNet.detailEndpointHost
    val detailPort: String get() = proxyNet.detailPort
    val detailProtocol: String get() = proxyNet.detailProtocol
    val detailSource: String get() = proxyNet.detailSource
    val detailMeasuredPing: String get() = proxyNet.detailMeasuredPing
    val detailReachability: String get() = proxyNet.detailReachability
    val detailNetworkStatus: String get() = proxyNet.detailNetworkStatus
    val detailProbeOnlyNote: String get() = proxyNet.detailProbeOnlyNote
    val detailLastTested: String get() = proxyNet.detailLastTested
    val detailNotTestedYet: String get() = proxyNet.detailNotTestedYet
    val detailPptpDisabled: String get() = proxyNet.detailPptpDisabled
    val detailVpnNativeNotice: String get() = proxyNet.detailVpnNativeNotice
    val detailRetest: String get() = proxyNet.detailRetest
    val detailTesting: String get() = proxyNet.detailTesting
    val detailEngineNa: String get() = proxyNet.detailEngineNa

    // Protocols & Settings delegations
    val protoTabVpnEngines: String get() = protoSettings.protoTabVpnEngines
    val protoTabProxyTypes: String get() = protoSettings.protoTabProxyTypes
    val protoTabTransport: String get() = protoSettings.protoTabTransport
    val protoTabLegacy: String get() = protoSettings.protoTabLegacy
    val protoHonestTitle: String get() = protoSettings.protoHonestTitle
    val protoHonestBody: String get() = protoSettings.protoHonestBody
    val protoSavedTitle: String get() = protoSettings.protoSavedTitle
    val protoSavedSubtitleFormat: String get() = protoSettings.protoSavedSubtitleFormat
    val protoAddConfig: String get() = protoSettings.protoAddConfig
    val protoConfigProbeReady: String get() = protoSettings.protoConfigProbeReady
    val protoProbePort: String get() = protoSettings.protoProbePort
    val protoVerifyEngine: String get() = protoSettings.protoVerifyEngine
    val protoIntegratedTitle: String get() = protoSettings.protoIntegratedTitle
    val protoIntegratedSubtitle: String get() = protoSettings.protoIntegratedSubtitle
    val protoOpenProfiles: String get() = protoSettings.protoOpenProfiles
    val protoTcpTitle: String get() = protoSettings.protoTcpTitle
    val protoTcpDesc: String get() = protoSettings.protoTcpDesc
    val protoUdpTitle: String get() = protoSettings.protoUdpTitle
    val protoUdpDesc: String get() = protoSettings.protoUdpDesc
    val protoLegacyBadge: String get() = protoSettings.protoLegacyBadge
    val protoPptpTitle: String get() = protoSettings.protoPptpTitle
    val protoPptpDesc: String get() = protoSettings.protoPptpDesc
    val protoPptpRec: String get() = protoSettings.protoPptpRec
    val editorCreateTitle: String get() = protoSettings.editorCreateTitle
    val editorEditPrefix: String get() = protoSettings.editorEditPrefix
    val editorSubtitle: String get() = protoSettings.editorSubtitle
    val editorProfileNameOpt: String get() = protoSettings.editorProfileNameOpt
    val editorPaste: String get() = protoSettings.editorPaste
    val editorImportFile: String get() = protoSettings.editorImportFile
    val editorFormatJson: String get() = protoSettings.editorFormatJson
    val editorValidate: String get() = protoSettings.editorValidate
    val editorClear: String get() = protoSettings.editorClear
    val editorSaveProfile: String get() = protoSettings.editorSaveProfile
    val editorValidationErrorsTitle: String get() = protoSettings.editorValidationErrorsTitle
    val editorValidatedPreviewTitle: String get() = protoSettings.editorValidatedPreviewTitle
    val editorSecretsEncryptedNote: String get() = protoSettings.editorSecretsEncryptedNote
    val editorNotesOpt: String get() = protoSettings.editorNotesOpt
    val mtprotoTitle: String get() = protoSettings.mtprotoTitle
    val mtprotoSubtitle: String get() = protoSettings.mtprotoSubtitle
    val mtprotoAdd: String get() = protoSettings.mtprotoAdd
    val mtprotoKeystoreNote: String get() = protoSettings.mtprotoKeystoreNote
    val mtprotoUriHint: String get() = protoSettings.mtprotoUriHint
    val mtprotoParse: String get() = protoSettings.mtprotoParse
    val mtprotoEmptyTitle: String get() = protoSettings.mtprotoEmptyTitle
    val mtprotoEmptyBody: String get() = protoSettings.mtprotoEmptyBody
    val mtprotoSecretEncrypted: String get() = protoSettings.mtprotoSecretEncrypted
    val mtprotoSecretMissing: String get() = protoSettings.mtprotoSecretMissing
    val mtprotoOpenTelegram: String get() = protoSettings.mtprotoOpenTelegram
    val mtprotoNotInstalled: String get() = protoSettings.mtprotoNotInstalled
    val mtprotoCreateTitle: String get() = protoSettings.mtprotoCreateTitle
    val mtprotoEditTitle: String get() = protoSettings.mtprotoEditTitle
    val importTitle: String get() = protoSettings.importTitle
    val importSubtitle: String get() = protoSettings.importSubtitle
    val importExportJson: String get() = protoSettings.importExportJson
    val importUrlTitle: String get() = protoSettings.importUrlTitle
    val importAllowHttpConsent: String get() = protoSettings.importAllowHttpConsent
    val importUrlFetchBtn: String get() = protoSettings.importUrlFetchBtn
    val importGithubHtmlNotice: String get() = protoSettings.importGithubHtmlNotice
    val importGithubConvertBtn: String get() = protoSettings.importGithubConvertBtn
    val importPasteTitle: String get() = protoSettings.importPasteTitle
    val importValidatePasteBtn: String get() = protoSettings.importValidatePasteBtn
    val importReviewTitle: String get() = protoSettings.importReviewTitle
    val importSelectValid: String get() = protoSettings.importSelectValid
    val importDropDuplicates: String get() = protoSettings.importDropDuplicates
    val importSaveSelectedFormat: String get() = protoSettings.importSaveSelectedFormat
    val importHistoryTitle: String get() = protoSettings.importHistoryTitle
    val commTitle: String get() = protoSettings.commTitle
    val commSubtitle: String get() = protoSettings.commSubtitle
    val commShareBtn: String get() = protoSettings.commShareBtn
    val commGuestTitle: String get() = protoSettings.commGuestTitle
    val commGuestBody: String get() = protoSettings.commGuestBody
    val commSearchHint: String get() = protoSettings.commSearchHint
    val commSyncError: String get() = protoSettings.commSyncError
    val commEmptyTitle: String get() = protoSettings.commEmptyTitle
    val commEmptyBody: String get() = protoSettings.commEmptyBody
    val commImportLocal: String get() = protoSettings.commImportLocal
    val commAcceptContinue: String get() = protoSettings.commAcceptContinue
    val commViewDetails: String get() = protoSettings.commViewDetails
    val commHideDetails: String get() = protoSettings.commHideDetails
    val commReportTitlePrefix: String get() = protoSettings.commReportTitlePrefix
    val commRateTitlePrefix: String get() = protoSettings.commRateTitlePrefix
    val commPublishTitle: String get() = protoSettings.commPublishTitle
    val commPublishBtn: String get() = protoSettings.commPublishBtn
    val setRouteLanguageTitle: String get() = protoSettings.setRouteLanguageTitle
    val setRouteLanguageSub: String get() = protoSettings.setRouteLanguageSub
    val setRouteAccountTitle: String get() = protoSettings.setRouteAccountTitle
    val setRouteAccountSub: String get() = protoSettings.setRouteAccountSub
    val setRouteVipTitle: String get() = protoSettings.setRouteVipTitle
    val setRouteVipSub: String get() = protoSettings.setRouteVipSub
    val setRouteDnsTitle: String get() = protoSettings.setRouteDnsTitle
    val setRouteDnsSub: String get() = protoSettings.setRouteDnsSub
    val setRouteAppFilterTitle: String get() = protoSettings.setRouteAppFilterTitle
    val setRouteAppFilterSub: String get() = protoSettings.setRouteAppFilterSub
    val setRouteApiTitle: String get() = protoSettings.setRouteApiTitle
    val setRouteApiSub: String get() = protoSettings.setRouteApiSub
    val setRouteWebshareTitle: String get() = protoSettings.setRouteWebshareTitle
    val setRouteWebshareSub: String get() = protoSettings.setRouteWebshareSub
    val setRouteBackupTitle: String get() = protoSettings.setRouteBackupTitle
    val setRouteBackupSub: String get() = protoSettings.setRouteBackupSub
    val setRouteAppearanceTitle: String get() = protoSettings.setRouteAppearanceTitle
    val setRouteAppearanceSub: String get() = protoSettings.setRouteAppearanceSub
    val setRouteAppIconTitle: String get() = protoSettings.setRouteAppIconTitle
    val setRouteAppIconSub: String get() = protoSettings.setRouteAppIconSub
    val setRouteSecurityTitle: String get() = protoSettings.setRouteSecurityTitle
    val setRouteSecuritySub: String get() = protoSettings.setRouteSecuritySub
    val setRouteAdminTitle: String get() = protoSettings.setRouteAdminTitle
    val setRouteAdminSub: String get() = protoSettings.setRouteAdminSub
    val setRouteAboutTitle: String get() = protoSettings.setRouteAboutTitle
    val setRouteAboutSub: String get() = protoSettings.setRouteAboutSub
    val accGuestBadge: String get() = protoSettings.accGuestBadge
    val accGuestSessionTitle: String get() = protoSettings.accGuestSessionTitle
    val accGuestSessionBody: String get() = protoSettings.accGuestSessionBody
    val accSyncGuestBtn: String get() = protoSettings.accSyncGuestBtn
    val accDeleteAccountBtn: String get() = protoSettings.accDeleteAccountBtn
    val accDeleteConfirmTitle: String get() = protoSettings.accDeleteConfirmTitle
    val accDeleteConfirmBody: String get() = protoSettings.accDeleteConfirmBody
    val vipAlwaysFreeBadge: String get() = protoSettings.vipAlwaysFreeBadge
    val vipFreeTierTitle: String get() = protoSettings.vipFreeTierTitle
    val vipFreeTierBullets: String get() = protoSettings.vipFreeTierBullets
    val vipSupporterBadge: String get() = protoSettings.vipSupporterBadge
    val vipInactiveTitle: String get() = protoSettings.vipInactiveTitle
    val vipInactiveBody: String get() = protoSettings.vipInactiveBody
    val dnsLeakGuardTitle: String get() = protoSettings.dnsLeakGuardTitle
    val dnsLeakGuardBody: String get() = protoSettings.dnsLeakGuardBody
    val dnsAddCustom: String get() = protoSettings.dnsAddCustom
    val dnsTestBtn: String get() = protoSettings.dnsTestBtn
    val dnsActiveBadge: String get() = protoSettings.dnsActiveBadge
    val dnsCustomDialogTitle: String get() = protoSettings.dnsCustomDialogTitle
    val dnsPrimaryIp: String get() = protoSettings.dnsPrimaryIp
    val dnsSecondaryIpOpt: String get() = protoSettings.dnsSecondaryIpOpt
    val appFilterModeTitle: String get() = protoSettings.appFilterModeTitle
    val appFilterSearchHint: String get() = protoSettings.appFilterSearchHint
    val apiManagerTitle: String get() = protoSettings.apiManagerTitle
    val apiManagerSubtitle: String get() = protoSettings.apiManagerSubtitle
    val apiAddBtn: String get() = protoSettings.apiAddBtn
    val apiTestFetch: String get() = protoSettings.apiTestFetch
    val backupLocalTitle: String get() = protoSettings.backupLocalTitle
    val backupLocalSubtitle: String get() = protoSettings.backupLocalSubtitle
    val backupExportBtn: String get() = protoSettings.backupExportBtn
    val backupRestoreBtn: String get() = protoSettings.backupRestoreBtn
    val backupCloudTitle: String get() = protoSettings.backupCloudTitle
    val backupNoCloudYet: String get() = protoSettings.backupNoCloudYet
    val backupSignInHint: String get() = protoSettings.backupSignInHint
    val backupAutoSyncTitle: String get() = protoSettings.backupAutoSyncTitle
    val backupAutoSyncSub: String get() = protoSettings.backupAutoSyncSub
    val backupSyncNow: String get() = protoSettings.backupSyncNow
    val backupRestoreCloud: String get() = protoSettings.backupRestoreCloud
    val backupLogTitle: String get() = protoSettings.backupLogTitle
    val appearVisualEngineTitle: String get() = protoSettings.appearVisualEngineTitle
    val appearVisualEngineSub: String get() = protoSettings.appearVisualEngineSub
    val appearAnimationsLabel: String get() = protoSettings.appearAnimationsLabel
    val appearAccentLabel: String get() = protoSettings.appearAccentLabel
    val appearBlurLabel: String get() = protoSettings.appearBlurLabel
    val appearDensityLabel: String get() = protoSettings.appearDensityLabel
    val iconPickerTitle: String get() = protoSettings.iconPickerTitle
    val iconPickerSubtitle: String get() = protoSettings.iconPickerSubtitle
    val secTelemetryTitle: String get() = protoSettings.secTelemetryTitle
    val secPrivacyTitle: String get() = protoSettings.secPrivacyTitle
    val secPrivacyBody: String get() = protoSettings.secPrivacyBody
    val secClearHistory: String get() = protoSettings.secClearHistory
    val secClearFreeCache: String get() = protoSettings.secClearFreeCache
    val secExitCountryLabel: String get() = protoSettings.secExitCountryLabel
    val aboutTitle: String get() = protoSettings.aboutTitle
    val aboutBody: String get() = protoSettings.aboutBody

    // Dialogs & Messages delegations
    val marketListingTitleField: String get() = messages.marketListingTitleField
    val marketListingDescField: String get() = messages.marketListingDescField
    val marketListingCountryField: String get() = messages.marketListingCountryField
    val marketListingCityField: String get() = messages.marketListingCityField
    val marketListingPriceField: String get() = messages.marketListingPriceField
    val marketListingCurrencyField: String get() = messages.marketListingCurrencyField
    val marketListingSecretField: String get() = messages.marketListingSecretField
    val marketListingReasonField: String get() = messages.marketListingReasonField
    val marketListingDetailsField: String get() = messages.marketListingDetailsField
    val marketListingReviewField: String get() = messages.marketListingReviewField
    val marketPayoutLedger: String get() = messages.marketPayoutLedger
    val marketStripeConnectBtn: String get() = messages.marketStripeConnectBtn
    val adminPaymentReady: String get() = messages.adminPaymentReady
    val adminPaymentUnset: String get() = messages.adminPaymentUnset
    val adminLanguagesActiveFormat: String get() = messages.adminLanguagesActiveFormat
    val adminResolveBtn: String get() = messages.adminResolveBtn
    val adminRemoveListingBtn: String get() = messages.adminRemoveListingBtn
    val adminApproveBtn: String get() = messages.adminApproveBtn
    val adminRemoveBtn: String get() = messages.adminRemoveBtn
    val adminAllListingsFormat: String get() = messages.adminAllListingsFormat
    val msgVpnPermDenied: String get() = messages.msgVpnPermDenied
    val msgSelectProfileFirst: String get() = messages.msgSelectProfileFirst
    val msgSwitchedToGuest: String get() = messages.msgSwitchedToGuest
    val msgAccountDeleted: String get() = messages.msgAccountDeleted
    val msgActiveDnsUpdated: String get() = messages.msgActiveDnsUpdated
    val msgSavedDnsConfig: String get() = messages.msgSavedDnsConfig
    val msgHistoryCleared: String get() = messages.msgHistoryCleared
    val msgFreeProxyCacheCleared: String get() = messages.msgFreeProxyCacheCleared
    val msgCommunityPublished: String get() = messages.msgCommunityPublished
    val msgReportSubmitted: String get() = messages.msgReportSubmitted
    val msgReviewSubmitted: String get() = messages.msgReviewSubmitted
    val msgDisputeLogged: String get() = messages.msgDisputeLogged
    val msgListingPublished: String get() = messages.msgListingPublished
    val msgListingUpdated: String get() = messages.msgListingUpdated
    val msgListingDeleted: String get() = messages.msgListingDeleted
    val msgFreeUnlocked: String get() = messages.msgFreeUnlocked
    val diagRecoveryActionLabel: String get() = messages.diagRecoveryActionLabel
    val diagHonestRelayBadge: String get() = messages.diagHonestRelayBadge
    val mtprotoParsedNote: String get() = messages.mtprotoParsedNote
    val mtprotoCopiedUri: String get() = messages.mtprotoCopiedUri
    val mtprotoSecretLabel: String get() = messages.mtprotoSecretLabel
    val mtprotoCityDefault: String get() = messages.mtprotoCityDefault
    val importFileTooLarge: String get() = messages.importFileTooLarge
    val importExportSuccess: String get() = messages.importExportSuccess
    val importClipboardEmpty: String get() = messages.importClipboardEmpty
    val importNotJson: String get() = messages.importNotJson
    val importPreviewCountsFormat: String get() = messages.importPreviewCountsFormat
    val importHistoryRowFormat: String get() = messages.importHistoryRowFormat
    val commReportReasonOffline: String get() = messages.commReportReasonOffline
    val commReportReasonMalicious: String get() = messages.commReportReasonMalicious
    val commReportReasonSpam: String get() = messages.commReportReasonSpam
    val commSubmitReport: String get() = messages.commSubmitReport
    val commSubmitRating: String get() = messages.commSubmitRating
    val commSourceFooterFormat: String get() = messages.commSourceFooterFormat
    val commPublicPreviewNote: String get() = messages.commPublicPreviewNote
    val commSourceInfoLabel: String get() = messages.commSourceInfoLabel
    val commProviderOptLabel: String get() = messages.commProviderOptLabel
    val msgSignedInAsFormat: String get() = messages.msgSignedInAsFormat
    val msgMigratedProfilesFormat: String get() = messages.msgMigratedProfilesFormat
    val msgImportedProfilesFormat: String get() = messages.msgImportedProfilesFormat
    val msgImportedCommunityFormat: String get() = messages.msgImportedCommunityFormat
    val msgRatedFormat: String get() = messages.msgRatedFormat
    val msgSavedProfileFormat: String get() = messages.msgSavedProfileFormat
    val msgDuplicatedProfileFormat: String get() = messages.msgDuplicatedProfileFormat
    val msgSavedApiSourceFormat: String get() = messages.msgSavedApiSourceFormat
    val msgRestoredBackupFormat: String get() = messages.msgRestoredBackupFormat
    val msgSyncedBackupFormat: String get() = messages.msgSyncedBackupFormat
    val msgLauncherIconUpdatedFormat: String get() = messages.msgLauncherIconUpdatedFormat
    val msgGeoPolicySaved: String get() = messages.msgGeoPolicySaved
    val msgModerationUpdatedFormat: String get() = messages.msgModerationUpdatedFormat
    val msgReportMarkedFormat: String get() = messages.msgReportMarkedFormat
    val msgMonitorCooldown: String get() = messages.msgMonitorCooldown
    val msgSelectedVpnNoticeFormat: String get() = messages.msgSelectedVpnNoticeFormat
    val msgExportedBackupFormat: String get() = messages.msgExportedBackupFormat
    val msgBackupEmptyOrUnreadable: String get() = messages.msgBackupEmptyOrUnreadable
    val msgCheckoutBrowserError: String get() = messages.msgCheckoutBrowserError
    val statusDefaultSelectPrompt: String get() = messages.statusDefaultSelectPrompt
    val dnsSystemDefault: String get() = messages.dnsSystemDefault
    val marketFeaturedSalesFormat: String get() = messages.marketFeaturedSalesFormat
    val marketSellerDefault: String get() = messages.marketSellerDefault
    val marketTitleValidationErr: String get() = messages.marketTitleValidationErr
    val marketSecretValidationErr: String get() = messages.marketSecretValidationErr
    val marketPriceValidationErr: String get() = messages.marketPriceValidationErr
    val marketReplacePayloadOpt: String get() = messages.marketReplacePayloadOpt
    val adminReportsCountFormat: String get() = messages.adminReportsCountFormat

    // V5.0 Server Lab & Open Source delegations
    val navServers: String get() = serverLab.navServers
    val secondarySlogan: String get() = serverLab.secondarySlogan
    val setRouteLabTitle: String get() = serverLab.setRouteLabTitle
    val setRouteLabSub: String get() = serverLab.setRouteLabSub
    val setRouteOpenSourceTitle: String get() = serverLab.setRouteOpenSourceTitle
    val setRouteOpenSourceSub: String get() = serverLab.setRouteOpenSourceSub
    val labTitle: String get() = serverLab.labTitle
    val labSubtitle: String get() = serverLab.labSubtitle
    val labNetworkStatus: String get() = serverLab.labNetworkStatus
    val labPermissionStatus: String get() = serverLab.labPermissionStatus
    val labActiveEngineTitle: String get() = serverLab.labActiveEngineTitle
    val labTuningTitle: String get() = serverLab.labTuningTitle
    val labConnectTimeoutLabel: String get() = serverLab.labConnectTimeoutLabel
    val labReadTimeoutLabel: String get() = serverLab.labReadTimeoutLabel
    val labRetryCountLabel: String get() = serverLab.labRetryCountLabel
    val labRetryDelayLabel: String get() = serverLab.labRetryDelayLabel
    val labMtuPresetLabel: String get() = serverLab.labMtuPresetLabel
    val labIpRoutingLabel: String get() = serverLab.labIpRoutingLabel
    val labAutoReconnectLabel: String get() = serverLab.labAutoReconnectLabel
    val labDnsFallbackLabel: String get() = serverLab.labDnsFallbackLabel
    val labTestConnectionBtn: String get() = serverLab.labTestConnectionBtn
    val labTestDnsBtn: String get() = serverLab.labTestDnsBtn
    val labTestProxyBtn: String get() = serverLab.labTestProxyBtn
    val labTestTunnelBtn: String get() = serverLab.labTestTunnelBtn
    val labRecheckPermBtn: String get() = serverLab.labRecheckPermBtn
    val labCopyReportBtn: String get() = serverLab.labCopyReportBtn
    val labGuideTitle: String get() = serverLab.labGuideTitle
    val labGuideBody: String get() = serverLab.labGuideBody
    val labResultWhatFailed: String get() = serverLab.labResultWhatFailed
    val labResultLayer: String get() = serverLab.labResultLayer
    val labResultRetryable: String get() = serverLab.labResultRetryable
    val labResultRecommendedAction: String get() = serverLab.labResultRecommendedAction
    val labYes: String get() = serverLab.labYes
    val labNo: String get() = serverLab.labNo
    val labPermissionGranted: String get() = serverLab.labPermissionGranted
    val labPermissionNeeded: String get() = serverLab.labPermissionNeeded
    val labReportCopied: String get() = serverLab.labReportCopied
    val openSourceSectionTitle: String get() = serverLab.openSourceSectionTitle
    val openSourceVersionFormat: String get() = serverLab.openSourceVersionFormat
    val openSourceLicenseStatusTitle: String get() = serverLab.openSourceLicenseStatusTitle
    val openSourceLicenseUndeclared: String get() = serverLab.openSourceLicenseUndeclared
    val openSourceLicenseNote: String get() = serverLab.openSourceLicenseNote
    val openSourceSourceAccess: String get() = serverLab.openSourceSourceAccess
    val openSourceReleaseNotes: String get() = serverLab.openSourceReleaseNotes
    val openSourceContribInfo: String get() = serverLab.openSourceContribInfo
    val openSourceIssueLink: String get() = serverLab.openSourceIssueLink
    val openSourceSecurityContact: String get() = serverLab.openSourceSecurityContact
    val openSourceThirdPartyTitle: String get() = serverLab.openSourceThirdPartyTitle

    // V5.0 Server Ecosystem delegations
    val hubTitle: String get() = ecosystem.hubTitle
    val hubSubtitle: String get() = ecosystem.hubSubtitle
    val hubTabProfiles: String get() = ecosystem.hubTabProfiles
    val hubTabTerminal: String get() = ecosystem.hubTabTerminal
    val hubTabFiles: String get() = ecosystem.hubTabFiles
    val hubTabRdp: String get() = ecosystem.hubTabRdp
    val hubTabDatabase: String get() = ecosystem.hubTabDatabase
    val hubTabHosting: String get() = ecosystem.hubTabHosting
    val srvAddProfile: String get() = ecosystem.srvAddProfile
    val srvEmptyTitle: String get() = ecosystem.srvEmptyTitle
    val srvEmptyBody: String get() = ecosystem.srvEmptyBody
    val srvPlainFtpWarning: String get() = ecosystem.srvPlainFtpWarning
    val srvSftpPreferred: String get() = ecosystem.srvSftpPreferred
    val srvTofuPromptTitle: String get() = ecosystem.srvTofuPromptTitle
    val srvTofuChangedBlockedTitle: String get() = ecosystem.srvTofuChangedBlockedTitle
    val srvTofuChangedBlockedBody: String get() = ecosystem.srvTofuChangedBlockedBody
    val srvTrustFingerprint: String get() = ecosystem.srvTrustFingerprint
    val srvRejectHostKey: String get() = ecosystem.srvRejectHostKey
    val termCommandHint: String get() = ecosystem.termCommandHint
    val termRunBtn: String get() = ecosystem.termRunBtn
    val termDisconnectBtn: String get() = ecosystem.termDisconnectBtn
    val termSudoNotice: String get() = ecosystem.termSudoNotice
    val termConfirmDestructiveTitle: String get() = ecosystem.termConfirmDestructiveTitle
    val termLinuxInfoBtn: String get() = ecosystem.termLinuxInfoBtn
    val termClearHistory: String get() = ecosystem.termClearHistory
    val filesUploadBtn: String get() = ecosystem.filesUploadBtn
    val filesNewFolderBtn: String get() = ecosystem.filesNewFolderBtn
    val filesNewFileBtn: String get() = ecosystem.filesNewFileBtn
    val filesRefreshBtn: String get() = ecosystem.filesRefreshBtn
    val filesTransferHistory: String get() = ecosystem.filesTransferHistory
    val filesCancelTransfer: String get() = ecosystem.filesCancelTransfer
    val rdpTitle: String get() = ecosystem.rdpTitle
    val rdpNotAvailableBadge: String get() = ecosystem.rdpNotAvailableBadge
    val rdpNotAvailableBody: String get() = ecosystem.rdpNotAvailableBody
    val rdpSavedProfiles: String get() = ecosystem.rdpSavedProfiles
    val rdpResolutionLabel: String get() = ecosystem.rdpResolutionLabel
    val dbTitle: String get() = ecosystem.dbTitle
    val dbSubtitle: String get() = ecosystem.dbSubtitle
    val dbAddProfile: String get() = ecosystem.dbAddProfile
    val dbReadOnlyBadge: String get() = ecosystem.dbReadOnlyBadge
    val dbWriteUnlockedBadge: String get() = ecosystem.dbWriteUnlockedBadge
    val dbUnlockWriteToggle: String get() = ecosystem.dbUnlockWriteToggle
    val dbConfirmDestructiveTitle: String get() = ecosystem.dbConfirmDestructiveTitle
    val dbTlsEnforcedBadge: String get() = ecosystem.dbTlsEnforcedBadge
    val dbSshTunnelLabel: String get() = ecosystem.dbSshTunnelLabel
    val dbQueryEditorLabel: String get() = ecosystem.dbQueryEditorLabel
    val dbRunQueryBtn: String get() = ecosystem.dbRunQueryBtn
    val dbTablesLabel: String get() = ecosystem.dbTablesLabel
    val dbCollectionsLabel: String get() = ecosystem.dbCollectionsLabel
    val dbDocumentsLabel: String get() = ecosystem.dbDocumentsLabel
    val dbInsertDocBtn: String get() = ecosystem.dbInsertDocBtn
    val dbPageInfoFormat: String get() = ecosystem.dbPageInfoFormat
    val hostTitle: String get() = ecosystem.hostTitle
    val hostSubtitle: String get() = ecosystem.hostSubtitle
    val hostRemoteNotice: String get() = ecosystem.hostRemoteNotice
    val hostLocalPreviewNotice: String get() = ecosystem.hostLocalPreviewNotice
    val hostInspectServerBtn: String get() = ecosystem.hostInspectServerBtn
    val hostProposePlanBtn: String get() = ecosystem.hostProposePlanBtn
    val hostExecuteApprovedBtn: String get() = ecosystem.hostExecuteApprovedBtn
    val hostBackupNotice: String get() = ecosystem.hostBackupNotice
    val hostServicesTitle: String get() = ecosystem.hostServicesTitle
    val hostVhostsTitle: String get() = ecosystem.hostVhostsTitle
    val hostLogsTitle: String get() = ecosystem.hostLogsTitle
    val hostEditorTitle: String get() = ecosystem.hostEditorTitle
    val hostPreviewHtmlBtn: String get() = ecosystem.hostPreviewHtmlBtn
    val mktCpuLabel: String get() = ecosystem.mktCpuLabel
    val mktRamLabel: String get() = ecosystem.mktRamLabel
    val mktStorageLabel: String get() = ecosystem.mktStorageLabel
    val mktBandwidthLabel: String get() = ecosystem.mktBandwidthLabel
    val mktDatacenterLabel: String get() = ecosystem.mktDatacenterLabel
    val mktVirtLabel: String get() = ecosystem.mktVirtLabel
    val mktOsLabel: String get() = ecosystem.mktOsLabel
    val mktRootAccessLabel: String get() = ecosystem.mktRootAccessLabel
    val mktBillingLabel: String get() = ecosystem.mktBillingLabel
    val mktSupportLabel: String get() = ecosystem.mktSupportLabel
    val mktTosLabel: String get() = ecosystem.mktTosLabel
    val mktContactSellerBtn: String get() = ecosystem.mktContactSellerBtn
    val mktSendInquiryBtn: String get() = ecosystem.mktSendInquiryBtn
    val mktInquiriesTitle: String get() = ecosystem.mktInquiriesTitle

    // V8.1 delegations
    val connectedExitIpUnverified: String get() = v81.connectedExitIpUnverified
    val connectedExitIpUnverifiedNote: String get() = v81.connectedExitIpUnverifiedNote
    val labLiveSnapshotTitle: String get() = v81.labLiveSnapshotTitle
    val labProtectSelfCheckBtn: String get() = v81.labProtectSelfCheckBtn
    val labIpv4CheckBtn: String get() = v81.labIpv4CheckBtn
    val labIpv6CheckBtn: String get() = v81.labIpv6CheckBtn
    val labUdpForwardingNote: String get() = v81.labUdpForwardingNote
    val labLastErrorTitle: String get() = v81.labLastErrorTitle
    val setRouteBackendTitle: String get() = v81.setRouteBackendTitle
    val setRouteBackendSub: String get() = v81.setRouteBackendSub
    val setRouteFileCenterTitle: String get() = v81.setRouteFileCenterTitle
    val setRouteFileCenterSub: String get() = v81.setRouteFileCenterSub
    val setRouteHallOfFameTitle: String get() = v81.setRouteHallOfFameTitle
    val setRouteHallOfFameSub: String get() = v81.setRouteHallOfFameSub
    val setRouteExperimentalLabTitle: String get() = v81.setRouteExperimentalLabTitle
    val setRouteExperimentalLabSub: String get() = v81.setRouteExperimentalLabSub
}

val LocalGoatStrings = staticCompositionLocalOf { GoatStringsRegistry.resolve(AppLanguage.TR) }

object GoatStringsRegistry {
    fun resolve(language: AppLanguage): GoatStrings {
        return when (language) {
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
