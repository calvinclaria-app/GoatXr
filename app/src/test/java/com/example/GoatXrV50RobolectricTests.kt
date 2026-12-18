package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.DatabaseProfileEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.IpRoutingPreference
import com.example.data.local.PreferencesRepository
import com.example.data.local.ServerProfileEntity
import com.example.data.local.WebHostingDeploymentEntity
import com.example.data.remote.HostKeyVerificationResult
import com.example.data.remote.SshHostKeyVerifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoatXrV50RobolectricTests {

    private lateinit var context: Context
    private lateinit var db: GoatXrDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GoatXrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `room v4 DAOs persist server profiles ssh TOFU keys database profiles and web hosting logs`() = runBlocking {
        val server = ServerProfileEntity(
            id = "srv_1",
            name = "Frankfurt KVM",
            protocol = "SSH",
            host = "198.51.100.20",
            port = 22,
            username = "deploy",
            strictTlsVerify = true
        )
        db.serverProfileDao().upsert(server)
        val loadedServers = db.serverProfileDao().observeAll().first()
        assertEquals(1, loadedServers.size)
        assertEquals("Frankfurt KVM", loadedServers.first().name)

        // TOFU SSH host key lifecycle: Unknown -> Trusted -> MismatchBlocked
        val dao = db.sshHostFingerprintDao()
        val keyV1 = "ecdsa-sha2-nistp256-public-key-bytes".toByteArray()
        val firstEval = SshHostKeyVerifier.evaluateHostKey(dao, "198.51.100.20", 22, "ecdsa-sha2-nistp256", keyV1)
        assertTrue(firstEval is HostKeyVerificationResult.UnknownHost)

        val unknown = firstEval as HostKeyVerificationResult.UnknownHost
        SshHostKeyVerifier.recordTrustedHostKey(dao, "198.51.100.20", 22, unknown.algorithm, unknown.sha256Fingerprint)

        val trustedEval = SshHostKeyVerifier.evaluateHostKey(dao, "198.51.100.20", 22, "ecdsa-sha2-nistp256", keyV1)
        assertTrue(trustedEval is HostKeyVerificationResult.TrustedMatch)

        val rotatedKey = "attacker-mitm-key-bytes".toByteArray()
        val mismatchEval = SshHostKeyVerifier.evaluateHostKey(dao, "198.51.100.20", 22, "ecdsa-sha2-nistp256", rotatedKey)
        assertTrue(mismatchEval is HostKeyVerificationResult.MismatchBlocked)

        // Database & Web Hosting DAOs
        db.databaseProfileDao().upsert(
            DatabaseProfileEntity(
                id = "db_1",
                name = "Prod MariaDB",
                engine = "MARIADB",
                host = "127.0.0.1",
                port = 3306,
                databaseName = "app_prod",
                username = "readonly_user",
                readOnlyDefault = true
            )
        )
        assertEquals(1, db.databaseProfileDao().observeAll().first().size)

        db.webHostingDeploymentDao().insert(
            WebHostingDeploymentEntity(
                sshProfileId = "srv_1",
                serverLabel = "Frankfurt KVM",
                domain = "portal.example.com",
                documentRoot = "/var/www/portal",
                lastAction = "VHOST_CREATE",
                status = "SUCCESS"
            )
        )
        assertEquals("portal.example.com", db.webHostingDeploymentDao().observeRecent().first().first().domain)
    }

    @Test
    fun `preferences repository persists Connection Lab transport and circumvention controls`() = runBlocking {
        val repo = PreferencesRepository(context)
        repo.setConnectTimeoutMs(9000)
        repo.setReadTimeoutMs(11000)
        repo.setRetryCount(4)
        repo.setMtuPreset(1360)
        repo.setIpRoutingPreference(IpRoutingPreference.IPV6_PREFERRED)
        repo.setAutoReconnect(false)
        repo.setDnsFallbackChainEnabled(false)

        val snap = repo.preferencesFlow.first()
        assertEquals(9000, snap.connectTimeoutMs)
        assertEquals(11000, snap.readTimeoutMs)
        assertEquals(4, snap.retryCount)
        assertEquals(1360, snap.mtuPreset)
        assertEquals(IpRoutingPreference.IPV6_PREFERRED, snap.ipRoutingPreference)
        assertFalse(snap.autoReconnect)
        assertFalse(snap.dnsFallbackChainEnabled)
    }
}
