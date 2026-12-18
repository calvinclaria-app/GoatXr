package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoatXrApplication
import com.example.data.local.DatabaseConnectionHistoryEntity
import com.example.data.local.DatabaseProfileEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.remote.DatabaseManagerRepository
import com.example.data.remote.DatabaseQueryGuard
import com.example.data.remote.DbOperationSafety
import com.example.data.remote.MongoCollectionInfo
import com.example.data.remote.MongoPageResult
import com.example.data.remote.SqlQueryResult
import com.example.data.remote.SqlTableInfo
import com.example.data.remote.SshClientManager
import com.example.data.remote.SshHostKeyChallenge
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DatabaseCenterUiState(
    val selectedProfileId: String? = null,
    val readOnlyUnlocked: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorBanner: String? = null,
    val sqlTables: List<SqlTableInfo> = emptyList(),
    val selectedTableName: String? = null,
    val sqlPage: Int = 0,
    val sqlResult: SqlQueryResult? = null,
    val pendingDestructiveSql: String? = null,
    val mongoCollections: List<MongoCollectionInfo> = emptyList(),
    val selectedMongoCollection: MongoCollectionInfo? = null,
    val mongoFilterJson: String = "{}",
    val mongoPage: Int = 0,
    val mongoPageResult: MongoPageResult? = null,
    val pendingDeleteDocId: String? = null
)

class DatabaseCenterViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {
    private val app = application as GoatXrApplication
    private val db = app.database

    private val internalSshManager = SshClientManager(
        hostFingerprintDao = db.sshHostFingerprintDao(),
        serverProfileDao = db.serverProfileDao(),
        commandHistoryDao = db.terminalCommandHistoryDao()
    )

    private val repo = DatabaseManagerRepository(
        sshClientManager = internalSshManager,
        dbProfileDao = db.databaseProfileDao(),
        connectionHistoryDao = db.databaseConnectionHistoryDao()
    )

    val dbProfiles: StateFlow<List<DatabaseProfileEntity>> = db.databaseProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionHistory: StateFlow<List<DatabaseConnectionHistoryEntity>> = db.databaseConnectionHistoryDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(DatabaseCenterUiState())
    val uiState: StateFlow<DatabaseCenterUiState> = _uiState.asStateFlow()

    fun selectProfile(profileId: String) {
        _uiState.update {
            DatabaseCenterUiState(
                selectedProfileId = profileId,
                readOnlyUnlocked = false // Always reset to safe Read-Only default when switching profiles
            )
        }
    }

    fun setReadOnlyUnlocked(unlocked: Boolean) {
        _uiState.update { it.copy(readOnlyUnlocked = unlocked) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusMessage = null, errorBanner = null) }
    }

    fun saveDatabaseProfile(
        existing: DatabaseProfileEntity?,
        name: String,
        engine: String,
        host: String,
        port: Int,
        databaseName: String,
        username: String,
        plainPassword: String,
        plainUri: String,
        sshTunnelProfileId: String?,
        notes: String
    ) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank() && plainUri.isBlank() && existing?.encryptedUri.isNullOrBlank()) {
            _uiState.update { it.copy(errorBanner = "Provide a database host or connection URI") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val encPass = when {
                plainPassword.isNotBlank() -> KeystoreCryptoManager.encrypt(plainPassword)
                existing != null -> existing.encryptedPassword
                else -> ""
            }
            val encUri = when {
                plainUri.isNotBlank() -> KeystoreCryptoManager.encrypt(plainUri)
                existing != null -> existing.encryptedUri
                else -> ""
            }
            val entity = (existing ?: DatabaseProfileEntity(
                name = name.trim().ifBlank { "$engine • ${cleanHost.ifBlank { "Cluster" }}" },
                engine = engine.uppercase(),
                host = cleanHost,
                port = port
            )).copy(
                name = name.trim().ifBlank { "$engine • ${cleanHost.ifBlank { "Cluster" }}" },
                engine = engine.uppercase(),
                host = cleanHost,
                port = port,
                databaseName = databaseName.trim(),
                username = username.trim(),
                encryptedPassword = encPass,
                encryptedUri = encUri,
                useTls = true,
                strictCertVerify = true, // Always enforced; never allow bypass
                sshTunnelProfileId = sshTunnelProfileId,
                readOnlyDefault = true,
                notes = notes.trim()
            )
            db.databaseProfileDao().upsert(entity)
            _uiState.update {
                it.copy(
                    selectedProfileId = entity.id,
                    readOnlyUnlocked = false,
                    statusMessage = "Saved ${entity.name} with strict TLS & Keystore encryption."
                )
            }
        }
    }

    fun deleteDatabaseProfile(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.databaseProfileDao().deleteById(profileId)
            _uiState.update { state ->
                if (state.selectedProfileId == profileId) DatabaseCenterUiState() else state
            }
        }
    }

    fun connectAndInspectObjects(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.testConnectionAndListObjects(profile, sshProfile, onUnknownHostKey)
            }.onSuccess { (tables, mongoCols) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        sqlTables = tables,
                        mongoCollections = mongoCols,
                        selectedTableName = tables.firstOrNull()?.name,
                        selectedMongoCollection = mongoCols.firstOrNull(),
                        statusMessage = if (profile.engine.equals("MONGODB", true)) {
                            "Connected: ${mongoCols.size} collection(s)"
                        } else {
                            "Connected: ${tables.size} table(s)"
                        }
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Database connection failed")
                }
            }
        }
    }

    fun loadSqlTablePage(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        page: Int,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val safePage = page.coerceAtLeast(0)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null, selectedTableName = tableName, sqlPage = safePage) }
            runCatching {
                repo.fetchSqlTableRows(profile, sshProfile, tableName, safePage, 25, onUnknownHostKey)
            }.onSuccess { result ->
                _uiState.update { it.copy(isBusy = false, sqlResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Query failed") }
            }
        }
    }

    fun runSqlQuery(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        rawSql: String,
        confirmedDestructive: Boolean = false,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val check = DatabaseQueryGuard.inspectSql(rawSql)
        if (check.errorReason != null) {
            _uiState.update { it.copy(errorBanner = check.errorReason) }
            return
        }
        val state = _uiState.value
        if (check.safety != DbOperationSafety.SAFE_READ && !state.readOnlyUnlocked) {
            _uiState.update { it.copy(errorBanner = "Database is in Read-Only mode. Unlock Write Operations first.") }
            return
        }
        if (check.safety == DbOperationSafety.DESTRUCTIVE_REQUIRES_CONFIRM && !confirmedDestructive) {
            _uiState.update { it.copy(pendingDestructiveSql = rawSql) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null, pendingDestructiveSql = null) }
            runCatching {
                repo.executeSqlQuery(profile, sshProfile, rawSql, state.readOnlyUnlocked, confirmedDestructive, onUnknownHostKey)
            }.onSuccess { result ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        sqlResult = result,
                        statusMessage = result.message.ifBlank { "${result.rows.size} row(s) returned" }
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "SQL error") }
            }
        }
    }

    fun dismissDestructiveSqlPrompt() {
        _uiState.update { it.copy(pendingDestructiveSql = null) }
    }

    fun insertSqlRow(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        columnValues: LinkedHashMap<String, String>,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val unlocked = _uiState.value.readOnlyUnlocked
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.insertSqlRow(profile, sshProfile, tableName, columnValues, unlocked, onUnknownHostKey)
            }.onSuccess { count ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Inserted $count row(s) into $tableName") }
                loadSqlTablePage(profile, sshProfile, tableName, _uiState.value.sqlPage, onUnknownHostKey)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Insert failed") }
            }
        }
    }

    fun deleteSqlRow(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        tableName: String,
        keyColumn: String,
        keyValue: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val unlocked = _uiState.value.readOnlyUnlocked
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.deleteSqlRowByPrimaryColumn(profile, sshProfile, tableName, keyColumn, keyValue, unlocked, true, onUnknownHostKey)
            }.onSuccess { count ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Deleted $count row(s)") }
                loadSqlTablePage(profile, sshProfile, tableName, _uiState.value.sqlPage, onUnknownHostKey)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Delete failed") }
            }
        }
    }

    // --- MongoDB Actions ---

    fun updateMongoFilter(filterJson: String) {
        _uiState.update { it.copy(mongoFilterJson = filterJson) }
    }

    fun loadMongoPage(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        col: MongoCollectionInfo,
        page: Int,
        filterJson: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val safePage = page.coerceAtLeast(0)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    errorBanner = null,
                    selectedMongoCollection = col,
                    mongoPage = safePage,
                    mongoFilterJson = filterJson
                )
            }
            runCatching {
                repo.queryMongoDocuments(profile, sshProfile, col.database, col.collection, filterJson, safePage, 20, onUnknownHostKey)
            }.onSuccess { result ->
                _uiState.update { it.copy(isBusy = false, mongoPageResult = result) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "MongoDB query failed") }
            }
        }
    }

    fun insertMongoDocument(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        col: MongoCollectionInfo,
        docJson: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val unlocked = _uiState.value.readOnlyUnlocked
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.insertMongoDocument(profile, sshProfile, col.database, col.collection, docJson, unlocked, onUnknownHostKey)
            }.onSuccess {
                _uiState.update { it.copy(isBusy = false, statusMessage = "Document inserted into ${col.collection}") }
                loadMongoPage(profile, sshProfile, col, _uiState.value.mongoPage, _uiState.value.mongoFilterJson, onUnknownHostKey)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "MongoDB insert failed") }
            }
        }
    }

    fun replaceMongoDocument(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        col: MongoCollectionInfo,
        idString: String,
        updatedJson: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val unlocked = _uiState.value.readOnlyUnlocked
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.replaceMongoDocument(profile, sshProfile, col.database, col.collection, idString, updatedJson, unlocked, onUnknownHostKey)
            }.onSuccess { modified ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Updated $modified document(s)") }
                loadMongoPage(profile, sshProfile, col, _uiState.value.mongoPage, _uiState.value.mongoFilterJson, onUnknownHostKey)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "MongoDB update failed") }
            }
        }
    }

    fun requestDeleteMongoDoc(idString: String) {
        _uiState.update { it.copy(pendingDeleteDocId = idString) }
    }

    fun dismissDeleteMongoDoc() {
        _uiState.update { it.copy(pendingDeleteDocId = null) }
    }

    fun confirmDeleteMongoDoc(
        profile: DatabaseProfileEntity,
        sshProfile: ServerProfileEntity?,
        col: MongoCollectionInfo,
        idString: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val unlocked = _uiState.value.readOnlyUnlocked
        _uiState.update { it.copy(pendingDeleteDocId = null, isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            runCatching {
                repo.deleteMongoDocument(profile, sshProfile, col.database, col.collection, idString, unlocked, true, onUnknownHostKey)
            }.onSuccess { deleted ->
                _uiState.update { it.copy(isBusy = false, statusMessage = "Deleted $deleted document(s)") }
                loadMongoPage(profile, sshProfile, col, _uiState.value.mongoPage, _uiState.value.mongoFilterJson, onUnknownHostKey)
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "MongoDB delete failed") }
            }
        }
    }
}
