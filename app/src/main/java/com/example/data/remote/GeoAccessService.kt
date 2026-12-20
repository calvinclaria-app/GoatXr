package com.example.data.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.BuildConfig
import com.example.util.FirebaseAvailability
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class GeoPolicyConfig(
    val blockedAccessCountries: List<String> = DEFAULT_BLOCKED_ACCESS,
    val blockedExitCountries: List<String> = DEFAULT_BLOCKED_EXIT,
    val platformFeeBps: Int = 1000,
    val stripeConfigured: Boolean = false,
    val paypalConfigured: Boolean = false,
    val policySource: String = "Central Default Policy"
) {
    fun toAuditSummary(): String {
        return "source=$policySource, blockedAccess=${blockedAccessCountries.joinToString(",")}, " +
            "blockedExit=${blockedExitCountries.joinToString(",")}"
    }

    companion object {
        val DEFAULT_BLOCKED_ACCESS = listOf("DE", "FR", "BE", "PL", "RU")
        val DEFAULT_BLOCKED_EXIT = listOf("DE")
    }
}

sealed interface GeoPolicyDecision {
    data object Checking : GeoPolicyDecision
    data class Allowed(
        val detectedCountryCode: String,
        val detectedCountryName: String,
        val publicIp: String,
        val localeCountrySignal: String,
        val localeMismatchWarning: Boolean,
        val policy: GeoPolicyConfig
    ) : GeoPolicyDecision

    data class Blocked(
        val detectedCountryCode: String,
        val detectedCountryName: String,
        val publicIp: String,
        val policy: GeoPolicyConfig
    ) : GeoPolicyDecision

    data class VerificationError(
        val reason: String,
        val policy: GeoPolicyConfig
    ) : GeoPolicyDecision
}

/**
 * Verifies user access region using physical non-VPN network routing when available,
 * backend-managed policy lists (blocked_access_countries & blocked_exit_countries),
 * and secondary device locale signals strictly for risk discrepancy (never blocking on locale alone).
 */
class GeoAccessService(private val context: Context) {
    private val db: FirebaseFirestore? by lazy { FirebaseAvailability.safeFirestore(context) }

    suspend fun fetchPolicyFromBackend(): GeoPolicyConfig = withContext(Dispatchers.IO) {
        // 1. Optional dedicated Node/Cloud backend endpoint if configured
        val rawBackend = BuildConfig.GOATXR_BACKEND_URL.trim().trimEnd('/')
        val backendUrl = if (rawBackend.startsWith("https://", true) || rawBackend.startsWith("http://", true)) rawBackend else ""
        if (backendUrl.isNotBlank()) {
            val res = runCatching {
                val client = OkHttpClient.Builder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url("$backendUrl/v1/geo/policy").build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    GeoPolicyConfig(
                        blockedAccessCountries = json.optJSONArray("blocked_access_countries")?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it).uppercase() }.filter { it.length == 2 }
                        } ?: GeoPolicyConfig.DEFAULT_BLOCKED_ACCESS,
                        blockedExitCountries = json.optJSONArray("blocked_exit_countries")?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it).uppercase() }.filter { it.length == 2 }
                        }?.ifEmpty { GeoPolicyConfig.DEFAULT_BLOCKED_EXIT } ?: GeoPolicyConfig.DEFAULT_BLOCKED_EXIT,
                        platformFeeBps = json.optInt("platformFeeBps", 1000),
                        stripeConfigured = json.optBoolean("stripeConfigured", false),
                        paypalConfigured = json.optBoolean("paypalConfigured", false),
                        policySource = "GoatXr Backend API"
                    )
                }
            }.getOrNull()
            if (res != null) return@withContext res
        }

        // 2. Firestore geo_access_policy/default document (only when cloud sync is active)
        val doc = db?.let { firestore ->
            runCatching {
                firestore.collection("geo_access_policy").document("default").get().await()
            }.getOrNull()
        }

        if (doc != null && doc.exists()) {
            @Suppress("UNCHECKED_CAST")
            val blockedAccess = (doc.get("blockedAccessCountries") as? List<String>)
                ?.map { it.trim().uppercase() }
                ?.filter { it.length == 2 }
                ?: GeoPolicyConfig.DEFAULT_BLOCKED_ACCESS
            @Suppress("UNCHECKED_CAST")
            val blockedExit = (doc.get("blockedExitCountries") as? List<String>)
                ?.map { it.trim().uppercase() }
                ?.filter { it.length == 2 }
                ?.ifEmpty { GeoPolicyConfig.DEFAULT_BLOCKED_EXIT }
                ?: GeoPolicyConfig.DEFAULT_BLOCKED_EXIT
            return@withContext GeoPolicyConfig(
                blockedAccessCountries = blockedAccess,
                blockedExitCountries = blockedExit,
                platformFeeBps = (doc.getLong("platformFeeBps") ?: 1000L).toInt(),
                stripeConfigured = doc.getBoolean("stripeConfigured") ?: false,
                paypalConfigured = doc.getBoolean("paypalConfigured") ?: false,
                policySource = "Firestore Backend Policy"
            )
        }

        GeoPolicyConfig()
    }

    suspend fun verifyAccessPolicy(): GeoPolicyDecision = withContext(Dispatchers.IO) {
        val policy = fetchPolicyFromBackend()
        val secondaryLocale = Locale.getDefault()
        val secondaryCountry = secondaryLocale.country.uppercase()

        // Prefer dedicated non-VPN physical network so an active tunnel cannot mask user IP region
        val physicalNetwork = findPhysicalNonVpnNetwork(context)
        val clientBuilder = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
        if (physicalNetwork != null) {
            clientBuilder.socketFactory(physicalNetwork.socketFactory)
        }
        val client = clientBuilder.build()

        // Authoritative backend geo verification endpoint when configured
        val rawBackend = BuildConfig.GOATXR_BACKEND_URL.trim().trimEnd('/')
        val backendUrl = if (rawBackend.startsWith("https://", true) || rawBackend.startsWith("http://", true)) rawBackend else ""
        if (backendUrl.isNotBlank()) {
            val serverDecision = runCatching {
                val payload = JSONObject().apply {
                    put("deviceLocaleCountry", secondaryCountry)
                    put("deviceLanguage", secondaryLocale.language)
                }.toString()
                val req = Request.Builder()
                    .url("$backendUrl/v1/geo/verify")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val code = json.optString("countryCode").uppercase()
                    val name = json.optString("countryName", code)
                    val ip = json.optString("ip", "")
                    val blocked = json.optBoolean("blocked", code in policy.blockedAccessCountries)
                    evaluateDecision(code, name, ip, secondaryCountry, blocked, policy)
                }
            }.getOrNull()
            if (serverDecision != null) return@withContext serverDecision
        }

        // Public IP Geolocation via physical non-VPN network (ipapi.co -> ipwho.is fallback)
        val ipInfo = queryPublicCountryOverNetwork(client)
        if (ipInfo == null) {
            // Never silently allow or falsely block as banned when geolocation fails
            return@withContext GeoPolicyDecision.VerificationError(
                reason = "IP geolocation service unavailable over physical network.",
                policy = policy
            )
        }

        val isBlocked = ipInfo.countryCode in policy.blockedAccessCountries
        evaluateDecision(
            code = ipInfo.countryCode,
            name = ipInfo.countryName,
            ip = ipInfo.ip,
            secondaryCountry = secondaryCountry,
            blocked = isBlocked,
            policy = policy
        )
    }

    suspend fun submitRegionalAppeal(
        detectedCountryCode: String,
        detectedIp: String,
        reasonNote: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            return@withContext Result.failure(
                IllegalStateException("Cloud regional appeals are unavailable in Guest Mode.")
            )
        }
        return@withContext try {
            val firestore = db
                ?: return@withContext Result.failure(IllegalStateException("Cloud database unavailable."))
            val uid = FirebaseAvailability.safeAuth(context)?.currentUser?.uid
                ?: return@withContext Result.failure(IllegalStateException("Google Sign-In required to submit cloud appeal."))
            val appealId = UUID.randomUUID().toString().replace("-", "_")
            val payload = mapOf(
                "userId" to uid,
                "detectedCountryCode" to detectedCountryCode.take(8),
                "note" to reasonNote.trim().take(500),
                "status" to "OPEN",
                "ipHash" to com.example.security.KeystoreCryptoManager.sha256Hex(detectedIp).take(24),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            firestore.collection("geo_appeals").document(appealId).set(payload).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun evaluateDecision(
        code: String,
        name: String,
        ip: String,
        secondaryCountry: String,
        blocked: Boolean,
        policy: GeoPolicyConfig
    ): GeoPolicyDecision {
        return if (blocked) {
            GeoPolicyDecision.Blocked(
                detectedCountryCode = code,
                detectedCountryName = name,
                publicIp = ip,
                policy = policy
            )
        } else {
            val mismatch = secondaryCountry.length == 2 &&
                secondaryCountry != code &&
                secondaryCountry in policy.blockedAccessCountries
            GeoPolicyDecision.Allowed(
                detectedCountryCode = code,
                detectedCountryName = name,
                publicIp = ip,
                localeCountrySignal = secondaryCountry,
                localeMismatchWarning = mismatch,
                policy = policy
            )
        }
    }

    private fun queryPublicCountryOverNetwork(client: OkHttpClient): PublicIpInfo? {
        val primary = runCatching {
            val req = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("User-Agent", "GoatXr/1.3")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val code = json.optString("country_code").trim().uppercase()
                val ip = json.optString("ip").trim()
                if (code.length == 2 && ip.isNotBlank()) {
                    PublicIpInfo(
                        ip = ip,
                        countryCode = code,
                        countryName = json.optString("country_name", code),
                        city = json.optString("city", "")
                    )
                } else null
            }
        }.getOrNull()
        if (primary != null) return primary

        return runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("User-Agent", "GoatXr/1.3")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!json.optBoolean("success", true)) return@use null
                val code = json.optString("country_code").trim().uppercase()
                val ip = json.optString("ip").trim()
                if (code.length == 2 && ip.isNotBlank()) {
                    PublicIpInfo(
                        ip = ip,
                        countryCode = code,
                        countryName = json.optString("country", code),
                        city = json.optString("city", "")
                    )
                } else null
            }
        }.getOrNull()
    }

    companion object {
        fun isValidIso2Country(countryCode: String?): Boolean {
            val norm = countryCode?.trim()?.uppercase() ?: return false
            return norm.length == 2 && norm.all { it in 'A'..'Z' } && norm != "UN" && norm != "XX"
        }

        fun isCountryBlocked(countryCode: String?, blockedList: List<String>): Boolean {
            if (!isValidIso2Country(countryCode)) return false
            val norm = countryCode!!.trim().uppercase()
            return blockedList.any { it.equals(norm, ignoreCase = true) }
        }

        /**
         * Pure auditable region evaluation: network-verified country code determines restriction.
         * Device locale/timezone signals are strictly secondary discrepancy indicators and NEVER
         * produce a confirmed Blocked decision on their own.
         */
        fun evaluateAccessDecision(
            networkCountryCode: String?,
            networkCountryName: String?,
            publicIp: String,
            secondaryLocaleCountry: String,
            policy: GeoPolicyConfig = GeoPolicyConfig()
        ): GeoPolicyDecision {
            if (!isValidIso2Country(networkCountryCode)) {
                return GeoPolicyDecision.VerificationError(
                    reason = "Verified network country unavailable (device locale/timezone alone cannot confirm restriction).",
                    policy = policy
                )
            }
            val iso = networkCountryCode!!.trim().uppercase()
            val name = networkCountryName?.trim()?.ifBlank { iso } ?: iso
            return if (isCountryBlocked(iso, policy.blockedAccessCountries)) {
                GeoPolicyDecision.Blocked(
                    detectedCountryCode = iso,
                    detectedCountryName = name,
                    publicIp = publicIp,
                    policy = policy
                )
            } else {
                val sec = secondaryLocaleCountry.trim().uppercase()
                val mismatch = isValidIso2Country(sec) &&
                    sec != iso &&
                    isCountryBlocked(sec, policy.blockedAccessCountries)
                GeoPolicyDecision.Allowed(
                    detectedCountryCode = iso,
                    detectedCountryName = name,
                    publicIp = publicIp,
                    localeCountrySignal = sec,
                    localeMismatchWarning = mismatch,
                    policy = policy
                )
            }
        }

        @Suppress("DEPRECATION")
        fun findPhysicalNonVpnNetwork(context: Context): Network? {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
            return cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }
        }
    }
}
