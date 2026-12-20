package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProxyProfileDao {
    @Query("SELECT * FROM proxy_profiles ORDER BY favorite DESC, lastUsedAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<ProxyProfileEntity>>

    @Query("SELECT * FROM proxy_profiles WHERE sourceType = :sourceType ORDER BY favorite DESC, latencyMs ASC, createdAt DESC")
    fun observeBySource(sourceType: String): Flow<List<ProxyProfileEntity>>

    @Query("SELECT * FROM proxy_profiles")
    suspend fun getAllOnce(): List<ProxyProfileEntity>

    @Query("SELECT * FROM proxy_profiles WHERE id = :id")
    suspend fun getById(id: String): ProxyProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProxyProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(profiles: List<ProxyProfileEntity>)

    @Query("DELETE FROM proxy_profiles WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM proxy_profiles WHERE sourceType = :sourceType AND favorite = 0")
    suspend fun clearNonFavoriteBySource(sourceType: String)

    @Query("SELECT * FROM proxy_profiles WHERE isQuarantined = 1 ORDER BY lastFailureAt DESC, lastTestedAt DESC")
    fun observeQuarantined(): Flow<List<ProxyProfileEntity>>

    @Query("SELECT * FROM proxy_profiles WHERE isQuarantined = 1")
    suspend fun getQuarantinedOnce(): List<ProxyProfileEntity>

    @Query("DELETE FROM proxy_profiles WHERE sourceType = 'FREE_PROXY_API' AND sourceUrl = :sourceUrl AND favorite = 0 AND isQuarantined = 0")
    suspend fun clearNonFavoriteBySourceUrl(sourceUrl: String)

    @Query("DELETE FROM proxy_profiles WHERE sourceType = 'FREE_PROXY_API' AND isQuarantined = 0")
    suspend fun clearFreeProxyCache()
}

@Dao
interface VpnProfileDao {
    @Query("SELECT * FROM vpn_profiles ORDER BY favorite DESC, lastUsedAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<VpnProfileEntity>>

    @Query("SELECT * FROM vpn_profiles")
    suspend fun getAllOnce(): List<VpnProfileEntity>

    @Query("SELECT * FROM vpn_profiles WHERE id = :id")
    suspend fun getById(id: String): VpnProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: VpnProfileEntity)

    @Query("DELETE FROM vpn_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface MTProtoProfileDao {
    @Query("SELECT * FROM mtproto_profiles ORDER BY favorite DESC, createdAt DESC")
    fun observeAll(): Flow<List<MTProtoProfileEntity>>

    @Query("SELECT * FROM mtproto_profiles")
    suspend fun getAllOnce(): List<MTProtoProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: MTProtoProfileEntity)

    @Query("DELETE FROM mtproto_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ApiSourceDao {
    @Query("SELECT * FROM api_sources ORDER BY isBuiltInDefault DESC, name ASC")
    fun observeAll(): Flow<List<ApiSourceEntity>>

    @Query("SELECT * FROM api_sources WHERE enabled = 1")
    suspend fun getEnabledOnce(): List<ApiSourceEntity>

    @Query("SELECT * FROM api_sources")
    suspend fun getAllOnce(): List<ApiSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: ApiSourceEntity)

    @Query("DELETE FROM api_sources WHERE id = :id AND isBuiltInDefault = 0")
    suspend fun deleteCustomById(id: String)
}

@Dao
interface WebshareAccountDao {
    @Query("SELECT * FROM webshare_accounts ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WebshareAccountEntity>>

    @Query("SELECT * FROM webshare_accounts")
    suspend fun getAllOnce(): List<WebshareAccountEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: WebshareAccountEntity)

    @Query("DELETE FROM webshare_accounts WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DnsConfigurationDao {
    @Query("SELECT * FROM dns_configurations ORDER BY isPreset DESC, name ASC")
    fun observeAll(): Flow<List<DnsConfigurationEntity>>

    @Query("SELECT * FROM dns_configurations WHERE active = 1 AND enabled = 1 LIMIT 1")
    suspend fun getActiveOnce(): DnsConfigurationEntity?

    @Query("SELECT * FROM dns_configurations")
    suspend fun getAllOnce(): List<DnsConfigurationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(dns: DnsConfigurationEntity)

    @Query("UPDATE dns_configurations SET active = 0")
    suspend fun clearAllActive()

    @Query("UPDATE dns_configurations SET active = 1 WHERE id = :id")
    suspend fun setActive(id: String)

    @Query("DELETE FROM dns_configurations WHERE id = :id AND isPreset = 0")
    suspend fun deleteCustomById(id: String)
}

@Dao
interface ApplicationFilterDao {
    @Query("SELECT * FROM application_filters ORDER BY selected DESC, appName ASC")
    fun observeAll(): Flow<List<ApplicationFilterEntity>>

    @Query("SELECT * FROM application_filters WHERE selected = 1")
    suspend fun getSelectedOnce(): List<ApplicationFilterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(filter: ApplicationFilterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(filters: List<ApplicationFilterEntity>)

    @Query("DELETE FROM application_filters")
    suspend fun clearAll()
}

@Dao
interface ConnectionHistoryDao {
    @Query("SELECT * FROM connection_history ORDER BY connectedAt DESC LIMIT 100")
    fun observeRecent(): Flow<List<ConnectionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ConnectionHistoryEntity)

    @Query("DELETE FROM connection_history")
    suspend fun clearAll()
}

@Dao
interface ImportHistoryDao {
    @Query("SELECT * FROM import_history ORDER BY importedAt DESC LIMIT 50")
    fun observeAll(): Flow<List<ImportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ImportHistoryEntity)

    @Query("DELETE FROM import_history")
    suspend fun clearAll()
}

@Dao
interface BackupMetadataDao {
    @Query("SELECT * FROM backup_metadata ORDER BY createdAt DESC LIMIT 30")
    fun observeAll(): Flow<List<BackupMetadataEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: BackupMetadataEntity)
}
