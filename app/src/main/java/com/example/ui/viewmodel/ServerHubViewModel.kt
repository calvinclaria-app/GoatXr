package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoatXrApplication
import com.example.data.local.FileTransferHistoryEntity
import com.example.data.local.ServerProfileEntity
import com.example.data.local.SshHostFingerprintEntity
import com.example.data.local.TerminalCommandHistoryEntity
import com.example.data.remote.CommandRiskAssessment
import com.example.data.remote.LinuxSystemInfo
import com.example.data.remote.RdpCapabilityState
import com.example.data.remote.RdpEngineAdapter
import com.example.data.remote.RdpProbeResult
import com.example.data.remote.RemoteFileEntry
import com.example.data.remote.RemoteFileManager
import com.example.data.remote.RemotePathUtils
import com.example.data.remote.SshClientManager
import com.example.data.remote.SshHostKeyChallenge
import com.example.data.remote.SshHostKeyChangedException
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class TerminalOutputLine(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isError: Boolean = false,
    val isMeta: Boolean = false
)

data class PendingRiskCommand(
    val profile: ServerProfileEntity,
    val command: String,
    val risk: CommandRiskAssessment
)

data class ServerHubUiState(
    val selectedProfileId: String? = null,
    val activeSshSessionIds: Set<String> = emptySet(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorBanner: String? = null,
    // Terminal
    val terminalLines: List<TerminalOutputLine> = emptyList(),
    val linuxSystemInfo: LinuxSystemInfo? = null,
    val pendingRiskCommand: PendingRiskCommand? = null,
    // File manager
    val currentRemotePath: String = "/",
    val remoteFiles: List<RemoteFileEntry> = emptyList(),
    val transferBytes: Long = 0L,
    val transferLabel: String? = null,
    // Security TOFU prompts
    val pendingHostKeyChallenge: SshHostKeyChallenge? = null,
    val hostKeyMismatchAlert: SshHostKeyChangedException? = null,
    // RDP
    val rdpCapability: RdpCapabilityState = RdpEngineAdapter.inspectCapability(),
    val lastRdpProbe: RdpProbeResult? = null
)

class ServerHubViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {
    private val app = application as GoatXrApplication
    private val db = app.database

    val sshClientManager = SshClientManager(
        hostFingerprintDao = db.sshHostFingerprintDao(),
        serverProfileDao = db.serverProfileDao(),
        commandHistoryDao = db.terminalCommandHistoryDao()
    )

    private val remoteFileManager = RemoteFileManager(
        sshClientManager = sshClientManager,
        transferHistoryDao = db.fileTransferHistoryDao()
    )

    val serverProfiles: StateFlow<List<ServerProfileEntity>> = db.serverProfileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trustedHostKeys: StateFlow<List<SshHostFingerprintEntity>> = db.sshHostFingerprintDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val commandHistory: StateFlow<List<TerminalCommandHistoryEntity>> = db.terminalCommandHistoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transferHistory: StateFlow<List<FileTransferHistoryEntity>> = db.fileTransferHistoryDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(ServerHubUiState())
    val uiState: StateFlow<ServerHubUiState> = _uiState.asStateFlow()

    @Volatile
    private var pendingHostKeyDeferred: CompletableDeferred<Boolean>? = null
    private var activeTransferCancelFlag = AtomicBoolean(false)
    private var activeTransferJob: Job? = null

    fun selectProfile(profileId: String) {
        _uiState.update { it.copy(selectedProfileId = profileId, errorBanner = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusMessage = null, errorBanner = null) }
    }

    fun dismissHostKeyMismatchAlert() {
        _uiState.update { it.copy(hostKeyMismatchAlert = null) }
    }

    fun resolveHostKeyChallenge(trusted: Boolean) {
        pendingHostKeyDeferred?.complete(trusted)
        pendingHostKeyDeferred = null
        _uiState.update { it.copy(pendingHostKeyChallenge = null) }
    }

    fun promptUnknownHostKeyBlocking(challenge: SshHostKeyChallenge): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingHostKeyDeferred = deferred
        _uiState.update { it.copy(pendingHostKeyChallenge = challenge) }
        return runBlocking {
            val result = withTimeoutOrNull(60_000L) { deferred.await() } ?: false
            if (_uiState.value.pendingHostKeyChallenge == challenge) {
                _uiState.update { it.copy(pendingHostKeyChallenge = null) }
            }
            result
        }
    }

    fun saveServerProfile(
        existing: ServerProfileEntity?,
        name: String,
        protocol: String,
        host: String,
        port: Int,
        username: String,
        plainPassword: String,
        plainPrivateKey: String,
        plainPassphrase: String,
        usePrivateKey: Boolean,
        allowInsecurePlainFtp: Boolean,
        rdpResolution: String,
        notes: String
    ) {
        val cleanHost = host.trim()
        if (cleanHost.isBlank() || port !in 1..65535) {
            _uiState.update { it.copy(errorBanner = "Invalid server host or port") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val encPass = when {
                plainPassword.isNotBlank() -> KeystoreCryptoManager.encrypt(plainPassword)
                existing != null -> existing.encryptedPassword
                else -> ""
            }
            val encKey = when {
                plainPrivateKey.isNotBlank() -> KeystoreCryptoManager.encrypt(plainPrivateKey)
                existing != null -> existing.encryptedPrivateKey
                else -> ""
            }
            val encPassphrase = when {
                plainPassphrase.isNotBlank() -> KeystoreCryptoManager.encrypt(plainPassphrase)
                existing != null -> existing.encryptedPassphrase
                else -> ""
            }
            val entity = (existing ?: ServerProfileEntity(
                name = name.trim().ifBlank { "$protocol • $cleanHost" },
                protocol = protocol.uppercase(),
                host = cleanHost,
                port = port
            )).copy(
                name = name.trim().ifBlank { "$protocol • $cleanHost" },
                protocol = protocol.uppercase(),
                host = cleanHost,
                port = port,
                username = username.trim(),
                encryptedPassword = encPass,
                encryptedPrivateKey = encKey,
                encryptedPassphrase = encPassphrase,
                usePrivateKey = usePrivateKey,
                allowInsecurePlainFtp = if (protocol.equals("FTP", true)) allowInsecurePlainFtp else false,
                strictTlsVerify = true,
                rdpResolution = rdpResolution,
                notes = notes.trim()
            )
            db.serverProfileDao().upsert(entity)
            _uiState.update {
                it.copy(
                    selectedProfileId = entity.id,
                    statusMessage = "Saved ${entity.name} (credentials encrypted with Android Keystore AES-256-GCM)."
                )
            }
        }
    }

    fun deleteServerProfile(profileId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            sshClientManager.disconnect(profileId)
            db.serverProfileDao().deleteById(profileId)
            _uiState.update { state ->
                state.copy(
                    selectedProfileId = if (state.selectedProfileId == profileId) null else state.selectedProfileId,
                    activeSshSessionIds = sshClientManager.activeSessionIds()
                )
            }
        }
    }

    fun removeTrustedHostKey(hostPort: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.sshHostFingerprintDao().deleteByHostPort(hostPort)
        }
    }

    fun connectSshSession(profile: ServerProfileEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                sshClientManager.ensureConnectedSession(
                    profile = profile,
                    onUnknownHostKey = ::promptUnknownHostKeyBlocking
                )
            }.onSuccess {
                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        selectedProfileId = profile.id,
                        activeSshSessionIds = sshClientManager.activeSessionIds(),
                        terminalLines = state.terminalLines + TerminalOutputLine(
                            text = "Connected to ${profile.username}@${profile.host}:${profile.port} (TOFU verified)",
                            isMeta = true
                        )
                    )
                }
            }.onFailure { err ->
                handleRemoteFailure(err)
            }
        }
    }

    fun disconnectSshSession(profileId: String) {
        sshClientManager.disconnect(profileId)
        _uiState.update { state ->
            state.copy(
                activeSshSessionIds = sshClientManager.activeSessionIds(),
                terminalLines = state.terminalLines + TerminalOutputLine(
                    text = "SSH session disconnected.",
                    isMeta = true
                )
            )
        }
    }

    fun submitTerminalCommand(profile: ServerProfileEntity, rawCommand: String, confirmedRisk: Boolean = false) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return

        val risk = SshClientManager.assessCommandRisk(cmd)
        if ((risk.isDestructive || risk.requiresSudo) && !confirmedRisk) {
            _uiState.update {
                it.copy(pendingRiskCommand = PendingRiskCommand(profile, cmd, risk))
            }
            return
        }

        _uiState.update {
            it.copy(
                pendingRiskCommand = null,
                isBusy = true,
                errorBanner = null,
                terminalLines = it.terminalLines + TerminalOutputLine(text = "$ $cmd", isMeta = true)
            )
        }

        viewModelScope.launch {
            runCatching {
                sshClientManager.executeCommand(
                    profile = profile,
                    command = cmd,
                    onUnknownHostKey = ::promptUnknownHostKeyBlocking
                )
            }.onSuccess { res ->
                val newLines = mutableListOf<TerminalOutputLine>()
                if (res.stdout.isNotBlank()) {
                    newLines += TerminalOutputLine(text = res.stdout)
                }
                if (res.stderr.isNotBlank()) {
                    newLines += TerminalOutputLine(text = res.stderr, isError = true)
                }
                newLines += TerminalOutputLine(
                    text = "[exit=${res.exitCode} • ${res.durationMs}ms${if (res.usedSudo) " • elevated/sudo" else ""}]",
                    isMeta = true,
                    isError = res.exitCode != 0
                )
                _uiState.update { state ->
                    state.copy(
                        isBusy = false,
                        activeSshSessionIds = sshClientManager.activeSessionIds(),
                        terminalLines = (state.terminalLines + newLines).takeLast(160)
                    )
                }
            }.onFailure { err ->
                _uiState.update { state ->
                    state.copy(
                        terminalLines = (state.terminalLines + TerminalOutputLine(
                            text = err.localizedMessage ?: "SSH command failed",
                            isError = true
                        )).takeLast(160)
                    )
                }
                handleRemoteFailure(err)
            }
        }
    }

    fun dismissPendingRiskCommand() {
        _uiState.update { it.copy(pendingRiskCommand = null) }
    }

    fun clearTerminalOutput(profileId: String?) {
        _uiState.update { it.copy(terminalLines = emptyList()) }
        if (profileId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                db.terminalCommandHistoryDao().clearForProfile(profileId)
            }
        }
    }

    fun inspectLinuxSystem(profile: ServerProfileEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                sshClientManager.inspectLinuxSystem(profile, ::promptUnknownHostKeyBlocking)
            }.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeSshSessionIds = sshClientManager.activeSessionIds(),
                        linuxSystemInfo = info
                    )
                }
            }.onFailure { err ->
                handleRemoteFailure(err)
            }
        }
    }

    // --- Remote File Manager (SFTP / FTPS / opt-in FTP) ---

    fun browseDirectory(profile: ServerProfileEntity, targetDir: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.listDirectory(profile, targetDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        activeSshSessionIds = sshClientManager.activeSessionIds(),
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries
                    )
                }
            }.onFailure { err ->
                handleRemoteFailure(err)
            }
        }
    }

    fun createRemoteFolder(profile: ServerProfileEntity, currentDir: String, folderName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.createDirectory(profile, currentDir, folderName, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Folder created: $folderName"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun createRemoteFile(profile: ServerProfileEntity, currentDir: String, fileName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.createEmptyFile(profile, currentDir, fileName, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "File created: $fileName"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun renameRemoteEntry(profile: ServerProfileEntity, entry: RemoteFileEntry, newName: String) {
        val currentDir = RemotePathUtils.parentDirectory(entry.path)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.renameEntry(profile, entry.path, newName, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Renamed to $newName"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun copyRemoteEntry(profile: ServerProfileEntity, entry: RemoteFileEntry, copyName: String) {
        val currentDir = RemotePathUtils.parentDirectory(entry.path)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.copyFile(profile, entry.path, copyName, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Copied to $copyName"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun deleteRemoteEntry(profile: ServerProfileEntity, entry: RemoteFileEntry) {
        val currentDir = RemotePathUtils.parentDirectory(entry.path)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.deleteEntry(profile, entry.path, entry.isDirectory, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Deleted ${entry.name}"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun chmodRemoteEntry(profile: ServerProfileEntity, entry: RemoteFileEntry, octalMode: String) {
        val currentDir = RemotePathUtils.parentDirectory(entry.path)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                remoteFileManager.chmodEntry(profile, entry.path, octalMode, ::promptUnknownHostKeyBlocking)
                remoteFileManager.listDirectory(profile, currentDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Updated permissions ($octalMode)"
                    )
                }
            }.onFailure { err -> handleRemoteFailure(err) }
        }
    }

    fun uploadFromUri(context: Context, profile: ServerProfileEntity, remoteDir: String, uri: Uri, displayName: String) {
        activeTransferJob?.cancel()
        activeTransferCancelFlag = AtomicBoolean(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, transferBytes = 0L, transferLabel = "Uploading $displayName", errorBanner = null) }
            runCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open selected local file")
                input.use { stream ->
                    remoteFileManager.uploadFromStream(
                        profile = profile,
                        remoteDir = remoteDir,
                        fileName = displayName,
                        inputStream = stream,
                        cancelFlag = activeTransferCancelFlag,
                        onProgress = { bytes -> _uiState.update { it.copy(transferBytes = bytes) } },
                        onUnknownHostKey = ::promptUnknownHostKeyBlocking
                    )
                }
                remoteFileManager.listDirectory(profile, remoteDir, ::promptUnknownHostKeyBlocking)
            }.onSuccess { (resolvedDir, entries) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        transferLabel = null,
                        currentRemotePath = resolvedDir,
                        remoteFiles = entries,
                        statusMessage = "Uploaded $displayName"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(transferLabel = null) }
                handleRemoteFailure(err)
            }
        }
    }

    fun downloadToUri(context: Context, profile: ServerProfileEntity, entry: RemoteFileEntry, targetUri: Uri) {
        activeTransferJob?.cancel()
        activeTransferCancelFlag = AtomicBoolean(false)
        activeTransferJob = viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, transferBytes = 0L, transferLabel = "Downloading ${entry.name}", errorBanner = null) }
            runCatching {
                val out = context.contentResolver.openOutputStream(targetUri)
                    ?: throw IllegalStateException("Cannot open destination document")
                out.use { stream ->
                    remoteFileManager.downloadToStream(
                        profile = profile,
                        remoteFilePath = entry.path,
                        localDisplayName = entry.name,
                        outputStream = stream,
                        cancelFlag = activeTransferCancelFlag,
                        onProgress = { bytes -> _uiState.update { it.copy(transferBytes = bytes) } },
                        onUnknownHostKey = ::promptUnknownHostKeyBlocking
                    )
                }
            }.onSuccess { bytes ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        transferLabel = null,
                        statusMessage = "Downloaded ${entry.name} ($bytes bytes)"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(transferLabel = null) }
                handleRemoteFailure(err)
            }
        }
    }

    fun cancelActiveTransfer() {
        activeTransferCancelFlag.set(true)
        activeTransferJob?.cancel()
        _uiState.update { it.copy(isBusy = false, transferLabel = null, statusMessage = "Transfer cancelled.") }
    }

    fun probeRdp(profile: ServerProfileEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            val result = RdpEngineAdapter.probeRdpEndpoint(profile.host, profile.port)
            _uiState.update { it.copy(isBusy = false, lastRdpProbe = result) }
        }
    }

    private fun handleRemoteFailure(err: Throwable) {
        val mismatch = generateSequence(err) { it.cause }
            .filterIsInstance<SshHostKeyChangedException>()
            .firstOrNull()
        _uiState.update {
            it.copy(
                isBusy = false,
                hostKeyMismatchAlert = mismatch,
                errorBanner = mismatch?.localizedMessage ?: err.localizedMessage ?: "Remote server operation failed"
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        sshClientManager.disconnectAll()
    }
}
