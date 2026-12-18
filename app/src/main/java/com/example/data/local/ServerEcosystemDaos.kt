package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerProfileDao {
    @Query("SELECT * FROM server_profiles ORDER BY lastConnectedAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<ServerProfileEntity>>

    @Query("SELECT * FROM server_profiles WHERE protocol = :protocol ORDER BY lastConnectedAt DESC, createdAt DESC")
    fun observeByProtocol(protocol: String): Flow<List<ServerProfileEntity>>

    @Query("SELECT * FROM server_profiles WHERE id = :id")
    suspend fun getById(id: String): ServerProfileEntity?

    @Query("SELECT * FROM server_profiles")
    suspend fun getAllOnce(): List<ServerProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ServerProfileEntity)

    @Query("DELETE FROM server_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SshHostFingerprintDao {
    @Query("SELECT * FROM ssh_host_fingerprints ORDER BY lastSeenAt DESC")
    fun observeAll(): Flow<List<SshHostFingerprintEntity>>

    @Query("SELECT * FROM ssh_host_fingerprints WHERE hostPort = :hostPort")
    suspend fun getByHostPort(hostPort: String): SshHostFingerprintEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SshHostFingerprintEntity)

    @Query("DELETE FROM ssh_host_fingerprints WHERE hostPort = :hostPort")
    suspend fun deleteByHostPort(hostPort: String)
}

@Dao
interface FileTransferHistoryDao {
    @Query("SELECT * FROM file_transfer_history ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<FileTransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: FileTransferHistoryEntity)

    @Query("DELETE FROM file_transfer_history")
    suspend fun clearAll()
}

@Dao
interface TerminalCommandHistoryDao {
    @Query("SELECT * FROM terminal_command_history WHERE profileId = :profileId ORDER BY executedAt DESC LIMIT 50")
    fun observeForProfile(profileId: String): Flow<List<TerminalCommandHistoryEntity>>

    @Query("SELECT * FROM terminal_command_history ORDER BY executedAt DESC LIMIT 100")
    fun observeAll(): Flow<List<TerminalCommandHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TerminalCommandHistoryEntity)

    @Query("DELETE FROM terminal_command_history WHERE profileId = :profileId")
    suspend fun clearForProfile(profileId: String)
}

@Dao
interface DatabaseProfileDao {
    @Query("SELECT * FROM database_profiles ORDER BY lastConnectedAt DESC, createdAt DESC")
    fun observeAll(): Flow<List<DatabaseProfileEntity>>

    @Query("SELECT * FROM database_profiles WHERE id = :id")
    suspend fun getById(id: String): DatabaseProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: DatabaseProfileEntity)

    @Query("DELETE FROM database_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DatabaseConnectionHistoryDao {
    @Query("SELECT * FROM database_connection_history ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<DatabaseConnectionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: DatabaseConnectionHistoryEntity)

    @Query("DELETE FROM database_connection_history")
    suspend fun clearAll()
}

@Dao
interface WebHostingDeploymentDao {
    @Query("SELECT * FROM web_hosting_deployments ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<WebHostingDeploymentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: WebHostingDeploymentEntity)
}
