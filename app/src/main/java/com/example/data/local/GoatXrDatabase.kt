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
        BackupMetadataEntity::class
    ],
    version = 2,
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

    companion object {
        const val DEFAULT_CHILLY_API_URL =
            "https://chillyproxy.com/api/tools/free-proxies?protocol=all&country=ALL"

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

        private fun buildDatabase(appContext: Context): GoatXrDatabase {
            return Room.databaseBuilder(
                appContext,
                GoatXrDatabase::class.java,
                "goatxr_local.db"
            )
                .addMigrations(MIGRATION_1_2)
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
                        isPreset = true,
                        enabled = true,
                        active = false
                    )
                )
            }

            val apiDao = database.apiSourceDao()
            if (apiDao.getAllOnce().isEmpty()) {
                apiDao.upsert(
                    ApiSourceEntity(
                        id = "builtin_chillyproxy",
                        name = "ChillyProxy Free API",
                        url = DEFAULT_CHILLY_API_URL,
                        responseFormat = "AUTO",
                        refreshIntervalMinutes = 60,
                        protocolFilter = "ALL",
                        countryFilter = "ALL",
                        enabled = true,
                        allowInsecureHttp = false,
                        isBuiltInDefault = true,
                        lastStatusMessage = "Ready to refresh"
                    )
                )
            }
        }
    }
}
