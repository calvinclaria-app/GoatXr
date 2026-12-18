package com.example.data.repository

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.data.local.BackupMetadataEntity
import com.example.data.local.DnsConfigurationEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.MTProtoProfileEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.FirestoreEncryptedBackup
import com.example.data.model.OperationType
import com.example.data.model.handleFirestoreError
import com.example.data.remote.ProxyApiScraperService
import com.example.security.KeystoreCryptoManager
import com.example.util.FirebaseAvailability
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class BackupRepository(
    private val context: Context,
    private val database: GoatXrDatabase,
    private val prefsRepo: PreferencesRepository,
    private val db: FirebaseFirestore? = FirebaseAvailability.safeFirestore(context),
    private val auth: FirebaseAuth? = FirebaseAvailability.safeAuth(context)
) {
    /**
     * Builds an AES-256-GCM encrypted backup envelope containing all local profiles, MTProto, and DNS configs.
     * Sensitive passwords & secrets are never left in plaintext inside backup uploads.
     */
    suspend fun buildEncryptedBackupEnvelope(): Pair<String, Int> {
        val proxies = database.proxyProfileDao().getAllOnce().filter { it.sourceType != "FREE_PROXY_API" }
        val vpns = database.vpnProfileDao().getAllOnce()
        val mtprotos = database.mtProtoProfileDao().getAllOnce()
        val dnsList = database.dnsConfigurationDao().getAllOnce().filter { !it.isPreset }

        val root = JSONObject().apply {
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("proxies", JSONArray().apply {
                proxies.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("protocol", p.protocol)
                        put("host", p.host)
                        put("port", p.port)
                        put("username", p.username)
                        put("password", KeystoreCryptoManager.decrypt(p.encryptedPassword))
                        put("sock4UserId", p.sock4UserId)
                        put("authMethod", p.authMethod)
                        put("customDns", p.customDns)
                        put("notes", p.notes)
                        put("sourceType", p.sourceType)
                        put("countryCode", p.countryCode)
                        put("countryName", p.countryName)
                        put("city", p.city)
                        put("favorite", p.favorite)
                    })
                }
            })
            put("vpns", JSONArray().apply {
                vpns.forEach { v ->
                    put(JSONObject().apply {
                        put("id", v.id)
                        put("name", v.name)
                        put("protocol", v.protocol)
                        put("host", v.host)
                        put("port", v.port)
                        put("transport", v.transport)
                        put("configBlob", KeystoreCryptoManager.decrypt(v.encryptedConfigBlob))
                        put("countryCode", v.countryCode)
                        put("countryName", v.countryName)
                        put("city", v.city)
                        put("favorite", v.favorite)
                    })
                }
            })
            put("mtprotos", JSONArray().apply {
                mtprotos.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("server", m.server)
                        put("port", m.port)
                        put("secret", KeystoreCryptoManager.decrypt(m.encryptedSecret))
                        put("countryCode", m.countryCode)
                        put("countryName", m.countryName)
                        put("city", m.city)
                        put("description", m.description)
                        put("favorite", m.favorite)
                    })
                }
            })
            put("customDns", JSONArray().apply {
                dnsList.forEach { d ->
                    put(JSONObject().apply {
                        put("id", d.id)
                        put("name", d.name)
                        put("primaryDns", d.primaryDns)
                        put("secondaryDns", d.secondaryDns)
                        put("dnsMode", d.dnsMode)
                        put("dohUrl", d.dohUrl)
                    })
                }
            })
        }

        val plaintext = root.toString()
        val encrypted = KeystoreCryptoManager.encrypt(plaintext)
        val envelope = JSONObject().apply {
            put("format", "GOATXR_AES_GCM_V1")
            put("checksum", KeystoreCryptoManager.sha256Hex(plaintext))
            put("payload", encrypted)
        }.toString()
        val totalCount = proxies.size + vpns.size + mtprotos.size + dnsList.size
        return envelope to totalCount
    }

    suspend fun restoreFromEncryptedEnvelope(envelopeText: String): Result<Int> {
        return try {
            val env = JSONObject(envelopeText)
            require(env.optString("format") == "GOATXR_AES_GCM_V1") { "Unsupported backup file format." }
            val encrypted = env.optString("payload")
            val plaintext = KeystoreCryptoManager.decrypt(encrypted)
            require(plaintext.isNotBlank()) { "Unable to decrypt backup with this device's Keystore." }
            val expectedChecksum = env.optString("checksum")
            if (expectedChecksum.isNotBlank()) {
                require(KeystoreCryptoManager.sha256Hex(plaintext) == expectedChecksum) {
                    "Backup checksum verification failed."
                }
            }

            val root = JSONObject(plaintext)
            var restoredCount = 0

            val proxies = root.optJSONArray("proxies") ?: JSONArray()
            for (i in 0 until proxies.length()) {
                val p = proxies.optJSONObject(i) ?: continue
                database.proxyProfileDao().upsert(
                    ProxyProfileEntity(
                        id = p.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = p.optString("name"),
                        protocol = p.optString("protocol"),
                        host = p.optString("host"),
                        port = p.optInt("port"),
                        username = p.optString("username"),
                        encryptedPassword = KeystoreCryptoManager.encrypt(p.optString("password")),
                        sock4UserId = p.optString("sock4UserId"),
                        authMethod = p.optString("authMethod", "NONE"),
                        customDns = p.optString("customDns"),
                        notes = p.optString("notes"),
                        sourceType = p.optString("sourceType", "USER_OWNED"),
                        countryCode = p.optString("countryCode", "UN"),
                        countryName = p.optString("countryName", "Unknown"),
                        city = p.optString("city", "Unknown"),
                        favorite = p.optBoolean("favorite", false)
                    )
                )
                restoredCount++
            }

            val vpns = root.optJSONArray("vpns") ?: JSONArray()
            for (i in 0 until vpns.length()) {
                val v = vpns.optJSONObject(i) ?: continue
                database.vpnProfileDao().upsert(
                    VpnProfileEntity(
                        id = v.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = v.optString("name"),
                        protocol = v.optString("protocol"),
                        host = v.optString("host"),
                        port = v.optInt("port"),
                        transport = v.optString("transport", "UDP"),
                        encryptedConfigBlob = KeystoreCryptoManager.encrypt(v.optString("configBlob")),
                        countryCode = v.optString("countryCode", "UN"),
                        countryName = v.optString("countryName", "Unknown"),
                        city = v.optString("city", "Unknown"),
                        favorite = v.optBoolean("favorite", false)
                    )
                )
                restoredCount++
            }

            val mtprotos = root.optJSONArray("mtprotos") ?: JSONArray()
            for (i in 0 until mtprotos.length()) {
                val m = mtprotos.optJSONObject(i) ?: continue
                database.mtProtoProfileDao().upsert(
                    MTProtoProfileEntity(
                        id = m.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = m.optString("name"),
                        server = m.optString("server"),
                        port = m.optInt("port"),
                        encryptedSecret = KeystoreCryptoManager.encrypt(m.optString("secret")),
                        countryCode = m.optString("countryCode", "UN"),
                        countryName = m.optString("countryName", "Unknown"),
                        city = m.optString("city", "Unknown"),
                        description = m.optString("description"),
                        favorite = m.optBoolean("favorite", false)
                    )
                )
                restoredCount++
            }

            val customDns = root.optJSONArray("customDns") ?: JSONArray()
            for (i in 0 until customDns.length()) {
                val d = customDns.optJSONObject(i) ?: continue
                database.dnsConfigurationDao().upsert(
                    DnsConfigurationEntity(
                        id = d.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = d.optString("name"),
                        primaryDns = d.optString("primaryDns"),
                        secondaryDns = d.optString("secondaryDns"),
                        dnsMode = d.optString("dnsMode", "STANDARD_DNS"),
                        dohUrl = d.optString("dohUrl"),
                        isPreset = false
                    )
                )
                restoredCount++
            }

            Result.success(restoredCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadEncryptedCloudBackup(): Result<Int> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || auth == null || db == null) {
            return Result.failure(
                IllegalStateException("Cloud backup is disabled in Guest Mode. Use local encrypted .gxbackup export instead.")
            )
        }
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google for encrypted Cloud Sync backup."))
        val docPath = "users/$uid/backups/latest_backup"
        return try {
            val (envelope, count) = buildEncryptedBackupEnvelope()
            val payload = mapOf(
                "userId" to uid,
                "encryptedPayload" to envelope,
                "profileCount" to count.toLong(),
                "checksum" to KeystoreCryptoManager.sha256Hex(envelope),
                "appVersion" to "1.0",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val ref = db.document(docPath)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "encryptedPayload" to envelope,
                        "profileCount" to count.toLong(),
                        "checksum" to KeystoreCryptoManager.sha256Hex(envelope),
                        "appVersion" to "1.0",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(payload).await()
            }
            val now = System.currentTimeMillis()
            prefsRepo.setLastBackupTimestamp(now)
            database.backupMetadataDao().insert(
                BackupMetadataEntity(
                    destinationType = "FIRESTORE_ENCRYPTED",
                    label = "Encrypted Cloud Sync ($count items)",
                    profileCount = count,
                    encrypted = true,
                    createdAt = now
                )
            )
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun restoreFromEncryptedCloudBackup(): Result<Int> {
        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED || auth == null || db == null) {
            return Result.failure(
                IllegalStateException("Cloud restore is disabled in Guest Mode. Use local encrypted .gxbackup import instead.")
            )
        }
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Sign in with Google to restore cloud backup."))
        val docPath = "users/$uid/backups/latest_backup"
        return try {
            val snap = db.document(docPath).get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("No encrypted cloud backup found for this account."))
            }
            val backup = snap.toObject(
                FirestoreEncryptedBackup::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: return Result.failure(IllegalStateException("Unable to read cloud backup."))
            restoreFromEncryptedEnvelope(backup.encryptedPayload)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    fun schedulePeriodicSync(enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<BackupSyncWorker>(6, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    companion object {
        private const val WORK_NAME = "goatxr_periodic_sync"
    }
}

class BackupSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val db = GoatXrDatabase.getInstance(applicationContext)
        val prefs = PreferencesRepository(applicationContext)
        val scraper = ProxyApiScraperService()

        // Refresh enabled API sources in background
        val enabledSources = db.apiSourceDao().getEnabledOnce()
        for (source in enabledSources) {
            val res = scraper.fetchFromSource(source)
            if (res.error == null && res.proxies.isNotEmpty()) {
                db.proxyProfileDao().upsertAll(res.proxies)
            }
            db.apiSourceDao().upsert(
                source.copy(
                    lastFetchedAt = System.currentTimeMillis(),
                    lastStatusMessage = res.statusMessage,
                    lastEntryCount = res.proxies.size
                )
            )
        }

        // Upload encrypted cloud backup only when cloud auth & sync are active
        if (FirebaseAvailability.isCloudAuthAndSyncAvailable(applicationContext) &&
            FirebaseAvailability.safeAuth(applicationContext)?.currentUser != null
        ) {
            BackupRepository(applicationContext, db, prefs).uploadEncryptedCloudBackup()
        }
        return Result.success()
    }
}
