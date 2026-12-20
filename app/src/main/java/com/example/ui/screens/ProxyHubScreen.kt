package com.example.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ImportHistoryEntity
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.ImportPreviewResult
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.ProviderFetchState
import com.example.i18n.LocalGoatStrings
import com.example.ui.viewmodel.CommunityUiState
import com.google.firebase.auth.FirebaseUser

enum class ProxyHubTab {
    FREE_PROXY,
    MANUAL,
    MTPROTO,
    WEBSHARE,
    IMPORT_EXPORT,
    QUARANTINE,
    COMMUNITY
}

@Composable
fun ProxyHubScreen(
    initialTab: ProxyHubTab = ProxyHubTab.FREE_PROXY,
    proxies: List<ProxyProfileEntity>,
    mtprotos: List<MTProtoProfileEntity>,
    apiSources: List<ApiSourceEntity>,
    webshareAccounts: List<WebshareAccountEntity>,
    importPreview: ImportPreviewResult?,
    importHistory: List<ImportHistoryEntity>,
    communityState: CommunityUiState,
    communityFavoriteIds: Set<String>,
    currentUser: FirebaseUser?,
    testingIds: Set<String>,
    pingingIds: Set<String>,
    loadingSourceIds: Set<String> = emptySet(),
    sourceFetchStates: Map<String, ProviderFetchState> = emptyMap(),
    blockedExitCountries: List<String> = GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
    isBusy: Boolean,
    onTabSelected: (ProxyHubTab) -> Unit = {},
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
    onStartAutoPing: (List<ProxyProfileEntity>) -> Unit,
    onCancelAutoPing: () -> Unit,
    onToggleFavoriteProxy: (ProxyProfileEntity) -> Unit,
    onDuplicateProxy: (ProxyProfileEntity) -> Unit,
    onDeleteProxy: (String) -> Unit,
    onSaveManualProxy: (
        existingId: String?,
        name: String,
        protocol: com.example.data.model.ProtocolType,
        host: String,
        port: Int,
        username: String,
        passwordPlain: String,
        sock4UserId: String,
        customDns: String,
        tlsVerify: Boolean,
        supportsUdp: Boolean,
        notes: String
    ) -> Unit,
    onRefreshAllProviders: () -> Unit,
    onRefreshApiSource: (ApiSourceEntity) -> Unit,
    onSaveMTProto: (String?, String, String, Int, String, String, String, String, String) -> Unit,
    onDeleteMTProto: (String) -> Unit,
    onToggleMTProtoFavorite: (MTProtoProfileEntity) -> Unit,
    onTestMTProto: (MTProtoProfileEntity) -> Unit,
    onSaveWebshare: (String?, String, String) -> Unit,
    onSyncWebshare: (WebshareAccountEntity) -> Unit,
    onDeleteWebshare: (String) -> Unit,
    onParseRawImport: (String, String) -> Unit,
    onFetchImportUrl: (String, Boolean) -> Unit,
    onToggleImportCandidate: (String) -> Unit,
    onSelectAllValidImport: (Boolean) -> Unit,
    onRemoveDuplicatesImport: () -> Unit,
    onCommitImport: (String) -> Unit,
    onClearImportPreview: () -> Unit,
    onSignInGoogle: () -> Unit,
    onSubmitCommunity: (String, String, String, Int, String, String, String, String, String, String?) -> Unit,
    onImportCommunity: (com.example.data.model.CommunityProfileDoc) -> Unit,
    onTestCommunity: (com.example.data.model.CommunityProfileDoc) -> Unit,
    onRateCommunity: (String, Int) -> Unit,
    onReportCommunity: (String, String, String, Long) -> Unit,
    onToggleCommunityFavorite: (String, Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onRetestQuarantined: (ProxyProfileEntity) -> Unit = onTestProxy,
    onRestoreQuarantined: (ProxyProfileEntity) -> Unit = onTestProxy,
    onSelectBestVerified: () -> Unit = {},
    proxMintQuery: com.example.data.remote.ProxMintQuery = com.example.data.remote.ProxMintQuery(),
    proxMintResult: com.example.data.remote.ProxMintPageResult? = null,
    isProxMintLoading: Boolean = false,
    onProxMintQueryChange: (com.example.data.remote.ProxMintQuery) -> Unit = {},
    onRefreshProxMint: (Boolean) -> Unit = {},
    onImportProxMint: () -> Unit = {},
    onTestProxMintImported: () -> Unit = {}
) {
    val strings = LocalGoatStrings.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(initialTab.ordinal) }
    androidx.compose.runtime.LaunchedEffect(initialTab) {
        selectedTabIndex = initialTab.ordinal
    }
    val tabs = ProxyHubTab.entries

    val quarantinedProxies = proxies.filter {
        it.isQuarantined || it.healthStatus == com.example.data.model.ProxyHealthStatus.QUARANTINED.name
    }

    fun tabTitle(tab: ProxyHubTab): String = when (tab) {
        ProxyHubTab.FREE_PROXY -> strings.proxyTabFree
        ProxyHubTab.MANUAL -> strings.proxyTabManual
        ProxyHubTab.MTPROTO -> strings.proxyTabMtproto
        ProxyHubTab.WEBSHARE -> strings.proxyTabWebshare
        ProxyHubTab.IMPORT_EXPORT -> strings.proxyTabImportExport
        ProxyHubTab.QUARANTINE -> {
            val base = com.example.data.model.ProxyQuarantineConstants.QUARANTINE_TITLE_TR
            if (quarantinedProxies.isNotEmpty()) "$base (${quarantinedProxies.size})" else base
        }
        ProxyHubTab.COMMUNITY -> strings.proxyTabCommunity
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTabIndex,
            edgePadding = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("proxy_hub_tab_row")
        ) {
            tabs.forEachIndexed { index, tab ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = {
                        selectedTabIndex = index
                        onTabSelected(tab)
                    },
                    modifier = Modifier.testTag("proxy_tab_${tab.name.lowercase()}"),
                    text = {
                        Text(
                            text = tabTitle(tab),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                )
            }
        }

        when (tabs[selectedTabIndex]) {
            ProxyHubTab.FREE_PROXY -> FreeProxyTab(
                proxies = proxies.filter {
                    it.sourceType == "FREE_PROXY_API" &&
                        !it.isQuarantined &&
                        it.healthStatus != com.example.data.model.ProxyHealthStatus.QUARANTINED.name &&
                        !com.example.data.remote.GeoAccessService.isCountryBlocked(it.countryCode, blockedExitCountries)
                },
                apiSources = apiSources,
                testingIds = testingIds,
                pingingIds = pingingIds,
                loadingSourceIds = loadingSourceIds,
                sourceFetchStates = sourceFetchStates,
                isBusy = isBusy,
                onRefreshAllProviders = onRefreshAllProviders,
                onRefreshSource = onRefreshApiSource,
                onStartAutoPing = onStartAutoPing,
                onCancelAutoPing = onCancelAutoPing,
                onTestProxy = onTestProxy,
                onConnectProxy = onConnectProxy,
                onToggleFavorite = onToggleFavoriteProxy,
                quarantinedCount = quarantinedProxies.size,
                onOpenQuarantine = {
                    selectedTabIndex = ProxyHubTab.QUARANTINE.ordinal
                    onTabSelected(ProxyHubTab.QUARANTINE)
                },
                onOpenManualImport = {
                    selectedTabIndex = ProxyHubTab.IMPORT_EXPORT.ordinal
                    onTabSelected(ProxyHubTab.IMPORT_EXPORT)
                },
                onSelectBestVerified = onSelectBestVerified,
                proxMintQuery = proxMintQuery,
                proxMintResult = proxMintResult,
                isProxMintLoading = isProxMintLoading,
                onProxMintQueryChange = onProxMintQueryChange,
                onRefreshProxMint = onRefreshProxMint,
                onImportProxMint = onImportProxMint,
                onTestProxMintImported = onTestProxMintImported
            )
            ProxyHubTab.MANUAL -> ManualProfilesTab(
                proxies = proxies.filter { it.sourceType == "USER_OWNED" || it.sourceType == "IMPORTED" || it.sourceType == "COMMUNITY" },
                testingIds = testingIds,
                pingingIds = pingingIds,
                blockedExitCountries = blockedExitCountries,
                onSave = onSaveManualProxy,
                onDuplicate = onDuplicateProxy,
                onDelete = onDeleteProxy,
                onFavorite = onToggleFavoriteProxy,
                onTest = onTestProxy,
                onConnect = onConnectProxy,
                onShowMessage = onShowMessage
            )
            ProxyHubTab.MTPROTO -> TelegramMTProtoTab(
                profiles = mtprotos,
                testingIds = testingIds,
                onSave = onSaveMTProto,
                onDelete = onDeleteMTProto,
                onToggleFavorite = onToggleMTProtoFavorite,
                onTest = onTestMTProto,
                onParseImport = onParseRawImport,
                onShowMessage = onShowMessage
            )
            ProxyHubTab.WEBSHARE -> WebshareTab(
                accounts = webshareAccounts,
                proxies = proxies.filter { it.sourceType == "WEBSHARE" },
                testingIds = testingIds,
                pingingIds = pingingIds,
                isBusy = isBusy,
                onSaveAccount = onSaveWebshare,
                onSyncAccount = onSyncWebshare,
                onDeleteAccount = onDeleteWebshare,
                onTestProxy = onTestProxy,
                onConnectProxy = onConnectProxy,
                onToggleFavorite = onToggleFavoriteProxy
            )
            ProxyHubTab.IMPORT_EXPORT -> ImportExportTab(
                proxies = proxies,
                mtprotos = mtprotos,
                importPreview = importPreview,
                importHistory = importHistory,
                isBusy = isBusy,
                onParseRawText = onParseRawImport,
                onFetchUrl = onFetchImportUrl,
                onToggleCandidate = onToggleImportCandidate,
                onSelectAllValid = onSelectAllValidImport,
                onRemoveDuplicates = onRemoveDuplicatesImport,
                onCommitImport = onCommitImport,
                onClearPreview = onClearImportPreview,
                onShowMessage = onShowMessage
            )
            ProxyHubTab.QUARANTINE -> QuarantineCenterScreen(
                quarantinedProxies = quarantinedProxies,
                testingIds = testingIds,
                onTestAgain = onRetestQuarantined,
                onRestoreRequest = onRestoreQuarantined,
                onDeletePermanently = onDeleteProxy
            )
            ProxyHubTab.COMMUNITY -> GoatXrCommunityTab(
                communityState = communityState,
                favoriteIds = communityFavoriteIds,
                currentUser = currentUser,
                testingIds = testingIds,
                isBusy = isBusy,
                onSignInGoogle = onSignInGoogle,
                onSubmitServer = onSubmitCommunity,
                onImportToLocal = onImportCommunity,
                onTestServer = onTestCommunity,
                onRateServer = onRateCommunity,
                onReportServer = onReportCommunity,
                onToggleFavorite = onToggleCommunityFavorite
            )
        }
    }
}
