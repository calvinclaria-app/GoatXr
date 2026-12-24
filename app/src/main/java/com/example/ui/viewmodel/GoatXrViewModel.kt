package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.GoatXrApplication
import com.example.data.local.ApiSourceEntity
import com.example.data.local.AppConvertPreferenceEntity
import com.example.data.local.ApplicationFilterEntity
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.FileUploadMetadataEntity
import com.example.data.local.ImportHistoryEntity
import com.example.data.local.IpRoutingPreference
import com.example.data.local.LocalFileMetadataEntity
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.SelectedApplicationEntity
import com.example.data.local.UserConsentStateEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.local.VerifiedConnectionSessionEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.AppRoutingMode
import com.example.data.model.AuditEventDoc
import com.example.data.model.CityBackgroundMode
import com.example.data.model.CommunityProfileDoc
import com.example.data.model.ConnectionErrorCategory
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.ImportPreviewResult
import com.example.data.model.LauncherIconOption
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceInquiryDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplacePurchaseDoc
import com.example.data.model.MarketplaceReportDoc
import com.example.data.model.PaymentProvider
import com.example.data.model.ProtocolType
import com.example.data.model.SellerPayoutDoc
import com.example.data.model.SellerProfileDoc
import com.example.data.model.VerificationStatus
import com.example.data.model.VpsSpecInput
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.GoatXrPolicyConstants
import com.example.data.remote.IpCheckService
import com.example.data.remote.LiveServerMonitorPolicy
import com.example.data.remote.ProviderFetchState
import com.example.data.remote.PaymentCheckoutResult
import com.example.data.remote.PaymentGatewayClient
import com.example.data.remote.ProfileImportParser
import com.example.data.remote.ProxyApiScraperService
import com.example.data.remote.ProxyProviderRepository
import com.example.data.remote.ProxyTester
import com.example.data.remote.SingleFlightProbeRegistry
import com.example.data.remote.WebshareService
import com.example.data.model.ConnectionReport
import com.example.data.model.IpLocationResult
import com.example.data.model.IpLocationSourceStatus
import com.example.data.model.NetworkPerformanceSample
import com.example.data.model.NetworkStatus
import com.example.data.model.ProtocolCapabilities
import com.example.data.model.ProxyPingState
import com.example.data.remote.NetworkPerformanceMonitor
import com.example.data.remote.SmartIpIntelligence
import com.example.data.repository.AuthRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.CommunityRepository
import com.example.data.repository.FileCenterRepository
import com.example.data.repository.FileConfigInspectionResult
import com.example.data.repository.FileImportOutcome
import com.example.data.repository.HallOfFameSummary
import com.example.data.repository.MarketplaceRepository
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import com.example.security.KeystoreCryptoManager
import com.example.ui.theme.ThemeConfiguration
import com.example.util.DevicePackageHelper
import com.example.util.FirebaseAvailability
import com.example.util.GuestModeUiCopy
import com.example.util.HallOfFameShareCardGenerator
import com.example.util.ShareCardAspect
import com.example.vpn.GoatXrVpnService
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.util.UUID

sealed interface CommunityUiState {
    data object GuestLocked : CommunityUiState
    data object Loading : CommunityUiState
    data class Success(val items: List<CommunityProfileDoc>) : CommunityUiState
    data class Error(val message: String) : CommunityUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class GoatXrViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {
    private val app = application as GoatXrApplication
    private val db = app.database
    private val prefsRepo = app.preferencesRepository
    private val isCloudFeatureEnabled: Boolean
        get() = FirebaseAvailability.isCloudAuthAndSyncAvailable(app)

    private val authRepo: AuthRepository? by lazy {
        if (isCloudFeatureEnabled) AuthRepository(app, db.proxyProfileDao()) else null
    }
    private val communityRepo: CommunityRepository? by lazy {
        if (isCloudFeatureEnabled) CommunityRepository(app) else null
    }
    private val backupRepo = BackupRepository(application, db, prefsRepo)
    private val geoService = GeoAccessService(application)
    private val paymentGateway = PaymentGatewayClient()
    private val marketplaceRepo: MarketplaceRepository? by lazy {
        if (isCloudFeatureEnabled) MarketplaceRepository(app, db, paymentClient = paymentGateway) else null
    }
    private val proxyProviderRepo = ProxyProviderRepository()
    private val scraper = ProxyApiScraperService(proxyProviderRepo)
    private val webshareService = WebshareService()
    private val fileCenterRepo = FileCenterRepository(application, db)
    private val hallOfFameRepo = app.hallOfFameRepository

    val currentUser: StateFlow<FirebaseUser?> = (authRepo?.observeAuthUser() ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val preferences: StateFlow<UserPreferencesSnapshot> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferencesSnapshot())

    val telemetry: StateFlow<ConnectionTelemetry> = GoatXrVpnService.telemetryState

    private val smartIp = SmartIpIntelligence()
    private val _connectionReport = MutableStateFlow(ConnectionReport())
    val connectionReport: StateFlow<ConnectionReport> = _connectionReport.asStateFlow()
    private val liveSamples = mutableListOf<NetworkPerformanceSample>()
    private var liveSamplesSessionKey: String = ""
    private var resolvedLocationIp: String = ""
    private var resolvedIpLocation: IpLocationResult = IpLocationResult(
        sourceStatus = IpLocationSourceStatus.DISCONNECTED
    )

    // V16 ProxMint Free Proxy Data Engine & Smart Failover state
    private val proxMintProvider = com.example.data.remote.ProxMintProvider()
    private val _proxMintQuery = MutableStateFlow(com.example.data.remote.ProxMintQuery())
    val proxMintQuery: StateFlow<com.example.data.remote.ProxMintQuery> = _proxMintQuery.asStateFlow()
    private val _proxMintResult = MutableStateFlow<com.example.data.remote.ProxMintPageResult?>(null)
    val proxMintResult: StateFlow<com.example.data.remote.ProxMintPageResult?> = _proxMintResult.asStateFlow()
    private val _isProxMintLoading = MutableStateFlow(false)
    val isProxMintLoading: StateFlow<Boolean> = _isProxMintLoading.asStateFlow()
    private val _smartFailoverState = MutableStateFlow(com.example.data.model.SmartFailoverState())
    val smartFailoverState: StateFlow<com.example.data.model.SmartFailoverState> = _smartFailoverState.asStateFlow()

    // V32 GoatXR Melissa — strictly in-memory baseline IP (never persisted to Room or history)
    private val _baselineIpState = MutableStateFlow<com.example.data.remote.GoatIpIntelligence.ExitIpVerificationResult?>(null)
    val baselineIpState: StateFlow<com.example.data.remote.GoatIpIntelligence.ExitIpVerificationResult?> = _baselineIpState.asStateFlow()
    private val _baselineIpLoading = MutableStateFlow(false)
    val baselineIpLoading: StateFlow<Boolean> = _baselineIpLoading.asStateFlow()

    // V32 GoatXR Melissa — Oto Plus bounded scanner state
    private val _otoPlusScanState = MutableStateFlow(com.example.vpn.OtoPlusEngine.OtoPlusScanState())
    val otoPlusScanState: StateFlow<com.example.vpn.OtoPlusEngine.OtoPlusScanState> = _otoPlusScanState.asStateFlow()
    private var otoPlusJob: kotlinx.coroutines.Job? = null
    private var otoPlusEstimatedBytesToday: Long = 0L
    private var otoPlusLastCompletedAtMs: Long = 0L

    // V32.1 Controlled Auto Plus Failover & NetworkChangeObserver
    private val _autoPlusAttemptState = MutableStateFlow(com.example.vpn.AutoPlusAttemptState())
    val autoPlusAttemptState: StateFlow<com.example.vpn.AutoPlusAttemptState> = _autoPlusAttemptState.asStateFlow()
    private var autoPlusCoordinator: com.example.vpn.AutoPlusCoordinator? = null
    private var autoPlusFailoverJob: kotlinx.coroutines.Job? = null
    private var connectTapGuardActive = false
    private var lastAutoPlusHandledErrorAtMs: Long = 0L
    private var networkChangeObserver: com.example.vpn.NetworkChangeObserver? = null

    val allProxies: StateFlow<List<ProxyProfileEntity>> = db.proxyProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vpnProfiles: StateFlow<List<VpnProfileEntity>> = db.vpnProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mtProtoProfiles: StateFlow<List<MTProtoProfileEntity>> = db.mtProtoProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val apiSources: StateFlow<List<ApiSourceEntity>> = db.apiSourceDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val webshareAccounts: StateFlow<List<WebshareAccountEntity>> = db.webshareAccountDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dnsConfigs: StateFlow<List<DnsConfigurationEntity>> = db.dnsConfigurationDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appFilters: StateFlow<List<ApplicationFilterEntity>> = db.applicationFilterDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionHistory: StateFlow<List<ConnectionHistoryEntity>> = db.connectionHistoryDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importHistory: StateFlow<List<ImportHistoryEntity>> = db.importHistoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backupHistory: StateFlow<List<BackupMetadataEntity>> = db.backupMetadataDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- V8.1 Hall of Fame, File Center & Experimental App Convert Flows ---
    val hallOfFameSummary: StateFlow<HallOfFameSummary> = hallOfFameRepo.observeSummary()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HallOfFameSummary())

    val hallOfFameSessions: StateFlow<List<VerifiedConnectionSessionEntity>> = hallOfFameRepo.observeSessions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fileCenterFiles: StateFlow<List<LocalFileMetadataEntity>> = fileCenterRepo.observeFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fileCenterUploads: StateFlow<List<FileUploadMetadataEntity>> = fileCenterRepo.observeUploadMetadata()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingConfigInspection = MutableStateFlow<FileConfigInspectionResult?>(null)
    val pendingConfigInspection: StateFlow<FileConfigInspectionResult?> = _pendingConfigInspection.asStateFlow()

    val selectedExperimentalApps: StateFlow<List<SelectedApplicationEntity>> = db.selectedApplicationDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appConvertPreference: StateFlow<AppConvertPreferenceEntity?> = db.appConvertPreferenceDao().observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val communityState: StateFlow<CommunityUiState> = currentUser
        .flatMapLatest { user ->
            val repo = communityRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) {
                flowOf(CommunityUiState.GuestLocked)
            } else {
                repo.observeApprovedProfiles()
                    .map<List<CommunityProfileDoc>, CommunityUiState> { CommunityUiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val root = firestoreError ?: error
                        emit(CommunityUiState.Error(root.localizedMessage ?: "Failed to load community servers"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CommunityUiState.GuestLocked)

    val communityFavoriteIds: StateFlow<Set<String>> = currentUser
        .flatMapLatest { user ->
            val repo = communityRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptySet())
            else repo.observeUserFavorites(user.uid)
                .map { docs -> docs.map { it.profileId }.toSet() }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    emit(emptySet())
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _testingIds = MutableStateFlow<Set<String>>(emptySet())
    val testingIds: StateFlow<Set<String>> = _testingIds.asStateFlow()

    private val _pingingIds = MutableStateFlow<Set<String>>(emptySet())
    val pingingIds: StateFlow<Set<String>> = _pingingIds.asStateFlow()

    private val _loadingSourceIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingSourceIds: StateFlow<Set<String>> = _loadingSourceIds.asStateFlow()

    private val _sourceFetchStates = MutableStateFlow<Map<String, ProviderFetchState>>(emptyMap())
    val sourceFetchStates: StateFlow<Map<String, ProviderFetchState>> = _sourceFetchStates.asStateFlow()

    private val _importPreview = MutableStateFlow<ImportPreviewResult?>(null)
    val importPreview: StateFlow<ImportPreviewResult?> = _importPreview.asStateFlow()

    // --- v1.3 Geo Access Policy, Marketplace & Admin ---
    private val _geoDecision = MutableStateFlow<GeoPolicyDecision>(GeoPolicyDecision.Checking)
    val geoDecision: StateFlow<GeoPolicyDecision> = _geoDecision.asStateFlow()

    val publicListings: StateFlow<List<MarketplaceListingDoc>> =
        (marketplaceRepo?.observePublicListings() ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val featuredSellers: StateFlow<List<SellerProfileDoc>> =
        (marketplaceRepo?.observeFeaturedSellers() ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerProfile: StateFlow<SellerProfileDoc?> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(null)
            else repo.observeSellerProfile(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val sellerListings: StateFlow<List<MarketplaceListingDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeSellerListings(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buyerPurchases: StateFlow<List<MarketplacePurchaseDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeBuyerPurchases(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerPurchases: StateFlow<List<MarketplacePurchaseDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeSellerPurchases(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerPayouts: StateFlow<List<SellerPayoutDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeSellerPayouts(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val marketplaceFavorites: StateFlow<Set<String>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptySet())
            else repo.observeFavorites(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val buyerInquiries: StateFlow<List<MarketplaceInquiryDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeBuyerInquiries(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerInquiries: StateFlow<List<MarketplaceInquiryDoc>> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(emptyList())
            else repo.observeSellerInquiries(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isAdmin: StateFlow<Boolean> = currentUser
        .flatMapLatest { user ->
            val repo = marketplaceRepo
            if (!isCloudFeatureEnabled || user == null || repo == null) flowOf(false)
            else repo.observeIsAdmin(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val adminReports: StateFlow<List<MarketplaceReportDoc>> = isAdmin
        .flatMapLatest { admin ->
            val repo = marketplaceRepo
            if (isCloudFeatureEnabled && admin && repo != null) repo.observeAdminReports() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val adminListings: StateFlow<List<MarketplaceListingDoc>> = isAdmin
        .flatMapLatest { admin ->
            val repo = marketplaceRepo
            if (isCloudFeatureEnabled && admin && repo != null) repo.observeAdminListings() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditEvents: StateFlow<List<AuditEventDoc>> = isAdmin
        .flatMapLatest { admin ->
            val repo = marketplaceRepo
            if (isCloudFeatureEnabled && admin && repo != null) repo.observeAuditEvents() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingCheckoutRedirect = MutableStateFlow<PaymentCheckoutResult?>(null)
    val pendingCheckoutRedirect: StateFlow<PaymentCheckoutResult?> = _pendingCheckoutRedirect.asStateFlow()

    private val probeRegistry = SingleFlightProbeRegistry()
    private val probeSemaphore = Semaphore(LiveServerMonitorPolicy.MAX_CONCURRENT_PROBES)
    private var proxyAutoPingJob: kotlinx.coroutines.Job? = null
    private val _lastMonitorRunAt = MutableStateFlow<Long?>(null)
    val lastMonitorRunAt: StateFlow<Long?> = _lastMonitorRunAt.asStateFlow()
    private var lastManualRefreshAt: Long = 0L

    val isPaymentBackendConfigured: Boolean
        get() = BuildConfig.GOOGLE_SIGN_IN_ENABLED && paymentGateway.isBackendConfigured()

    private fun localizedStrings() = GoatStringsRegistry.resolve(preferences.value.language)

    init {
        viewModelScope.launch {
            prefsRepo.ensureInitialLanguagePersisted()
        }
        refreshGeoPolicy()
        startLiveMonitorLoop()
        startLiveConnectionReportMonitor()
        startNetworkChangeAndFailoverObservers()
    }

    private fun startNetworkChangeAndFailoverObservers() {
        networkChangeObserver = com.example.vpn.NetworkChangeObserver(
            context = app,
            scope = viewModelScope,
            debounceMs = 900L,
            onPathChanged = {
                if (preferences.value.checkIpAutoFetchEnabled &&
                    telemetry.value.state != ConnectionState.CONNECTED
                ) {
                    refreshBaselineIp()
                }
            },
            onPathLost = {
                if (telemetry.value.state != ConnectionState.CONNECTED) {
                    _baselineIpState.value = null
                }
            }
        ).also { it.start() }

        viewModelScope.launch {
            telemetry.collect { snap ->
                when (snap.state) {
                    ConnectionState.CONNECTED -> {
                        connectTapGuardActive = false
                        autoPlusFailoverJob?.cancel()
                        autoPlusFailoverJob = null
                        _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)
                    }
                    ConnectionState.DISCONNECTED -> {
                        connectTapGuardActive = false
                        if (preferences.value.checkIpAutoFetchEnabled &&
                            _baselineIpState.value == null &&
                            !_baselineIpLoading.value
                        ) {
                            refreshBaselineIp()
                        }
                    }
                    else -> if (snap.state.isFailure) {
                        connectTapGuardActive = false
                        maybeScheduleAutoPlusFailover(snap)
                    }
                }
            }
        }
    }

    private fun maybeScheduleAutoPlusFailover(failedTelemetry: ConnectionTelemetry) {
        val prefs = preferences.value
        val coordinator = autoPlusCoordinator ?: return
        if (!prefs.otoPlusEnabled || !prefs.otoPlusDisclosureAccepted) return
        if (failedTelemetry.state == ConnectionState.REGION_RESTRICTED) return
        val diagTs = GoatXrVpnService.diagnosticState.value.lastErrorAtMs ?: 0L
        if (diagTs > 0L && diagTs == lastAutoPlusHandledErrorAtMs) return
        if (failedTelemetry.activeProfileId != null) {
            coordinator.markFailed(failedTelemetry.activeProfileId)
        }
        val canFailover = coordinator.shouldFailoverAfterError(
            category = failedTelemetry.errorCategory,
            isCurrentlyConnected = false
        )
        if (!canFailover) {
            _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)
            return
        }
        val next = coordinator.selectNextCandidate(
            allProfiles = allProxies.value,
            blockedExitCountries = currentBlockedExitCountries().toSet()
        )
        if (next == null) {
            _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)
            return
        }
        lastAutoPlusHandledErrorAtMs = diagTs
        val attempt = coordinator.currentAttempt()
        val maxAttempts = prefs.otoPlusMaxRetries.coerceIn(2, com.example.vpn.AutoPlusFailoverPlan.DEFAULT_MAX_ATTEMPTS)
        val label = coordinator.formatCandidateLabel(next)
        val backoffMs = coordinator.computeBackoffMs(attempt)
        _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(
            active = true,
            attemptNumber = attempt,
            maxAttempts = maxAttempts,
            currentProfileId = next.id,
            currentCandidateLabel = label,
            triedProfileIds = coordinator.triedIds(),
            lastReasonTr = failedTelemetry.errorCategory?.localizedTitle(prefs.language).orEmpty()
        )
        autoPlusFailoverJob?.cancel()
        autoPlusFailoverJob = viewModelScope.launch {
            kotlinx.coroutines.delay(backoffMs)
            if (coordinator.isCancelled()) return@launch
            if (telemetry.value.state == ConnectionState.CONNECTED) return@launch
            prefsRepo.setActiveProfile(next.id, "PROXY")
            GoatXrVpnService.startConnection(app, next.id, "PROXY")
        }
    }

    fun cancelAutoPlusFailover() {
        autoPlusCoordinator?.cancelCycle()
        autoPlusCoordinator = null
        autoPlusFailoverJob?.cancel()
        autoPlusFailoverJob = null
        connectTapGuardActive = false
        _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)
        GoatXrVpnService.stopConnection(app)
    }

    private fun startLiveConnectionReportMonitor() {
        viewModelScope.launch(Dispatchers.IO) {
            telemetry
                .map {
                    Triple(
                        it.state == ConnectionState.CONNECTED,
                        "${it.activeProfileId}|${it.serverHost}|${it.serverPort}",
                        it.protocol
                    )
                }
                .distinctUntilChanged()
                .collectLatest { (connected, endpointKey, protocol) ->
                    val isTcpOnly = protocol?.let {
                        ProtocolCapabilities.resolve(it, engineAvailable = false).tcpOnlyMode
                    } ?: false
                    val protoLabel = protocol?.displayName ?: "—"

                    if (!connected) {
                        liveSamplesSessionKey = ""
                        liveSamples.clear()
                        resolvedLocationIp = ""
                        resolvedIpLocation = IpLocationResult(
                            sourceStatus = IpLocationSourceStatus.DISCONNECTED
                        )
                        _connectionReport.value = NetworkPerformanceMonitor.buildReport(
                            connected = false,
                            protocolLabel = protoLabel,
                            isTcpOnly = isTcpOnly,
                            samples = emptyList(),
                            ipLocation = resolvedIpLocation
                        )
                        return@collectLatest
                    }

                    if (endpointKey != liveSamplesSessionKey) {
                        liveSamplesSessionKey = endpointKey
                        liveSamples.clear()
                        resolvedLocationIp = ""
                        resolvedIpLocation = IpLocationResult(
                            sourceStatus = IpLocationSourceStatus.UNAVAILABLE
                        )
                    }

                    _connectionReport.value = NetworkPerformanceMonitor.buildReport(
                        connected = true,
                        protocolLabel = protoLabel,
                        isTcpOnly = isTcpOnly,
                        samples = liveSamples.toList(),
                        ipLocation = resolvedIpLocation
                    )

                    while (isActive) {
                        val current = telemetry.value
                        if (current.state != ConnectionState.CONNECTED) break

                        if (current.exitIpVerified && current.publicIp.isNotBlank() &&
                            current.publicIp != resolvedLocationIp
                        ) {
                            resolvedLocationIp = current.publicIp
                            resolvedIpLocation = smartIp.lookupExitIp(
                                exitIp = current.publicIp,
                                isTunnelConnected = true
                            )
                        }

                        val sample = NetworkPerformanceMonitor.measureTcpRtt(
                            host = current.serverHost,
                            port = current.serverPort
                        )
                        liveSamples.add(sample)
                        if (liveSamples.size > NetworkPerformanceMonitor.DEFAULT_MAX_SAMPLES) {
                            liveSamples.removeAt(0)
                        }

                        _connectionReport.value = NetworkPerformanceMonitor.buildReport(
                            connected = true,
                            protocolLabel = current.protocol?.displayName ?: protoLabel,
                            isTcpOnly = isTcpOnly,
                            samples = liveSamples.toList(),
                            ipLocation = resolvedIpLocation
                        )
                        delay(3000L)
                    }
                }
        }
    }

    private fun startLiveMonitorLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            delay(2500L)
            while (isActive) {
                val snapshot = preferences.value
                val intervalSec = LiveServerMonitorPolicy.clampIntervalSeconds(snapshot.monitorIntervalSeconds)
                if (snapshot.autoMonitorEnabled) {
                    runMonitorSweep(
                        intervalMs = intervalSec * 1000L,
                        forceAll = false
                    )
                }
                delay(intervalSec * 1000L)
            }
        }
    }

    fun setAutoMonitorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoMonitorEnabled(enabled)
            if (enabled) {
                triggerLiveMonitorSweep(forceAll = false)
            }
        }
    }

    fun setMonitorIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            prefsRepo.setMonitorIntervalSeconds(LiveServerMonitorPolicy.clampIntervalSeconds(seconds))
        }
    }

    fun triggerLiveMonitorSweep(forceAll: Boolean = true) {
        val now = System.currentTimeMillis()
        if (forceAll && now - lastManualRefreshAt < LiveServerMonitorPolicy.MANUAL_REFRESH_COOLDOWN_MS) {
            _statusBanner.value = localizedStrings().msgMonitorCooldown
            return
        }
        if (forceAll) lastManualRefreshAt = now
        viewModelScope.launch(Dispatchers.IO) {
            val intervalMs = LiveServerMonitorPolicy.clampIntervalSeconds(preferences.value.monitorIntervalSeconds) * 1000L
            runMonitorSweep(intervalMs = intervalMs, forceAll = forceAll)
        }
    }

    private suspend fun runMonitorSweep(intervalMs: Long, forceAll: Boolean) {
        val now = System.currentTimeMillis()
        val allProxyList = db.proxyProfileDao().getAllOnce()
        val allVpnList = db.vpnProfileDao().getAllOnce()
        val activeIds = probeRegistry.snapshot()

        val dueProxies = LiveServerMonitorPolicy.selectDueProxyIds(
            proxies = allProxyList,
            nowMs = now,
            intervalMs = intervalMs,
            activeTestingIds = activeIds,
            forceAll = forceAll
        )
        val dueVpns = LiveServerMonitorPolicy.selectDueVpnIds(
            vpns = allVpnList,
            nowMs = now,
            intervalMs = intervalMs,
            activeTestingIds = activeIds,
            forceAll = forceAll
        )
        if (dueProxies.isEmpty() && dueVpns.isEmpty()) return

        coroutineScope {
            val proxyJobs = dueProxies.map { proxy ->
                async { probeSingleProxyInternal(proxy, emitBanner = false) }
            }
            val vpnJobs = dueVpns.map { vpn ->
                async { probeSingleVpnInternal(vpn, emitBanner = false) }
            }
            proxyJobs.awaitAll()
            vpnJobs.awaitAll()
        }
        _lastMonitorRunAt.value = System.currentTimeMillis()
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun showMessage(msg: String) {
        _statusBanner.value = msg
    }

    fun showGuestUnavailableMessage() {
        _statusBanner.value = GuestModeUiCopy.cloudUnavailableBanner(preferences.value.language)
    }

    fun clearCheckoutRedirect() {
        _pendingCheckoutRedirect.value = null
    }

    // --- Language & Geo Policy ---
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(language)
            if (isCloudFeatureEnabled) {
                authRepo?.updatePreferredLanguage(language.code)
            }
        }
    }

    fun refreshGeoPolicy() {
        viewModelScope.launch {
            _geoDecision.value = GeoPolicyDecision.Checking
            val decision = geoService.verifyAccessPolicy()
            _geoDecision.value = decision
            if (decision is GeoPolicyDecision.Blocked) {
                GoatXrVpnService.stopConnection(app)
            }
        }
    }

    fun submitGeoAppeal(note: String) {
        if (!isCloudFeatureEnabled) {
            showGuestUnavailableMessage()
            return
        }
        val current = _geoDecision.value
        if (current !is GeoPolicyDecision.Blocked) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = geoService.submitRegionalAppeal(current.detectedCountryCode, current.publicIp, note)
            _isBusy.value = false
            val strings = GoatStringsRegistry.resolve(preferences.value.language)
            res.onSuccess {
                _statusBanner.value = strings.geoAppealSubmitted
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to submit appeal"
            }
        }
    }

    // --- Authentication ---
    fun attemptSilentSignIn(context: Context) {
        val repo = authRepo
        if (!isCloudFeatureEnabled || repo == null) return
        viewModelScope.launch { repo.attemptSilentAutoSignIn(context) }
    }

    fun signInWithGoogle(context: Context) {
        val repo = authRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.signInWithGoogleInteractive(context)
            _isBusy.value = false
            res.onSuccess { user ->
                repo.updatePreferredLanguage(preferences.value.language.code)
                refreshGeoPolicy()
                val label = user.displayName ?: user.email ?: localizedStrings().settingsGoogleLinked
                _statusBanner.value = String.format(localizedStrings().msgSignedInAsFormat, label)
            }.onFailure { err ->
                if (err !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
                }
            }
        }
    }

    fun migrateGuestProfiles() {
        val repo = authRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.migrateGuestProfilesToAccount()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = String.format(localizedStrings().msgMigratedProfilesFormat, count)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun signOut(context: Context) {
        val repo = authRepo
        if (!isCloudFeatureEnabled || repo == null) {
            _statusBanner.value = localizedStrings().msgSwitchedToGuest
            return
        }
        viewModelScope.launch {
            repo.signOut(context)
            _statusBanner.value = localizedStrings().msgSwitchedToGuest
        }
    }

    fun deleteAccount(context: Context) {
        val repo = authRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.deleteAccount(context)
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = localizedStrings().msgAccountDeleted
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    // --- Selection & Connection ---
    fun currentBlockedExitCountries(): List<String> {
        return when (val g = _geoDecision.value) {
            is GeoPolicyDecision.Allowed -> g.policy.blockedExitCountries
            is GeoPolicyDecision.Blocked -> g.policy.blockedExitCountries
            is GeoPolicyDecision.VerificationError -> g.policy.blockedExitCountries
            GeoPolicyDecision.Checking -> GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
        }
    }

    fun selectProfile(profileId: String, kind: String) {
        viewModelScope.launch {
            prefsRepo.setActiveProfile(profileId, kind)
            val proxy = if (kind != "VPN") db.proxyProfileDao().getById(profileId) else null
            val blocked = proxy != null && GeoAccessService.isCountryBlocked(proxy.countryCode, currentBlockedExitCountries())
            GoatXrVpnService.publishUiState(
                ConnectionTelemetry(
                    state = if (blocked) ConnectionState.PROFILE_BLOCKED else ConnectionState.SERVER_SELECTED,
                    activeProfileId = profileId,
                    activeProfileName = proxy?.name ?: "",
                    protocol = proxy?.let { p -> enumValues<ProtocolType>().firstOrNull { it.name == p.protocol } },
                    serverHost = proxy?.host.orEmpty(),
                    serverPort = proxy?.port ?: 0,
                    countryCode = proxy?.countryCode.orEmpty(),
                    countryName = proxy?.countryName.orEmpty(),
                    selectedServerBlocked = blocked,
                    isExitCountryRestriction = blocked,
                    errorCategory = if (blocked) ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION else null,
                    statusDetail = if (blocked) {
                        GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR
                    } else {
                        localizedStrings().statusDefaultSelectPrompt
                    }
                )
            )
        }
    }

    fun clearFailureToHome() {
        val hasSelected = !preferences.value.activeProfileId.isNullOrBlank()
        GoatXrVpnService.resetFailureState(hasSelectedServer = hasSelected)
    }

    /**
     * Initiates VPN connection only after validating server selection, exit-country policy (DE),
     * and regional access policy. Returns false immediately if no server is selected so UI can redirect.
     */
    fun connectSelected(context: Context): Boolean {
        val prefs = preferences.value
        val activeId = prefs.activeProfileId
        val kind = prefs.activeProfileKind ?: "PROXY"
        if (activeId.isNullOrBlank()) {
            val isTr = prefs.language == AppLanguage.TR
            _statusBanner.value = if (isTr) {
                GoatXrPolicyConstants.NO_SERVER_SELECTED_MESSAGE_TR
            } else {
                localizedStrings().msgSelectProfileFirst
            }
            return false
        }
        connectProfileDirectly(context, activeId, kind)
        return true
    }

    fun connectProfileDirectly(context: Context, profileId: String, kind: String) {
        if (connectTapGuardActive || telemetry.value.state.isInProgress) return
        connectTapGuardActive = true
        val prefs = preferences.value
        val maxAttempts = prefs.otoPlusMaxRetries.coerceIn(2, com.example.vpn.AutoPlusFailoverPlan.DEFAULT_MAX_ATTEMPTS)
        autoPlusCoordinator = com.example.vpn.AutoPlusCoordinator(
            plan = com.example.vpn.AutoPlusFailoverPlan(
                maxAttempts = maxAttempts,
                allowFreePublicFallback = prefs.otoPlusAllowFreeSources,
                allowPrivateOrPurchasedOptIn = prefs.otoPlusPrioritizePurchased
            )
        ).also { it.beginNewCycle(profileId) }
        _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)

        viewModelScope.launch {
            prefsRepo.setActiveProfile(profileId, kind)
            val isTr = preferences.value.language == AppLanguage.TR
            val policyBlockedExit = currentBlockedExitCountries()

            // Block quarantined or restricted exit country (e.g., DE) BEFORE requesting or starting VPN tunnel
            if (kind != "VPN") {
                val proxy = db.proxyProfileDao().getById(profileId)
                if (proxy != null && (proxy.isQuarantined || proxy.healthStatus == com.example.data.model.ProxyHealthStatus.QUARANTINED.name)) {
                    val msg = if (isTr) {
                        "Bu proxy karantinada olduğu için bağlanılamaz. Önce Karantina Merkezi üzerinden doğrulayın."
                    } else {
                        "This proxy is quarantined and cannot be used until validation succeeds."
                    }
                    _statusBanner.value = msg
                    GoatXrVpnService.publishUiState(
                        ConnectionTelemetry(
                            state = ConnectionState.PROFILE_BLOCKED,
                            activeProfileId = proxy.id,
                            activeProfileName = proxy.name,
                            protocol = enumValues<ProtocolType>().firstOrNull { it.name == proxy.protocol },
                            serverHost = proxy.host,
                            serverPort = proxy.port,
                            countryCode = proxy.countryCode,
                            countryName = proxy.countryName,
                            selectedServerBlocked = true,
                            isExitCountryRestriction = false,
                            errorCategory = ConnectionErrorCategory.INVALID_PROXY_CONFIG,
                            statusDetail = msg
                        )
                    )
                    return@launch
                }
                if (proxy != null && GeoAccessService.isCountryBlocked(proxy.countryCode, policyBlockedExit)) {
                    val msg = if (isTr) {
                        GoatXrPolicyConstants.BLOCKED_EXIT_PROFILE_MESSAGE_TR
                    } else {
                        "This server's exit country is unavailable due to the current connection policy."
                    }
                    _statusBanner.value = msg
                    GoatXrVpnService.publishUiState(
                        ConnectionTelemetry(
                            state = ConnectionState.PROFILE_BLOCKED,
                            activeProfileId = proxy.id,
                            activeProfileName = proxy.name,
                            protocol = enumValues<ProtocolType>().firstOrNull { it.name == proxy.protocol },
                            serverHost = proxy.host,
                            serverPort = proxy.port,
                            countryCode = proxy.countryCode,
                            countryName = proxy.countryName,
                            selectedServerBlocked = true,
                            isExitCountryRestriction = true,
                            errorCategory = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                            statusDetail = msg
                        )
                    )
                    return@launch
                }
            }

            val geo = geoService.verifyAccessPolicy()
            _geoDecision.value = geo
            when (geo) {
                is GeoPolicyDecision.Blocked -> {
                    val msg = if (isTr) {
                        GoatXrPolicyConstants.RESTRICTED_REGION_BANNER_TR
                    } else {
                        localizedStrings().geoBlockedTitle
                    }
                    _statusBanner.value = msg
                    GoatXrVpnService.publishUiState(
                        ConnectionTelemetry(
                            state = ConnectionState.REGION_RESTRICTED,
                            activeProfileId = profileId,
                            countryCode = geo.detectedCountryCode,
                            countryName = geo.detectedCountryName,
                            errorCategory = ConnectionErrorCategory.COUNTRY_ACCESS_RESTRICTION,
                            isExitCountryRestriction = false,
                            statusDetail = msg
                        )
                    )
                }
                is GeoPolicyDecision.VerificationError -> {
                    connectTapGuardActive = false
                    _statusBanner.value = if (isTr) {
                        GoatXrPolicyConstants.UNCERTAIN_REGION_WARNING_TR
                    } else {
                        localizedStrings().geoErrorMessage
                    }
                }
                else -> {
                    connectTapGuardActive = false
                    GoatXrVpnService.startConnection(context, profileId, kind)
                }
            }
        }
    }

    fun disconnect(context: Context) {
        autoPlusCoordinator?.cancelCycle()
        autoPlusFailoverJob?.cancel()
        autoPlusFailoverJob = null
        connectTapGuardActive = false
        _autoPlusAttemptState.value = com.example.vpn.AutoPlusAttemptState(active = false)
        GoatXrVpnService.stopConnection(context)
    }

    // --- Manual Proxy CRUD & Testing ---
    fun saveManualProxy(
        existingId: String?,
        name: String,
        protocol: ProtocolType,
        host: String,
        port: Int,
        username: String,
        passwordPlain: String,
        sock4UserId: String,
        customDns: String,
        tlsVerify: Boolean,
        supportsUdp: Boolean,
        notes: String
    ) {
        viewModelScope.launch {
            val prev = existingId?.let { db.proxyProfileDao().getById(it) }
            val encPass = if (passwordPlain.isNotEmpty()) {
                KeystoreCryptoManager.encrypt(passwordPlain)
            } else {
                prev?.encryptedPassword.orEmpty()
            }
            val entity = ProxyProfileEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "${protocol.displayName} $host" },
                protocol = protocol.name,
                host = host.trim(),
                port = port,
                username = username.trim(),
                encryptedPassword = encPass,
                sock4UserId = if (protocol == ProtocolType.SOCKS4) sock4UserId.trim() else "",
                authMethod = when {
                    username.isNotBlank() -> "USER_PASS"
                    else -> "NONE"
                },
                tlsVerifyEnabled = tlsVerify,
                customDns = customDns.trim(),
                supportsUdp = protocol == ProtocolType.SOCKS5 && supportsUdp,
                notes = notes.trim(),
                sourceType = prev?.sourceType ?: "USER_OWNED",
                countryCode = prev?.countryCode ?: "UN",
                countryName = prev?.countryName ?: "Unknown",
                city = prev?.city ?: "Unknown",
                favorite = prev?.favorite ?: false,
                verificationStatus = prev?.verificationStatus ?: VerificationStatus.UNCHECKED.name,
                latencyMs = prev?.latencyMs,
                lastTestedAt = prev?.lastTestedAt
            )
            db.proxyProfileDao().upsert(entity)
            _statusBanner.value = String.format(localizedStrings().msgSavedProfileFormat, entity.name)
        }
    }

    fun duplicateProxy(profile: ProxyProfileEntity) {
        viewModelScope.launch {
            db.proxyProfileDao().upsert(
                profile.copy(
                    id = UUID.randomUUID().toString(),
                    name = "${profile.name} (Copy)",
                    sourceType = "USER_OWNED",
                    createdAt = System.currentTimeMillis()
                )
            )
            _statusBanner.value = String.format(localizedStrings().msgDuplicatedProfileFormat, profile.name)
        }
    }

    fun toggleProxyFavorite(profile: ProxyProfileEntity) {
        viewModelScope.launch {
            db.proxyProfileDao().upsert(profile.copy(favorite = !profile.favorite))
        }
    }

    fun deleteProxy(id: String) {
        viewModelScope.launch { db.proxyProfileDao().deleteById(id) }
    }

    fun testProxy(profile: ProxyProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            probeSingleProxyInternal(profile, emitBanner = true)
        }
    }

    fun retestQuarantinedProxy(profile: ProxyProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            probeSingleProxyInternal(profile, emitBanner = true, isQuarantineRestoreAttempt = true)
        }
    }

    fun restoreQuarantinedProxy(profile: ProxyProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            _statusBanner.value = "${profile.host}:${profile.port} geri yüklenmeden önce doğrulanıyor..."
            probeSingleProxyInternal(profile, emitBanner = true, isQuarantineRestoreAttempt = true)
        }
    }

    fun selectBestVerifiedServer(): ProxyProfileEntity? {
        val result = com.example.data.model.SmartServerSelector.selectBestVerified(
            proxies = allProxies.value,
            blockedExitCountries = currentBlockedExitCountries()
        )
        val best = result.selected
        if (best == null) {
            _statusBanner.value = com.example.data.model.ProxyQuarantineConstants.NO_VERIFIED_SERVER_TR
        } else {
            _statusBanner.value = "En iyi doğrulanmış sunucu seçildi: ${best.host}:${best.port} (${best.protocol})"
        }
        return best
    }

    private suspend fun probeSingleProxyInternal(
        profile: ProxyProfileEntity,
        emitBanner: Boolean,
        isQuarantineRestoreAttempt: Boolean = false
    ) {
        if (!probeRegistry.tryAcquire(profile.id)) return
        _testingIds.value = probeRegistry.snapshot()
        try {
            val result = probeSemaphore.withPermit {
                ProxyTester.testProxy(profile)
            }
            val now = System.currentTimeMillis()
            val latest = db.proxyProfileDao().getById(profile.id) ?: profile
            val nextPingState = when {
                result.latencyMs != null -> ProxyPingState.REACHABLE.name
                result.networkStatus == NetworkStatus.TIMEOUT -> ProxyPingState.TIMEOUT.name
                else -> ProxyPingState.FAILED.name
            }
            val eval = com.example.data.model.QuarantinePolicy.evaluateProbe(
                current = latest,
                verificationStatus = result.status,
                errorCategory = result.errorCategory,
                latencyMs = result.latencyMs,
                detail = result.detail,
                tcpOnlyProbe = false,
                nowMs = now
            )
            var resolvedCode = latest.countryCode
            var resolvedName = latest.countryName
            var resolvedCity = latest.city
            if (result.status == VerificationStatus.HANDSHAKE_OK ||
                result.status == VerificationStatus.AUTH_OK ||
                result.status == VerificationStatus.TUNNEL_VERIFIED
            ) {
                val exitGeo = runCatching {
                    IpCheckService.fetchExitIpViaProxy(
                        proxy = latest,
                        connectTimeoutMs = 4500,
                        readTimeoutMs = 5500
                    ).getOrNull()
                }.getOrNull()
                val validIso = com.example.ui.components.CountryFlagUtils.normalizeIsoCode(exitGeo?.countryCode)?.uppercase()
                if (validIso != null && exitGeo != null) {
                    resolvedCode = validIso
                    resolvedName = exitGeo.countryName.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: validIso
                    resolvedCity = exitGeo.city.takeIf { it.isNotBlank() && !it.equals("Unknown", true) } ?: latest.city
                }
            }
            db.proxyProfileDao().upsert(
                latest.copy(
                    verificationStatus = result.status.name,
                    networkStatus = result.networkStatus.name,
                    pingState = nextPingState,
                    countryCode = resolvedCode,
                    countryName = resolvedName,
                    city = resolvedCity,
                    latencyMs = result.latencyMs,
                    tcpLatencyMs = result.tcpLatencyMs ?: latest.tcpLatencyMs,
                    handshakeDurationMs = result.handshakeDurationMs ?: latest.handshakeDurationMs,
                    endToEndResponseMs = result.endToEndResponseMs ?: latest.endToEndResponseMs,
                    healthStatus = eval.nextHealthStatus.name,
                    isQuarantined = eval.shouldQuarantine,
                    quarantineCategory = eval.quarantineCategory?.name.orEmpty(),
                    quarantineReason = eval.quarantineReason,
                    failureCount = eval.nextFailureCount,
                    lastFailureAt = eval.lastFailureAt,
                    lastSuccessAt = eval.lastSuccessAt,
                    lastTestedAt = now
                )
            )
            if (emitBanner) {
                _statusBanner.value = when {
                    eval.restoredFromQuarantine ->
                        "${latest.host}:${latest.port} doğrulandı ve karantinadan geri yüklendi."
                    isQuarantineRestoreAttempt && eval.shouldQuarantine ->
                        "${latest.host}:${latest.port} doğrulamayı geçemedi, karantinada kaldı (${eval.quarantineReason})."
                    eval.shouldQuarantine && !latest.isQuarantined ->
                        "${latest.host}:${latest.port} karantinaya alındı: ${eval.quarantineReason}"
                    else -> "${latest.name}: ${result.detail}"
                }
            }
        } finally {
            probeRegistry.release(profile.id)
            _testingIds.value = probeRegistry.snapshot()
        }
    }

    // --- VPN Profile CRUD & Endpoint Probe ---
    fun saveVpnProfile(
        existingId: String?,
        name: String,
        protocol: ProtocolType,
        host: String,
        port: Int,
        transport: String,
        configBlobPlain: String,
        notes: String
    ) {
        viewModelScope.launch {
            val prev = existingId?.let { db.vpnProfileDao().getById(it) }
            val encBlob = if (configBlobPlain.isNotBlank()) {
                KeystoreCryptoManager.encrypt(configBlobPlain)
            } else {
                prev?.encryptedConfigBlob.orEmpty()
            }
            val entity = VpnProfileEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "${protocol.displayName} $host" },
                protocol = protocol.name,
                host = host.trim(),
                port = port,
                transport = transport,
                encryptedConfigBlob = encBlob,
                notes = notes.trim(),
                sourceType = prev?.sourceType ?: "USER_OWNED",
                favorite = prev?.favorite ?: false
            )
            db.vpnProfileDao().upsert(entity)
            _statusBanner.value = String.format(localizedStrings().msgSavedProfileFormat, entity.name)
        }
    }

    fun deleteVpnProfile(id: String) {
        viewModelScope.launch { db.vpnProfileDao().deleteById(id) }
    }

    fun toggleVpnFavorite(profile: VpnProfileEntity) {
        viewModelScope.launch { db.vpnProfileDao().upsert(profile.copy(favorite = !profile.favorite)) }
    }

    fun testVpnEndpoint(profile: VpnProfileEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            probeSingleVpnInternal(profile, emitBanner = true)
        }
    }

    private suspend fun probeSingleVpnInternal(profile: VpnProfileEntity, emitBanner: Boolean) {
        if (!probeRegistry.tryAcquire(profile.id)) return
        _testingIds.value = probeRegistry.snapshot()
        try {
            val probe = probeSemaphore.withPermit {
                ProxyTester.testTcpEndpoint(profile.host, profile.port)
            }
            val latest = db.vpnProfileDao().getById(profile.id) ?: profile
            db.vpnProfileDao().upsert(
                latest.copy(
                    verificationStatus = probe.status.name,
                    networkStatus = probe.networkStatus.name,
                    latencyMs = probe.latencyMs,
                    lastTestedAt = System.currentTimeMillis()
                )
            )
            if (emitBanner) {
                _statusBanner.value = "${latest.name}: ${probe.detail}"
            }
        } finally {
            probeRegistry.release(profile.id)
            _testingIds.value = probeRegistry.snapshot()
        }
    }

    // --- Telegram MTProto ---
    fun saveMTProto(
        existingId: String?,
        name: String,
        server: String,
        port: Int,
        secretPlain: String,
        countryCode: String,
        countryName: String,
        city: String,
        description: String
    ) {
        viewModelScope.launch {
            val prev = existingId?.let { id -> db.mtProtoProfileDao().getAllOnce().firstOrNull { it.id == id } }
            val encSecret = if (secretPlain.isNotBlank()) {
                KeystoreCryptoManager.encrypt(secretPlain.trim())
            } else {
                prev?.encryptedSecret.orEmpty()
            }
            val entity = MTProtoProfileEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "Telegram $server" },
                server = server.trim(),
                port = port,
                encryptedSecret = encSecret,
                countryCode = countryCode.trim().uppercase().ifBlank { "UN" },
                countryName = countryName.trim().ifBlank { "Unknown" },
                city = city.trim().ifBlank { "Unknown" },
                description = description.trim(),
                favorite = prev?.favorite ?: false,
                lastTestStatus = prev?.lastTestStatus ?: VerificationStatus.UNCHECKED.name,
                latencyMs = prev?.latencyMs
            )
            db.mtProtoProfileDao().upsert(entity)
            _statusBanner.value = String.format(localizedStrings().msgSavedProfileFormat, entity.name)
        }
    }

    fun deleteMTProto(id: String) {
        viewModelScope.launch { db.mtProtoProfileDao().deleteById(id) }
    }

    fun toggleMTProtoFavorite(profile: MTProtoProfileEntity) {
        viewModelScope.launch { db.mtProtoProfileDao().upsert(profile.copy(favorite = !profile.favorite)) }
    }

    fun testMTProto(profile: MTProtoProfileEntity) {
        viewModelScope.launch {
            _testingIds.value = _testingIds.value + profile.id
            val probe = ProxyTester.testMTProtoEndpoint(profile)
            db.mtProtoProfileDao().upsert(
                profile.copy(
                    lastTestStatus = probe.status.name,
                    latencyMs = probe.latencyMs,
                    lastTestedAt = System.currentTimeMillis()
                )
            )
            _testingIds.value = _testingIds.value - profile.id
            _statusBanner.value = probe.detail
        }
    }

    // --- Free Proxy API (ProxyScrape + Custom API Manager) & Auto-Ping ---
    fun refreshAllProxyProviders(forceRefresh: Boolean = true) {
        if (_isBusy.value && _loadingSourceIds.value.isNotEmpty()) {
            return // Duplicate concurrent Refresh All guard
        }
        cancelProxyAutoPing()
        viewModelScope.launch {
            _isBusy.value = true
            val enabledSources = db.apiSourceDao().getEnabledOnce()
            val sources = if (enabledSources.isEmpty()) {
                ProxyProviderRepository.builtInProxyScrapeSources().also { builtIns ->
                    builtIns.forEach { db.apiSourceDao().upsert(it) }
                }
            } else {
                enabledSources
            }
            val sourceIds = sources.map { it.id }.toSet()
            _loadingSourceIds.value = _loadingSourceIds.value + sourceIds
            _sourceFetchStates.value = _sourceFetchStates.value + sourceIds.associateWith { ProviderFetchState.LOADING }

            try {
                val blockedExit = currentBlockedExitCountries()
                val batch = proxyProviderRepo.refreshProviders(
                    sources = sources,
                    forceRefresh = forceRefresh,
                    blockedExitCountries = blockedExit,
                    onStateChange = { srcId, st ->
                        _sourceFetchStates.value = _sourceFetchStates.value + (srcId to st)
                    }
                )
                if (batch.skippedDuplicateBatch) return@launch

                val now = System.currentTimeMillis()
                val nextStates = _sourceFetchStates.value.toMutableMap()
                batch.outcomes.forEach { outcome ->
                    nextStates[outcome.sourceId] = outcome.fetchState
                    val src = sources.firstOrNull { it.id == outcome.sourceId }
                    if (outcome.error == null && !outcome.skippedDueToCooldown && !outcome.skippedDuplicateInFlight) {
                        db.proxyProfileDao().clearNonFavoriteBySourceUrl(outcome.sourceUrl)
                    }
                    if (src != null && !outcome.skippedDueToCooldown && !outcome.skippedDuplicateInFlight) {
                        db.apiSourceDao().upsert(
                            src.copy(
                                lastFetchedAt = now,
                                lastStatusMessage = outcome.statusMessage,
                                lastEntryCount = if (outcome.error == null) outcome.proxies.size else src.lastEntryCount
                            )
                        )
                    }
                }
                _sourceFetchStates.value = nextStates
                if (batch.mergedProxies.isNotEmpty()) {
                    db.proxyProfileDao().upsertAll(batch.mergedProxies)
                }
                val filteredNote = if (batch.filteredBlockedCount > 0) {
                    " • ${batch.filteredBlockedCount} DE/engelli gizlendi"
                } else ""
                _statusBanner.value = if (batch.failureCount == 0) {
                    "${batch.successCount} kaynaktan ${batch.mergedProxies.size} benzersiz proxy yüklendi$filteredNote"
                } else {
                    "${batch.successCount} kaynak başarılı, ${batch.failureCount} kaynak başarısız (${batch.mergedProxies.size} proxy)$filteredNote"
                }
            } finally {
                _loadingSourceIds.value = _loadingSourceIds.value - sourceIds
                _isBusy.value = false
            }
        }
    }

    fun refreshApiSource(source: ApiSourceEntity) {
        if (source.id in _loadingSourceIds.value) return
        cancelProxyAutoPing()
        viewModelScope.launch {
            _loadingSourceIds.value = _loadingSourceIds.value + source.id
            _sourceFetchStates.value = _sourceFetchStates.value + (source.id to ProviderFetchState.LOADING)
            try {
                val blockedExit = currentBlockedExitCountries()
                val outcome = proxyProviderRepo.fetchSingleProvider(
                    source = source,
                    blockedExitCountries = blockedExit,
                    onStateChange = { srcId, st ->
                        _sourceFetchStates.value = _sourceFetchStates.value + (srcId to st)
                    }
                )
                if (outcome.skippedDuplicateInFlight) return@launch
                if (outcome.error == null) {
                    db.proxyProfileDao().clearNonFavoriteBySourceUrl(source.url)
                    if (outcome.proxies.isNotEmpty()) {
                        db.proxyProfileDao().upsertAll(outcome.proxies)
                    }
                }
                _sourceFetchStates.value = _sourceFetchStates.value + (source.id to outcome.fetchState)
                db.apiSourceDao().upsert(
                    source.copy(
                        lastFetchedAt = System.currentTimeMillis(),
                        lastStatusMessage = outcome.statusMessage,
                        lastEntryCount = if (outcome.error == null) outcome.proxies.size else source.lastEntryCount
                    )
                )
                _statusBanner.value = "${source.name}: ${outcome.statusMessage}"
            } finally {
                _loadingSourceIds.value = _loadingSourceIds.value - source.id
            }
        }
    }

    fun startProxyAutoPing(proxies: List<ProxyProfileEntity>, forceRefresh: Boolean = false) {
        proxyAutoPingJob?.cancel()
        if (proxies.isEmpty()) {
            _pingingIds.value = emptySet()
            return
        }
        val candidates = proxies
            .filter { p ->
                val hasValidHost = p.host.isNotBlank() && p.port in 1..65535
                val cached = proxyProviderRepo.getCachedPing(p.host, p.port)
                hasValidHost && (forceRefresh || cached == null)
            }
            .take(40)
        if (candidates.isEmpty()) return

        val pingSemaphore = Semaphore(4)
        proxyAutoPingJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                coroutineScope {
                    candidates.map { proxy ->
                        async {
                            if (!isActive) return@async
                            pingSemaphore.withPermit {
                                if (!isActive) return@withPermit
                                _pingingIds.value = _pingingIds.value + proxy.id
                                try {
                                    val ping = proxyProviderRepo.measureTcpPing(
                                        host = proxy.host,
                                        port = proxy.port,
                                        forceRefresh = forceRefresh
                                    )
                                    if (!isActive) return@withPermit
                                    val latest = db.proxyProfileDao().getById(proxy.id) ?: proxy
                                    val nextNet = when (ping.pingState) {
                                        ProxyPingState.REACHABLE -> NetworkStatus.TCP_REACHABLE.name
                                        ProxyPingState.TIMEOUT -> NetworkStatus.TIMEOUT.name
                                        ProxyPingState.FAILED -> NetworkStatus.CONNECTION_FAILED.name
                                        else -> latest.networkStatus
                                    }
                                    // Preserve higher protocol verification status if already tested; never promote ping to HANDSHAKE_OK
                                    val nextVerification = when {
                                        latest.verificationStatus == VerificationStatus.HANDSHAKE_OK.name ||
                                            latest.verificationStatus == VerificationStatus.AUTH_OK.name ||
                                            latest.verificationStatus == VerificationStatus.TUNNEL_VERIFIED.name ->
                                            latest.verificationStatus
                                        ping.pingState == ProxyPingState.REACHABLE -> VerificationStatus.PORT_REACHABLE.name
                                        ping.pingState == ProxyPingState.TIMEOUT || ping.pingState == ProxyPingState.FAILED ->
                                            VerificationStatus.UNAVAILABLE.name
                                        else -> latest.verificationStatus
                                    }
                                    val eval = com.example.data.model.QuarantinePolicy.evaluateProbe(
                                        current = latest,
                                        verificationStatus = when (ping.pingState) {
                                            ProxyPingState.REACHABLE -> VerificationStatus.PORT_REACHABLE
                                            ProxyPingState.TIMEOUT, ProxyPingState.FAILED -> VerificationStatus.UNAVAILABLE
                                            else -> VerificationStatus.UNCHECKED
                                        },
                                        errorCategory = when (ping.pingState) {
                                            ProxyPingState.TIMEOUT -> ConnectionErrorCategory.CONNECTION_TIMEOUT
                                            ProxyPingState.FAILED -> ConnectionErrorCategory.PROXY_UNAVAILABLE
                                            else -> null
                                        },
                                        latencyMs = ping.latencyMs,
                                        detail = ping.detail,
                                        tcpOnlyProbe = true
                                    )
                                    db.proxyProfileDao().upsert(
                                        latest.copy(
                                            pingState = ping.pingState.name,
                                            latencyMs = ping.latencyMs,
                                            tcpLatencyMs = ping.latencyMs ?: latest.tcpLatencyMs,
                                            networkStatus = nextNet,
                                            verificationStatus = nextVerification,
                                            healthStatus = eval.nextHealthStatus.name,
                                            isQuarantined = eval.shouldQuarantine,
                                            quarantineCategory = eval.quarantineCategory?.name.orEmpty(),
                                            quarantineReason = eval.quarantineReason,
                                            failureCount = eval.nextFailureCount,
                                            lastFailureAt = eval.lastFailureAt,
                                            lastSuccessAt = eval.lastSuccessAt,
                                            lastTestedAt = System.currentTimeMillis()
                                        )
                                    )
                                } finally {
                                    _pingingIds.value = _pingingIds.value - proxy.id
                                }
                            }
                        }
                    }.awaitAll()
                }
            } finally {
                _pingingIds.value = emptySet()
            }
        }
    }

    fun cancelProxyAutoPing() {
        proxyAutoPingJob?.cancel()
        proxyAutoPingJob = null
        _pingingIds.value = emptySet()
    }

    fun saveApiSource(source: ApiSourceEntity) {
        viewModelScope.launch {
            db.apiSourceDao().upsert(source)
            _statusBanner.value = String.format(localizedStrings().msgSavedApiSourceFormat, source.name)
        }
    }

    fun deleteApiSource(id: String) {
        viewModelScope.launch { db.apiSourceDao().deleteCustomById(id) }
    }

    // --- Webshare ---
    fun addOrUpdateWebshareAccount(existingId: String?, name: String, tokenPlain: String) {
        viewModelScope.launch {
            val prev = existingId?.let { id -> db.webshareAccountDao().getAllOnce().firstOrNull { it.id == id } }
            val encToken = if (tokenPlain.isNotBlank()) {
                KeystoreCryptoManager.encrypt(tokenPlain.trim())
            } else {
                prev?.encryptedApiToken.orEmpty()
            }
            val account = WebshareAccountEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                profileName = name.trim().ifBlank { "Webshare Account" },
                encryptedApiToken = encToken,
                enabled = prev?.enabled ?: true
            )
            db.webshareAccountDao().upsert(account)
            syncWebshareAccount(account)
        }
    }

    fun syncWebshareAccount(account: WebshareAccountEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = webshareService.fetchProxies(account)
            if (res.error == null && res.proxies.isNotEmpty()) {
                db.proxyProfileDao().upsertAll(res.proxies)
            }
            db.webshareAccountDao().upsert(
                account.copy(
                    proxyCount = if (res.error == null) res.proxies.size else account.proxyCount,
                    lastSyncAt = System.currentTimeMillis(),
                    lastSyncStatus = res.statusMessage
                )
            )
            _isBusy.value = false
            _statusBanner.value = res.statusMessage
            if (res.error == null && res.proxies.isNotEmpty()) {
                launch(Dispatchers.IO) {
                    val intervalMs = LiveServerMonitorPolicy.clampIntervalSeconds(preferences.value.monitorIntervalSeconds) * 1000L
                    runMonitorSweep(intervalMs = intervalMs, forceAll = false)
                }
            }
        }
    }

    fun deleteWebshareAccount(id: String) {
        viewModelScope.launch { db.webshareAccountDao().deleteById(id) }
    }

    // --- Import & Export Center ---
    fun parseRawImportText(text: String, sourceLabel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val existingKeys = buildExistingKeys()
            _importPreview.value = ProfileImportParser.parseContent(text, sourceLabel, existingKeys)
        }
    }

    fun fetchAndPreviewImportUrl(url: String, allowInsecureHttp: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            val existingKeys = buildExistingKeys()
            _importPreview.value = ProfileImportParser.fetchAndParseUrl(url, allowInsecureHttp, existingKeys)
            _isBusy.value = false
        }
    }

    fun toggleImportCandidate(candidateId: String) {
        val current = _importPreview.value ?: return
        val updated = current.candidates.map { c ->
            if (c.id == candidateId && c.isValid && !c.isUnsupported) {
                c.copy(selectedForImport = !c.selectedForImport)
            } else c
        }
        _importPreview.value = current.copy(candidates = updated)
    }

    fun selectAllValidImportCandidates(selectAll: Boolean) {
        val current = _importPreview.value ?: return
        val updated = current.candidates.map { c ->
            if (c.isValid && !c.isDuplicate && !c.isUnsupported) {
                c.copy(selectedForImport = selectAll)
            } else c
        }
        _importPreview.value = current.copy(candidates = updated)
    }

    fun removeDuplicateCandidatesFromPreview() {
        val current = _importPreview.value ?: return
        val filtered = current.candidates.filter { !it.isDuplicate }
        _importPreview.value = current.copy(candidates = filtered, duplicateEntries = 0)
    }

    fun commitApprovedImports(sourceType: String) {
        val preview = _importPreview.value ?: return
        viewModelScope.launch {
            val chosen = preview.candidates.filter { it.selectedForImport && it.isValid }
            var importedCount = 0
            chosen.forEach { c ->
                when (c.protocol) {
                    ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP, ProtocolType.HTTPS -> {
                        db.proxyProfileDao().upsert(
                            ProxyProfileEntity(
                                name = c.name,
                                protocol = c.protocol.name,
                                host = c.host,
                                port = c.port,
                                username = c.username,
                                encryptedPassword = KeystoreCryptoManager.encrypt(c.password),
                                supportsUdp = c.protocol == ProtocolType.SOCKS5,
                                sourceType = "IMPORTED",
                                sourceUrl = c.sourceLabel,
                                notes = "Imported from ${c.sourceLabel}"
                            )
                        )
                        importedCount++
                    }
                    ProtocolType.MTPROTO -> {
                        db.mtProtoProfileDao().upsert(
                            MTProtoProfileEntity(
                                name = c.name,
                                server = c.host,
                                port = c.port,
                                encryptedSecret = KeystoreCryptoManager.encrypt(c.secret),
                                description = "Imported from ${c.sourceLabel}"
                            )
                        )
                        importedCount++
                    }
                    ProtocolType.WIREGUARD, ProtocolType.OPENVPN, ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY -> {
                        db.vpnProfileDao().upsert(
                            VpnProfileEntity(
                                name = c.name,
                                protocol = c.protocol.name,
                                host = c.host,
                                port = c.port,
                                encryptedConfigBlob = KeystoreCryptoManager.encrypt(c.rawConfig),
                                sourceType = "IMPORTED",
                                sourceLabel = c.sourceLabel
                            )
                        )
                        importedCount++
                    }
                    else -> Unit
                }
            }
            db.importHistoryDao().insert(
                ImportHistoryEntity(
                    sourceLabel = preview.sourceLabel,
                    sourceType = sourceType,
                    totalEntries = preview.totalEntries,
                    importedEntries = importedCount,
                    duplicateEntries = preview.duplicateEntries,
                    invalidEntries = preview.invalidEntries,
                    unsupportedEntries = preview.unsupportedEntries
                )
            )
            _importPreview.value = null
            _statusBanner.value = String.format(localizedStrings().msgImportedProfilesFormat, importedCount)
        }
    }

    fun clearImportPreview() {
        _importPreview.value = null
    }

    private suspend fun buildExistingKeys(): Set<String> {
        val keys = mutableSetOf<String>()
        db.proxyProfileDao().getAllOnce().forEach { keys.add("${it.protocol}:${it.host}:${it.port}") }
        db.mtProtoProfileDao().getAllOnce().forEach { keys.add("MTPROTO:${it.server}:${it.port}") }
        db.vpnProfileDao().getAllOnce().forEach { keys.add("${it.protocol}:${it.host}:${it.port}") }
        return keys
    }

    // --- Community ---
    fun submitCommunityServer(
        name: String,
        protocol: String,
        host: String,
        port: Int,
        countryCode: String,
        countryName: String,
        city: String,
        description: String,
        sourceInfo: String,
        providerInfo: String?
    ) {
        val repo = communityRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.submitCommunityProfile(
                name, protocol, host, port, countryCode, countryName, city, description, sourceInfo, providerInfo
            )
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = localizedStrings().msgCommunityPublished
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun importCommunityToLocal(doc: CommunityProfileDoc) {
        viewModelScope.launch {
            val proto = enumValues<ProtocolType>().firstOrNull { it.name == doc.protocol } ?: ProtocolType.SOCKS5
            when (proto) {
                ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP, ProtocolType.HTTPS -> {
                    db.proxyProfileDao().upsert(
                        ProxyProfileEntity(
                            name = doc.name,
                            protocol = proto.name,
                            host = doc.host,
                            port = doc.port.toInt(),
                            supportsUdp = proto == ProtocolType.SOCKS5,
                            sourceType = "COMMUNITY",
                            countryCode = doc.countryCode,
                            countryName = doc.countryName,
                            city = doc.city,
                            notes = "Community profile (${doc.sourceInfo}). Unverified until tested."
                        )
                    )
                }
                ProtocolType.MTPROTO -> {
                    db.mtProtoProfileDao().upsert(
                        MTProtoProfileEntity(
                            name = doc.name,
                            server = doc.host,
                            port = doc.port.toInt(),
                            encryptedSecret = "",
                            countryCode = doc.countryCode,
                            countryName = doc.countryName,
                            city = doc.city,
                            description = "Imported from Community; add secret before connecting in Telegram."
                        )
                    )
                }
                else -> {
                    db.vpnProfileDao().upsert(
                        VpnProfileEntity(
                            name = doc.name,
                            protocol = proto.name,
                            host = doc.host,
                            port = doc.port.toInt(),
                            sourceType = "COMMUNITY",
                            sourceLabel = doc.sourceInfo,
                            countryCode = doc.countryCode,
                            countryName = doc.countryName,
                            city = doc.city,
                            notes = doc.description
                        )
                    )
                }
            }
            _statusBanner.value = String.format(localizedStrings().msgImportedCommunityFormat, doc.name)
        }
    }

    fun testCommunityServer(doc: CommunityProfileDoc) {
        viewModelScope.launch {
            _testingIds.value = _testingIds.value + doc.id
            val probe = ProxyTester.testTcpEndpoint(doc.host, doc.port.toInt())
            if (isCloudFeatureEnabled) {
                communityRepo?.updateTestStatus(doc.id, probe.status.name)
            }
            _testingIds.value = _testingIds.value - doc.id
            _statusBanner.value = "${doc.name}: ${probe.detail}"
        }
    }

    fun rateCommunityServer(profileId: String, stars: Int) {
        val repo = communityRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.rateCommunityProfile(profileId, stars)
                .onSuccess { _statusBanner.value = String.format(localizedStrings().msgRatedFormat, stars) }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun reportCommunityServer(profileId: String, reason: String, details: String, currentReports: Long) {
        val repo = communityRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.reportCommunityProfile(profileId, reason, details, currentReports)
                .onSuccess { _statusBanner.value = localizedStrings().msgReportSubmitted }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun toggleCommunityFavorite(profileId: String, currentlyFav: Boolean) {
        val repo = communityRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.toggleFavorite(profileId, currentlyFav)
        }
    }

    // --- DNS ---
    fun selectDnsConfig(id: String) {
        viewModelScope.launch {
            db.dnsConfigurationDao().clearAllActive()
            db.dnsConfigurationDao().setActive(id)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
            _statusBanner.value = localizedStrings().msgActiveDnsUpdated
        }
    }

    fun saveCustomDns(existingId: String?, name: String, primary: String, secondary: String, mode: String, dohUrl: String) {
        viewModelScope.launch {
            db.dnsConfigurationDao().upsert(
                DnsConfigurationEntity(
                    id = existingId ?: UUID.randomUUID().toString(),
                    name = name.trim(),
                    primaryDns = primary.trim(),
                    secondaryDns = secondary.trim(),
                    dnsMode = mode,
                    dohUrl = dohUrl.trim(),
                    isPreset = false,
                    enabled = true,
                    active = false
                )
            )
            _statusBanner.value = localizedStrings().msgSavedDnsConfig
        }
    }

    fun deleteCustomDns(id: String) {
        viewModelScope.launch { db.dnsConfigurationDao().deleteCustomById(id) }
    }

    fun validateDns(dns: DnsConfigurationEntity) {
        viewModelScope.launch {
            val res = ProxyTester.testTcpEndpoint(dns.primaryDns, 53)
            db.dnsConfigurationDao().upsert(
                dns.copy(
                    lastValidatedAt = System.currentTimeMillis(),
                    lastLatencyMs = res.latencyMs
                )
            )
            _statusBanner.value = "${dns.name}: ${res.detail}"
        }
    }

    // --- App Filter ---
    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val selected = db.applicationFilterDao().getSelectedOnce().map { it.packageName }.toSet()
            val scanned = DevicePackageHelper.queryLaunchableApps(app, selected)
            db.applicationFilterDao().upsertAll(scanned)
        }
    }

    fun toggleAppFilter(item: ApplicationFilterEntity) {
        viewModelScope.launch {
            db.applicationFilterDao().upsert(item.copy(selected = !item.selected))
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun setAppRoutingMode(mode: AppRoutingMode) {
        viewModelScope.launch {
            prefsRepo.setAppRoutingMode(mode)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    // --- Preferences, Theme, Icons, Backup, Privacy ---
    fun updateThemeConfig(config: ThemeConfiguration) {
        viewModelScope.launch { prefsRepo.updateThemeConfig(config) }
    }

    fun switchLauncherIcon(option: LauncherIconOption) {
        viewModelScope.launch {
            DevicePackageHelper.switchLauncherIcon(app, option)
            prefsRepo.setLauncherIcon(option)
            _statusBanner.value = String.format(localizedStrings().msgLauncherIconUpdatedFormat, option.label)
        }
    }

    fun setCityBackgroundMode(mode: CityBackgroundMode) {
        viewModelScope.launch { prefsRepo.setCityBackgroundMode(mode) }
    }

    fun setDnsLeakProtection(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDnsLeakProtection(enabled)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoBackupEnabled(enabled)
            backupRepo.schedulePeriodicSync(enabled)
        }
    }

    fun setConnectTimeoutMs(timeoutMs: Int) {
        viewModelScope.launch { prefsRepo.setConnectTimeoutMs(timeoutMs) }
    }

    fun setReadTimeoutMs(timeoutMs: Int) {
        viewModelScope.launch { prefsRepo.setReadTimeoutMs(timeoutMs) }
    }

    fun setRetryCount(count: Int) {
        viewModelScope.launch { prefsRepo.setRetryCount(count) }
    }

    fun setRetryDelayMs(delayMs: Int) {
        viewModelScope.launch { prefsRepo.setRetryDelayMs(delayMs) }
    }

    fun setMtuPreset(mtu: Int) {
        viewModelScope.launch {
            prefsRepo.setMtuPreset(mtu)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun setIpRoutingPreference(pref: IpRoutingPreference) {
        viewModelScope.launch {
            prefsRepo.setIpRoutingPreference(pref)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoReconnect(enabled) }
    }

    fun setDnsFallbackChainEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDnsFallbackChainEnabled(enabled) }
    }

    suspend fun buildEncryptedExportEnvelope(): Pair<String, Int> = backupRepo.buildEncryptedBackupEnvelope()

    fun restoreEncryptedBackup(content: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.restoreFromEncryptedEnvelope(content)
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = String.format(localizedStrings().msgRestoredBackupFormat, count)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun uploadCloudBackup() {
        if (!isCloudFeatureEnabled) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.uploadEncryptedCloudBackup()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = String.format(localizedStrings().msgSyncedBackupFormat, count)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun restoreCloudBackup() {
        if (!isCloudFeatureEnabled) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.restoreFromEncryptedCloudBackup()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = String.format(localizedStrings().msgRestoredBackupFormat, count)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun clearConnectionHistory() {
        viewModelScope.launch {
            db.connectionHistoryDao().clearAll()
            _statusBanner.value = localizedStrings().msgHistoryCleared
        }
    }

    fun clearFreeProxyCache() {
        viewModelScope.launch {
            db.proxyProfileDao().clearFreeProxyCache()
            _statusBanner.value = localizedStrings().msgFreeProxyCacheCleared
        }
    }

    // --- Marketplace & Admin Actions ---
    fun saveMarketplaceListing(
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
        vpsSpecs: VpsSpecInput? = null
    ) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.createOrUpdateListing(
                existingId, title, description, category, protocol,
                countryCode, countryName, city, priceCents, currency,
                isFree, active, ownershipAttested, secretConfigRaw, vpsSpecs
            )
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = if (existingId == null) localizedStrings().msgListingPublished else localizedStrings().msgListingUpdated
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun sendMarketplaceInquiry(listing: MarketplaceListingDoc, subject: String, message: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.sendMarketplaceInquiry(listing, subject, message)
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = "${localizedStrings().mktSendInquiryBtn}: OK"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun replyMarketplaceInquiry(inquiry: MarketplaceInquiryDoc, replyText: String, closeInquiry: Boolean) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.replyMarketplaceInquiry(inquiry, replyText, closeInquiry)
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = "${localizedStrings().mktInquiriesTitle}: OK"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun toggleListingActive(listing: MarketplaceListingDoc) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.toggleListingActive(listing)
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun deleteMarketplaceListing(listingId: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.deleteListing(listingId)
                .onSuccess { _statusBanner.value = localizedStrings().msgListingDeleted }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun toggleMarketplaceFavorite(listingId: String, currentlyFav: Boolean) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.toggleFavorite(listingId, currentlyFav)
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun purchaseMarketplaceListing(listing: MarketplaceListingDoc, provider: PaymentProvider) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val feeBps = when (val geo = _geoDecision.value) {
                is GeoPolicyDecision.Allowed -> geo.policy.platformFeeBps
                else -> 1000
            }
            val res = repo.initiatePurchase(listing, provider, feeBps)
            _isBusy.value = false
            res.onSuccess { checkout ->
                if (listing.isFree || listing.priceCents == 0L) {
                    _statusBanner.value = localizedStrings().msgFreeUnlocked
                } else {
                    _pendingCheckoutRedirect.value = checkout
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun deliverPurchasedProfile(purchase: MarketplacePurchaseDoc) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.deliverPurchasedProfileToLocal(purchase)
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = String.format(localizedStrings().msgImportedProfilesFormat, count)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun requestRefundOrDispute(purchaseId: String, reason: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.requestRefundOrDispute(purchaseId, reason)
                .onSuccess { _statusBanner.value = localizedStrings().msgDisputeLogged }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun submitMarketplaceReview(purchase: MarketplacePurchaseDoc, stars: Int, comment: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.submitSellerReview(purchase, stars, comment)
                .onSuccess { _statusBanner.value = localizedStrings().msgReviewSubmitted }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun reportMarketplaceListing(listing: MarketplaceListingDoc, reason: String, details: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.reportListing(listing, reason, details)
                .onSuccess { _statusBanner.value = localizedStrings().msgReportSubmitted }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun requestStripeOnboarding() {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.requestSellerStripeOnboarding()
            _isBusy.value = false
            _pendingCheckoutRedirect.value = res
        }
    }

    fun adminSaveGeoPolicy(blockedAccessRaw: String, blockedExitRaw: String, platformFeeBps: Long) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val access = blockedAccessRaw.split(",", " ", ";").map { it.trim().uppercase() }.filter { it.length == 2 }
            val exit = blockedExitRaw.split(",", " ", ";").map { it.trim().uppercase() }.filter { it.length == 2 }
            val res = repo.adminSaveGeoPolicy(access, exit, platformFeeBps)
            _isBusy.value = false
            res.onSuccess {
                refreshGeoPolicy()
                _statusBanner.value = localizedStrings().msgGeoPolicySaved
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun adminModerateListing(listingId: String, status: String, active: Boolean) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.adminModerateListing(listingId, status, active)
                .onSuccess { _statusBanner.value = String.format(localizedStrings().msgModerationUpdatedFormat, status) }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    fun adminResolveReport(reportId: String, nextStatus: String) {
        val repo = marketplaceRepo
        if (!isCloudFeatureEnabled || repo == null) {
            showGuestUnavailableMessage()
            return
        }
        viewModelScope.launch {
            repo.adminResolveReport(reportId, nextStatus)
                .onSuccess { _statusBanner.value = String.format(localizedStrings().msgReportMarkedFormat, nextStatus) }
                .onFailure { _statusBanner.value = it.localizedMessage ?: localizedStrings().offlineError }
        }
    }

    // --- V8.1 File Center Actions ---
    fun inspectFileCenterConfig(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val existingKeys = withContext(Dispatchers.IO) { buildExistingKeys() }
            val outcome = fileCenterRepo.inspectConfigFromSafUri(uri, existingKeys)
            _isBusy.value = false
            when (outcome) {
                is FileImportOutcome.InspectedConfig -> _pendingConfigInspection.value = outcome.inspection
                is FileImportOutcome.Rejected -> _statusBanner.value = outcome.reason
                else -> Unit
            }
        }
    }

    fun confirmSaveFileCenterConfig(inspection: FileConfigInspectionResult) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = fileCenterRepo.confirmAndSaveInspectedConfig(
                inspection = inspection,
                cloudOptInRequested = preferences.value.fileCenterCloudAttachmentEnabled
            )
            _isBusy.value = false
            _pendingConfigInspection.value = null
            res.onSuccess { savedProfiles ->
                _statusBanner.value = String.format(localizedStrings().msgImportedProfilesFormat, savedProfiles)
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun dismissFileCenterConfig() {
        _pendingConfigInspection.value = null
    }

    fun importFileCenterAttachment(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = fileCenterRepo.importAttachmentFromSafUri(
                uri = uri,
                cloudOptInRequested = preferences.value.fileCenterCloudAttachmentEnabled
            )
            _isBusy.value = false
            when (outcome) {
                is FileImportOutcome.SavedAttachment -> _statusBanner.value = "${outcome.entity.displayName} (SHA-256 OK)"
                is FileImportOutcome.DuplicateSkipped -> _statusBanner.value = "${outcome.existingName} (SHA-256 duplicate)"
                is FileImportOutcome.Rejected -> _statusBanner.value = outcome.reason
                else -> Unit
            }
        }
    }

    fun renameFileCenterItem(fileId: String, newName: String) {
        viewModelScope.launch {
            fileCenterRepo.renameFile(fileId, newName)
        }
    }

    fun deleteFileCenterItem(fileId: String) {
        viewModelScope.launch {
            fileCenterRepo.deleteFile(fileId)
        }
    }

    fun exportFileCenterItem(fileId: String, outputStream: OutputStream) {
        viewModelScope.launch {
            val res = fileCenterRepo.exportFileToSafStream(fileId, outputStream)
            res.onSuccess {
                _statusBanner.value = localizedStrings().v81.fileExportSafBtn + ": OK"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    fun setFileCenterCloudAttachmentEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setFileCenterCloudAttachmentEnabled(enabled)
            if (enabled) {
                _statusBanner.value = localizedStrings().v81.fileCloudBlazeNotice
            }
        }
    }

    // --- V8.1 Hall of Fame Actions ---
    fun setHallOfFameNeutralLabels(neutral: Boolean) {
        viewModelScope.launch { prefsRepo.setHallOfFameNeutralLabels(neutral) }
    }

    fun setHallOfFameNickname(nickname: String) {
        viewModelScope.launch { prefsRepo.setHallOfFameShareNickname(nickname) }
    }

    fun shareHallOfFameCard(context: Context, aspect: ShareCardAspect) {
        viewModelScope.launch {
            val summary = hallOfFameSummary.value
            val snapshot = preferences.value
            val tier = summary.highestUnlocked
            val payload = HallOfFameShareCardGenerator.buildPrivacySafePayload(
                aspect = aspect,
                tier = tier,
                totalVerifiedSeconds = summary.totalVerifiedSeconds,
                verifiedSessionCount = summary.verifiedSessionCount,
                useNeutralLabels = snapshot.hallOfFameNeutralLabels,
                nickname = snapshot.hallOfFameShareNickname,
                language = snapshot.language
            )
            val shareIntentRes = withContext(Dispatchers.IO) {
                runCatching {
                    val file = HallOfFameShareCardGenerator.renderPngFile(context, payload)
                    HallOfFameShareCardGenerator.buildShareIntent(context, file, payload.tierTitle)
                }
            }
            shareIntentRes.onSuccess { intent ->
                runCatching { context.startActivity(intent) }
                    .onFailure { err -> _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: localizedStrings().offlineError
            }
        }
    }

    // --- V8.1 Experimental App Convert Lab Actions ---
    fun refreshExperimentalApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.selectedApplicationDao().observeAll().let {
                db.selectedApplicationDao().getSelectedOnce().map { app -> app.packageName }.toSet()
            }
            val mode = preferences.value.experimentalAppRoutingMode.name
            val scanned = DevicePackageHelper.queryLaunchableApps(app, existing).map { entry ->
                val compat = if (entry.categoryGroup == "BROWSER") {
                    "SCOPED_HTTP_PROXY"
                } else {
                    "HTTP_BYPASS_POSSIBLE"
                }
                SelectedApplicationEntity(
                    packageName = entry.packageName,
                    appLabel = entry.appName,
                    category = entry.categoryGroup,
                    routingMode = mode,
                    compatibilityStatus = compat,
                    selected = entry.selected
                )
            }
            db.selectedApplicationDao().upsertAll(scanned)
        }
    }

    fun toggleExperimentalApp(item: SelectedApplicationEntity) {
        viewModelScope.launch {
            db.selectedApplicationDao().upsert(
                item.copy(selected = !item.selected, updatedAtMs = System.currentTimeMillis())
            )
            if (preferences.value.experimentalModeEnabled && preferences.value.experimentalDisclosureAccepted) {
                GoatXrVpnService.rebuildRoutingIfConnected(app)
            }
        }
    }

    fun setExperimentalRoutingMode(mode: AppRoutingMode) {
        viewModelScope.launch {
            prefsRepo.setExperimentalAppRoutingMode(mode)
            val prev = db.appConvertPreferenceDao().getOnce() ?: AppConvertPreferenceEntity()
            db.appConvertPreferenceDao().upsert(
                prev.copy(routingMode = mode.name, lastUpdatedAtMs = System.currentTimeMillis())
            )
            if (preferences.value.experimentalModeEnabled && preferences.value.experimentalDisclosureAccepted) {
                GoatXrVpnService.rebuildRoutingIfConnected(app)
            }
        }
    }

    fun acceptExperimentalDisclosureAndEnable() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            prefsRepo.setExperimentalDisclosureAccepted(true)
            prefsRepo.setExperimentalModeEnabled(true)
            db.userConsentStateDao().upsert(
                UserConsentStateEntity(
                    consentKey = "APP_CONVERT_EXPERIMENTAL_V81",
                    accepted = true,
                    acceptedVersion = "8.1",
                    acceptedAtMs = now
                )
            )
            val mode = preferences.value.experimentalAppRoutingMode.name
            db.appConvertPreferenceDao().upsert(
                AppConvertPreferenceEntity(
                    experimentalModeEnabled = true,
                    riskAcceptedAtMs = now,
                    routingMode = mode,
                    lastUpdatedAtMs = now
                )
            )
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun setExperimentalModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !preferences.value.experimentalDisclosureAccepted) return@launch
            prefsRepo.setExperimentalModeEnabled(enabled)
            val prev = db.appConvertPreferenceDao().getOnce() ?: AppConvertPreferenceEntity()
            db.appConvertPreferenceDao().upsert(
                prev.copy(
                    experimentalModeEnabled = enabled,
                    routingMode = preferences.value.experimentalAppRoutingMode.name,
                    lastUpdatedAtMs = System.currentTimeMillis()
                )
            )
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    fun useStandardProxyMode() {
        viewModelScope.launch {
            prefsRepo.setExperimentalModeEnabled(false)
            val prev = db.appConvertPreferenceDao().getOnce() ?: AppConvertPreferenceEntity()
            db.appConvertPreferenceDao().upsert(
                prev.copy(experimentalModeEnabled = false, lastUpdatedAtMs = System.currentTimeMillis())
            )
            GoatXrVpnService.rebuildRoutingIfConnected(app)
        }
    }

    // --- V16 ProxMint Data Engine & Smart Failover Actions ---
    fun updateProxMintQuery(query: com.example.data.remote.ProxMintQuery) {
        _proxMintQuery.value = query.normalized()
        refreshProxMint(forceRefresh = false)
    }

    fun refreshProxMint(forceRefresh: Boolean = true) {
        if (_isProxMintLoading.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isProxMintLoading.value = true
            try {
                val blocked = (geoDecision.value as? GeoPolicyDecision.Allowed)?.policy?.blockedExitCountries
                    ?: GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
                val result = proxMintProvider.fetchProxies(
                    query = _proxMintQuery.value,
                    forceRefresh = forceRefresh,
                    blockedExitCountries = blocked
                )
                _proxMintResult.value = result
                val msg = if (result.error != null) {
                    result.error
                } else {
                    "ProxMint: ${result.proxies.size} proxy alındı (toplam ${result.total}${if (result.fromCache) ", önbellek" else ""})"
                }
                _statusBanner.value = msg
            } finally {
                _isProxMintLoading.value = false
            }
        }
    }

    fun importProxMintCurrentPage() {
        val result = _proxMintResult.value ?: return
        if (result.proxies.isEmpty()) {
            _statusBanner.value = "İçe aktarılacak ProxMint kaydı yok."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val existingKeys = db.proxyProfileDao().getAllOnce()
                .map { "${it.protocol.uppercase()}:${it.host.trim().lowercase()}:${it.port}" }
                .toSet()
            val toInsert = result.proxies.filterNot {
                "${it.protocol.uppercase()}:${it.host.trim().lowercase()}:${it.port}" in existingKeys
            }
            if (toInsert.isNotEmpty()) {
                db.proxyProfileDao().upsertAll(toInsert)
            }
            _statusBanner.value = "ProxMint: ${toInsert.size} yeni proxy içe aktarıldı (${result.proxies.size - toInsert.size} yineleme atlandı)."
        }
    }

    fun testProxMintImported() {
        viewModelScope.launch(Dispatchers.IO) {
            val targets = db.proxyProfileDao().getAllOnce()
                .filter { it.providerName == com.example.data.remote.ProxMintProvider.PROVIDER_NAME }
                .take(10)
            if (targets.isEmpty()) {
                _statusBanner.value = "Test edilecek içe aktarılmış ProxMint kaydı bulunamadı."
                return@launch
            }
            _statusBanner.value = "ProxMint: ${targets.size} proxy yerel olarak doğrulanıyor..."
            targets.forEach { testProxy(it) }
        }
    }

    fun setSmartFailoverMode(mode: com.example.data.model.SmartFailoverMode) {
        viewModelScope.launch {
            prefsRepo.setSmartFailoverMode(mode)
            _smartFailoverState.value = _smartFailoverState.value.copy(mode = mode)
        }
    }

    fun setSmartFailoverMaxAttempts(maxAttempts: Int) {
        val clamped = com.example.data.model.SmartFailoverEngine.clampMaxAttempts(maxAttempts)
        viewModelScope.launch {
            prefsRepo.setSmartFailoverMaxAttempts(clamped)
            _smartFailoverState.value = _smartFailoverState.value.copy(maxAttempts = clamped)
        }
    }

    fun setIntroCompleted(completed: Boolean) {
        viewModelScope.launch {
            prefsRepo.setIntroCompleted(completed)
        }
    }

    // --- V32 GoatXR Melissa: Pre-VPN Baseline Check IP (in-memory only) ---
    fun refreshBaselineIp() {
        if (_baselineIpLoading.value) return
        if (telemetry.value.state == ConnectionState.CONNECTED) {
            // Do not overwrite pre-VPN baseline with tunnel exit IP while connected
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _baselineIpLoading.value = true
            try {
                val res = IpCheckService.verifyMultiProviderExitIp(
                    proxy = null,
                    connectTimeoutMs = 5000,
                    readTimeoutMs = 6000,
                    expectedTunnelActive = false,
                    tunnelDataPlaneReady = false
                )
                _baselineIpState.value = res
            } finally {
                _baselineIpLoading.value = false
            }
        }
    }

    // --- V32 GoatXR Melissa: Preference Setters ---
    fun setCheckIpAutoFetchEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCheckIpAutoFetchEnabled(enabled) }
    }

    fun acceptOtoPlusDisclosureAndEnable() {
        viewModelScope.launch {
            prefsRepo.setOtoPlusDisclosureAccepted(true)
            prefsRepo.setOtoPlusEnabled(true)
        }
    }

    fun setOtoPlusEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && !preferences.value.otoPlusDisclosureAccepted) return@launch
            prefsRepo.setOtoPlusEnabled(enabled)
            if (!enabled) stopOtoPlusScan()
        }
    }

    fun setOtoPlusAutoScanOnStart(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusAutoScanOnStart(enabled) }
    }

    fun setOtoPlusAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusAutoReconnect(enabled) }
    }

    fun setOtoPlusScanWifi(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusScanWifi(enabled) }
    }

    fun setOtoPlusScanMobile(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusScanMobile(enabled) }
    }

    fun setOtoPlusScanRoaming(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusScanRoaming(enabled) }
    }

    fun setOtoPlusPrioritizePurchased(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusPrioritizePurchased(enabled) }
    }

    fun setOtoPlusAllowFreeSources(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusAllowFreeSources(enabled) }
    }

    fun setOtoPlusMaxCandidates(count: Int) {
        viewModelScope.launch { prefsRepo.setOtoPlusMaxCandidates(count) }
    }

    fun setOtoPlusCandidateTimeoutMs(timeoutMs: Int) {
        viewModelScope.launch { prefsRepo.setOtoPlusCandidateTimeoutMs(timeoutMs) }
    }

    fun setOtoPlusMaxRetries(retries: Int) {
        viewModelScope.launch { prefsRepo.setOtoPlusMaxRetries(retries) }
    }

    fun setOtoPlusDailyDataBudgetMb(mb: Int) {
        viewModelScope.launch { prefsRepo.setOtoPlusDailyDataBudgetMb(mb) }
    }

    fun setOtoPlusCooldownMinutes(minutes: Int) {
        viewModelScope.launch { prefsRepo.setOtoPlusCooldownMinutes(minutes) }
    }

    fun setOtoPlusPauseOnLowBattery(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOtoPlusPauseOnLowBattery(enabled) }
    }

    fun setWebProxyReducedData(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setWebProxyReducedData(enabled) }
    }

    fun setBootAutoStartEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setBootAutoStartEnabled(enabled) }
    }

    fun setFloatingBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setFloatingBubbleEnabled(enabled) }
    }

    // --- V32 GoatXR Melissa: Bounded Oto Plus Scanner ---
    fun startOtoPlusScan() {
        val prefs = preferences.value
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val activeCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val isWifi = activeCaps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) == true
        val isMobile = activeCaps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val isRoaming = activeCaps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) == false
        val bm = app.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val batteryPct = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val pm = app.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        val isPowerSave = pm?.isPowerSaveMode == true

        val guard = com.example.vpn.OtoPlusEngine.checkScanGuards(
            prefs = prefs,
            isWifiConnected = isWifi,
            isMobileConnected = isMobile,
            isRoaming = isRoaming,
            batteryPercent = batteryPct,
            isPowerSaveMode = isPowerSave,
            estimatedBytesUsedToday = otoPlusEstimatedBytesToday,
            lastScanCompletedAtMs = otoPlusLastCompletedAtMs
        )
        if (!guard.allowed) {
            val msg = if (prefs.language == AppLanguage.TR) guard.reasonTr else guard.reasonEn
            _otoPlusScanState.value = _otoPlusScanState.value.copy(
                runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.BLOCKED,
                blockedReason = msg
            )
            _statusBanner.value = msg
            return
        }

        val candidates = com.example.vpn.OtoPlusEngine.selectCandidates(
            profiles = allProxies.value,
            prefs = prefs,
            blockedExitCountries = currentBlockedExitCountries().toSet()
        )
        if (candidates.isEmpty()) {
            val msg = if (prefs.language == AppLanguage.TR) {
                "Tarama için uygun aday sunucu bulunamadı (PPTP dışlanır, ücretsiz kaynaklar ayara bağlıdır)."
            } else {
                "No eligible proxy candidates found (PPTP excluded; free sources depend on toggle)."
            }
            _otoPlusScanState.value = _otoPlusScanState.value.copy(
                runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.BLOCKED,
                totalCandidates = 0,
                testedCount = 0,
                blockedReason = msg
            )
            return
        }

        otoPlusJob?.cancel()
        otoPlusJob = viewModelScope.launch(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            val results = mutableListOf<com.example.vpn.OtoPlusEngine.OtoPlusCandidateResult>()
            _otoPlusScanState.value = com.example.vpn.OtoPlusEngine.OtoPlusScanState(
                runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.SCANNING,
                totalCandidates = candidates.size,
                testedCount = 0,
                estimatedBytesUsed = otoPlusEstimatedBytesToday,
                rankedResults = emptyList()
            )
            val budgetBytes = prefs.otoPlusDailyDataBudgetMb.toLong() * 1024L * 1024L

            try {
                for ((idx, proxy) in candidates.withIndex()) {
                    if (!isActive) break
                    if (otoPlusEstimatedBytesToday >= budgetBytes) {
                        _otoPlusScanState.value = _otoPlusScanState.value.copy(
                            runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.PAUSED,
                            blockedReason = "Günlük veri bütçesi dolduğu için durduruldu."
                        )
                        return@launch
                    }
                    val masked = com.example.vpn.OtoPlusEngine.maskHost(proxy.host) + ":${proxy.port}"
                    _otoPlusScanState.value = _otoPlusScanState.value.copy(
                        currentCandidateLabel = "${proxy.protocol} $masked (${idx + 1}/${candidates.size})",
                        elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                    )

                    var probe = ProxyTester.testProxy(
                        profile = proxy,
                        connectTimeoutMs = prefs.otoPlusCandidateTimeoutMs,
                        readTimeoutMs = prefs.otoPlusCandidateTimeoutMs
                    )
                    var attempt = 0
                    while (probe.latencyMs == null && attempt < prefs.otoPlusMaxRetries && isActive) {
                        attempt++
                        probe = ProxyTester.testProxy(
                            profile = proxy,
                            connectTimeoutMs = prefs.otoPlusCandidateTimeoutMs,
                            readTimeoutMs = prefs.otoPlusCandidateTimeoutMs
                        )
                    }
                    // Conservative probe overhead estimate (~12 KB per attempt)
                    otoPlusEstimatedBytesToday += (12L * 1024L) * (attempt + 1)

                    val reachable = probe.status == VerificationStatus.HANDSHAKE_OK ||
                        probe.status == VerificationStatus.AUTH_OK ||
                        probe.status == VerificationStatus.TUNNEL_VERIFIED
                    val tier = com.example.vpn.OtoPlusEngine.classifySourceTier(proxy)
                    val score = com.example.vpn.OtoPlusEngine.computeScore(
                        protocol = proxy.protocol,
                        sourceTier = tier,
                        reachable = reachable,
                        latencyMs = probe.latencyMs?.toLong(),
                        exitIpVerified = probe.status == VerificationStatus.TUNNEL_VERIFIED,
                        udpSupported = proxy.supportsUdp && proxy.protocol.equals("SOCKS5", ignoreCase = true),
                        tlsProtected = proxy.protocol.equals("HTTPS", ignoreCase = true) && proxy.tlsVerifyEnabled,
                        failureCount = proxy.failureCount
                    )
                    results.add(
                        com.example.vpn.OtoPlusEngine.OtoPlusCandidateResult(
                            profileId = proxy.id,
                            displayName = proxy.name,
                            maskedEndpoint = masked,
                            protocol = proxy.protocol.uppercase(),
                            sourceTier = tier,
                            countryIso2 = com.example.data.remote.GoatIpIntelligence.sanitizeIso2(proxy.countryCode),
                            reachable = reachable,
                            exitIpVerified = probe.status == VerificationStatus.TUNNEL_VERIFIED,
                            udpSupported = proxy.supportsUdp && proxy.protocol.equals("SOCKS5", ignoreCase = true),
                            tlsProtected = proxy.protocol.equals("HTTPS", ignoreCase = true) && proxy.tlsVerifyEnabled,
                            latencyMs = probe.latencyMs?.toLong(),
                            score = score,
                            statusMessage = probe.detail,
                            testedAtMs = System.currentTimeMillis()
                        )
                    )
                    val sorted = results.sortedByDescending { it.score.total }
                    _otoPlusScanState.value = _otoPlusScanState.value.copy(
                        testedCount = idx + 1,
                        elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
                        estimatedBytesUsed = otoPlusEstimatedBytesToday,
                        rankedResults = sorted,
                        bestCandidateId = sorted.firstOrNull { it.reachable }?.profileId
                    )
                }
                otoPlusLastCompletedAtMs = System.currentTimeMillis()
                _otoPlusScanState.value = _otoPlusScanState.value.copy(
                    runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.COMPLETED,
                    currentCandidateLabel = "",
                    lastScanAtMs = otoPlusLastCompletedAtMs
                )
            } catch (_: CancellationException) {
                // Handled by pause/stop state update
            }
        }
    }

    fun pauseOtoPlusScan() {
        otoPlusJob?.cancel()
        otoPlusJob = null
        _otoPlusScanState.value = _otoPlusScanState.value.copy(
            runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.PAUSED,
            currentCandidateLabel = ""
        )
    }

    fun stopOtoPlusScan() {
        otoPlusJob?.cancel()
        otoPlusJob = null
        _otoPlusScanState.value = _otoPlusScanState.value.copy(
            runState = com.example.vpn.OtoPlusEngine.OtoPlusRunState.STOPPED,
            currentCandidateLabel = ""
        )
    }

    // --- V32 GoatXR Melissa: App-only Tunnel Manual Package Validation (no QUERY_ALL_PACKAGES) ---
    fun addManualAppOnlyPackage(packageName: String) {
        val clean = packageName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pm = app.packageManager
            val label = runCatching {
                val info = pm.getApplicationInfo(clean, 0)
                pm.getApplicationLabel(info).toString()
            }.getOrNull()
            if (label == null) {
                _statusBanner.value = "Paket cihazda bulunamadı veya görünür değil: $clean"
                return@launch
            }
            db.selectedApplicationDao().upsert(
                SelectedApplicationEntity(
                    packageName = clean,
                    appLabel = label,
                    category = "OTHER",
                    routingMode = preferences.value.experimentalAppRoutingMode.name,
                    compatibilityStatus = "MANUAL_ADDED",
                    selected = true
                )
            )
            if (preferences.value.experimentalModeEnabled && preferences.value.experimentalDisclosureAccepted) {
                GoatXrVpnService.rebuildRoutingIfConnected(app)
            }
            _statusBanner.value = "App-only Tunnel listesine eklendi: $label ($clean)"
        }
    }

    // --- V32 GoatXR Melissa: Web Proxy Ephemeral Data Wipe (never touches VPN/profile/Marketplace data) ---
    fun clearWebProxySessionData(context: Context) {
        viewModelScope.launch(Dispatchers.Main) {
            runCatching { android.webkit.CookieManager.getInstance().removeAllCookies(null) }
            runCatching { android.webkit.CookieManager.getInstance().flush() }
            runCatching { android.webkit.WebStorage.getInstance().deleteAllData() }
            runCatching { android.webkit.WebView(context).clearCache(true) }
            _statusBanner.value = "Web Proxy çerez/önbellek verileri temizlendi (VPN ve profil verileriniz korundu)."
        }
    }

    override fun onCleared() {
        networkChangeObserver?.stop()
        networkChangeObserver = null
        autoPlusFailoverJob?.cancel()
        autoPlusFailoverJob = null
        super.onCleared()
    }
}
