package com.example.data.remote

import com.example.data.local.ServerProfileEntity
import com.example.data.local.WebHostingDeploymentDao
import com.example.data.local.WebHostingDeploymentEntity
import java.nio.charset.StandardCharsets
import java.util.Base64

enum class LinuxPackageFamily {
    DEBIAN_APT,
    RHEL_DNF,
    ARCH_PACMAN,
    UNKNOWN
}

data class WebStackInspection(
    val osId: String,
    val osPrettyName: String,
    val packageFamily: LinuxPackageFamily,
    val hasPasswordlessSudo: Boolean,
    val apacheInstalled: Boolean,
    val apacheRunning: Boolean,
    val apacheServiceName: String,
    val phpInstalled: Boolean,
    val phpVersion: String,
    val phpExtensions: List<String>,
    val mariadbInstalled: Boolean,
    val mariadbRunning: Boolean,
    val mariadbServiceName: String,
    val vhosts: List<String>
)

data class InstallPlanStep(
    val id: String,
    val title: String,
    val command: String,
    val requiresSudo: Boolean,
    val description: String
)

data class WebHostingPlan(
    val distroSummary: String,
    val packageFamily: LinuxPackageFamily,
    val steps: List<InstallPlanStep>
)

data class CodeDiffSummary(
    val addedLines: Int,
    val removedLines: Int,
    val previewLines: List<String>
)

/**
 * Remote Linux Apache / PHP / MariaDB web hosting studio over verified SSH + SFTP.
 *
 * Strictly executes Apache/PHP/MariaDB on the user's authorized remote Linux VPS/VDS.
 * Never attempts to run Apache or PHP locally inside Android and never calls VpnService.protect().
 */
class WebHostingStudioRepository(
    private val sshClientManager: SshClientManager,
    private val remoteFileManager: RemoteFileManager,
    private val deploymentDao: WebHostingDeploymentDao
) {
    suspend fun inspectWebStack(
        profile: ServerProfileEntity,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): WebStackInspection {
        val sep = "___GOATXR_WEB___"
        val script = listOf(
            "cat /etc/os-release 2>/dev/null || uname -a",
            "echo '$sep'",
            "if sudo -n true 2>/dev/null; then echo 'SUDO_OK'; else echo 'SUDO_REQ'; fi",
            "echo '$sep'",
            "(command -v apache2 || command -v httpd || echo 'NONE'); systemctl is-active apache2 2>/dev/null || systemctl is-active httpd 2>/dev/null || echo 'inactive'",
            "echo '$sep'",
            "(php -v 2>/dev/null | head -n 1) || echo 'NONE'",
            "echo '$sep'",
            "(php -m 2>/dev/null | tr '\\n' ',') || echo ''",
            "echo '$sep'",
            "(command -v mariadbd || command -v mysqld || command -v mariadb || echo 'NONE'); systemctl is-active mariadb 2>/dev/null || systemctl is-active mysql 2>/dev/null || echo 'inactive'",
            "echo '$sep'",
            "(ls -1 /etc/apache2/sites-enabled /etc/httpd/conf.d 2>/dev/null | grep -v '000-default' || true)"
        ).joinToString("; ")

        val result = sshClientManager.executeCommand(
            profile = profile,
            command = script,
            timeoutMs = 15000,
            recordHistory = false,
            onUnknownHostKey = onUnknownHostKey
        )
        return parseInspectionOutput(result.stdout, sep)
    }

    suspend fun executeApprovedPlan(
        profile: ServerProfileEntity,
        plan: WebHostingPlan,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): List<SshCommandResult> {
        require(plan.steps.isNotEmpty()) { "Installation plan contains no commands to execute." }
        val outputs = mutableListOf<SshCommandResult>()
        for (step in plan.steps) {
            val res = sshClientManager.executeCommand(
                profile = profile,
                command = step.command,
                timeoutMs = 45000,
                recordHistory = true,
                onUnknownHostKey = onUnknownHostKey
            )
            outputs += res
            if (res.exitCode != 0) {
                deploymentDao.insert(
                    WebHostingDeploymentEntity(
                        sshProfileId = profile.id,
                        serverLabel = profile.name,
                        domain = "stack-install",
                        documentRoot = "/var/www/html",
                        lastAction = "INSTALL_PLAN:${step.id}",
                        status = "FAILED",
                        errorDetail = res.stderr.ifBlank { "Exit code ${res.exitCode}" }.take(400)
                    )
                )
                throw IllegalStateException("Step '${step.title}' failed (exit ${res.exitCode}): ${res.stderr}")
            }
        }
        deploymentDao.insert(
            WebHostingDeploymentEntity(
                sshProfileId = profile.id,
                serverLabel = profile.name,
                domain = "stack-install",
                documentRoot = "/var/www/html",
                lastAction = "INSTALL_PLAN_COMPLETE",
                status = "SUCCESS"
            )
        )
        return outputs
    }

    suspend fun controlService(
        profile: ServerProfileEntity,
        serviceName: String,
        action: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): SshCommandResult {
        val cleanService = serviceName.trim().lowercase()
        val cleanAction = action.trim().lowercase()
        require(cleanService in ALLOWED_SERVICES) { "Unsupported service target: $serviceName" }
        require(cleanAction in ALLOWED_SERVICE_ACTIONS) { "Unsupported service action: $action" }

        val cmd = if (cleanAction == "status") {
            "systemctl status $cleanService --no-pager -l 2>&1 || true"
        } else {
            "sudo -n systemctl $cleanAction $cleanService"
        }
        val res = sshClientManager.executeCommand(
            profile = profile,
            command = cmd,
            timeoutMs = 15000,
            recordHistory = true,
            onUnknownHostKey = onUnknownHostKey
        )
        deploymentDao.insert(
            WebHostingDeploymentEntity(
                sshProfileId = profile.id,
                serverLabel = profile.name,
                domain = cleanService,
                documentRoot = "-",
                lastAction = "SERVICE_${cleanAction.uppercase()}",
                status = if (res.exitCode == 0 || cleanAction == "status") "SUCCESS" else "FAILED",
                errorDetail = if (res.exitCode != 0 && cleanAction != "status") res.stderr.take(300) else ""
            )
        )
        return res
    }

    suspend fun createOrUpdateVhost(
        profile: ServerProfileEntity,
        domain: String,
        documentRoot: String,
        packageFamily: LinuxPackageFamily,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String {
        val safeDomain = validateDomain(domain)
        val safeDocRoot = RemotePathUtils.normalizeRemotePath(documentRoot)
        val vhostPath = if (packageFamily == LinuxPackageFamily.RHEL_DNF) {
            "/etc/httpd/conf.d/$safeDomain.conf"
        } else {
            "/etc/apache2/sites-available/$safeDomain.conf"
        }
        val backupPath = "$vhostPath.bak.${System.currentTimeMillis() / 1000L}"
        val configContent = buildApacheVhostConfig(safeDomain, safeDocRoot, packageFamily)
        val b64 = Base64.getEncoder().encodeToString(configContent.toByteArray(StandardCharsets.UTF_8))

        val enableAndTest = if (packageFamily == LinuxPackageFamily.RHEL_DNF) {
            "httpd -t && sudo -n systemctl reload httpd"
        } else {
            "sudo -n a2ensite ${RemotePathUtils.shellSingleQuote("$safeDomain.conf")} && sudo -n apache2ctl configtest && sudo -n systemctl reload apache2"
        }

        val cmd = buildString {
            append("sudo -n mkdir -p ${RemotePathUtils.shellSingleQuote(safeDocRoot)} && ")
            append("if [ -f ${RemotePathUtils.shellSingleQuote(vhostPath)} ]; then sudo -n cp -p ${RemotePathUtils.shellSingleQuote(vhostPath)} ${RemotePathUtils.shellSingleQuote(backupPath)}; fi && ")
            append("echo ${RemotePathUtils.shellSingleQuote(b64)} | base64 -d | sudo -n tee ${RemotePathUtils.shellSingleQuote(vhostPath)} >/dev/null && ")
            append(enableAndTest)
        }

        val res = sshClientManager.executeCommand(
            profile = profile,
            command = cmd,
            timeoutMs = 20000,
            recordHistory = true,
            onUnknownHostKey = onUnknownHostKey
        )
        if (res.exitCode != 0) {
            deploymentDao.insert(
                WebHostingDeploymentEntity(
                    sshProfileId = profile.id,
                    serverLabel = profile.name,
                    domain = safeDomain,
                    documentRoot = safeDocRoot,
                    vhostConfigBackupPath = backupPath,
                    lastAction = "VHOST_SAVE",
                    status = "FAILED",
                    errorDetail = res.stderr.take(300)
                )
            )
            throw IllegalStateException("VirtualHost update failed: ${res.stderr.ifBlank { res.stdout }}")
        }

        deploymentDao.insert(
            WebHostingDeploymentEntity(
                sshProfileId = profile.id,
                serverLabel = profile.name,
                domain = safeDomain,
                documentRoot = safeDocRoot,
                vhostConfigBackupPath = backupPath,
                lastAction = "VHOST_SAVE",
                status = "SUCCESS"
            )
        )
        return backupPath
    }

    suspend fun tailErrorLogs(
        profile: ServerProfileEntity,
        lines: Int = 80,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String {
        val count = lines.coerceIn(10, 200)
        val cmd = """
            echo "=== Apache / HTTPD Error Log ===";
            (tail -n $count /var/log/apache2/error.log 2>/dev/null || tail -n $count /var/log/httpd/error_log 2>/dev/null || echo "No Apache log readable for current user");
            echo "";
            echo "=== PHP-FPM Log ===";
            (tail -n $count /var/log/php*-fpm.log /var/log/php-fpm/error.log 2>/dev/null || echo "No PHP-FPM log present")
        """.trimIndent().replace("\n", " ")

        val res = sshClientManager.executeCommand(
            profile = profile,
            command = cmd,
            timeoutMs = 15000,
            recordHistory = false,
            onUnknownHostKey = onUnknownHostKey
        )
        return listOf(res.stdout, res.stderr).filter { it.isNotBlank() }.joinToString("\n")
    }

    suspend fun readRemoteCodeFile(
        profile: ServerProfileEntity,
        remotePath: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String {
        val safe = RemotePathUtils.normalizeRemotePath(remotePath)
        require(isSupportedCodeExtension(safe)) {
            "Unsupported code file extension. Supported: HTML, CSS, JS, PHP, JSON, XML, TXT, conf."
        }
        return remoteFileManager.readTextFile(
            profile = profile,
            remotePath = safe,
            onUnknownHostKey = onUnknownHostKey
        )
    }

    suspend fun saveRemoteCodeFileWithBackup(
        profile: ServerProfileEntity,
        remotePath: String,
        originalContent: String,
        updatedContent: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String {
        val safe = RemotePathUtils.normalizeRemotePath(remotePath)
        require(isSupportedCodeExtension(safe)) {
            "Unsupported code file extension."
        }
        val backupPath = "$safe.bak.${System.currentTimeMillis() / 1000L}"
        // Write timestamped backup BEFORE modifying remote code file
        if (originalContent.isNotEmpty()) {
            remoteFileManager.writeTextFile(profile, backupPath, originalContent, onUnknownHostKey)
        }
        remoteFileManager.writeTextFile(profile, safe, updatedContent, onUnknownHostKey)

        deploymentDao.insert(
            WebHostingDeploymentEntity(
                sshProfileId = profile.id,
                serverLabel = profile.name,
                domain = safe.substringAfterLast('/'),
                documentRoot = RemotePathUtils.parentDirectory(safe),
                vhostConfigBackupPath = backupPath,
                lastAction = "CODE_EDIT_SAVED",
                status = "SUCCESS"
            )
        )
        return backupPath
    }

    companion object {
        private val ALLOWED_SERVICES = setOf("apache2", "httpd", "mariadb", "mysql", "php-fpm")
        private val ALLOWED_SERVICE_ACTIONS = setOf("start", "stop", "restart", "reload", "status")
        private val DOMAIN_REGEX = Regex(
            "^([a-zA-Z0-9]([a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?\\.)+[a-zA-Z]{2,24}$|^localhost$"
        )
        private val SUPPORTED_EXTENSIONS = setOf(
            "html", "htm", "css", "js", "php", "json", "xml", "txt", "conf", "htaccess", "md", "sql"
        )

        fun validateDomain(rawDomain: String): String {
            val clean = rawDomain.trim().lowercase()
            require(DOMAIN_REGEX.matches(clean)) {
                "Invalid domain name '$rawDomain'. Enter a hostname like example.com or localhost."
            }
            return clean
        }

        fun isSupportedCodeExtension(path: String): Boolean {
            val name = path.substringAfterLast('/').lowercase()
            if (name == ".htaccess") return true
            val ext = name.substringAfterLast('.', "")
            return ext in SUPPORTED_EXTENSIONS
        }

        fun buildApacheVhostConfig(
            domain: String,
            documentRoot: String,
            packageFamily: LinuxPackageFamily = LinuxPackageFamily.DEBIAN_APT
        ): String {
            val safeDomain = validateDomain(domain)
            val safeRoot = RemotePathUtils.normalizeRemotePath(documentRoot)
            val logDir = if (packageFamily == LinuxPackageFamily.RHEL_DNF) "/var/log/httpd" else "\${APACHE_LOG_DIR}"
            return """
                <VirtualHost *:80>
                    ServerName $safeDomain
                    ServerAlias www.$safeDomain
                    DocumentRoot $safeRoot

                    <Directory $safeRoot>
                        Options Indexes FollowSymLinks
                        AllowOverride All
                        Require all granted
                    </Directory>

                    ErrorLog $logDir/${safeDomain}_error.log
                    CustomLog $logDir/${safeDomain}_access.log combined
                </VirtualHost>
            """.trimIndent() + "\n"
        }

        fun parseInspectionOutput(stdout: String, delimiter: String = "___GOATXR_WEB___"): WebStackInspection {
            val parts = stdout.split(delimiter).map { it.trim() }
            val osRaw = parts.getOrNull(0).orEmpty()
            val sudoRaw = parts.getOrNull(1).orEmpty()
            val apacheRaw = parts.getOrNull(2).orEmpty()
            val phpVerRaw = parts.getOrNull(3).orEmpty()
            val phpModRaw = parts.getOrNull(4).orEmpty()
            val dbRaw = parts.getOrNull(5).orEmpty()
            val vhostsRaw = parts.getOrNull(6).orEmpty()

            val osId = Regex("^ID=\"?([a-zA-Z0-9._-]+)\"?", RegexOption.MULTILINE)
                .find(osRaw)?.groupValues?.getOrNull(1)?.lowercase() ?: "linux"
            val osPretty = Regex("^PRETTY_NAME=\"?([^\n\"]+)\"?", RegexOption.MULTILINE)
                .find(osRaw)?.groupValues?.getOrNull(1) ?: osRaw.lines().firstOrNull().orEmpty().ifBlank { "Linux" }

            val family = when {
                osId in setOf("ubuntu", "debian", "kali", "linuxmint", "pop") || osRaw.contains("debian", true) -> LinuxPackageFamily.DEBIAN_APT
                osId in setOf("rhel", "centos", "rocky", "almalinux", "fedora") || osRaw.contains("fedora", true) -> LinuxPackageFamily.RHEL_DNF
                osId in setOf("arch", "manjaro", "endeavouros") -> LinuxPackageFamily.ARCH_PACMAN
                else -> LinuxPackageFamily.UNKNOWN
            }

            val apacheInstalled = !apacheRaw.startsWith("NONE") && (apacheRaw.contains("apache2") || apacheRaw.contains("httpd"))
            val apacheRunning = apacheRaw.lines().any { it.trim() == "active" }
            val apacheServiceName = if (family == LinuxPackageFamily.RHEL_DNF || apacheRaw.contains("httpd")) "httpd" else "apache2"

            val phpInstalled = phpVerRaw.isNotBlank() && !phpVerRaw.startsWith("NONE")
            val dbInstalled = !dbRaw.startsWith("NONE") && (dbRaw.contains("mariadb") || dbRaw.contains("mysql"))
            val dbRunning = dbRaw.lines().any { it.trim() == "active" }
            val dbServiceName = if (dbRaw.contains("mariadb")) "mariadb" else "mysql"

            val extensions = phpModRaw.split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("[") }

            val vhosts = vhostsRaw.lines().map { it.trim() }.filter { it.isNotBlank() }

            return WebStackInspection(
                osId = osId,
                osPrettyName = osPretty,
                packageFamily = family,
                hasPasswordlessSudo = sudoRaw.contains("SUDO_OK"),
                apacheInstalled = apacheInstalled,
                apacheRunning = apacheRunning,
                apacheServiceName = apacheServiceName,
                phpInstalled = phpInstalled,
                phpVersion = if (phpInstalled) phpVerRaw else "Not installed",
                phpExtensions = extensions,
                mariadbInstalled = dbInstalled,
                mariadbRunning = dbRunning,
                mariadbServiceName = dbServiceName,
                vhosts = vhosts
            )
        }

        fun buildInstallationPlan(inspection: WebStackInspection): WebHostingPlan {
            val steps = mutableListOf<InstallPlanStep>()
            when (inspection.packageFamily) {
                LinuxPackageFamily.DEBIAN_APT -> {
                    if (!inspection.apacheInstalled || !inspection.phpInstalled || !inspection.mariadbInstalled) {
                        steps += InstallPlanStep(
                            id = "apt_update",
                            title = "Update APT package index",
                            command = "sudo -n apt-get update",
                            requiresSudo = true,
                            description = "Refreshes Ubuntu/Debian package metadata before installing missing packages."
                        )
                        val pkgs = buildList {
                            if (!inspection.apacheInstalled) add("apache2")
                            if (!inspection.phpInstalled) {
                                add("php")
                                add("libapache2-mod-php")
                                add("php-mysql")
                                add("php-curl")
                                add("php-mbstring")
                            }
                            if (!inspection.mariadbInstalled) add("mariadb-server")
                        }
                        steps += InstallPlanStep(
                            id = "apt_install_lamp",
                            title = "Install ${pkgs.joinToString(", ")}",
                            command = "sudo -n DEBIAN_FRONTEND=noninteractive apt-get install -y ${pkgs.joinToString(" ")}",
                            requiresSudo = true,
                            description = "Installs missing Apache, PHP, and MariaDB packages with explicit approval."
                        )
                    }
                    steps += InstallPlanStep(
                        id = "apache_modules",
                        title = "Enable rewrite & SSL modules + start services",
                        command = "sudo -n a2enmod rewrite ssl && sudo -n systemctl enable --now apache2 mariadb",
                        requiresSudo = true,
                        description = "Enables clean URL rewriting, HTTPS module support, and starts Apache & MariaDB."
                    )
                }

                LinuxPackageFamily.RHEL_DNF -> {
                    if (!inspection.apacheInstalled || !inspection.phpInstalled || !inspection.mariadbInstalled) {
                        steps += InstallPlanStep(
                            id = "dnf_install_lamp",
                            title = "Install httpd, php, php-mysqlnd & mariadb-server",
                            command = "sudo -n dnf install -y httpd php php-mysqlnd php-mbstring mariadb-server",
                            requiresSudo = true,
                            description = "Installs Apache HTTPD, PHP runtime, and MariaDB on RHEL/Rocky/Alma."
                        )
                    }
                    steps += InstallPlanStep(
                        id = "dnf_enable_services",
                        title = "Enable and start httpd & mariadb",
                        command = "sudo -n systemctl enable --now httpd mariadb",
                        requiresSudo = true,
                        description = "Enables and starts web and database daemons."
                    )
                }

                LinuxPackageFamily.ARCH_PACMAN -> {
                    steps += InstallPlanStep(
                        id = "pacman_install",
                        title = "Install apache, php, php-apache & mariadb",
                        command = "sudo -n pacman -Sy --noconfirm apache php php-apache mariadb && sudo -n systemctl enable --now httpd mariadb",
                        requiresSudo = true,
                        description = "Installs and enables Apache, PHP, and MariaDB on Arch Linux."
                    )
                }

                LinuxPackageFamily.UNKNOWN -> {
                    steps += InstallPlanStep(
                        id = "manual_check",
                        title = "Inspect installed web binaries",
                        command = "which apache2 httpd php mariadbd mysqld 2>/dev/null || true",
                        requiresSudo = false,
                        description = "Distribution package manager was not auto-detected; read-only inspection only."
                    )
                }
            }

            return WebHostingPlan(
                distroSummary = inspection.osPrettyName,
                packageFamily = inspection.packageFamily,
                steps = steps
            )
        }

        fun computeLineDiffSummary(original: String, updated: String): CodeDiffSummary {
            val origLines = original.lines()
            val updLines = updated.lines()
            val origSet = origLines.toSet()
            val updSet = updLines.toSet()
            val preview = mutableListOf<String>()
            var added = 0
            var removed = 0

            origLines.forEach { line ->
                if (line !in updSet) {
                    removed++
                    if (preview.size < 40) preview += "- $line"
                }
            }
            updLines.forEach { line ->
                if (line !in origSet) {
                    added++
                    if (preview.size < 40) preview += "+ $line"
                }
            }
            return CodeDiffSummary(addedLines = added, removedLines = removed, previewLines = preview)
        }
    }
}
