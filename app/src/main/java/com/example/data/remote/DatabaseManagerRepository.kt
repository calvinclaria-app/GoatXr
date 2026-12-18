package com.example.data.remote

import com.example.data.local.DatabaseConnectionHistoryDao
import com.example.data.local.DatabaseConnectionHistoryEntity
import com.example.data.local.DatabaseProfileDao
import com.example.data.local.DatabaseProfileEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.model.DiagnosticRedactor
import com.example.security.KeystoreCryptoManager
import com.mongodb.ConnectionString
import com.mongodb.MongoClientSettings
import com.mongodb.client.MongoClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bson.BsonDocument
import org.bson.Document
import org.bson.types.ObjectId
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.util.Properties
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext

data class SqlTableInfo(
    val schema: String,
    val name: String,
    val type: String
)

data class SqlQueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val affectedRows: Int = 0,
    val appliedSql: String = "",
    val message: String = ""
)

data class MongoCollectionInfo(
    val database: String,
    val collection: String
)

data class MongoDocumentItem(
    val idString: String,
    val prettyJson: String
)

data class MongoPageResult(
    val database: String,
    val collection: String,
    val page: Int,
    val pageSize: Int,
    val totalEstimated: Long,
    val documents: List<MongoDocumentItem>
)

/**
 * Multi-engine Database Management Repository supporting MySQL, MariaDB, PostgreSQL, and MongoDB.
 * - Strict TLS certificate & hostname verification always enforced (no bypass toggle)
 * - Read-only by default; writes require explicit UI unlock; destructive ops require explicit confirmation
 * - Parameterized SQL queries & bounded pagination (<= 100 SQL rows / <= 50 Mongo docs per page)
 * - Optional JSch local SSH tunnel (-L) using verified TOFU host keys
 * - Never stores credentials in logs or syncs them to Firestore
 */
class DatabaseManagerRepository(
    private val sshClientManager: SshClientManager,
    private val dbProfileDao: DatabaseProfileDao,
    private val connectionHistoryDao: DatabaseConnectionHistoryDao
) {
    suspend fun testConnectionAndListObjects(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Pair<List<SqlTableInfo>, List<MongoCollectionInfo>> = withContext(Dispatchers.IO) {
        try {
            val result = if (profile.engine.equals("MONGODB", ignoreCase = true)) {
                val cols = withMongo(profile, sshProfile, onUnknownHostKey) { client, defaultDb ->
                    val list = mutableListOf<MongoCollectionInfo>()
                    val targetDbs = if (defaultDb.isNotBlank()) listOf(defaultDb) else client.listDatabaseNames().take(8).toList()
                    for (dbName in targetDbs) {
                        val db = client.getDatabase(dbName)
                        db.listCollectionNames().take(40).forEach { col ->
                            list += MongoCollectionInfo(dbName, col)
                        }
                    }
                    list
                }
                emptyList<SqlTableInfo>() to cols
            } else {
                val tables = withJdbcConnection<List<SqlTableInfo>>(profile, sshProfile, onUnknownHostKey) { conn ->
                    val meta = conn.metaData
                    val catalog = conn.catalog
                    val items = mutableListOf<SqlTableInfo>()
                    meta.getTables(catalog, null, "%", arrayOf("TABLE", "VIEW")).use { rs ->
                        while (rs.next() && items.size < 200) {
                            val tblName = rs.getString("TABLE_NAME") ?: continue
                            val tblSchema = rs.getString("TABLE_SCHEM") ?: catalog.orEmpty()
                            val tblType = rs.getString("TABLE_TYPE") ?: "TABLE"
                            items += SqlTableInfo(tblSchema, tblName, tblType)
                        }
                    }
                    items
                }
                tables to emptyList<MongoCollectionInfo>()
            }
            dbProfileDao.upsert(profile.copy(lastConnectedAt = System.currentTimeMillis()))
            logHistory(profile, "SUCCESS", "Connected cleanly")
            result
        } catch (t: Throwable) {
            logHistory(profile, "FAILED", DiagnosticRedactor.redact(t.localizedMessage ?: "Database error"))
            throw t
        }
    }

    suspend fun fetchSqlTableRows(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        page: Int,
        pageSize: Int = 25,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): SqlQueryResult = withContext(Dispatchers.IO) {
        val safeTable = DatabaseQueryGuard.validateIdentifier(tableName)
        val safeLimit = pageSize.coerceIn(1, 100)
        val safeOffset = (page.coerceAtLeast(0)) * safeLimit
        val quotedTable = if (profile.engine.equals("POSTGRESQL", true)) "\"$safeTable\"" else "`$safeTable`"
        val sql = "SELECT * FROM $quotedTable LIMIT $safeLimit OFFSET $safeOffset"
        withJdbcConnection(profile, sshProfile, onUnknownHostKey) { conn ->
            conn.createStatement().use { st ->
                st.queryTimeout = 12
                st.executeQuery(sql).use { rs ->
                    readResultSet(rs, sql)
                }
            }
        }
    }

    suspend fun executeSqlQuery(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        rawSql: String,
        readOnlyUnlocked: Boolean,
        confirmedDestructive: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): SqlQueryResult = withContext(Dispatchers.IO) {
        val check = DatabaseQueryGuard.inspectSql(rawSql, defaultLimit = 100)
        if (check.errorReason != null) {
            throw IllegalArgumentException(check.errorReason)
        }
        when (check.safety) {
            DbOperationSafety.SAFE_READ -> Unit
            DbOperationSafety.MUTATION_REQUIRES_UNLOCK -> {
                if (!readOnlyUnlocked) {
                    throw SecurityException("Database session is in Read-Only mode. Unlock write operations first.")
                }
            }
            DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM -> {
                if (!readOnlyUnlocked) {
                    throw SecurityException("Database session is in Read-Only mode. Unlock writes before executing destructive statements.")
                }
                if (!confirmedDestructive) {
                    throw IllegalStateException("Destructive SQL operation requires explicit confirmation.")
                }
            }
        }

        withJdbcConnection(profile, sshProfile, onUnknownHostKey) { conn ->
            conn.createStatement().use { st ->
                st.queryTimeout = 15
                if (check.safety == DbOperationSafety.SAFE_READ) {
                    st.executeQuery(check.boundedSql).use { rs ->
                        readResultSet(rs, check.boundedSql)
                    }
                } else {
                    val hasResult = st.execute(check.boundedSql)
                    if (hasResult) {
                        st.resultSet.use { rs -> readResultSet(rs, check.boundedSql) }
                    } else {
                        SqlQueryResult(
                            columns = emptyList(),
                            rows = emptyList(),
                            affectedRows = st.updateCount.coerceAtLeast(0),
                            appliedSql = check.boundedSql,
                            message = "Executed (${st.updateCount.coerceAtLeast(0)} row(s) affected)"
                        )
                    }
                }
            }
        }
    }

    suspend fun insertSqlRow(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        columnValues: LinkedHashMap<String, String>,
        readOnlyUnlocked: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Int = withContext(Dispatchers.IO) {
        if (!readOnlyUnlocked) {
            throw SecurityException("Read-Only mode is active. Unlock write operations to insert rows.")
        }
        val safeTable = DatabaseQueryGuard.validateIdentifier(tableName)
        require(columnValues.isNotEmpty()) { "At least one column value is required" }
        val cols = columnValues.keys.map { DatabaseQueryGuard.validateIdentifier(it) }
        val quoteChar = if (profile.engine.equals("POSTGRESQL", true)) "\"" else "`"
        val colsClause = cols.joinToString(", ") { "$quoteChar$it$quoteChar" }
        val placeholders = cols.joinToString(", ") { "?" }
        val sql = "INSERT INTO $quoteChar$safeTable$quoteChar ($colsClause) VALUES ($placeholders)"

        withJdbcConnection(profile, sshProfile, onUnknownHostKey) { conn ->
            conn.prepareStatement(sql).use { ps: PreparedStatement ->
                columnValues.values.forEachIndexed { idx, v -> ps.setString(idx + 1, v) }
                ps.executeUpdate()
            }
        }
    }

    suspend fun deleteSqlRowByPrimaryColumn(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        keyColumn: String,
        keyValue: String,
        readOnlyUnlocked: Boolean,
        confirmedDestructive: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Int = withContext(Dispatchers.IO) {
        if (!readOnlyUnlocked || !confirmedDestructive) {
            throw SecurityException("Destructive DELETE requires write unlock and explicit confirmation.")
        }
        val safeTable = DatabaseQueryGuard.validateIdentifier(tableName)
        val safeKey = DatabaseQueryGuard.validateIdentifier(keyColumn)
        val quoteChar = if (profile.engine.equals("POSTGRESQL", true)) "\"" else "`"
        val sql = "DELETE FROM $quoteChar$safeTable$quoteChar WHERE $quoteChar$safeKey$quoteChar = ?"

        withJdbcConnection(profile, sshProfile, onUnknownHostKey) { conn ->
            conn.prepareStatement(sql).use { ps ->
                ps.setString(1, keyValue)
                ps.executeUpdate()
            }
        }
    }

    // --- MongoDB Operations ---

    suspend fun queryMongoDocuments(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        databaseName: String,
        collectionName: String,
        filterJson: String,
        page: Int,
        pageSize: Int = 20,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): MongoPageResult = withContext(Dispatchers.IO) {
        val safeFilter = DatabaseQueryGuard.validateMongoFilterJson(filterJson)
        val cappedPage = page.coerceAtLeast(0)
        val cappedSize = pageSize.coerceIn(1, 50)
        val filterBson = BsonDocument.parse(safeFilter)

        withMongo(profile, sshProfile, onUnknownHostKey) { client, defaultDb ->
            val targetDbName = databaseName.ifBlank { defaultDb.ifBlank { "admin" } }
            val collection = client.getDatabase(targetDbName).getCollection(collectionName)
            val estimated = runCatching { collection.countDocuments(filterBson) }.getOrDefault(-1L)
            val docs = collection.find(filterBson)
                .skip(cappedPage * cappedSize)
                .limit(cappedSize)
                .map { doc ->
                    val rawId = doc["_id"]?.toString().orEmpty()
                    MongoDocumentItem(
                        idString = rawId,
                        prettyJson = doc.toJson()
                    )
                }
                .toList()
            MongoPageResult(
                database = targetDbName,
                collection = collectionName,
                page = cappedPage,
                pageSize = cappedSize,
                totalEstimated = estimated,
                documents = docs
            )
        }
    }

    suspend fun insertMongoDocument(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        databaseName: String,
        collectionName: String,
        documentJson: String,
        readOnlyUnlocked: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) = withContext(Dispatchers.IO) {
        if (!readOnlyUnlocked) {
            throw SecurityException("Database session is in Read-Only mode. Unlock writes to insert documents.")
        }
        val doc = Document.parse(documentJson)
        withMongo(profile, sshProfile, onUnknownHostKey) { client, defaultDb ->
            val targetDb = databaseName.ifBlank { defaultDb.ifBlank { "admin" } }
            client.getDatabase(targetDb).getCollection(collectionName).insertOne(doc)
        }
    }

    suspend fun replaceMongoDocument(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        databaseName: String,
        collectionName: String,
        idString: String,
        updatedJson: String,
        readOnlyUnlocked: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Long = withContext(Dispatchers.IO) {
        if (!readOnlyUnlocked) {
            throw SecurityException("Database session is in Read-Only mode. Unlock writes to edit documents.")
        }
        val replacement = Document.parse(updatedJson).apply { remove("_id") }
        val filter = buildMongoIdFilter(idString)
        withMongo(profile, sshProfile, onUnknownHostKey) { client, defaultDb ->
            val targetDb = databaseName.ifBlank { defaultDb.ifBlank { "admin" } }
            client.getDatabase(targetDb).getCollection(collectionName)
                .replaceOne(filter, replacement).modifiedCount
        }
    }

    suspend fun deleteMongoDocument(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        databaseName: String,
        collectionName: String,
        idString: String,
        readOnlyUnlocked: Boolean,
        confirmedDestructive: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Long = withContext(Dispatchers.IO) {
        if (!readOnlyUnlocked || !confirmedDestructive) {
            throw SecurityException("Destructive MongoDB delete requires write unlock and explicit confirmation.")
        }
        val filter = buildMongoIdFilter(idString)
        withMongo(profile, sshProfile, onUnknownHostKey) { client, defaultDb ->
            val targetDb = databaseName.ifBlank { defaultDb.ifBlank { "admin" } }
            client.getDatabase(targetDb).getCollection(collectionName)
                .deleteOne(filter).deletedCount
        }
    }

    private fun buildMongoIdFilter(idString: String): Document {
        return if (ObjectId.isValid(idString)) {
            Document("_id", ObjectId(idString))
        } else {
            Document("_id", idString)
        }
    }

    private suspend fun <T> withJdbcConnection(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean,
        block: (Connection) -> T
    ): T {
        var tunnel: SshLocalTunnelHandle? = null
        try {
            val effectiveHost: String
            val effectivePort: Int
            if (sshProfile != null) {
                tunnel = sshClientManager.openLocalPortForward(
                    profile = sshProfile,
                    remoteHost = profile.host,
                    remotePort = profile.port,
                    onUnknownHostKey = onUnknownHostKey
                )
                effectiveHost = tunnel.localHost
                effectivePort = tunnel.localPort
            } else {
                effectiveHost = profile.host.trim()
                effectivePort = profile.port
            }

            val password = if (profile.encryptedPassword.isNotBlank()) {
                KeystoreCryptoManager.decrypt(profile.encryptedPassword)
            } else ""
            val props = Properties().apply {
                if (profile.username.isNotBlank()) setProperty("user", profile.username.trim())
                if (password.isNotEmpty()) setProperty("password", password)
                setProperty("connectTimeout", "8000")
            }

            val jdbcUrl = when (profile.engine.uppercase()) {
                "POSTGRESQL" -> {
                    Class.forName("org.postgresql.Driver")
                    props.setProperty("ssl", "true")
                    // Enforce strict verify-full with Android-safe HostnameVerifier (avoids absent LdapName)
                    props.setProperty("sslmode", "verify-full")
                    props.setProperty("sslhostnameverifier", AndroidDefaultHostnameVerifier::class.java.name)
                    "jdbc:postgresql://$effectiveHost:$effectivePort/${profile.databaseName.trim()}"
                }
                "MYSQL", "MARIADB" -> {
                    Class.forName("org.mariadb.jdbc.Driver")
                    props.setProperty("useSsl", "true")
                    props.setProperty("trustServerCertificate", "false")
                    props.setProperty("sslMode", "verify-full")
                    props.setProperty("disableSslHostnameVerification", "false")
                    "jdbc:mariadb://$effectiveHost:$effectivePort/${profile.databaseName.trim()}"
                }
                else -> throw IllegalArgumentException("Unsupported SQL engine: ${profile.engine}")
            }

            DriverManager.setLoginTimeout(10)
            return DriverManager.getConnection(jdbcUrl, props).use { conn ->
                block(conn)
            }
        } finally {
            tunnel?.close()
        }
    }

    private suspend fun <T> withMongo(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean,
        block: (com.mongodb.client.MongoClient, String) -> T
    ): T {
        var tunnel: SshLocalTunnelHandle? = null
        try {
            val rawUri = if (profile.encryptedUri.isNotBlank()) {
                KeystoreCryptoManager.decrypt(profile.encryptedUri)
            } else ""
            val password = if (profile.encryptedPassword.isNotBlank()) {
                KeystoreCryptoManager.decrypt(profile.encryptedPassword)
            } else ""

            val effectiveUri = if (rawUri.isNotBlank()) {
                val resolved = MongoSrvDoHResolver.resolveIfSrv(rawUri)
                if (sshProfile != null) {
                    // When tunneling via SSH, rewrite single host:port to local forwarded port
                    tunnel = sshClientManager.openLocalPortForward(
                        profile = sshProfile,
                        remoteHost = profile.host.ifBlank { extractHostFromMongoUri(resolved) },
                        remotePort = profile.port.takeIf { it in 1..65535 } ?: 27017,
                        onUnknownHostKey = onUnknownHostKey
                    )
                    buildStandardMongoUri(
                        host = tunnel.localHost,
                        port = tunnel.localPort,
                        db = profile.databaseName,
                        user = profile.username,
                        pass = password
                    )
                } else {
                    resolved
                }
            } else {
                val targetHost: String
                val targetPort: Int
                if (sshProfile != null) {
                    tunnel = sshClientManager.openLocalPortForward(
                        profile = sshProfile,
                        remoteHost = profile.host.trim(),
                        remotePort = profile.port.takeIf { it in 1..65535 } ?: 27017,
                        onUnknownHostKey = onUnknownHostKey
                    )
                    targetHost = tunnel.localHost
                    targetPort = tunnel.localPort
                } else {
                    targetHost = profile.host.trim()
                    targetPort = profile.port.takeIf { it in 1..65535 } ?: 27017
                }
                buildStandardMongoUri(targetHost, targetPort, profile.databaseName, profile.username, password)
            }

            val connString = ConnectionString(effectiveUri)
            val defaultDb = connString.database.orEmpty().ifBlank { profile.databaseName.trim() }
            val settings = MongoClientSettings.builder()
                .applyConnectionString(connString)
                .applyToSocketSettings {
                    it.connectTimeout(8, TimeUnit.SECONDS)
                    it.readTimeout(10, TimeUnit.SECONDS)
                }
                .applyToClusterSettings {
                    it.serverSelectionTimeout(8, TimeUnit.SECONDS)
                }
                .applyToSslSettings {
                    // Strict TLS always enforced; never disable hostname validation
                    it.enabled(true)
                    it.invalidHostNameAllowed(false)
                    it.context(SSLContext.getDefault())
                }
                .build()

            return MongoClients.create(settings).use { client ->
                block(client, defaultDb)
            }
        } finally {
            tunnel?.close()
        }
    }

    private fun buildStandardMongoUri(
        host: String,
        port: Int,
        db: String,
        user: String,
        pass: String
    ): String {
        val creds = if (user.isNotBlank()) {
            val encUser = java.net.URLEncoder.encode(user.trim(), "UTF-8")
            val encPass = java.net.URLEncoder.encode(pass, "UTF-8")
            if (pass.isNotBlank()) "$encUser:$encPass@" else "$encUser@"
        } else ""
        val cleanDb = db.trim().ifBlank { "admin" }
        return "mongodb://$creds$host:$port/$cleanDb?tls=true"
    }

    private fun extractHostFromMongoUri(uri: String): String {
        val noScheme = uri.substringAfter("://")
        val afterAuth = noScheme.substringAfter('@', noScheme)
        val firstHostPort = afterAuth.substringBefore('/').substringBefore(',')
        return firstHostPort.substringBefore(':').trim()
    }

    private fun readResultSet(rs: java.sql.ResultSet, sql: String): SqlQueryResult {
        val meta = rs.metaData
        val colCount = meta.columnCount
        val columns = (1..colCount).map { meta.getColumnLabel(it) ?: "col_$it" }
        val rows = mutableListOf<List<String>>()
        while (rs.next() && rows.size < 100) {
            rows += (1..colCount).map { idx -> rs.getString(idx) ?: "NULL" }
        }
        return SqlQueryResult(columns = columns, rows = rows, appliedSql = sql)
    }

    private suspend fun logHistory(profile: DatabaseProfileEntity, status: String, detail: String) {
        connectionHistoryDao.insert(
            DatabaseConnectionHistoryEntity(
                profileId = profile.id,
                profileName = profile.name,
                engine = profile.engine,
                status = status,
                detail = detail
            )
        )
    }
}
