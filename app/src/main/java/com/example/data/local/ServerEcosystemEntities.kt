package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "server_profiles")
data class ServerProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: String, // SSH, SFTP, FTPS, FTP, RDP
    val host: String,
    val port: Int,
    val username: String = "",
    val encryptedPassword: String = "",
    val encryptedPrivateKey: String = "",
    val encryptedPassphrase: String = "",
    val usePrivateKey: Boolean = false,
    val allowInsecurePlainFtp: Boolean = false,
    val strictTlsVerify: Boolean = true,
    val rdpResolution: String = "1280x720",
    val notes: String = "",
    val lastConnectedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ssh_host_fingerprints")
data class SshHostFingerprintEntity(
    @PrimaryKey val hostPort: String,
    val algorithm: String,
    val sha256Fingerprint: String,
    val trustedAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "file_transfer_history")
data class FileTransferHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val profileId: String,
    val profileName: String,
    val protocol: String,
    val direction: String, // UPLOAD, DOWNLOAD, CREATE, RENAME, COPY, DELETE, CHMOD
    val remotePath: String,
    val localName: String = "",
    val bytesTransferred: Long = 0L,
    val status: String, // SUCCESS, CANCELLED, FAILED
    val errorDetail: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "terminal_command_history")
data class TerminalCommandHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val profileId: String,
    val profileName: String,
    val redactedCommand: String,
    val exitCode: Int? = null,
    val executedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "database_profiles")
data class DatabaseProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val engine: String, // MONGODB, MYSQL, MARIADB, POSTGRESQL
    val host: String,
    val port: Int,
    val databaseName: String = "",
    val username: String = "",
    val encryptedPassword: String = "",
    val encryptedUri: String = "",
    val useTls: Boolean = true,
    val strictCertVerify: Boolean = true,
    val sshTunnelProfileId: String? = null,
    val readOnlyDefault: Boolean = true,
    val notes: String = "",
    val lastConnectedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "database_connection_history")
data class DatabaseConnectionHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val profileId: String,
    val profileName: String,
    val engine: String,
    val status: String, // SUCCESS, FAILED
    val detail: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "web_hosting_deployments")
data class WebHostingDeploymentEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sshProfileId: String,
    val serverLabel: String,
    val domain: String,
    val documentRoot: String,
    val phpVersion: String = "",
    val vhostConfigBackupPath: String = "",
    val lastAction: String,
    val status: String, // SUCCESS, FAILED
    val errorDetail: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
