package com.example.data.remote

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface PaymentCheckoutResult {
    data class RedirectRequired(val checkoutUrl: String, val sessionId: String) : PaymentCheckoutResult
    data class NotConfigured(val reason: String) : PaymentCheckoutResult
    data class Failed(val error: String) : PaymentCheckoutResult
}

/**
 * Client gateway calling the external GoatXr backend for Stripe & PayPal sessions.
 * Never embeds Stripe/PayPal secret keys in Android and never simulates a paid completion.
 */
class PaymentGatewayClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun resolvedBaseUrl(): String {
        val raw = BuildConfig.GOATXR_BACKEND_URL.trim().trimEnd('/')
        return if (raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
            raw
        } else {
            ""
        }
    }

    fun isBackendConfigured(): Boolean = resolvedBaseUrl().isNotBlank()

    suspend fun createCheckoutSession(
        provider: String, // STRIPE or PAYPAL
        listingId: String,
        purchaseId: String,
        idempotencyKey: String
    ): PaymentCheckoutResult = withContext(Dispatchers.IO) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return@withContext PaymentCheckoutResult.NotConfigured(
                "Paid Marketplace checkout is disabled while Guest Mode is active."
            )
        }
        val baseUrl = resolvedBaseUrl()
        if (baseUrl.isBlank()) {
            return@withContext PaymentCheckoutResult.NotConfigured(
                "GOATXR_BACKEND_URL is not configured yet. Set up /backend with Stripe/PayPal keys and merchant onboarding before accepting live paid orders."
            )
        }
        val idToken = runCatching {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull() ?: return@withContext PaymentCheckoutResult.Failed("Google authentication required.")

        val path = when (provider.uppercase()) {
            "STRIPE" -> "/v1/payments/stripe/checkout"
            "PAYPAL" -> "/v1/payments/paypal/checkout"
            else -> return@withContext PaymentCheckoutResult.Failed("Unsupported payment provider: $provider")
        }

        val payload = JSONObject().apply {
            put("listingId", listingId)
            put("purchaseId", purchaseId)
            put("idempotencyKey", idempotencyKey)
        }.toString()

        try {
            val req = Request.Builder()
                .url("$baseUrl$path")
                .addHeader("Authorization", "Bearer $idToken")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (resp.code == 503) {
                    return@withContext PaymentCheckoutResult.NotConfigured(
                        json?.optString("error")?.ifBlank { null }
                            ?: "$provider merchant credentials are not configured on backend."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext PaymentCheckoutResult.Failed(
                        json?.optString("error")?.ifBlank { null } ?: "Checkout failed (HTTP ${resp.code})"
                    )
                }
                val url = json?.optString("checkoutUrl").orEmpty()
                val sessionId = json?.optString("sessionId") ?: json?.optString("orderId") ?: ""
                if (url.isBlank()) {
                    return@withContext PaymentCheckoutResult.Failed("Backend did not return a checkout URL.")
                }
                PaymentCheckoutResult.RedirectRequired(checkoutUrl = url, sessionId = sessionId)
            }
        } catch (e: Exception) {
            PaymentCheckoutResult.Failed(e.localizedMessage ?: "Network error contacting payment backend.")
        }
    }

    suspend fun requestStripeOnboardingUrl(): PaymentCheckoutResult = withContext(Dispatchers.IO) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return@withContext PaymentCheckoutResult.NotConfigured(
                "Seller payout onboarding is disabled while Guest Mode is active."
            )
        }
        val baseUrl = resolvedBaseUrl()
        if (baseUrl.isBlank()) {
            return@withContext PaymentCheckoutResult.NotConfigured(
                "GOATXR_BACKEND_URL is not configured. Deploy /backend with STRIPE_SECRET_KEY to enable Stripe Connect seller payouts."
            )
        }
        val idToken = runCatching {
            FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
        }.getOrNull() ?: return@withContext PaymentCheckoutResult.Failed("Google Sign-In required.")

        try {
            val req = Request.Builder()
                .url("$baseUrl/v1/sellers/stripe/onboard")
                .addHeader("Authorization", "Bearer $idToken")
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (resp.code == 503) {
                    return@withContext PaymentCheckoutResult.NotConfigured(
                        json?.optString("error") ?: "Stripe Connect not configured on backend."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext PaymentCheckoutResult.Failed(json?.optString("error") ?: "HTTP ${resp.code}")
                }
                val url = json?.optString("onboardingUrl").orEmpty()
                if (url.isBlank()) PaymentCheckoutResult.Failed("Missing onboarding URL")
                else PaymentCheckoutResult.RedirectRequired(url, json?.optString("accountId").orEmpty())
            }
        } catch (e: Exception) {
            PaymentCheckoutResult.Failed(e.localizedMessage ?: "Onboarding request failed")
        }
    }
}
