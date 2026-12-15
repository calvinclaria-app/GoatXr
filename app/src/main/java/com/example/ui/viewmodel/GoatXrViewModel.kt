package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoatXrApplication
import com.example.data.local.ApiSourceEntity
import com.example.data.local.ApplicationFilterEntity
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.ConnectionHistoryEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.ImportHistoryEntity
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.UserPreferencesSnapshot
import com.example.data.local.VpnProfileEntity
import com.example.data.local.WebshareAccountEntity
import com.example.data.model.AppRoutingMode
import com.example.data.model.AuditEventDoc
import com.example.data.model.CityBackgroundMode
import com.example.data.model.CommunityProfileDoc
import com.example.data.model.ConnectionTelemetry
import com.example.data.model.ImportPreviewResult
import com.example.data.model.LauncherIconOption
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplacePurchaseDoc
import com.example.data.model.MarketplaceReportDoc
import com.example.data.model.PaymentProvider
import com.example.data.model.ProtocolType
import com.example.data.model.SellerPayoutDoc
import com.example.data.model.SellerProfileDoc
import com.example.data.model.VerificationStatus
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyDecision
import com.example.data.remote.LiveServerMonitorPolicy
import com.example.data.remote.PaymentCheckoutResult
import com.example.data.remote.PaymentGatewayClient
import com.example.data.remote.ProfileImportParser
import com.example.data.remote.ProxyApiScraperService
import com.example.data.remote.ProxyTester
import com.example.data.remote.SingleFlightProbeRegistry
import com.example.data.remote.WebshareService
import com.example.data.repository.AuthRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.CommunityRepository
import com.example.data.repository.MarketplaceRepository
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import com.example.security.KeystoreCryptoManager
import com.example.ui.theme.ThemeConfiguration
import com.example.util.DevicePackageHelper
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    private val authRepo = AuthRepository(application, db.proxyProfileDao())
    private val communityRepo = CommunityRepository(application)
    private val backupRepo = BackupRepository(application, db, prefsRepo)
    private val geoService = GeoAccessService(application)
    private val paymentGateway = PaymentGatewayClient()
    private val marketplaceRepo = MarketplaceRepository(application, db, paymentClient = paymentGateway)
    private val scraper = ProxyApiScraperService()
    private val webshareService = WebshareService()

    val currentUser: StateFlow<FirebaseUser?> = authRepo.observeAuthUser()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val preferences: StateFlow<UserPreferencesSnapshot> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferencesSnapshot())

    val telemetry: StateFlow<ConnectionTelemetry> = GoatXrVpnService.telemetryState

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

    val communityState: StateFlow<CommunityUiState> = currentUser
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(CommunityUiState.GuestLocked)
            } else {
                communityRepo.observeApprovedProfiles()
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
            if (user == null) flowOf(emptySet())
            else communityRepo.observeUserFavorites(user.uid)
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

    private val _importPreview = MutableStateFlow<ImportPreviewResult?>(null)
    val importPreview: StateFlow<ImportPreviewResult?> = _importPreview.asStateFlow()

    // --- v1.3 Geo Access Policy, Marketplace & Admin ---
    private val _geoDecision = MutableStateFlow<GeoPolicyDecision>(GeoPolicyDecision.Checking)
    val geoDecision: StateFlow<GeoPolicyDecision> = _geoDecision.asStateFlow()

    val publicListings: StateFlow<List<MarketplaceListingDoc>> = marketplaceRepo.observePublicListings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val featuredSellers: StateFlow<List<SellerProfileDoc>> = marketplaceRepo.observeFeaturedSellers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerProfile: StateFlow<SellerProfileDoc?> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(null) else marketplaceRepo.observeSellerProfile(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val sellerListings: StateFlow<List<MarketplaceListingDoc>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else marketplaceRepo.observeSellerListings(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buyerPurchases: StateFlow<List<MarketplacePurchaseDoc>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else marketplaceRepo.observeBuyerPurchases(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerPurchases: StateFlow<List<MarketplacePurchaseDoc>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else marketplaceRepo.observeSellerPurchases(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sellerPayouts: StateFlow<List<SellerPayoutDoc>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptyList()) else marketplaceRepo.observeSellerPayouts(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val marketplaceFavorites: StateFlow<Set<String>> = currentUser
        .flatMapLatest { user ->
            if (user == null) flowOf(emptySet()) else marketplaceRepo.observeFavorites(user.uid)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val isAdmin: StateFlow<Boolean> = currentUser
        .flatMapLatest { user -> marketplaceRepo.observeIsAdmin(user?.uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val adminReports: StateFlow<List<MarketplaceReportDoc>> = isAdmin
        .flatMapLatest { admin ->
            if (admin) marketplaceRepo.observeAdminReports() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val adminListings: StateFlow<List<MarketplaceListingDoc>> = isAdmin
        .flatMapLatest { admin ->
            if (admin) marketplaceRepo.observeAdminListings() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditEvents: StateFlow<List<AuditEventDoc>> = isAdmin
        .flatMapLatest { admin ->
            if (admin) marketplaceRepo.observeAuditEvents() else flowOf(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingCheckoutRedirect = MutableStateFlow<PaymentCheckoutResult?>(null)
    val pendingCheckoutRedirect: StateFlow<PaymentCheckoutResult?> = _pendingCheckoutRedirect.asStateFlow()

    private val probeRegistry = SingleFlightProbeRegistry()
    private val probeSemaphore = Semaphore(LiveServerMonitorPolicy.MAX_CONCURRENT_PROBES)
    private val _lastMonitorRunAt = MutableStateFlow<Long?>(null)
    val lastMonitorRunAt: StateFlow<Long?> = _lastMonitorRunAt.asStateFlow()
    private var lastManualRefreshAt: Long = 0L

    val isPaymentBackendConfigured: Boolean
        get() = paymentGateway.isBackendConfigured()

    init {
        viewModelScope.launch {
            prefsRepo.ensureInitialLanguagePersisted()
        }
        refreshGeoPolicy()
        startLiveMonitorLoop()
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
            _statusBanner.value = "Live monitor refresh cooling down — please wait a few seconds."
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

    fun clearCheckoutRedirect() {
        _pendingCheckoutRedirect.value = null
    }

    // --- Language & Geo Policy ---
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            prefsRepo.setLanguage(language)
            authRepo.updatePreferredLanguage(language.code)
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
        viewModelScope.launch { authRepo.attemptSilentAutoSignIn(context) }
    }

    fun signInWithGoogle(context: Context) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.signInWithGoogleInteractive(context)
            _isBusy.value = false
            res.onSuccess { user ->
                authRepo.updatePreferredLanguage(preferences.value.language.code)
                refreshGeoPolicy()
                _statusBanner.value = "Signed in as ${user.displayName ?: user.email ?: "Google User"}"
            }.onFailure { err ->
                if (err !is androidx.credentials.exceptions.GetCredentialCancellationException) {
                    _statusBanner.value = err.localizedMessage ?: "Google Sign-In failed"
                }
            }
        }
    }

    fun migrateGuestProfiles() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.migrateGuestProfilesToAccount()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = "Migrated $count local profiles to your Google account."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Migration failed"
            }
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            authRepo.signOut(context)
            _statusBanner.value = "Switched to Guest Mode"
        }
    }

    fun deleteAccount(context: Context) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepo.deleteAccount(context)
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = "Account and synced cloud records deleted."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Account deletion failed"
            }
        }
    }

    // --- Selection & Connection ---
    fun selectProfile(profileId: String, kind: String) {
        viewModelScope.launch { prefsRepo.setActiveProfile(profileId, kind) }
    }

    fun connectSelected(context: Context) {
        val prefs = preferences.value
        val activeId = prefs.activeProfileId
        val kind = prefs.activeProfileKind ?: "PROXY"
        if (activeId == null) {
            _statusBanner.value = "Select a proxy or server profile first."
            return
        }
        viewModelScope.launch {
            val geo = geoService.verifyAccessPolicy()
            _geoDecision.value = geo
            when (geo) {
                is GeoPolicyDecision.Blocked -> {
                    val strings = GoatStringsRegistry.resolve(preferences.value.language)
                    _statusBanner.value = strings.geoBlockedTitle
                }
                is GeoPolicyDecision.VerificationError -> {
                    val strings = GoatStringsRegistry.resolve(preferences.value.language)
                    _statusBanner.value = strings.geoErrorMessage
                }
                else -> GoatXrVpnService.startConnection(context, activeId, kind)
            }
        }
    }

    fun connectProfileDirectly(context: Context, profileId: String, kind: String) {
        viewModelScope.launch {
            prefsRepo.setActiveProfile(profileId, kind)
            val geo = geoService.verifyAccessPolicy()
            _geoDecision.value = geo
            when (geo) {
                is GeoPolicyDecision.Blocked -> {
                    val strings = GoatStringsRegistry.resolve(preferences.value.language)
                    _statusBanner.value = strings.geoBlockedTitle
                }
                is GeoPolicyDecision.VerificationError -> {
                    val strings = GoatStringsRegistry.resolve(preferences.value.language)
                    _statusBanner.value = strings.geoErrorMessage
                }
                else -> GoatXrVpnService.startConnection(context, profileId, kind)
            }
        }
    }

    fun disconnect(context: Context) {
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
            _statusBanner.value = "Saved ${entity.name}"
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
            _statusBanner.value = "Duplicated ${profile.name}"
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

    private suspend fun probeSingleProxyInternal(profile: ProxyProfileEntity, emitBanner: Boolean) {
        if (!probeRegistry.tryAcquire(profile.id)) return
        _testingIds.value = probeRegistry.snapshot()
        try {
            val result = probeSemaphore.withPermit {
                ProxyTester.testProxy(profile)
            }
            val latest = db.proxyProfileDao().getById(profile.id) ?: profile
            db.proxyProfileDao().upsert(
                latest.copy(
                    verificationStatus = result.status.name,
                    networkStatus = result.networkStatus.name,
                    latencyMs = result.latencyMs,
                    lastTestedAt = System.currentTimeMillis()
                )
            )
            if (emitBanner) {
                _statusBanner.value = "${latest.name}: ${result.detail}"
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
            _statusBanner.value = "Saved ${entity.name}"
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
            _statusBanner.value = "Saved MTProto proxy ${entity.name}"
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

    // --- Free Proxy API & Custom API Manager ---
    fun refreshApiSource(source: ApiSourceEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = scraper.fetchFromSource(source)
            if (result.error == null) {
                if (source.isBuiltInDefault) {
                    db.proxyProfileDao().clearNonFavoriteBySource("FREE_PROXY_API")
                }
                if (result.proxies.isNotEmpty()) {
                    db.proxyProfileDao().upsertAll(result.proxies)
                }
            }
            db.apiSourceDao().upsert(
                source.copy(
                    lastFetchedAt = System.currentTimeMillis(),
                    lastStatusMessage = result.statusMessage,
                    lastEntryCount = result.proxies.size
                )
            )
            _isBusy.value = false
            _statusBanner.value = "${source.name}: ${result.statusMessage}"
            if (result.error == null && result.proxies.isNotEmpty()) {
                launch(Dispatchers.IO) {
                    val intervalMs = LiveServerMonitorPolicy.clampIntervalSeconds(preferences.value.monitorIntervalSeconds) * 1000L
                    runMonitorSweep(intervalMs = intervalMs, forceAll = false)
                }
            }
        }
    }

    fun saveApiSource(source: ApiSourceEntity) {
        viewModelScope.launch {
            db.apiSourceDao().upsert(source)
            _statusBanner.value = "Saved API source ${source.name}"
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
            _statusBanner.value = "Imported $importedCount profiles (inactive until you test/connect)."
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
        viewModelScope.launch {
            _isBusy.value = true
            val res = communityRepo.submitCommunityProfile(
                name, protocol, host, port, countryCode, countryName, city, description, sourceInfo, providerInfo
            )
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = "Published to GoatXr Community (credentials excluded)."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to publish server"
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
            _statusBanner.value = "Imported ${doc.name} to local library (marked Unverified)."
        }
    }

    fun testCommunityServer(doc: CommunityProfileDoc) {
        viewModelScope.launch {
            _testingIds.value = _testingIds.value + doc.id
            val probe = ProxyTester.testTcpEndpoint(doc.host, doc.port.toInt())
            communityRepo.updateTestStatus(doc.id, probe.status.name)
            _testingIds.value = _testingIds.value - doc.id
            _statusBanner.value = "${doc.name}: ${probe.detail}"
        }
    }

    fun rateCommunityServer(profileId: String, stars: Int) {
        viewModelScope.launch {
            communityRepo.rateCommunityProfile(profileId, stars)
                .onSuccess { _statusBanner.value = "Rating submitted ($stars/5)" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to rate" }
        }
    }

    fun reportCommunityServer(profileId: String, reason: String, details: String, currentReports: Long) {
        viewModelScope.launch {
            communityRepo.reportCommunityProfile(profileId, reason, details, currentReports)
                .onSuccess { _statusBanner.value = "Report submitted for moderation review." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to submit report" }
        }
    }

    fun toggleCommunityFavorite(profileId: String, currentlyFav: Boolean) {
        viewModelScope.launch {
            communityRepo.toggleFavorite(profileId, currentlyFav)
        }
    }

    // --- DNS ---
    fun selectDnsConfig(id: String) {
        viewModelScope.launch {
            db.dnsConfigurationDao().clearAllActive()
            db.dnsConfigurationDao().setActive(id)
            GoatXrVpnService.rebuildRoutingIfConnected(app)
            _statusBanner.value = "Active DNS updated"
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
            _statusBanner.value = "Saved DNS configuration"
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
            _statusBanner.value = "Launcher icon updated to ${option.label}"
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

    suspend fun buildEncryptedExportEnvelope(): Pair<String, Int> = backupRepo.buildEncryptedBackupEnvelope()

    fun restoreEncryptedBackup(content: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.restoreFromEncryptedEnvelope(content)
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = "Restored $count items from encrypted backup."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Restore failed"
            }
        }
    }

    fun uploadCloudBackup() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.uploadEncryptedCloudBackup()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = "Encrypted backup synced ($count items)."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Cloud backup failed"
            }
        }
    }

    fun restoreCloudBackup() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = backupRepo.restoreFromEncryptedCloudBackup()
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = "Restored $count items from encrypted cloud backup."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Cloud restore failed"
            }
        }
    }

    fun clearConnectionHistory() {
        viewModelScope.launch {
            db.connectionHistoryDao().clearAll()
            _statusBanner.value = "Connection history cleared"
        }
    }

    fun clearFreeProxyCache() {
        viewModelScope.launch {
            db.proxyProfileDao().clearFreeProxyCache()
            _statusBanner.value = "Local free proxy cache cleared"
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
        secretConfigRaw: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = marketplaceRepo.createOrUpdateListing(
                existingId, title, description, category, protocol,
                countryCode, countryName, city, priceCents, currency,
                isFree, active, ownershipAttested, secretConfigRaw
            )
            _isBusy.value = false
            res.onSuccess {
                _statusBanner.value = if (existingId == null) "Marketplace listing published." else "Marketplace listing updated."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save listing"
            }
        }
    }

    fun toggleListingActive(listing: MarketplaceListingDoc) {
        viewModelScope.launch {
            marketplaceRepo.toggleListingActive(listing)
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to toggle listing" }
        }
    }

    fun deleteMarketplaceListing(listingId: String) {
        viewModelScope.launch {
            marketplaceRepo.deleteListing(listingId)
                .onSuccess { _statusBanner.value = "Listing deleted." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to delete listing" }
        }
    }

    fun toggleMarketplaceFavorite(listingId: String, currentlyFav: Boolean) {
        viewModelScope.launch {
            marketplaceRepo.toggleFavorite(listingId, currentlyFav)
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update favorite" }
        }
    }

    fun purchaseMarketplaceListing(listing: MarketplaceListingDoc, provider: PaymentProvider) {
        viewModelScope.launch {
            _isBusy.value = true
            val feeBps = when (val geo = _geoDecision.value) {
                is GeoPolicyDecision.Allowed -> geo.policy.platformFeeBps
                else -> 1000
            }
            val res = marketplaceRepo.initiatePurchase(listing, provider, feeBps)
            _isBusy.value = false
            res.onSuccess { checkout ->
                if (listing.isFree || listing.priceCents == 0L) {
                    _statusBanner.value = "Free profile unlocked in Buyer Hub."
                } else {
                    _pendingCheckoutRedirect.value = checkout
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Purchase initiation failed"
            }
        }
    }

    fun deliverPurchasedProfile(purchase: MarketplacePurchaseDoc) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = marketplaceRepo.deliverPurchasedProfileToLocal(purchase)
            _isBusy.value = false
            res.onSuccess { count ->
                _statusBanner.value = "Delivered $count verified profile(s) into GoatXr."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Delivery failed"
            }
        }
    }

    fun requestRefundOrDispute(purchaseId: String, reason: String) {
        viewModelScope.launch {
            marketplaceRepo.requestRefundOrDispute(purchaseId, reason)
                .onSuccess { _statusBanner.value = "Dispute / refund request logged." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Request failed" }
        }
    }

    fun submitMarketplaceReview(purchase: MarketplacePurchaseDoc, stars: Int, comment: String) {
        viewModelScope.launch {
            marketplaceRepo.submitSellerReview(purchase, stars, comment)
                .onSuccess { _statusBanner.value = "Review submitted." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Review failed" }
        }
    }

    fun reportMarketplaceListing(listing: MarketplaceListingDoc, reason: String, details: String) {
        viewModelScope.launch {
            marketplaceRepo.reportListing(listing, reason, details)
                .onSuccess { _statusBanner.value = "Listing reported for review." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Report failed" }
        }
    }

    fun requestStripeOnboarding() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = marketplaceRepo.requestSellerStripeOnboarding()
            _isBusy.value = false
            _pendingCheckoutRedirect.value = res
        }
    }

    fun adminSaveGeoPolicy(blockedAccessRaw: String, blockedExitRaw: String, platformFeeBps: Long) {
        viewModelScope.launch {
            _isBusy.value = true
            val access = blockedAccessRaw.split(",", " ", ";").map { it.trim().uppercase() }.filter { it.length == 2 }
            val exit = blockedExitRaw.split(",", " ", ";").map { it.trim().uppercase() }.filter { it.length == 2 }
            val res = marketplaceRepo.adminSaveGeoPolicy(access, exit, platformFeeBps)
            _isBusy.value = false
            res.onSuccess {
                refreshGeoPolicy()
                _statusBanner.value = "Geo policy & fee rules saved."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to save policy"
            }
        }
    }

    fun adminModerateListing(listingId: String, status: String, active: Boolean) {
        viewModelScope.launch {
            marketplaceRepo.adminModerateListing(listingId, status, active)
                .onSuccess { _statusBanner.value = "Moderation updated: $status" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Moderation failed" }
        }
    }

    fun adminResolveReport(reportId: String, nextStatus: String) {
        viewModelScope.launch {
            marketplaceRepo.adminResolveReport(reportId, nextStatus)
                .onSuccess { _statusBanner.value = "Report marked $nextStatus" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to update report" }
        }
    }
}
