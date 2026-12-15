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
import androidx.compose.ui.unit.dp
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ImportHistoryEntity
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.ImportPreviewResult
import com.example.ui.viewmodel.CommunityUiState
import com.google.firebase.auth.FirebaseUser

enum class ProxyHubTab(val title: String) {
    FREE_PROXY("Free Proxy"),
    MANUAL("Manual Profiles"),
    MTPROTO("Telegram MTProto"),
    WEBSHARE("Webshare"),
    IMPORT_EXPORT("Import & Export"),
    COMMUNITY("GoatXr Community")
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
    isBusy: Boolean,
    onConnectProxy: (ProxyProfileEntity) -> Unit,
    onTestProxy: (ProxyProfileEntity) -> Unit,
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
    onRefreshApiSource: (ApiSourceEntity) -> Unit,
    onSaveApiSource: (ApiSourceEntity) -> Unit,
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
    onShowMessage: (String) -> Unit
) {
    var selectedTabIndex by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.ordinal) }
    val tabs = ProxyHubTab.entries

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(
            selectedTabIndex = selectedTabIndex,
            edgePadding = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            tabs.forEachIndexed { index, tab ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(tab.title, modifier = Modifier.padding(horizontal = 4.dp)) }
                )
            }
        }

        when (tabs[selectedTabIndex]) {
            ProxyHubTab.FREE_PROXY -> FreeProxyTab(
                proxies = proxies.filter { it.sourceType == "FREE_PROXY_API" },
                apiSources = apiSources,
                testingIds = testingIds,
                isBusy = isBusy,
                onRefreshSource = onRefreshApiSource,
                onSaveSource = onSaveApiSource,
                onTestProxy = onTestProxy,
                onConnectProxy = onConnectProxy,
                onToggleFavorite = onToggleFavoriteProxy
            )
            ProxyHubTab.MANUAL -> ManualProfilesTab(
                proxies = proxies.filter { it.sourceType == "USER_OWNED" || it.sourceType == "IMPORTED" || it.sourceType == "COMMUNITY" },
                testingIds = testingIds,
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
