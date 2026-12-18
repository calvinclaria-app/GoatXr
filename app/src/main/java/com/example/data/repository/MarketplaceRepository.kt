package com.example.data.repository

import android.content.Context
import com.example.BuildConfig
import com.example.data.local.GoatXrDatabase
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.AuditEventDoc
import com.example.data.model.EncryptedListingSecretDoc
import com.example.data.model.MarketplaceCategory
import com.example.data.model.MarketplaceFavoriteDoc
import com.example.data.model.MarketplaceInquiryDoc
import com.example.data.model.MarketplaceListingDoc
import com.example.data.model.MarketplacePurchaseDoc
import com.example.data.model.MarketplaceReportDoc
import com.example.data.model.OperationType
import com.example.data.model.PaymentProvider
import com.example.data.model.ProtocolType
import com.example.data.model.SellerPayoutDoc
import com.example.data.model.SellerProfileDoc
import com.example.data.model.SellerReviewDoc
import com.example.data.model.VpsSpecInput
import com.example.data.model.handleFirestoreError
import com.example.data.remote.PaymentCheckoutResult
import com.example.data.remote.PaymentGatewayClient
import com.example.data.remote.ProfileImportParser
import com.example.security.KeystoreCryptoManager
import com.example.util.FirebaseAvailability
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class MarketplaceRepository(
    private val context: Context,
    private val localDb: GoatXrDatabase,
    private val db: FirebaseFirestore? = FirebaseAvailability.safeFirestore(context),
    private val auth: FirebaseAuth? = FirebaseAvailability.safeAuth(context),
    private val paymentClient: PaymentGatewayClient = PaymentGatewayClient()
) {
    private fun requireFirestore(): FirebaseFirestore {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            throw IllegalStateException("Marketplace cloud services are disabled in Guest Mode.")
        }
        return db ?: throw IllegalStateException("Cloud database unavailable in Guest Mode.")
    }

    private fun requireUid(): String {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            throw IllegalStateException("Marketplace accounts are disabled in Guest Mode.")
        }
        return auth?.currentUser?.uid
            ?: throw IllegalStateException("Google Sign-In is required for Marketplace transactions.")
    }

    fun observePublicListings(): Flow<List<MarketplaceListingDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null) return flowOf(emptyList())
        return firestore.collection("marketplace_listings")
            .whereEqualTo("moderationStatus", "APPROVED")
            .whereEqualTo("active", true)
            .snapshots()
            .map { snap ->
                snap.toObjects(
                    MarketplaceListingDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val fs = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fs == null && error is CancellationException) throw error
                handleFirestoreError(fs ?: error, OperationType.LIST, "marketplace_listings")
                emit(emptyList())
            }
    }

    fun observeSellerListings(sellerId: String): Flow<List<MarketplaceListingDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || sellerId.isBlank()) return flowOf(emptyList())
        return firestore.collection("marketplace_listings")
            .whereEqualTo("sellerId", sellerId)
            .snapshots()
            .map { it.toObjects(MarketplaceListingDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeSellerProfile(sellerId: String): Flow<SellerProfileDoc?> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || sellerId.isBlank()) return flowOf(null)
        return firestore.collection("seller_profiles").document(sellerId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) snap.toObject(SellerProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                else null
            }
            .catch { emit(null) }
    }

    fun observeFeaturedSellers(): Flow<List<SellerProfileDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null) return flowOf(emptyList())
        return firestore.collection("seller_profiles")
            .snapshots()
            .map { it.toObjects(SellerProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeBuyerPurchases(buyerId: String): Flow<List<MarketplacePurchaseDoc>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            buyerId.isBlank() || firebaseAuth.currentUser?.uid != buyerId
        ) {
            return flowOf(emptyList())
        }
        return firestore.collection("marketplace_purchases")
            .whereEqualTo("buyerId", buyerId)
            .snapshots()
            .map { it.toObjects(MarketplacePurchaseDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeSellerPurchases(sellerId: String): Flow<List<MarketplacePurchaseDoc>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            sellerId.isBlank() || firebaseAuth.currentUser?.uid != sellerId
        ) {
            return flowOf(emptyList())
        }
        return firestore.collection("marketplace_purchases")
            .whereEqualTo("sellerId", sellerId)
            .snapshots()
            .map { it.toObjects(MarketplacePurchaseDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeSellerPayouts(sellerId: String): Flow<List<SellerPayoutDoc>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            sellerId.isBlank() || firebaseAuth.currentUser?.uid != sellerId
        ) {
            return flowOf(emptyList())
        }
        return firestore.collection("seller_payouts")
            .whereEqualTo("sellerId", sellerId)
            .snapshots()
            .map { it.toObjects(SellerPayoutDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeFavorites(userId: String): Flow<Set<String>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            userId.isBlank() || firebaseAuth.currentUser?.uid != userId
        ) {
            return flowOf(emptySet())
        }
        return firestore.collection("marketplace_favorites")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(MarketplaceFavoriteDoc::class.java).map { it.listingId }.toSet()
            }
            .catch { emit(emptySet()) }
    }

    fun observeIsAdmin(uid: String?): Flow<Boolean> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || uid.isNullOrBlank()) return flowOf(false)
        return firestore.collection("users").document(uid)
            .snapshots()
            .map { snap -> snap.exists() && snap.getString("role") == "ADMIN" }
            .catch { emit(false) }
    }

    fun observeAdminReports(): Flow<List<MarketplaceReportDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null) return flowOf(emptyList())
        return firestore.collection("marketplace_reports")
            .snapshots()
            .map { it.toObjects(MarketplaceReportDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeAdminListings(): Flow<List<MarketplaceListingDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null) return flowOf(emptyList())
        return firestore.collection("marketplace_listings")
            .snapshots()
            .map { it.toObjects(MarketplaceListingDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeAuditEvents(): Flow<List<AuditEventDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null) return flowOf(emptyList())
        return firestore.collection("audit_events")
            .snapshots()
            .map { it.toObjects(AuditEventDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeSellerReviews(sellerId: String): Flow<List<SellerReviewDoc>> {
        val firestore = db
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || sellerId.isBlank()) return flowOf(emptyList())
        return firestore.collection("seller_reviews")
            .whereEqualTo("sellerId", sellerId)
            .snapshots()
            .map { it.toObjects(SellerReviewDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeBuyerInquiries(buyerId: String): Flow<List<MarketplaceInquiryDoc>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            buyerId.isBlank() || firebaseAuth.currentUser?.uid != buyerId
        ) {
            return flowOf(emptyList())
        }
        return firestore.collection("marketplace_inquiries")
            .whereEqualTo("buyerId", buyerId)
            .snapshots()
            .map { it.toObjects(MarketplaceInquiryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    fun observeSellerInquiries(sellerId: String): Flow<List<MarketplaceInquiryDoc>> {
        val firestore = db
        val firebaseAuth = auth
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || firestore == null || firebaseAuth == null ||
            sellerId.isBlank() || firebaseAuth.currentUser?.uid != sellerId
        ) {
            return flowOf(emptyList())
        }
        return firestore.collection("marketplace_inquiries")
            .whereEqualTo("sellerId", sellerId)
            .snapshots()
            .map { it.toObjects(MarketplaceInquiryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { emit(emptyList()) }
    }

    suspend fun createOrUpdateListing(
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
    ): Result<String> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            val user = auth?.currentUser
                ?: return Result.failure(IllegalStateException("Google Sign-In is required for Marketplace transactions."))
            require(ownershipAttested) { "You must confirm ownership or distribution rights." }
            require(title.trim().length in 3..120) { "Title must be 3-120 characters." }
            require(description.trim().length in 3..1000) { "Description must be 3-1000 characters." }
            require(isFree || priceCents >= 50) { "Paid listings require minimum price >= 0.50." }

            val secretTrimmed = secretConfigRaw.trim()
            if (existingId == null) {
                require(secretTrimmed.length >= 6) {
                    if (category == MarketplaceCategory.VPS_VDS) {
                        "Enter VPS handoff/provisioning instructions to store encrypted until purchase."
                    } else {
                        "Enter valid connection URI/configuration to store encrypted."
                    }
                }
                if (category != MarketplaceCategory.VPS_VDS) {
                    val parsed = ProfileImportParser.parseContent(secretTrimmed, "Marketplace", emptySet())
                    if (parsed.totalEntries > 0 && parsed.validEntries == 0) {
                        return Result.failure(IllegalArgumentException("Provided profile config could not be validated."))
                    }
                }
            }

            val endpointHash = KeystoreCryptoManager.sha256Hex(
                "${protocol.uppercase()}|${secretTrimmed.ifBlank { existingId ?: "" }}"
            )

            // Duplicate active listing detection when creating new
            if (existingId == null) {
                val dup = firestore.collection("marketplace_listings")
                    .whereEqualTo("moderationStatus", "APPROVED")
                    .whereEqualTo("active", true)
                    .whereEqualTo("endpointHash", endpointHash)
                    .get()
                    .await()
                if (!dup.isEmpty) {
                    return Result.failure(IllegalStateException("An identical profile endpoint is already listed."))
                }
            }

            // Ensure seller profile document exists
            val sellerRef = firestore.collection("seller_profiles").document(uid)
            val sellerSnap = sellerRef.get().await()
            val sellerDisplayName = (user.displayName ?: "GoatXr Seller").take(80)
            if (!sellerSnap.exists()) {
                sellerRef.set(
                    mapOf(
                        "sellerId" to uid,
                        "displayName" to sellerDisplayName,
                        "bio" to "",
                        "ratingSum" to 0L,
                        "ratingCount" to 0L,
                        "completedSales" to 0L,
                        "totalRevenueCents" to 0L,
                        "pendingBalanceCents" to 0L,
                        "availableBalanceCents" to 0L,
                        "stripeConnectStatus" to "NOT_CONNECTED",
                        "paypalMerchantStatus" to "NOT_CONNECTED",
                        "verifiedSeller" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val listingId = existingId ?: UUID.randomUUID().toString().replace("-", "_")
            val listingRef = firestore.collection("marketplace_listings").document(listingId)

            val vps = if (category == MarketplaceCategory.VPS_VDS) (vpsSpecs ?: VpsSpecInput()) else null
            if (existingId == null) {
                val baseCreate = linkedMapOf<String, Any>(
                    "sellerId" to uid,
                    "sellerName" to sellerDisplayName,
                    "sellerRatingAvg" to 0.0,
                    "sellerRatingCount" to 0L,
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(1000),
                    "category" to category.name,
                    "protocol" to protocol.uppercase().take(40),
                    "transportType" to "TCP/UDP",
                    "countryCode" to countryCode.trim().uppercase().ifBlank { "UN" }.take(8),
                    "countryName" to countryName.trim().ifBlank { "Unknown" }.take(80),
                    "city" to city.trim().ifBlank { "Unknown" }.take(80),
                    "priceCents" to if (isFree) 0L else priceCents,
                    "currency" to currency.trim().uppercase().ifBlank { "USD" }.take(3),
                    "isFree" to isFree,
                    "active" to active,
                    "moderationStatus" to "APPROVED",
                    "endpointHash" to endpointHash,
                    "verifiedEndpoint" to false,
                    "salesCount" to 0L,
                    "favoriteCount" to 0L,
                    "reportCount" to 0L,
                    "ownershipAttested" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (vps != null) {
                    baseCreate["cpuCores"] = vps.cpuCores.coerceIn(1, 512)
                    baseCreate["ramGb"] = vps.ramGb.coerceIn(1, 4096)
                    baseCreate["storageGb"] = vps.storageGb.coerceIn(5, 100000)
                    baseCreate["storageType"] = vps.storageType.trim().take(40)
                    baseCreate["networkSpeed"] = vps.networkSpeed.trim().take(40)
                    baseCreate["trafficAllowance"] = vps.trafficAllowance.trim().take(60)
                    baseCreate["datacenterLocation"] = vps.datacenterLocation.trim().take(80)
                    baseCreate["virtualizationType"] = vps.virtualizationType.trim().take(40)
                    baseCreate["availableOs"] = vps.availableOs.trim().take(120)
                    baseCreate["rootAccessIncluded"] = vps.rootAccessIncluded
                    baseCreate["billingPeriod"] = vps.billingPeriod.trim().take(40)
                    baseCreate["supportDetails"] = vps.supportDetails.trim().take(240)
                    baseCreate["termsOfService"] = vps.termsOfService.trim().take(300)
                    baseCreate["availabilityStatus"] = vps.availabilityStatus.trim().take(40)
                }
                listingRef.set(baseCreate).await()
            } else {
                val updates = linkedMapOf<String, Any>(
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(1000),
                    "category" to category.name,
                    "protocol" to protocol.uppercase().take(40),
                    "countryCode" to countryCode.trim().uppercase().ifBlank { "UN" }.take(8),
                    "countryName" to countryName.trim().ifBlank { "Unknown" }.take(80),
                    "city" to city.trim().ifBlank { "Unknown" }.take(80),
                    "priceCents" to if (isFree) 0L else priceCents,
                    "currency" to currency.trim().uppercase().ifBlank { "USD" }.take(3),
                    "isFree" to isFree,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (vps != null) {
                    updates["cpuCores"] = vps.cpuCores.coerceIn(1, 512)
                    updates["ramGb"] = vps.ramGb.coerceIn(1, 4096)
                    updates["storageGb"] = vps.storageGb.coerceIn(5, 100000)
                    updates["storageType"] = vps.storageType.trim().take(40)
                    updates["networkSpeed"] = vps.networkSpeed.trim().take(40)
                    updates["trafficAllowance"] = vps.trafficAllowance.trim().take(60)
                    updates["datacenterLocation"] = vps.datacenterLocation.trim().take(80)
                    updates["virtualizationType"] = vps.virtualizationType.trim().take(40)
                    updates["availableOs"] = vps.availableOs.trim().take(120)
                    updates["rootAccessIncluded"] = vps.rootAccessIncluded
                    updates["billingPeriod"] = vps.billingPeriod.trim().take(40)
                    updates["supportDetails"] = vps.supportDetails.trim().take(240)
                    updates["termsOfService"] = vps.termsOfService.trim().take(300)
                    updates["availabilityStatus"] = vps.availabilityStatus.trim().take(40)
                }
                listingRef.update(updates).await()
            }

            if (secretTrimmed.isNotBlank()) {
                val encPayload = KeystoreCryptoManager.encrypt(secretTrimmed)
                val checksum = KeystoreCryptoManager.sha256Hex(secretTrimmed)
                val secretRef = firestore.collection("encrypted_listing_secrets").document(listingId)
                val secretPayload = mapOf(
                    "listingId" to listingId,
                    "sellerId" to uid,
                    "protocol" to protocol.uppercase().take(40),
                    "encryptedConfigPayload" to encPayload,
                    "checksum" to checksum,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                secretRef.set(secretPayload).await()
            }

            logAuditEvent(uid, if (existingId == null) "LISTING_CREATED" else "LISTING_UPDATED", "marketplace_listings", listingId, title.take(60))
            Result.success(listingId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "marketplace_listings")
            Result.failure(e)
        }
    }

    suspend fun toggleListingActive(listing: MarketplaceListingDoc): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            requireUid()
            firestore.collection("marketplace_listings").document(listing.id)
                .update(mapOf("active" to !listing.active, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteListing(listingId: String): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            firestore.collection("encrypted_listing_secrets").document(listingId).delete().await()
            firestore.collection("marketplace_listings").document(listingId).delete().await()
            logAuditEvent(uid, "LISTING_DELETED", "marketplace_listings", listingId, "Deleted listing")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleFavorite(listingId: String, currentlyFav: Boolean): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            val favId = "${uid}_$listingId".take(128)
            val ref = firestore.collection("marketplace_favorites").document(favId)
            if (currentlyFav) {
                ref.delete().await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "listingId" to listingId,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Initiates a Free ($0) claim or Paid Stripe/PayPal checkout.
     * Paid purchases stay PENDING + LOCKED until verified backend webhook settles PAID + DELIVERED.
     */
    suspend fun initiatePurchase(
        listing: MarketplaceListingDoc,
        provider: PaymentProvider,
        platformFeeBps: Int
    ): Result<PaymentCheckoutResult> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            val purchaseId = "${uid}_${listing.id}"
            val idempotencyKey = UUID.randomUUID().toString()
            val purchaseRef = firestore.collection("marketplace_purchases").document(purchaseId)

            if (listing.isFree || listing.priceCents == 0L) {
                purchaseRef.set(
                    mapOf(
                        "buyerId" to uid,
                        "sellerId" to listing.sellerId,
                        "listingId" to listing.id,
                        "listingTitle" to listing.title,
                        "protocol" to listing.protocol,
                        "countryCode" to listing.countryCode,
                        "amountCents" to 0L,
                        "platformFeeCents" to 0L,
                        "sellerNetCents" to 0L,
                        "currency" to listing.currency,
                        "paymentProvider" to "FREE",
                        "paymentStatus" to "PAID",
                        "deliveryStatus" to "DELIVERED",
                        "idempotencyKey" to idempotencyKey,
                        "reviewed" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                logAuditEvent(uid, "FREE_PROFILE_CLAIMED", "marketplace_purchases", purchaseId, listing.title.take(60))
                return Result.success(PaymentCheckoutResult.RedirectRequired("", purchaseId))
            }

            val feeCents = (listing.priceCents * platformFeeBps) / 10000L
            val netCents = (listing.priceCents - feeCents).coerceAtLeast(0L)
            purchaseRef.set(
                mapOf(
                    "buyerId" to uid,
                    "sellerId" to listing.sellerId,
                    "listingId" to listing.id,
                    "listingTitle" to listing.title,
                    "protocol" to listing.protocol,
                    "countryCode" to listing.countryCode,
                    "amountCents" to listing.priceCents,
                    "platformFeeCents" to feeCents,
                    "sellerNetCents" to netCents,
                    "currency" to listing.currency,
                    "paymentProvider" to provider.name,
                    "paymentStatus" to "PENDING",
                    "deliveryStatus" to "LOCKED",
                    "idempotencyKey" to idempotencyKey,
                    "reviewed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            val checkoutRes = paymentClient.createCheckoutSession(
                provider = provider.name,
                listingId = listing.id,
                purchaseId = purchaseId,
                idempotencyKey = idempotencyKey
            )
            Result.success(checkoutRes)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches encrypted profile secret for a DELIVERED purchase and imports into GoatXr Room library.
     */
    suspend fun deliverPurchasedProfileToLocal(purchase: MarketplacePurchaseDoc): Result<Int> {
        return try {
            val firestore = requireFirestore()
            requireUid()
            if (purchase.paymentStatus != "PAID" || purchase.deliveryStatus != "DELIVERED") {
                return Result.failure(IllegalStateException("Payment must be verified before delivery."))
            }
            val secretSnap = firestore.collection("encrypted_listing_secrets").document(purchase.listingId).get().await()
            if (!secretSnap.exists()) {
                return Result.failure(IllegalStateException("Encrypted profile payload not found."))
            }
            val secretDoc = secretSnap.toObject(EncryptedListingSecretDoc::class.java)
                ?: return Result.failure(IllegalStateException("Unable to read encrypted payload."))
            val plaintext = KeystoreCryptoManager.decrypt(secretDoc.encryptedConfigPayload)
            require(plaintext.isNotBlank()) { "Decryption failed or key mismatch." }

            if (purchase.protocol.uppercase() in setOf("VPS", "VDS", "SSH", "RDP")) {
                val sshRegex = Regex("""^(?:ssh|rdp)://(?:([^:@/\s]+)(?::([^@/\s]+))?@)?([a-zA-Z0-9._-]+)(?::(\d{1,5}))?""", RegexOption.IGNORE_CASE)
                val firstLine = plaintext.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
                val match = sshRegex.find(firstLine)
                val hostFromLine = match?.groupValues?.getOrNull(3)?.takeIf { it.isNotBlank() }
                    ?: Regex("""\b([a-zA-Z0-9.-]+\.[a-zA-Z]{2,}|\d{1,3}(?:\.\d{1,3}){3})\b""").find(plaintext)?.groupValues?.getOrNull(1)
                    ?: "pending-handoff.local"
                val port = match?.groupValues?.getOrNull(4)?.toIntOrNull()?.takeIf { it in 1..65535 }
                    ?: if (purchase.protocol.equals("RDP", ignoreCase = true)) 3389 else 22
                val username = match?.groupValues?.getOrNull(1).orEmpty().ifBlank { "ubuntu" }
                val rawPass = match?.groupValues?.getOrNull(2).orEmpty()
                val mappedProto = if (purchase.protocol.equals("RDP", ignoreCase = true)) "RDP" else "SSH"

                localDb.serverProfileDao().upsert(
                    com.example.data.local.ServerProfileEntity(
                        name = purchase.listingTitle.ifBlank { "VPS Server" },
                        protocol = mappedProto,
                        host = hostFromLine,
                        port = port,
                        username = username,
                        encryptedPassword = if (rawPass.isNotBlank()) KeystoreCryptoManager.encrypt(rawPass) else "",
                        notes = "Marketplace ${purchase.protocol} handoff:\n${plaintext.take(1500)}"
                    )
                )
                return Result.success(1)
            }

            val parsed = ProfileImportParser.parseContent(plaintext, "Marketplace: ${purchase.listingTitle}", emptySet())
            var imported = 0
            parsed.candidates.filter { it.isValid }.forEach { c ->
                when (c.protocol) {
                    ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP, ProtocolType.HTTPS -> {
                        localDb.proxyProfileDao().upsert(
                            ProxyProfileEntity(
                                name = c.name.ifBlank { purchase.listingTitle },
                                protocol = c.protocol.name,
                                host = c.host,
                                port = c.port,
                                username = c.username,
                                encryptedPassword = KeystoreCryptoManager.encrypt(c.password),
                                supportsUdp = c.protocol == ProtocolType.SOCKS5,
                                sourceType = "IMPORTED",
                                countryCode = purchase.countryCode,
                                notes = "Purchased from GoatXr Marketplace"
                            )
                        )
                        imported++
                    }
                    ProtocolType.MTPROTO -> {
                        localDb.mtProtoProfileDao().upsert(
                            MTProtoProfileEntity(
                                name = c.name.ifBlank { purchase.listingTitle },
                                server = c.host,
                                port = c.port,
                                encryptedSecret = KeystoreCryptoManager.encrypt(c.secret),
                                countryCode = purchase.countryCode,
                                description = "Purchased from GoatXr Marketplace"
                            )
                        )
                        imported++
                    }
                    ProtocolType.WIREGUARD, ProtocolType.OPENVPN, ProtocolType.SHADOWSOCKS, ProtocolType.V2RAY -> {
                        localDb.vpnProfileDao().upsert(
                            VpnProfileEntity(
                                name = c.name.ifBlank { purchase.listingTitle },
                                protocol = c.protocol.name,
                                host = c.host,
                                port = c.port,
                                encryptedConfigBlob = KeystoreCryptoManager.encrypt(c.rawConfig),
                                sourceType = "IMPORTED",
                                countryCode = purchase.countryCode,
                                notes = "Purchased from GoatXr Marketplace"
                            )
                        )
                        imported++
                    }
                    else -> Unit
                }
            }
            Result.success(imported)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestRefundOrDispute(purchaseId: String, reason: String): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            requireUid()
            firestore.collection("marketplace_purchases").document(purchaseId).update(
                mapOf(
                    "paymentStatus" to "DISPUTED",
                    "refundReason" to reason.trim().take(400),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitSellerReview(
        purchase: MarketplacePurchaseDoc,
        stars: Int,
        comment: String
    ): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            val buyerName = auth?.currentUser?.displayName ?: "Verified Buyer"
            val reviewId = UUID.randomUUID().toString().replace("-", "_")
            firestore.collection("seller_reviews").document(reviewId).set(
                mapOf(
                    "sellerId" to purchase.sellerId,
                    "buyerId" to uid,
                    "buyerName" to buyerName,
                    "listingId" to purchase.listingId,
                    "purchaseId" to purchase.id,
                    "stars" to stars.coerceIn(1, 5).toLong(),
                    "comment" to comment.trim().take(500),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            firestore.collection("marketplace_purchases").document(purchase.id).update(
                mapOf("reviewed" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reportListing(
        listing: MarketplaceListingDoc,
        reason: String,
        details: String
    ): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            val reportId = UUID.randomUUID().toString().replace("-", "_")
            firestore.collection("marketplace_reports").document(reportId).set(
                mapOf(
                    "listingId" to listing.id,
                    "reporterId" to uid,
                    "reason" to reason.trim().take(80),
                    "details" to details.trim().take(500),
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val nextStatus = if (listing.reportCount + 1 >= 5) "PENDING_REVIEW" else listing.moderationStatus
            firestore.collection("marketplace_listings").document(listing.id).update(
                mapOf(
                    "reportCount" to FieldValue.increment(1L),
                    "moderationStatus" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMarketplaceInquiry(
        listing: MarketplaceListingDoc,
        subject: String,
        message: String
    ): Result<String> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            require(listing.sellerId != uid) { "You cannot send an inquiry to your own listing." }
            val cleanSubject = subject.trim()
            val cleanMessage = message.trim()
            require(cleanSubject.length in 2..120) { "Inquiry subject must be 2-120 characters." }
            require(cleanMessage.length in 3..1000) { "Inquiry message must be 3-1000 characters." }

            val inquiryId = UUID.randomUUID().toString().replace("-", "_")
            val buyerName = (auth?.currentUser?.displayName ?: "Verified Buyer").take(80)
            firestore.collection("marketplace_inquiries").document(inquiryId).set(
                mapOf(
                    "listingId" to listing.id,
                    "listingTitle" to listing.title.take(120),
                    "buyerId" to uid,
                    "buyerName" to buyerName,
                    "sellerId" to listing.sellerId,
                    "subject" to cleanSubject,
                    "message" to cleanMessage,
                    "replyMessage" to "",
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(uid, "INQUIRY_SENT", "marketplace_inquiries", inquiryId, cleanSubject.take(60))
            Result.success(inquiryId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "marketplace_inquiries")
            Result.failure(e)
        }
    }

    suspend fun replyMarketplaceInquiry(
        inquiry: MarketplaceInquiryDoc,
        replyText: String,
        closeInquiry: Boolean = false
    ): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            require(uid == inquiry.sellerId) { "Only the seller can reply to this inquiry." }
            val cleanReply = replyText.trim()
            require(cleanReply.length in 1..1000) { "Reply must be 1-1000 characters." }
            val nextStatus = if (closeInquiry) "CLOSED" else "REPLIED"
            firestore.collection("marketplace_inquiries").document(inquiry.id).update(
                mapOf(
                    "replyMessage" to cleanReply,
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "marketplace_inquiries/${inquiry.id}")
            Result.failure(e)
        }
    }

    // --- Admin Role Actions (Protected by Firestore isAdmin() rules) ---
    suspend fun adminSaveGeoPolicy(
        blockedAccess: List<String>,
        blockedExit: List<String>,
        platformFeeBps: Long
    ): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            firestore.collection("geo_access_policy").document("default").set(
                mapOf(
                    "blockedAccessCountries" to blockedAccess.map { it.trim().uppercase() }.filter { it.length == 2 }.distinct(),
                    "blockedExitCountries" to blockedExit.map { it.trim().uppercase() }.filter { it.length == 2 }.distinct(),
                    "platformFeeBps" to platformFeeBps.coerceIn(0L, 5000L),
                    "stripeConfigured" to paymentClient.isBackendConfigured(),
                    "paypalConfigured" to paymentClient.isBackendConfigured(),
                    "supportedLanguages" to listOf("tr", "en", "de", "fr", "es", "pt", "ru", "ar", "hi", "id", "zh-CN"),
                    "updatedBy" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(uid, "GEO_POLICY_UPDATED", "geo_access_policy", "default", "Access: $blockedAccess | Exit: $blockedExit")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminModerateListing(listingId: String, status: String, active: Boolean): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            firestore.collection("marketplace_listings").document(listingId).update(
                mapOf(
                    "moderationStatus" to status,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            logAuditEvent(uid, "LISTING_MODERATED", "marketplace_listings", listingId, "Status=$status Active=$active")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminResolveReport(reportId: String, nextStatus: String): Result<Unit> {
        return try {
            val firestore = requireFirestore()
            val uid = requireUid()
            firestore.collection("marketplace_reports").document(reportId).update(
                mapOf("status" to nextStatus, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            logAuditEvent(uid, "REPORT_MODERATED", "marketplace_reports", reportId, nextStatus)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestSellerStripeOnboarding(): PaymentCheckoutResult = paymentClient.requestStripeOnboardingUrl()

    private suspend fun logAuditEvent(actorId: String, action: String, targetCol: String, targetId: String, summary: String) {
        val firestore = db ?: return
        val id = UUID.randomUUID().toString().replace("-", "_")
        runCatching {
            firestore.collection("audit_events").document(id).set(
                mapOf(
                    "actorId" to actorId,
                    "action" to action,
                    "targetCollection" to targetCol,
                    "targetId" to targetId,
                    "summary" to summary.take(160),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }
}
