package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MarketplaceCategory(val label: String, val protocols: List<String>) {
    WIREGUARD("WireGuard", listOf("WIREGUARD")),
    OPENVPN("OpenVPN", listOf("OPENVPN")),
    SHADOWSOCKS("Outline / Shadowsocks", listOf("SHADOWSOCKS")),
    V2RAY("V2Ray", listOf("V2RAY")),
    SOCKS("SOCKS4 / SOCKS5", listOf("SOCKS5", "SOCKS4")),
    HTTP_PROXY("HTTP / HTTPS Proxy", listOf("HTTPS", "HTTP")),
    MTPROTO("Telegram MTProto Proxy", listOf("MTPROTO")),
    VPS_VDS("VPS / VDS Server", listOf("VPS", "VDS", "SSH", "RDP")),
    OTHER("Other Supported Profiles", listOf("OTHER"))
}

enum class PaymentProvider(val label: String) {
    FREE("Free"),
    STRIPE("Stripe"),
    PAYPAL("PayPal")
}

enum class OrderPaymentStatus(val code: String) {
    PENDING("PENDING"),
    PAID("PAID"),
    FAILED("FAILED"),
    CANCELED("CANCELED"),
    REFUNDED("REFUNDED"),
    DISPUTED("DISPUTED")
}

enum class OrderDeliveryStatus(val code: String) {
    LOCKED("LOCKED"),
    DELIVERED("DELIVERED"),
    REVOKED("REVOKED")
}

enum class MarketplaceSortOrder {
    NEWEST,
    POPULAR,
    PRICE_LOW
}

data class VpsSpecInput(
    val cpuCores: Int = 2,
    val ramGb: Int = 4,
    val storageGb: Int = 60,
    val storageType: String = "NVMe",
    val networkSpeed: String = "1 Gbps",
    val trafficAllowance: String = "Unlimited / Fair Use",
    val datacenterLocation: String = "",
    val virtualizationType: String = "KVM",
    val availableOs: String = "Ubuntu 24.04 / Debian 12 / Rocky 9",
    val rootAccessIncluded: Boolean = true,
    val billingPeriod: String = "Monthly",
    val supportDetails: String = "",
    val termsOfService: String = "",
    val availabilityStatus: String = "IN_STOCK"
)

@Keep
@IgnoreExtraProperties
data class SellerProfileDoc(
    @DocumentId val id: String = "",
    val sellerId: String = "",
    val displayName: String = "",
    val bio: String = "",
    val ratingSum: Long = 0L,
    val ratingCount: Long = 0L,
    val completedSales: Long = 0L,
    val totalRevenueCents: Long = 0L,
    val pendingBalanceCents: Long = 0L,
    val availableBalanceCents: Long = 0L,
    val stripeConnectStatus: String = "NOT_CONNECTED", // NOT_CONNECTED, PENDING_ONBOARDING, VERIFIED
    val paypalMerchantStatus: String = "NOT_CONNECTED", // NOT_CONNECTED, PENDING_ONBOARDING, VERIFIED
    val stripeAccountId: String? = null,
    val paypalMerchantId: String? = null,
    val verifiedSeller: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MarketplaceListingDoc(
    @DocumentId val id: String = "",
    val sellerId: String = "",
    val sellerName: String = "",
    val sellerRatingAvg: Double = 0.0,
    val sellerRatingCount: Long = 0L,
    val title: String = "",
    val description: String = "",
    val category: String = MarketplaceCategory.SOCKS.name,
    val protocol: String = "SOCKS5",
    val transportType: String = "TCP",
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val city: String = "Unknown",
    val priceCents: Long = 0L,
    val currency: String = "USD",
    val isFree: Boolean = true,
    val active: Boolean = true,
    val moderationStatus: String = "APPROVED", // APPROVED, PENDING_REVIEW, REMOVED
    val endpointHash: String = "",
    val verifiedEndpoint: Boolean = false,
    val latencyMs: Long? = null,
    val lastTestedAtMs: Long? = null,
    val salesCount: Long = 0L,
    val favoriteCount: Long = 0L,
    val reportCount: Long = 0L,
    val ownershipAttested: Boolean = false,
    // V5.0 Optional VPS / VDS Listing Specifications (no secret/password fields ever stored here)
    val cpuCores: Int = 0,
    val ramGb: Int = 0,
    val storageGb: Int = 0,
    val storageType: String = "",
    val networkSpeed: String = "",
    val trafficAllowance: String = "",
    val datacenterLocation: String = "",
    val virtualizationType: String = "",
    val availableOs: String = "",
    val rootAccessIncluded: Boolean = true,
    val billingPeriod: String = "",
    val supportDetails: String = "",
    val termsOfService: String = "",
    val availabilityStatus: String = "IN_STOCK",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MarketplaceInquiryDoc(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val listingTitle: String = "",
    val buyerId: String = "",
    val buyerName: String = "",
    val sellerId: String = "",
    val subject: String = "",
    val message: String = "",
    val replyMessage: String = "",
    val status: String = "OPEN", // OPEN, REPLIED, CLOSED
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedListingSecretDoc(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val sellerId: String = "",
    val protocol: String = "",
    val encryptedConfigPayload: String = "", // AES-256-GCM encrypted or backend KMS sealed envelope
    val checksum: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MarketplacePurchaseDoc(
    @DocumentId val id: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val listingId: String = "",
    val listingTitle: String = "",
    val protocol: String = "",
    val countryCode: String = "UN",
    val amountCents: Long = 0L,
    val platformFeeCents: Long = 0L,
    val sellerNetCents: Long = 0L,
    val currency: String = "USD",
    val paymentProvider: String = "FREE", // FREE, STRIPE, PAYPAL
    val paymentStatus: String = "PENDING", // PENDING, PAID, FAILED, CANCELED, REFUNDED, DISPUTED
    val deliveryStatus: String = "LOCKED", // LOCKED, DELIVERED, REVOKED
    val idempotencyKey: String = "",
    val checkoutSessionId: String? = null,
    val refundReason: String? = null,
    val reviewed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PaymentTransactionDoc(
    @DocumentId val id: String = "",
    val purchaseId: String = "",
    val buyerId: String = "",
    val sellerId: String = "",
    val provider: String = "", // STRIPE, PAYPAL
    val providerEventId: String = "",
    val amountCents: Long = 0L,
    val currency: String = "USD",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SellerPayoutDoc(
    @DocumentId val id: String = "",
    val sellerId: String = "",
    val provider: String = "",
    val amountCents: Long = 0L,
    val currency: String = "USD",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SellerReviewDoc(
    @DocumentId val id: String = "",
    val sellerId: String = "",
    val buyerId: String = "",
    val buyerName: String = "",
    val listingId: String = "",
    val purchaseId: String = "",
    val stars: Long = 5L,
    val comment: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MarketplaceReportDoc(
    @DocumentId val id: String = "",
    val listingId: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val details: String? = null,
    val status: String = "OPEN", // OPEN, REVIEWED, RESOLVED
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MarketplaceFavoriteDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val listingId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GeoAccessPolicyDoc(
    @DocumentId val id: String = "",
    val blockedAccessCountries: List<String> = listOf("DE", "FR", "BE", "PL", "RU"),
    val blockedExitCountries: List<String> = emptyList(),
    val platformFeeBps: Long = 1000L,
    val stripeConfigured: Boolean = false,
    val paypalConfigured: Boolean = false,
    val supportedLanguages: List<String> = listOf("tr", "en", "de", "fr", "es", "pt", "ru", "ar", "hi", "id", "zh-CN"),
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditEventDoc(
    @DocumentId val id: String = "",
    val actorId: String = "",
    val action: String = "",
    val targetCollection: String = "",
    val targetId: String = "",
    val summary: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
