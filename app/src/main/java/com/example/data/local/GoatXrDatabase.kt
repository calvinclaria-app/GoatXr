package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ProxyProfileEntity::class,
        VpnProfileEntity::class,
        MTProtoProfileEntity::class,
        ApiSourceEntity::class,
        WebshareAccountEntity::class,
        DnsConfigurationEntity::class,
        ApplicationFilterEntity::class,
        ConnectionHistoryEntity::class,
        ImportHistoryEntity::class,
        BackupMetadataEntity::class,
        ServerProfileEntity::class,
        SshHostFingerprintEntity::class,
        FileTransferHistoryEntity::class,
        TerminalCommandHistoryEntity::class,
        DatabaseProfileEntity::class,
        DatabaseConnectionHistoryEntity::class,
        WebHostingDeploymentEntity::class,
        VerifiedConnectionSessionEntity::class,
        AchievementProgressEntity::class,
        AppConvertPreferenceEntity::class,
        SelectedApplicationEntity::class,
        LocalFileMetadataEntity::class,
        FileUploadMetadataEntity::class,
        UserConsentStateEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class GoatXrDatabase : RoomDatabase() {
    abstract fun proxyProfileDao(): ProxyProfileDao
    abstract fun vpnProfileDao(): VpnProfileDao
    abstract fun mtProtoProfileDao(): MTProtoProfileDao
    abstract fun apiSourceDao(): ApiSourceDao
    abstract fun webshareAccountDao(): WebshareAccountDao
    abstract fun dnsConfigurationDao(): DnsConfigurationDao
    abstract fun applicationFilterDao(): ApplicationFilterDao
    abstract fun connectionHistoryDao(): ConnectionHistoryDao
    abstract fun importHistoryDao(): ImportHistoryDao
    abstract fun backupMetadataDao(): BackupMetadataDao
    abstract fun serverProfileDao(): ServerProfileDao
    abstract fun sshHostFingerprintDao(): SshHostFingerprintDao
    abstract fun fileTransferHistoryDao(): FileTransferHistoryDao
    abstract fun terminalCommandHistoryDao(): TerminalCommandHistoryDao
    abstract fun databaseProfileDao(): DatabaseProfileDao
    abstract fun databaseConnectionHistoryDao(): DatabaseConnectionHistoryDao
    abstract fun webHostingDeploymentDao(): WebHostingDeploymentDao
    abstract fun verifiedConnectionSessionDao(): VerifiedConnectionSessionDao
    abstract fun achievementProgressDao(): AchievementProgressDao
    abstract fun appConvertPreferenceDao(): AppConvertPreferenceDao
    abstract fun selectedApplicationDao(): SelectedApplicationDao
    abstract fun localFileMetadataDao(): LocalFileMetadataDao
    abstract fun fileUploadMetadataDao(): FileUploadMetadataDao
    abstract fun userConsentStateDao(): UserConsentStateDao

    companion object {
        const val PROXYSCRAPE_TEXT_ID = "builtin_proxyscrape_text"
        const val PROXYSCRAPE_TEXT_NAME = "ProxyScrape Plain Text API"
        const val PROXYSCRAPE_TEXT_URL =
            "https://api.proxyscrape.com/v4/free-proxy-list/get?request=display_proxies&proxy_format=protocolipport&format=text"

        const val PROXYSCRAPE_JSON_ID = "builtin_proxyscrape_json"
        const val PROXYSCRAPE_JSON_NAME = "ProxyScrape JSON CDN"
        const val PROXYSCRAPE_JSON_URL =
            "https://cdn.jsdelivr.net/gh/proxyscrape/free-proxy-list@main/proxies/all/data.json"

        @Volatile
        private var INSTANCE: GoatXrDatabase? = null

        fun getInstance(context: Context): GoatXrDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN networkStatus TEXT NOT NULL DEFAULT 'UNKNOWN'")
                db.execSQL("ALTER TABLE vpn_profiles ADD COLUMN networkStatus TEXT NOT NULL DEFAULT 'UNKNOWN'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN providerName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN anonymity TEXT NOT NULL DEFAULT 'Unknown'")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN pingState TEXT NOT NULL DEFAULT 'IDLE'")

                // Remove legacy ChillyProxy built-in default while preserving user-added custom sources
                db.execSQL("DELETE FROM api_sources WHERE id = 'builtin_chillyproxy'")

                // Insert the two unique ProxyScrape sources if not already registered
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO api_sources (
                        id, name, url, responseFormat, hostField, portField, protocolField, countryField,
                        refreshIntervalMinutes, protocolFilter, countryFilter, enabled, allowInsecureHttp,
                        isBuiltInDefault, lastFetchedAt, lastStatusMessage, lastEntryCount
                    ) VALUES (
                        '$PROXYSCRAPE_TEXT_ID', '$PROXYSCRAPE_TEXT_NAME', '$PROXYSCRAPE_TEXT_URL',
                        'PLAIN_TEXT', 'ip', 'port', 'protocol', 'country',
                        30, 'ALL', 'ALL', 1, 0, 1, NULL, 'Yenilemeye hazır', 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO api_sources (
                        id, name, url, responseFormat, hostField, portField, protocolField, countryField,
                        refreshIntervalMinutes, protocolFilter, countryFilter, enabled, allowInsecureHttp,
                        isBuiltInDefault, lastFetchedAt, lastStatusMessage, lastEntryCount
                    ) VALUES (
                        '$PROXYSCRAPE_JSON_ID', '$PROXYSCRAPE_JSON_NAME', '$PROXYSCRAPE_JSON_URL',
                        'JSON_ARRAY', 'ip', 'port', 'protocol', 'country',
                        30, 'ALL', 'ALL', 1, 0, 1, NULL, 'Yenilemeye hazır', 0
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `server_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `username` TEXT NOT NULL,
                        `encryptedPassword` TEXT NOT NULL,
                        `encryptedPrivateKey` TEXT NOT NULL,
                        `encryptedPassphrase` TEXT NOT NULL,
                        `usePrivateKey` INTEGER NOT NULL,
                        `allowInsecurePlainFtp` INTEGER NOT NULL,
                        `strictTlsVerify` INTEGER NOT NULL,
                        `rdpResolution` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `lastConnectedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ssh_host_fingerprints` (
                        `hostPort` TEXT NOT NULL,
                        `algorithm` TEXT NOT NULL,
                        `sha256Fingerprint` TEXT NOT NULL,
                        `trustedAt` INTEGER NOT NULL,
                        `lastSeenAt` INTEGER NOT NULL,
                        PRIMARY KEY(`hostPort`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_transfer_history` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `profileName` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `remotePath` TEXT NOT NULL,
                        `localName` TEXT NOT NULL,
                        `bytesTransferred` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorDetail` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `terminal_command_history` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `profileName` TEXT NOT NULL,
                        `redactedCommand` TEXT NOT NULL,
                        `exitCode` INTEGER,
                        `executedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `database_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `engine` TEXT NOT NULL,
                        `host` TEXT NOT NULL,
                        `port` INTEGER NOT NULL,
                        `databaseName` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `encryptedPassword` TEXT NOT NULL,
                        `encryptedUri` TEXT NOT NULL,
                        `useTls` INTEGER NOT NULL,
                        `strictCertVerify` INTEGER NOT NULL,
                        `sshTunnelProfileId` TEXT,
                        `readOnlyDefault` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `lastConnectedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `database_connection_history` (
                        `id` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `profileName` TEXT NOT NULL,
                        `engine` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `web_hosting_deployments` (
                        `id` TEXT NOT NULL,
                        `sshProfileId` TEXT NOT NULL,
                        `serverLabel` TEXT NOT NULL,
                        `domain` TEXT NOT NULL,
                        `documentRoot` TEXT NOT NULL,
                        `phpVersion` TEXT NOT NULL,
                        `vhostConfigBackupPath` TEXT NOT NULL,
                        `lastAction` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorDetail` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO dns_configurations (
                        id, name, primaryDns, secondaryDns, dnsMode, dohUrl, isPreset, enabled, active, lastValidatedAt, lastLatencyMs
                    ) VALUES (
                        'preset_quad9_doh', 'Quad9 DoH', '9.9.9.9', '149.112.112.112',
                        'DOH_CONFIGURED', 'https://dns.quad9.net/dns-query', 1, 1, 0, NULL, NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `verified_connection_sessions` (
                        `id` TEXT NOT NULL,
                        `sessionToken` TEXT NOT NULL,
                        `profileId` TEXT NOT NULL,
                        `profileName` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `startedAtMs` INTEGER NOT NULL,
                        `lastHeartbeatMs` INTEGER NOT NULL,
                        `endedAtMs` INTEGER,
                        `verifiedActiveSeconds` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_verified_connection_sessions_sessionToken` ON `verified_connection_sessions` (`sessionToken`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `achievement_progress` (
                        `tierId` TEXT NOT NULL,
                        `titleKey` TEXT NOT NULL,
                        `thresholdSeconds` INTEGER NOT NULL,
                        `unlockedAtMs` INTEGER,
                        `notified` INTEGER NOT NULL,
                        PRIMARY KEY(`tierId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_convert_preferences` (
                        `id` TEXT NOT NULL,
                        `experimentalModeEnabled` INTEGER NOT NULL,
                        `riskAcceptedAtMs` INTEGER,
                        `routingMode` TEXT NOT NULL,
                        `lastUpdatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `selected_applications` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `routingMode` TEXT NOT NULL,
                        `compatibilityStatus` TEXT NOT NULL,
                        `selected` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_metadata_local` (
                        `id` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `localSandboxPath` TEXT NOT NULL,
                        `encryptedSecretPayload` TEXT NOT NULL,
                        `redactedSummary` TEXT NOT NULL,
                        `sha256` TEXT NOT NULL,
                        `syncPreference` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_upload_metadata` (
                        `id` TEXT NOT NULL,
                        `localFileId` TEXT NOT NULL,
                        `remoteBucketPath` TEXT NOT NULL,
                        `uploadStatus` TEXT NOT NULL,
                        `statusDetail` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_consent_state` (
                        `consentKey` TEXT NOT NULL,
                        `accepted` INTEGER NOT NULL,
                        `acceptedVersion` TEXT NOT NULL,
                        `acceptedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`consentKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN healthStatus TEXT NOT NULL DEFAULT 'UNTESTED'")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN isQuarantined INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN quarantineCategory TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN quarantineReason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN failureCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN lastFailureAt INTEGER")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN lastSuccessAt INTEGER")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN tcpLatencyMs INTEGER")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN handshakeDurationMs INTEGER")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN tunnelEstablishMs INTEGER")
                db.execSQL("ALTER TABLE proxy_profiles ADD COLUMN endToEndResponseMs INTEGER")
            }
        }

        private fun buildDatabase(appContext: Context): GoatXrDatabase {
            return Room.databaseBuilder(
                appContext,
                GoatXrDatabase::class.java,
                "goatxr_local.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDefaults(getInstance(appContext))
                        }
                    }
                })
                .build()
        }

        suspend fun seedDefaults(database: GoatXrDatabase) {
            val dnsDao = database.dnsConfigurationDao()
            if (dnsDao.getAllOnce().isEmpty()) {
                dnsDao.upsert(
                    DnsConfigurationEntity(
                        id = "preset_cloudflare",
                        name = "Cloudflare",
                        primaryDns = "1.1.1.1",
                        secondaryDns = "1.0.0.1",
                        dnsMode = "STANDARD_DNS",
                        dohUrl = "https://cloudflare-dns.com/dns-query",
                        isPreset = true,
                        enabled = true,
                        active = true
                    )
                )
                dnsDao.upsert(
                    DnsConfigurationEntity(
                        id = "preset_google",
                        name = "Google DNS",
                        primaryDns = "8.8.8.8",
                        secondaryDns = "8.8.4.4",
                        dnsMode = "STANDARD_DNS",
                        dohUrl = "https://dns.google/dns-query",
                        isPreset = true,
                        enabled = true,
                        active = false
                    )
                )
                dnsDao.upsert(
                    DnsConfigurationEntity(
                        id = "preset_opendns",
                        name = "OpenDNS",
                        primaryDns = "208.67.222.222",
                        secondaryDns = "208.67.220.220",
                        dnsMode = "STANDARD_DNS",
                        dohUrl = "https://doh.opendns.com/dns-query",
                        isPreset = true,
                        enabled = true,
                        active = false
                    )
                )
                dnsDao.upsert(
                    DnsConfigurationEntity(
                        id = "preset_quad9_doh",
                        name = "Quad9 DoH",
                        primaryDns = "9.9.9.9",
                        secondaryDns = "149.112.112.112",
                        dnsMode = "DOH_CONFIGURED",
                        dohUrl = "https://dns.quad9.net/dns-query",
                        isPreset = true,
                        enabled = true,
                        active = false
                    )
                )
            }

            val apiDao = database.apiSourceDao()
            val existingSources = apiDao.getAllOnce()
            val existingUrls = existingSources.map { it.url.trim().lowercase() }.toSet()

            if (PROXYSCRAPE_TEXT_URL.lowercase() !in existingUrls &&
                existingSources.none { it.id == PROXYSCRAPE_TEXT_ID }
            ) {
                apiDao.upsert(
                    ApiSourceEntity(
                        id = PROXYSCRAPE_TEXT_ID,
                        name = PROXYSCRAPE_TEXT_NAME,
                        url = PROXYSCRAPE_TEXT_URL,
                        responseFormat = "PLAIN_TEXT",
                        refreshIntervalMinutes = 30,
                        protocolFilter = "ALL",
                        countryFilter = "ALL",
                        enabled = true,
                        allowInsecureHttp = false,
                        isBuiltInDefault = true,
                        lastStatusMessage = "Yenilemeye hazır"
                    )
                )
            }
            if (PROXYSCRAPE_JSON_URL.lowercase() !in existingUrls &&
                existingSources.none { it.id == PROXYSCRAPE_JSON_ID }
            ) {
                apiDao.upsert(
                    ApiSourceEntity(
                        id = PROXYSCRAPE_JSON_ID,
                        name = PROXYSCRAPE_JSON_NAME,
                        url = PROXYSCRAPE_JSON_URL,
                        responseFormat = "JSON_ARRAY",
                        refreshIntervalMinutes = 30,
                        protocolFilter = "ALL",
                        countryFilter = "ALL",
                        enabled = true,
                        allowInsecureHttp = false,
                        isBuiltInDefault = true,
                        lastStatusMessage = "Yenilemeye hazır"
                    )
                )
            }
            val proxMintSource = com.example.data.remote.ProxMintProvider.builtInApiSource()
            if (proxMintSource.url.lowercase() !in existingUrls &&
                existingSources.none { it.id == proxMintSource.id }
            ) {
                apiDao.upsert(proxMintSource)
            }

            // V18 Goat Quick Connect starter candidates (always UNVERIFIED, editable & removable)
            val proxyDao = database.proxyProfileDao()
            val existingProxyIds = proxyDao.getAllOnce().map { it.id }.toSet()
            com.example.data.model.GoatStarterProfiles.buildDefaults().forEach { starter ->
                if (starter.id !in existingProxyIds) {
                    proxyDao.upsert(starter)
                }
            }
        }
    }
}
