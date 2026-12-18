package com.example.data.remote

import com.example.data.local.ServerProfileDao
import com.example.data.local.ServerProfileEntity
import com.example.data.local.SshHostFingerprintDao
import com.example.data.local.TerminalCommandHistoryDao
import com.example.data.local.TerminalCommandHistoryEntity
import com.example.data.model.DiagnosticRedactor
import com.example.security.KeystoreCryptoManager
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

data class CommandRiskAssessment(
    val requiresSudo: Boolean,
    val isDestructive: Boolean,
    val warningReason: String? = null
)

data class SshCommandResult(
    val command: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val usedSudo: Boolean,
    val durationMs: Long
)

data class LinuxSystemInfo(
    val kernel: String,
    val osRelease: String,
    val uptime: String,
    val memorySummary: String,
    val diskSummary: String,
    val networkInterfaces: String,
    val runningServices: String,
    val topProcesses: String
)

class SshLocalTunnelHandle(
    val localHost: String,
    val localPort: Int,
    private val closeAction: () -> Unit
) : AutoCloseable {
    override fun close() {
        runCatching { closeAction() }
    }
}

/**
 * Multi-session SSH2 client backed by mwiede JSch with strict Room-persisted TOFU
 * host-key verification, Keystore-encrypted credentials, Linux system inspector,
 * destructive/privileged command classification, and local port forwarding.
 *
 * NOTE: Ordinary SSH sockets are never wrapped with VpnService.protect().
 */
class SshClientManager(
    private val hostFingerprintDao: SshHostFingerprintDao,
    private val serverProfileDao: ServerProfileDao,
    private val commandHistoryDao: TerminalCommandHistoryDao
) {
    private val activeSessions = ConcurrentHashMap<String, Session>()

    fun isSessionConnected(profileId: String): Boolean {
        val session = activeSessions[profileId] ?: return false
        return session.isConnected
    }

    fun activeSessionIds(): Set<String> =
        activeSessions.entries.filter { it.value.isConnected }.map { it.key }.toSet()

    fun disconnect(profileId: String) {
        activeSessions.remove(profileId)?.let { session ->
            runCatching { session.disconnect() }
        }
    }

    fun disconnectAll() {
        val keys = activeSessions.keys.toList()
        keys.forEach { disconnect(it) }
    }

    suspend fun ensureConnectedSession(
        profile: ServerProfileEntity,
        connectTimeoutMs: Int = 8000,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Session = withContext(Dispatchers.IO) {
        val existing = activeSessions[profile.id]
        if (existing != null && existing.isConnected) {
            return@withContext existing
        }
        existing?.let { runCatching { it.disconnect() } }

        val session = createVerifiedSession(
            profile = profile,
            connectTimeoutMs = connectTimeoutMs,
            onUnknownHostKey = onUnknownHostKey
        )
        activeSessions[profile.id] = session
        serverProfileDao.upsert(profile.copy(lastConnectedAt = System.currentTimeMillis()))
        session
    }

    fun createVerifiedSession(
        profile: ServerProfileEntity,
        connectTimeoutMs: Int = 8000,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Session {
        val host = profile.host.trim()
        require(host.isNotBlank()) { "SSH host cannot be empty" }
        val port = profile.port.takeIf { it in 1..65535 } ?: 22
        val username = profile.username.trim()
        require(username.isNotBlank()) { "SSH username cannot be empty" }

        val jsch = JSch()
        jsch.hostKeyRepository = SshHostKeyVerifier.createRepository(
            dao = hostFingerprintDao,
            port = port,
            onUnknownHost = onUnknownHostKey
        )

        if (profile.usePrivateKey && profile.encryptedPrivateKey.isNotBlank()) {
            val privateKeyPem = KeystoreCryptoManager.decrypt(profile.encryptedPrivateKey)
            require(privateKeyPem.isNotBlank()) { "Unable to decrypt SSH private key from Keystore" }
            val passphrase = if (profile.encryptedPassphrase.isNotBlank()) {
                KeystoreCryptoManager.decrypt(profile.encryptedPassphrase).toByteArray(StandardCharsets.UTF_8)
            } else {
                null
            }
            jsch.addIdentity(
                "goatxr_${profile.id}",
                privateKeyPem.toByteArray(StandardCharsets.UTF_8),
                null,
                passphrase
            )
        }

        val session = jsch.getSession(username, host, port)
        val config = Properties().apply {
            // Strictly require HostKeyRepository approval; never auto-add unknown or changed keys
            put("StrictHostKeyChecking", "yes")
            put("PreferredAuthentications", if (profile.usePrivateKey) "publickey,keyboard-interactive,password" else "password,keyboard-interactive,publickey")
        }
        session.setConfig(config)

        if (profile.encryptedPassword.isNotBlank()) {
            val password = KeystoreCryptoManager.decrypt(profile.encryptedPassword)
            if (password.isNotEmpty()) {
                session.setPassword(password)
            }
        }

        session.timeout = connectTimeoutMs.coerceIn(3000, 30000)
        session.connect(connectTimeoutMs.coerceIn(3000, 30000))
        return session
    }

    suspend fun executeCommand(
        profile: ServerProfileEntity,
        command: String,
        timeoutMs: Int = 15000,
        recordHistory: Boolean = true,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): SshCommandResult = withContext(Dispatchers.IO) {
        val trimmed = command.trim()
        require(trimmed.isNotEmpty()) { "Command cannot be empty" }
        require(trimmed.none { it == '\u0000' }) { "Null byte prohibited in SSH command" }

        val session = ensureConnectedSession(profile, timeoutMs.coerceAtMost(15000), onUnknownHostKey)
        val risk = assessCommandRisk(trimmed)
        val start = System.currentTimeMillis()
        val channel = session.openChannel("exec") as ChannelExec
        val stdoutBuffer = ByteArrayOutputStream()
        val stderrBuffer = ByteArrayOutputStream()
        try {
            channel.setCommand(trimmed)
            channel.inputStream = null
            channel.setErrStream(stderrBuffer)
            val input = channel.inputStream
            channel.connect(timeoutMs.coerceIn(3000, 30000))

            val tmp = ByteArray(4096)
            val deadline = System.currentTimeMillis() + timeoutMs.coerceIn(3000, 45000)
            while (true) {
                while (input.available() > 0) {
                    val read = input.read(tmp, 0, tmp.size)
                    if (read < 0) break
                    stdoutBuffer.write(tmp, 0, read)
                }
                if (channel.isClosed) {
                    if (input.available() > 0) continue
                    break
                }
                if (System.currentTimeMillis() > deadline) {
                    throw java.net.SocketTimeoutException("SSH command timed out after ${timeoutMs}ms")
                }
                Thread.sleep(40)
            }

            val exitCode = channel.exitStatus
            val durationMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            if (recordHistory) {
                commandHistoryDao.insert(
                    TerminalCommandHistoryEntity(
                        profileId = profile.id,
                        profileName = profile.name,
                        redactedCommand = DiagnosticRedactor.redact(trimmed),
                        exitCode = exitCode
                    )
                )
            }
            SshCommandResult(
                command = trimmed,
                stdout = stdoutBuffer.toString(StandardCharsets.UTF_8.name()).trimEnd(),
                stderr = stderrBuffer.toString(StandardCharsets.UTF_8.name()).trimEnd(),
                exitCode = exitCode,
                usedSudo = risk.requiresSudo,
                durationMs = durationMs
            )
        } finally {
            runCatching { channel.disconnect() }
        }
    }

    suspend fun inspectLinuxSystem(
        profile: ServerProfileEntity,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): LinuxSystemInfo {
        val delimiter = "___GOATXR_SECTION___"
        val probeScript = listOf(
            "uname -srm",
            "echo '$delimiter'",
            "(cat /etc/os-release 2>/dev/null | head -n 6) || uname -a",
            "echo '$delimiter'",
            "uptime -p 2>/dev/null || uptime",
            "echo '$delimiter'",
            "free -h 2>/dev/null || head -n 4 /proc/meminfo",
            "echo '$delimiter'",
            "df -h -x tmpfs -x devtmpfs 2>/dev/null || df -h",
            "echo '$delimiter'",
            "ip -br a 2>/dev/null || ifconfig 2>/dev/null || echo 'ip/ifconfig unavailable'",
            "echo '$delimiter'",
            "(systemctl list-units --type=service --state=running --no-pager 2>/dev/null | head -n 16) || echo 'systemd unavailable'",
            "echo '$delimiter'",
            "ps -eo pid,comm,%cpu,%mem --sort=-%cpu 2>/dev/null | head -n 12"
        ).joinToString("; ")

        val result = executeCommand(
            profile = profile,
            command = probeScript,
            timeoutMs = 15000,
            recordHistory = false,
            onUnknownHostKey = onUnknownHostKey
        )
        val parts = result.stdout.split(delimiter).map { it.trim() }
        fun part(index: Int): String = parts.getOrNull(index).orEmpty().ifBlank { "Unavailable" }

        return LinuxSystemInfo(
            kernel = part(0),
            osRelease = part(1),
            uptime = part(2),
            memorySummary = part(3),
            diskSummary = part(4),
            networkInterfaces = part(5),
            runningServices = part(6),
            topProcesses = part(7)
        )
    }

    suspend fun openLocalPortForward(
        profile: ServerProfileEntity,
        remoteHost: String,
        remotePort: Int,
        connectTimeoutMs: Int = 10000,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): SshLocalTunnelHandle = withContext(Dispatchers.IO) {
        val cleanRemoteHost = remoteHost.trim()
        require(cleanRemoteHost.isNotBlank()) { "Tunnel remote target host cannot be empty" }
        require(remotePort in 1..65535) { "Tunnel remote target port invalid: $remotePort" }

        val dedicatedSession = createVerifiedSession(
            profile = profile,
            connectTimeoutMs = connectTimeoutMs,
            onUnknownHostKey = onUnknownHostKey
        )
        val assignedPort = dedicatedSession.setPortForwardingL("127.0.0.1", 0, cleanRemoteHost, remotePort)
        SshLocalTunnelHandle(
            localHost = "127.0.0.1",
            localPort = assignedPort,
            closeAction = {
                runCatching { dedicatedSession.delPortForwardingL("127.0.0.1", assignedPort) }
                runCatching { dedicatedSession.disconnect() }
            }
        )
    }

    companion object {
        private val DESTRUCTIVE_PATTERNS = listOf(
            Regex("""\brm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+|\s+/)""", RegexOption.IGNORE_CASE),
            Regex("""\bmkfs(\.\w+)?\b""", RegexOption.IGNORE_CASE),
            Regex("""\bdd\s+if=""", RegexOption.IGNORE_CASE),
            Regex("""\b(shutdown|reboot|poweroff|halt|init\s+[06])\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(fdisk|parted|wipefs|lvremove|vgremove|pvremove)\b""", RegexOption.IGNORE_CASE),
            Regex("""\bchmod\s+-R\s+777\s+/""", RegexOption.IGNORE_CASE),
            Regex("""\biptables\s+-F\b|\bufw\s+disable\b""", RegexOption.IGNORE_CASE),
            Regex("""\bkill\s+-9\s+1\b|:\(\)\s*\{""", RegexOption.IGNORE_CASE),
            Regex("""\buserdel\b|\bgroupdel\b""", RegexOption.IGNORE_CASE),
            Regex("""\bsystemctl\s+(stop|disable|mask)\b""", RegexOption.IGNORE_CASE),
            Regex(""">\s*/dev/(sd|nvme|vd|hd|mmcblk)""", RegexOption.IGNORE_CASE),
            Regex("""\bDROP\s+(DATABASE|TABLE|SCHEMA)\b""", RegexOption.IGNORE_CASE)
        )

        private val SUDO_PATTERNS = listOf(
            Regex("""(^|\s|;|&|\|)sudo\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(apt|apt-get|dnf|yum|pacman|zypper)\s+(install|remove|purge|upgrade)\b""", RegexOption.IGNORE_CASE),
            Regex("""\bsystemctl\s+(start|stop|restart|reload|enable|disable)\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(a2ensite|a2dissite|a2enmod|apache2ctl|ufw)\b""", RegexOption.IGNORE_CASE),
            Regex("""/etc/(apache2|httpd|nginx|php|mysql|mariadb)""", RegexOption.IGNORE_CASE)
        )

        fun assessCommandRisk(command: String): CommandRiskAssessment {
            val trimmed = command.trim()
            val destructive = DESTRUCTIVE_PATTERNS.any { it.containsMatchIn(trimmed) }
            val sudo = SUDO_PATTERNS.any { it.containsMatchIn(trimmed) }
            val reason = when {
                destructive && sudo -> "Privileged (sudo) and potentially destructive system modification command"
                destructive -> "Potentially destructive command (file deletion, disk write, or service stop)"
                sudo -> "Requires elevated privileges (sudo/root)"
                else -> null
            }
            return CommandRiskAssessment(
                requiresSudo = sudo,
                isDestructive = destructive,
                warningReason = reason
            )
        }
    }
}
