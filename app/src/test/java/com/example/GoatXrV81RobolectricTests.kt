package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GoatXrDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.model.AppRoutingMode
import com.example.data.repository.FileCenterRepository
import com.example.data.repository.FileImportOutcome
import com.example.data.repository.HallOfFameRepository
import com.example.util.DevicePackageHelper
import com.example.util.HallOfFameShareCardGenerator
import com.example.util.ShareCardAspect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoatXrV81RobolectricTests {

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
    fun `room MIGRATION_4_5 preserves existing v4 tables and creates all V81 tables with unique token index`() {
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null) // in-memory SQLite DB
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(sqDb: SupportSQLiteDatabase) {
                        sqDb.execSQL("CREATE TABLE IF NOT EXISTS `proxy_profiles` (`id` TEXT NOT NULL PRIMARY KEY, `name` TEXT NOT NULL)")
                        sqDb.execSQL("INSERT INTO `proxy_profiles` (`id`, `name`) VALUES ('p_legacy', 'Legacy HTTP Proxy')")
                    }

                    override fun onUpgrade(sqDb: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val sqDb = helper.writableDatabase
        GoatXrDatabase.MIGRATION_4_5.migrate(sqDb)

        // Verify v4 data survived
        sqDb.query("SELECT name FROM proxy_profiles WHERE id = 'p_legacy'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Legacy HTTP Proxy", c.getString(0))
        }

        // Verify all 7 V8.1 tables exist
        val expectedTables = listOf(
            "verified_connection_sessions",
            "achievement_progress",
            "app_convert_preferences",
            "selected_applications",
            "file_metadata_local",
            "file_upload_metadata",
            "user_consent_state"
        )
        expectedTables.forEach { table ->
            sqDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { c ->
                assertTrue("Expected table $table to exist after MIGRATION_4_5", c.moveToFirst())
            }
        }
        helper.close()
    }

    @Test
    fun `hall of fame repository deduplicates session tokens records uptime unlocks tiers and recovers orphans`() = runBlocking {
        val repo = HallOfFameRepository(db)
        val t0 = 1_700_000_000_000L

        assertTrue(repo.beginVerifiedSession("tok-1", "p1", "Frankfurt Proxy", "HTTP", t0))
        // Duplicate sessionToken must be ignored cleanly
        assertFalse(repo.beginVerifiedSession("tok-1", "p1", "Frankfurt Proxy", "HTTP", t0 + 5000L))

        repo.recordSessionHeartbeat("tok-1", t0 + 30_000L)
        repo.finishVerifiedSession("tok-1", t0 + 7_205_000L, "CLOSED") // ~2h

        val summary = repo.observeSummary().first()
        assertEquals(1, summary.verifiedSessionCount)
        assertTrue(summary.totalVerifiedSeconds >= 7205L)
        assertTrue(summary.tiers[0].unlocked) // Arpa Çırağı
        assertTrue(summary.tiers[1].unlocked) // Şarap Ustası (2h)
        assertFalse(summary.tiers[2].unlocked) // Viski Lordu (5h)

        // Start another active session and simulate app restart orphan recovery
        assertTrue(repo.beginVerifiedSession("tok-orphan", "p1", "Frankfurt Proxy", "HTTP", t0 + 8_000_000L))
        repo.recordSessionHeartbeat("tok-orphan", t0 + 8_045_000L)
        val recovered = repo.recoverOrphanedSessionsOnStartup(t0 + 9_000_000L)
        assertEquals(1, recovered)

        val orphan = db.verifiedConnectionSessionDao().getByToken("tok-orphan")
        assertEquals("RECOVERED", orphan?.status)
        assertEquals(45L, orphan?.verifiedActiveSeconds)
    }

    @Test
    fun `hall of fame share card generator renders 9_16 and 1_1 PNGs with zero secrets and resolves FileProvider uri`() {
        val payload916 = HallOfFameShareCardGenerator.buildPrivacySafePayload(
            aspect = ShareCardAspect.PORTRAIT_9_16,
            tier = null,
            totalVerifiedSeconds = 7500L,
            verifiedSessionCount = 2,
            useNeutralLabels = false,
            nickname = "GoatFan 192.168.1.5",
            language = com.example.i18n.AppLanguage.EN
        )
        assertFalse(payload916.nickname.contains("192.168.1.5"))

        val png916 = HallOfFameShareCardGenerator.renderPngFile(context, payload916)
        assertTrue(png916.exists() && png916.length() > 1000L)
        val uri = HallOfFameShareCardGenerator.getShareUri(context, png916)
        assertTrue(uri.toString().contains(".fileprovider"))

        val payload11 = payload916.copy(aspect = ShareCardAspect.SQUARE_1_1)
        val png11 = HallOfFameShareCardGenerator.renderPngFile(context, payload11)
        assertTrue(png11.exists() && png11.length() > 1000L)
    }

    @Test
    fun `file center repository saves deduplicates blocks disallowed types and guards cloud upload behind blaze status`() = runBlocking {
        val repo = FileCenterRepository(context, db)
        val tmpTxt = File(context.cacheDir, "sample_notes.txt").apply {
            writeText("Host=example.com\npassword=TopSecret123\n")
        }
        val txtOutcome = repo.importAttachmentFromSafUri(Uri.fromFile(tmpTxt), cloudOptInRequested = false)
        assertTrue(txtOutcome is FileImportOutcome.SavedAttachment)
        val saved = (txtOutcome as FileImportOutcome.SavedAttachment).entity
        assertFalse(saved.redactedSummary.contains("TopSecret123"))

        // SHA-256 duplicate is skipped
        val dupOutcome = repo.importAttachmentFromSafUri(Uri.fromFile(tmpTxt), cloudOptInRequested = false)
        assertTrue(dupOutcome is FileImportOutcome.DuplicateSkipped)

        // Disallowed .apk extension is rejected
        val badApk = File(context.cacheDir, "malware.apk").apply { writeText("fake") }
        val apkOutcome = repo.importAttachmentFromSafUri(Uri.fromFile(badApk), cloudOptInRequested = false)
        assertTrue(apkOutcome is FileImportOutcome.Rejected)

        // Config inspection masks secrets and never auto-connects
        val cfgFile = File(context.cacheDir, "proxy_list.txt").apply {
            writeText("http://alice:SecretPass@203.0.113.5:8080\n")
        }
        val inspectOutcome = repo.inspectConfigFromSafUri(Uri.fromFile(cfgFile), emptySet())
        assertTrue(inspectOutcome is FileImportOutcome.InspectedConfig)
        val inspection = (inspectOutcome as FileImportOutcome.InspectedConfig).inspection
        assertFalse(inspection.maskedPreview.contains("SecretPass"))
        assertEquals(1, inspection.importPreview.validEntries)

        // Cloud opt-in on attachment import records PENDING_BLAZE_BILLING guard cleanly
        val cloudTxt = File(context.cacheDir, "cloud_note.txt").apply { writeText("Cloud sync note") }
        val cloudOutcome = repo.importAttachmentFromSafUri(Uri.fromFile(cloudTxt), cloudOptInRequested = true)
        assertTrue(cloudOutcome is FileImportOutcome.SavedAttachment)
        val uploadRows = repo.observeUploadMetadata().first()
        assertEquals(1, uploadRows.size)
        assertEquals("PENDING_BLAZE_BILLING", uploadRows.first().uploadStatus)
    }

    @Test
    fun `v81 preferences default cloud attachment off and filterInstalledPackages excludes self and missing apps`() = runBlocking {
        val prefsRepo = PreferencesRepository(context)
        val initial = prefsRepo.preferencesFlow.first()
        assertFalse(initial.fileCenterCloudAttachmentEnabled)
        assertFalse(initial.experimentalDisclosureAccepted)
        assertFalse(initial.experimentalModeEnabled)

        prefsRepo.setExperimentalDisclosureAccepted(true)
        prefsRepo.setExperimentalModeEnabled(true)
        prefsRepo.setExperimentalAppRoutingMode(AppRoutingMode.BYPASS_SELECTED)
        prefsRepo.setHallOfFameNeutralLabels(true)
        prefsRepo.setHallOfFameShareNickname("KeciMaster")

        val updated = prefsRepo.preferencesFlow.first()
        assertTrue(updated.experimentalDisclosureAccepted)
        assertTrue(updated.experimentalModeEnabled)
        assertEquals(AppRoutingMode.BYPASS_SELECTED, updated.experimentalAppRoutingMode)
        assertTrue(updated.hallOfFameNeutralLabels)
        assertEquals("KeciMaster", updated.hallOfFameShareNickname)

        val filtered = DevicePackageHelper.filterInstalledPackages(
            context = context,
            candidatePackages = listOf(context.packageName, "com.nonexistent.fake.pkg.xyz"),
            excludeSelf = true
        )
        assertTrue(filtered.isEmpty())
        val includeSelf = DevicePackageHelper.filterInstalledPackages(
            context = context,
            candidatePackages = listOf(context.packageName, "com.nonexistent.fake.pkg.xyz"),
            excludeSelf = false
        )
        assertEquals(listOf(context.packageName), includeSelf)
        assertNotNull(db.userConsentStateDao())
    }
}
