package com.example

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GoatXrDatabase
import com.example.data.local.ProxyProfileEntity
import com.example.data.model.MarketplaceCategory
import com.example.data.remote.GeoAccessService
import com.example.data.remote.PaymentCheckoutResult
import com.example.data.remote.PaymentGatewayClient
import com.example.data.repository.AuthRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.CommunityRepository
import com.example.data.repository.MarketplaceRepository
import com.example.ui.viewmodel.CommunityUiState
import com.example.ui.viewmodel.GoatXrViewModel
import com.example.util.FirebaseAvailability
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuestModeTests {

    private lateinit var app: GoatXrApplication
    private lateinit var db: GoatXrDatabase

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext<Application>() as GoatXrApplication
        db = Room.inMemoryDatabaseBuilder(app, GoatXrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `guest mode flag and firebase availability are disabled cleanly`() {
        assertFalse(BuildConfig.GOOGLE_SIGN_IN_ENABLED)
        assertFalse(FirebaseAvailability.isGoogleSignInEnabled())
        assertFalse(FirebaseAvailability.isCloudAuthAndSyncAvailable(app))
        assertNull(FirebaseAvailability.safeFirestore(app))
        assertNull(FirebaseAvailability.safeAuth(app))
        // Ensure FirebaseApp was not required to be initialized in tests unless resources were injected
        assertTrue(FirebaseApp.getApps(app).isEmpty() || !FirebaseAvailability.isCloudAuthAndSyncAvailable(app))
    }

    @Test
    fun `auth repository operates safely in guest mode without default_web_client_id or firebase`() = runBlocking {
        val authRepo = AuthRepository(app, db.proxyProfileDao())

        assertNull(authRepo.observeAuthUser().first())
        authRepo.attemptSilentAutoSignIn(app)
        assertNull(authRepo.observeAuthUser().first())

        val interactive = authRepo.signInWithGoogleInteractive(app)
        assertTrue(interactive.isFailure)

        val migration = authRepo.migrateGuestProfilesToAccount()
        assertTrue(migration.isFailure)

        // signOut should remain safe and non-throwing
        authRepo.signOut(app)
    }

    @Test
    fun `community and marketplace repositories fail gracefully and emit empty states in guest mode`() = runBlocking {
        val communityRepo = CommunityRepository(app)
        assertTrue(communityRepo.observeApprovedProfiles().first().isEmpty())
        assertTrue(communityRepo.observeUserFavorites("guest").first().isEmpty())
        assertTrue(
            communityRepo.submitCommunityProfile(
                name = "Test",
                protocol = "SOCKS5",
                host = "127.0.0.1",
                port = 1080,
                countryCode = "US",
                countryName = "United States",
                city = "NYC",
                description = "Test",
                sourceInfo = "Test",
                providerInfo = null
            ).isFailure
        )

        val marketplaceRepo = MarketplaceRepository(app, db)
        assertTrue(marketplaceRepo.observePublicListings().first().isEmpty())
        assertTrue(marketplaceRepo.observeFeaturedSellers().first().isEmpty())
        assertNull(marketplaceRepo.observeSellerProfile("guest").first())
        assertFalse(marketplaceRepo.observeIsAdmin("guest").first())
        assertTrue(
            marketplaceRepo.createOrUpdateListing(
                existingId = null,
                title = "Sample",
                description = "Sample listing",
                category = MarketplaceCategory.entries.first(),
                protocol = "SOCKS5",
                countryCode = "DE",
                countryName = "Germany",
                city = "Berlin",
                priceCents = 0L,
                currency = "USD",
                isFree = true,
                active = true,
                ownershipAttested = true,
                secretConfigRaw = "socks5://127.0.0.1:1080"
            ).isFailure
        )
    }

    @Test
    fun `backup repository guards cloud sync cleanly while local room profiles persist`() = runBlocking {
        val prefsRepo = app.preferencesRepository
        val backupRepo = BackupRepository(app, db, prefsRepo)

        db.proxyProfileDao().upsert(
            ProxyProfileEntity(
                id = "guest-proxy-1",
                name = "Local Guest Socks",
                protocol = "SOCKS5",
                host = "127.0.0.1",
                port = 1080
            )
        )

        assertEquals(1, db.proxyProfileDao().getAllOnce().size)

        // Malformed local archive fails cleanly instead of throwing
        assertTrue(backupRepo.restoreFromEncryptedEnvelope("{}").isFailure)

        // Cloud backup is cleanly refused in Guest Mode
        assertTrue(backupRepo.uploadEncryptedCloudBackup().isFailure)
        assertTrue(backupRepo.restoreFromEncryptedCloudBackup().isFailure)
    }

    @Test
    fun `payment gateway and geo appeal respect disabled guest mode`() = runBlocking {
        val paymentGateway = PaymentGatewayClient()
        val checkout = paymentGateway.createCheckoutSession(
            provider = "STRIPE",
            listingId = "l1",
            purchaseId = "p1",
            idempotencyKey = "idem-1"
        )
        assertTrue(checkout is PaymentCheckoutResult.NotConfigured)

        val geoService = GeoAccessService(app)
        assertTrue(geoService.submitRegionalAppeal("XX", "127.0.0.1", "Appeal").isFailure)
    }

    @Test
    fun `viewmodel initializes cleanly in guest mode and shows informative banner on cloud actions`() {
        val viewModel = GoatXrViewModel(app)

        assertNull(viewModel.currentUser.value)
        assertEquals(CommunityUiState.GuestLocked, viewModel.communityState.value)
        assertTrue(viewModel.publicListings.value.isEmpty())
        assertFalse(viewModel.isPaymentBackendConfigured)

        viewModel.signInWithGoogle(app)
        assertNotNull(viewModel.statusBanner.value)
        assertTrue(viewModel.statusBanner.value!!.isNotBlank())

        viewModel.clearStatusBanner()
        viewModel.uploadCloudBackup()
        assertNotNull(viewModel.statusBanner.value)
        assertTrue(viewModel.statusBanner.value!!.isNotBlank())
    }
}
