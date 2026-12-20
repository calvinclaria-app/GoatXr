package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "proxy_profiles")
data class ProxyProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: String, // SOCKS5, SOCKS4, HTTP, HTTPS
    val host: String,
    val port: Int,
    val username: String = "",
    val encryptedPassword: String = "",
    val sock4UserId: String = "",
    val authMethod: String = "NONE", // NONE, BASIC, USER_PASS
    val tlsVerifyEnabled: Boolean = true,
    val customDns: String = "",
    val supportsUdp: Boolean = false,
    val notes: String = "",
    val sourceType: String = "USER_OWNED", // USER_OWNED, FREE_PROXY_API, WEBSHARE, COMMUNITY, IMPORTED
    val sourceUrl: String = "",
    val providerName: String = "",
    val anonymity: String = "Unknown",
    val pingState: String = "IDLE", // IDLE, PINGING, REACHABLE, TIMEOUT, FAILED
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val city: String = "Unknown",
    val latencyMs: Int? = null,
    val verificationStatus: String = "UNCHECKED",
    val networkStatus: String = "UNKNOWN",
    val lastTestedAt: Long? = null,
    val favorite: Boolean = false,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    // V14 Smart Quarantine & Multi-Stage Latency Metrics
    val healthStatus: String = "UNTESTED",
    val isQuarantined: Boolean = false,
    val quarantineCategory: String = "",
    val quarantineReason: String = "",
    val failureCount: Int = 0,
    val lastFailureAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val tcpLatencyMs: Int? = null,
    val handshakeDurationMs: Int? = null,
    val tunnelEstablishMs: Int? = null,
    val endToEndResponseMs: Int? = null
)

@Entity(tableName = "vpn_profiles")
data class VpnProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: String, // WIREGUARD, OPENVPN, SHADOWSOCKS, V2RAY, PPTP
    val host: String,
    val port: Int,
    val transport: String = "UDP", // TCP, UDP
    val encryptedConfigBlob: String = "", // encrypted .conf / .ovpn / URI
    val publicKeyOrMethod: String = "",
    val sourceType: String = "USER_OWNED",
    val sourceLabel: String = "Manual",
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val city: String = "Unknown",
    val notes: String = "",
    val latencyMs: Int? = null,
    val verificationStatus: String = "UNCHECKED",
    val networkStatus: String = "UNKNOWN",
    val lastTestedAt: Long? = null,
    val favorite: Boolean = false,
    val legacyUnsafeConfirmed: Boolean = false,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "mtproto_profiles")
data class MTProtoProfileEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val server: String,
    val port: Int,
    val encryptedSecret: String,
    val countryCode: String = "UN",
    val countryName: String = "Unknown",
    val city: String = "Unknown",
    val description: String = "",
    val lastTestStatus: String = "UNCHECKED",
    val latencyMs: Int? = null,
    val lastTestedAt: Long? = null,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "api_sources")
data class ApiSourceEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val responseFormat: String = "AUTO", // AUTO, PLAIN_TEXT, JSON_ARRAY, JSON_OBJECT, CUSTOM_MAPPING
    val hostField: String = "ip",
    val portField: String = "port",
    val protocolField: String = "protocol",
    val countryField: String = "country",
    val refreshIntervalMinutes: Int = 60,
    val protocolFilter: String = "ALL",
    val countryFilter: String = "ALL",
    val enabled: Boolean = true,
    val allowInsecureHttp: Boolean = false,
    val isBuiltInDefault: Boolean = false,
    val lastFetchedAt: Long? = null,
    val lastStatusMessage: String = "Not refreshed yet",
    val lastEntryCount: Int = 0
)

@Entity(tableName = "webshare_accounts")
data class WebshareAccountEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val profileName: String,
    val encryptedApiToken: String,
    val enabled: Boolean = true,
    val proxyCount: Int = 0,
    val lastSyncAt: Long? = null,
    val lastSyncStatus: String = "Not synced",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "dns_configurations")
data class DnsConfigurationEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val primaryDns: String,
    val secondaryDns: String = "",
    val dnsMode: String = "STANDARD_DNS", // STANDARD_DNS, DOH_CONFIGURED, DOT_CONFIGURED
    val dohUrl: String = "",
    val isPreset: Boolean = false,
    val enabled: Boolean = true,
    val active: Boolean = false,
    val lastValidatedAt: Long? = null,
    val lastLatencyMs: Int? = null
)

@Entity(tableName = "application_filters")
data class ApplicationFilterEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val categoryGroup: String = "CUSTOM",
    val selected: Boolean = false
)

@Entity(tableName = "connection_history")
data class ConnectionHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val profileName: String,
    val protocol: String,
    val serverHost: String,
    val serverPort: Int,
    val publicIp: String,
    val countryName: String,
    val connectedAt: Long,
    val disconnectedAt: Long? = null,
    val bytesDown: Long = 0L,
    val bytesUp: Long = 0L
)

@Entity(tableName = "import_history")
data class ImportHistoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val sourceLabel: String,
    val sourceType: String, // LOCAL_FILE, GITHUB_RAW, REMOTE_URL, CLIPBOARD
    val totalEntries: Int,
    val importedEntries: Int,
    val duplicateEntries: Int,
    val invalidEntries: Int,
    val unsupportedEntries: Int,
    val importedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "backup_metadata")
data class BackupMetadataEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val destinationType: String, // LOCAL_SAF_DRIVE, FIRESTORE_ENCRYPTED
    val label: String,
    val profileCount: Int,
    val encrypted: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
