package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GoatXrApplication
import com.example.data.local.ServerProfileEntity
import com.example.data.local.WebHostingDeploymentEntity
import com.example.data.remote.CodeDiffSummary
import com.example.data.remote.LinuxPackageFamily
import com.example.data.remote.RemoteFileManager
import com.example.data.remote.SshClientManager
import com.example.data.remote.SshHostKeyChallenge
import com.example.data.remote.WebHostingPlan
import com.example.data.remote.WebHostingStudioRepository
import com.example.data.remote.WebStackInspection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WebHostingUiState(
    val selectedSshProfileId: String? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorBanner: String? = null,
    val inspection: WebStackInspection? = null,
    val proposedPlan: WebHostingPlan? = null,
    val showPlanConfirmDialog: Boolean = false,
    val errorLogOutput: String = "",
    // Remote code editor
    val remoteFilePath: String = "/var/www/html/index.html",
    val originalFileContent: String = "",
    val editedFileContent: String = "",
    val pendingDiffPreview: CodeDiffSummary? = null,
    val showHtmlPreviewModal: Boolean = false
)

class WebHostingViewModel @JvmOverloads constructor(
    application: Application
) : AndroidViewModel(application) {
    private val app = application as GoatXrApplication
    private val db = app.database

    private val sshManager = SshClientManager(
        hostFingerprintDao = db.sshHostFingerprintDao(),
        serverProfileDao = db.serverProfileDao(),
        commandHistoryDao = db.terminalCommandHistoryDao()
    )
    private val fileManager = RemoteFileManager(
        sshClientManager = sshManager,
        transferHistoryDao = db.fileTransferHistoryDao()
    )
    private val repo = WebHostingStudioRepository(
        sshClientManager = sshManager,
        remoteFileManager = fileManager,
        deploymentDao = db.webHostingDeploymentDao()
    )

    val deployments: StateFlow<List<WebHostingDeploymentEntity>> = db.webHostingDeploymentDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(WebHostingUiState())
    val uiState: StateFlow<WebHostingUiState> = _uiState.asStateFlow()

    fun selectSshProfile(profileId: String) {
        _uiState.update { it.copy(selectedSshProfileId = profileId, errorBanner = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusMessage = null, errorBanner = null) }
    }

    fun inspectServerStack(profile: ServerProfileEntity, onUnknownHostKey: (SshHostKeyChallenge) -> Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.inspectWebStack(profile, onUnknownHostKey)
            }.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        inspection = info,
                        proposedPlan = null,
                        statusMessage = "Inspected ${info.osPrettyName} (${info.phpVersion})"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Failed to inspect remote web server")
                }
            }
        }
    }

    fun proposeInstallPlan() {
        val currentInspection = _uiState.value.inspection ?: WebStackInspection(
            osId = "ubuntu",
            osPrettyName = "Linux (Assumed Debian/Ubuntu)",
            packageFamily = LinuxPackageFamily.DEBIAN_APT,
            hasPasswordlessSudo = false,
            apacheInstalled = false,
            apacheRunning = false,
            apacheServiceName = "apache2",
            phpInstalled = false,
            phpVersion = "Not installed",
            phpExtensions = emptyList(),
            mariadbInstalled = false,
            mariadbRunning = false,
            mariadbServiceName = "mariadb",
            vhosts = emptyList()
        )
        val plan = WebHostingStudioRepository.buildInstallationPlan(currentInspection)
        _uiState.update { it.copy(proposedPlan = plan, showPlanConfirmDialog = false) }
    }

    fun requestPlanExecutionConfirmation() {
        if (_uiState.value.proposedPlan != null) {
            _uiState.update { it.copy(showPlanConfirmDialog = true) }
        }
    }

    fun dismissPlanConfirmDialog() {
        _uiState.update { it.copy(showPlanConfirmDialog = false) }
    }

    fun executeApprovedPlan(profile: ServerProfileEntity, onUnknownHostKey: (SshHostKeyChallenge) -> Boolean) {
        val plan = _uiState.value.proposedPlan ?: return
        _uiState.update { it.copy(showPlanConfirmDialog = false, isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            runCatching {
                repo.executeApprovedPlan(profile, plan, onUnknownHostKey)
                repo.inspectWebStack(profile, onUnknownHostKey)
            }.onSuccess { refreshed ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        inspection = refreshed,
                        proposedPlan = null,
                        statusMessage = "Approved installation plan executed on ${profile.host}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Plan execution failed")
                }
            }
        }
    }

    fun controlService(
        profile: ServerProfileEntity,
        serviceName: String,
        action: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                val res = repo.controlService(profile, serviceName, action, onUnknownHostKey)
                val refreshed = repo.inspectWebStack(profile, onUnknownHostKey)
                res to refreshed
            }.onSuccess { (res, refreshed) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        inspection = refreshed,
                        statusMessage = "$serviceName $action -> exit ${res.exitCode}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Service action failed")
                }
            }
        }
    }

    fun saveVhost(
        profile: ServerProfileEntity,
        domain: String,
        documentRoot: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val family = _uiState.value.inspection?.packageFamily ?: LinuxPackageFamily.DEBIAN_APT
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                val backupPath = repo.createOrUpdateVhost(profile, domain, documentRoot, family, onUnknownHostKey)
                val refreshed = repo.inspectWebStack(profile, onUnknownHostKey)
                backupPath to refreshed
            }.onSuccess { (backupPath, refreshed) ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        inspection = refreshed,
                        statusMessage = "VirtualHost updated for $domain (backup: $backupPath)"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Failed to update VirtualHost")
                }
            }
        }
    }

    fun fetchErrorLogs(profile: ServerProfileEntity, onUnknownHostKey: (SshHostKeyChallenge) -> Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.tailErrorLogs(profile, 80, onUnknownHostKey)
            }.onSuccess { logs ->
                _uiState.update { it.copy(isBusy = false, errorLogOutput = logs) }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Failed to fetch logs") }
            }
        }
    }

    fun updateRemoteFilePath(path: String) {
        _uiState.update { it.copy(remoteFilePath = path) }
    }

    fun updateEditedCode(code: String) {
        _uiState.update { it.copy(editedFileContent = code) }
    }

    fun loadRemoteCodeFile(profile: ServerProfileEntity, onUnknownHostKey: (SshHostKeyChallenge) -> Boolean) {
        val path = _uiState.value.remoteFilePath
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = null) }
            runCatching {
                repo.readRemoteCodeFile(profile, path, onUnknownHostKey)
            }.onSuccess { content ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        originalFileContent = content,
                        editedFileContent = content,
                        statusMessage = "Loaded $path"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Unable to read remote file") }
            }
        }
    }

    fun requestCodeSaveWithDiffPreview() {
        val state = _uiState.value
        val diff = WebHostingStudioRepository.computeLineDiffSummary(state.originalFileContent, state.editedFileContent)
        _uiState.update { it.copy(pendingDiffPreview = diff) }
    }

    fun dismissCodeDiffPreview() {
        _uiState.update { it.copy(pendingDiffPreview = null) }
    }

    fun confirmSaveRemoteCode(profile: ServerProfileEntity, onUnknownHostKey: (SshHostKeyChallenge) -> Boolean) {
        val state = _uiState.value
        _uiState.update { it.copy(pendingDiffPreview = null, isBusy = true, errorBanner = null) }
        viewModelScope.launch {
            runCatching {
                repo.saveRemoteCodeFileWithBackup(
                    profile = profile,
                    remotePath = state.remoteFilePath,
                    originalContent = state.originalFileContent,
                    updatedContent = state.editedFileContent,
                    onUnknownHostKey = onUnknownHostKey
                )
            }.onSuccess { backupPath ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        originalFileContent = state.editedFileContent,
                        statusMessage = "Saved ${state.remoteFilePath} (backup: $backupPath)"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, errorBanner = err.localizedMessage ?: "Failed to save remote file") }
            }
        }
    }

    fun setHtmlPreviewVisible(visible: Boolean) {
        _uiState.update { it.copy(showHtmlPreviewModal = visible) }
    }

    override fun onCleared() {
        super.onCleared()
        sshManager.disconnectAll()
    }
}
