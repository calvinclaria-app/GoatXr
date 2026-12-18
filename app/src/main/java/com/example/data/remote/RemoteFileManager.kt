package com.example.data.remote

import com.example.data.local.FileTransferHistoryDao
import com.example.data.local.FileTransferHistoryEntity
import com.example.data.local.ServerProfileEntity
import com.example.security.KeystoreCryptoManager
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.SftpProgressMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class RemoteFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val permissions: String,
    val modifiedEpochMs: Long
)

/**
 * Remote file management supporting:
 * - SFTP over verified TOFU SSH2
 * - FTPS over strict TLS (system TrustManager + HttpsURLConnection default hostname verifier)
 * - Plain FTP (blocked unless profile.allowInsecurePlainFtp == true)
 */
class RemoteFileManager(
    private val sshClientManager: SshClientManager,
    private val transferHistoryDao: FileTransferHistoryDao
) {
    suspend fun listDirectory(
        profile: ServerProfileEntity,
        directoryPath: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Pair<String, List<RemoteFileEntry>> = withContext(Dispatchers.IO) {
        val targetDir = RemotePathUtils.normalizeRemotePath(directoryPath.ifBlank { "/" })
        when (profile.protocol.uppercase()) {
            "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { sftp ->
                val resolved = if (directoryPath.isBlank()) {
                    RemotePathUtils.normalizeRemotePath(sftp.pwd())
                } else {
                    targetDir
                }
                @Suppress("UNCHECKED_CAST")
                val entries = (sftp.ls(resolved) as java.util.Vector<ChannelSftp.LsEntry>)
                    .filter { it.filename != "." && it.filename != ".." }
                    .map { item ->
                        RemoteFileEntry(
                            name = item.filename,
                            path = RemotePathUtils.joinRemotePath(resolved, item.filename),
                            isDirectory = item.attrs.isDir,
                            sizeBytes = item.attrs.size,
                            permissions = item.attrs.permissionsString ?: "",
                            modifiedEpochMs = item.attrs.mTime.toLong() * 1000L
                        )
                    }
                    .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                resolved to entries
            }

            "FTPS", "FTP" -> withFtpClient(profile) { client ->
                val resolved = if (directoryPath.isBlank()) {
                    RemotePathUtils.normalizeRemotePath(client.printWorkingDirectory() ?: "/")
                } else {
                    if (!client.changeWorkingDirectory(targetDir)) {
                        throw IllegalStateException("FTP directory not accessible: $targetDir (${client.replyString.trim()})")
                    }
                    targetDir
                }
                val entries = client.listFiles(resolved)
                    .filter { it != null && it.name != "." && it.name != ".." }
                    .map { file ->
                        RemoteFileEntry(
                            name = file.name,
                            path = RemotePathUtils.joinRemotePath(resolved, file.name),
                            isDirectory = file.isDirectory,
                            sizeBytes = file.size.coerceAtLeast(0L),
                            permissions = "${if (file.isDirectory) "d" else "-"}rwx",
                            modifiedEpochMs = file.timestamp?.timeInMillis ?: 0L
                        )
                    }
                    .sortedWith(compareByDescending<RemoteFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                resolved to entries
            }

            else -> throw IllegalArgumentException("Unsupported file protocol: ${profile.protocol}")
        }
    }

    suspend fun uploadFromStream(
        profile: ServerProfileEntity,
        remoteDir: String,
        fileName: String,
        inputStream: InputStream,
        cancelFlag: AtomicBoolean,
        onProgress: (Long) -> Unit,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = withContext(Dispatchers.IO) {
        val safePath = RemotePathUtils.joinRemotePath(remoteDir, fileName)
        var totalBytes = 0L
        try {
            when (profile.protocol.uppercase()) {
                "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { sftp ->
                    val monitor = object : SftpProgressMonitor {
                        override fun init(op: Int, src: String?, dest: String?, max: Long) {}
                        override fun count(count: Long): Boolean {
                            totalBytes += count
                            onProgress(totalBytes)
                            return !cancelFlag.get()
                        }
                        override fun end() {}
                    }
                    sftp.put(inputStream, safePath, monitor, ChannelSftp.OVERWRITE)
                }

                "FTPS", "FTP" -> withFtpClient(profile) { client ->
                    client.storeFileStream(safePath)?.use { out ->
                        totalBytes = copyStreamWithCancel(inputStream, out, cancelFlag, onProgress)
                    } ?: throw IllegalStateException("FTP upload stream rejected: ${client.replyString.trim()}")
                    if (!client.completePendingCommand()) {
                        throw IllegalStateException("FTP upload failed: ${client.replyString.trim()}")
                    }
                }

                else -> throw IllegalArgumentException("Unsupported file protocol: ${profile.protocol}")
            }
            if (cancelFlag.get()) throw InterruptedException("Transfer cancelled by user")
            logHistory(profile, "UPLOAD", safePath, fileName, totalBytes, "SUCCESS", "")
            safePath
        } catch (t: Throwable) {
            val status = if (cancelFlag.get() || t is InterruptedException) "CANCELLED" else "FAILED"
            logHistory(profile, "UPLOAD", safePath, fileName, totalBytes, status, t.localizedMessage ?: "Upload failed")
            throw t
        }
    }

    suspend fun downloadToStream(
        profile: ServerProfileEntity,
        remoteFilePath: String,
        localDisplayName: String,
        outputStream: OutputStream,
        cancelFlag: AtomicBoolean,
        onProgress: (Long) -> Unit,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): Long = withContext(Dispatchers.IO) {
        val safePath = RemotePathUtils.normalizeRemotePath(remoteFilePath)
        var totalBytes = 0L
        try {
            when (profile.protocol.uppercase()) {
                "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { sftp ->
                    sftp.get(safePath).use { input ->
                        totalBytes = copyStreamWithCancel(input, outputStream, cancelFlag, onProgress)
                    }
                }

                "FTPS", "FTP" -> withFtpClient(profile) { client ->
                    client.retrieveFileStream(safePath)?.use { input ->
                        totalBytes = copyStreamWithCancel(input, outputStream, cancelFlag, onProgress)
                    } ?: throw IllegalStateException("FTP download rejected: ${client.replyString.trim()}")
                    if (!client.completePendingCommand()) {
                        throw IllegalStateException("FTP download failed: ${client.replyString.trim()}")
                    }
                }

                else -> throw IllegalArgumentException("Unsupported file protocol: ${profile.protocol}")
            }
            if (cancelFlag.get()) throw InterruptedException("Transfer cancelled by user")
            logHistory(profile, "DOWNLOAD", safePath, localDisplayName, totalBytes, "SUCCESS", "")
            totalBytes
        } catch (t: Throwable) {
            val status = if (cancelFlag.get() || t is InterruptedException) "CANCELLED" else "FAILED"
            logHistory(profile, "DOWNLOAD", safePath, localDisplayName, totalBytes, status, t.localizedMessage ?: "Download failed")
            throw t
        }
    }

    suspend fun readTextFile(
        profile: ServerProfileEntity,
        remotePath: String,
        maxBytes: Int = 512 * 1024,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = withContext(Dispatchers.IO) {
        val out = ByteArrayOutputStream()
        val cancel = AtomicBoolean(false)
        downloadToStream(
            profile = profile,
            remoteFilePath = remotePath,
            localDisplayName = remotePath.substringAfterLast('/'),
            outputStream = out,
            cancelFlag = cancel,
            onProgress = { transferred ->
                if (transferred > maxBytes) {
                    cancel.set(true)
                }
            },
            onUnknownHostKey = onUnknownHostKey
        )
        out.toString(Charsets.UTF_8.name())
    }

    suspend fun writeTextFile(
        profile: ServerProfileEntity,
        remotePath: String,
        content: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) {
        val safe = RemotePathUtils.normalizeRemotePath(remotePath)
        val parent = RemotePathUtils.parentDirectory(safe)
        val name = safe.substringAfterLast('/')
        uploadFromStream(
            profile = profile,
            remoteDir = parent,
            fileName = name,
            inputStream = ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)),
            cancelFlag = AtomicBoolean(false),
            onProgress = {},
            onUnknownHostKey = onUnknownHostKey
        )
    }

    suspend fun createDirectory(
        profile: ServerProfileEntity,
        parentDir: String,
        folderName: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = withContext(Dispatchers.IO) {
        val safePath = RemotePathUtils.joinRemotePath(parentDir, folderName)
        when (profile.protocol.uppercase()) {
            "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { it.mkdir(safePath) }
            "FTPS", "FTP" -> withFtpClient(profile) { client ->
                if (!client.makeDirectory(safePath)) {
                    throw IllegalStateException("FTP mkdir failed: ${client.replyString.trim()}")
                }
            }
            else -> throw IllegalArgumentException("Unsupported protocol")
        }
        logHistory(profile, "CREATE", safePath, folderName, 0L, "SUCCESS", "")
        safePath
    }

    suspend fun createEmptyFile(
        profile: ServerProfileEntity,
        parentDir: String,
        fileName: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = uploadFromStream(
        profile = profile,
        remoteDir = parentDir,
        fileName = fileName,
        inputStream = ByteArrayInputStream(ByteArray(0)),
        cancelFlag = AtomicBoolean(false),
        onProgress = {},
        onUnknownHostKey = onUnknownHostKey
    )

    suspend fun renameEntry(
        profile: ServerProfileEntity,
        currentPath: String,
        newName: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = withContext(Dispatchers.IO) {
        val oldSafe = RemotePathUtils.normalizeRemotePath(currentPath)
        val newSafe = RemotePathUtils.joinRemotePath(RemotePathUtils.parentDirectory(oldSafe), newName)
        when (profile.protocol.uppercase()) {
            "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { it.rename(oldSafe, newSafe) }
            "FTPS", "FTP" -> withFtpClient(profile) { client ->
                if (!client.rename(oldSafe, newSafe)) {
                    throw IllegalStateException("FTP rename failed: ${client.replyString.trim()}")
                }
            }
            else -> throw IllegalArgumentException("Unsupported protocol")
        }
        logHistory(profile, "RENAME", newSafe, newName, 0L, "SUCCESS", "")
        newSafe
    }

    suspend fun copyFile(
        profile: ServerProfileEntity,
        sourcePath: String,
        destinationFileName: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ): String = withContext(Dispatchers.IO) {
        val srcSafe = RemotePathUtils.normalizeRemotePath(sourcePath)
        val dstSafe = RemotePathUtils.joinRemotePath(RemotePathUtils.parentDirectory(srcSafe), destinationFileName)
        val buffer = ByteArrayOutputStream()
        downloadToStream(
            profile = profile,
            remoteFilePath = srcSafe,
            localDisplayName = destinationFileName,
            outputStream = buffer,
            cancelFlag = AtomicBoolean(false),
            onProgress = {},
            onUnknownHostKey = onUnknownHostKey
        )
        val bytes = buffer.toByteArray()
        uploadFromStream(
            profile = profile,
            remoteDir = RemotePathUtils.parentDirectory(dstSafe),
            fileName = destinationFileName,
            inputStream = ByteArrayInputStream(bytes),
            cancelFlag = AtomicBoolean(false),
            onProgress = {},
            onUnknownHostKey = onUnknownHostKey
        )
        logHistory(profile, "COPY", dstSafe, destinationFileName, bytes.size.toLong(), "SUCCESS", "")
        dstSafe
    }

    suspend fun deleteEntry(
        profile: ServerProfileEntity,
        targetPath: String,
        isDirectory: Boolean,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) = withContext(Dispatchers.IO) {
        val safePath = RemotePathUtils.normalizeRemotePath(targetPath)
        require(safePath != "/") { "Refusing to delete root directory '/'" }
        when (profile.protocol.uppercase()) {
            "SFTP", "SSH" -> withSftp(profile, onUnknownHostKey) { sftp ->
                if (isDirectory) sftp.rmdir(safePath) else sftp.rm(safePath)
            }
            "FTPS", "FTP" -> withFtpClient(profile) { client ->
                val ok = if (isDirectory) client.removeDirectory(safePath) else client.deleteFile(safePath)
                if (!ok) throw IllegalStateException("FTP delete failed: ${client.replyString.trim()}")
            }
            else -> throw IllegalArgumentException("Unsupported protocol")
        }
        logHistory(profile, "DELETE", safePath, safePath.substringAfterLast('/'), 0L, "SUCCESS", "")
    }

    suspend fun chmodEntry(
        profile: ServerProfileEntity,
        targetPath: String,
        octalMode: String,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean
    ) = withContext(Dispatchers.IO) {
        val safePath = RemotePathUtils.normalizeRemotePath(targetPath)
        val permissions = RemotePathUtils.validateOctalChmod(octalMode)
        if (profile.protocol.uppercase() !in setOf("SFTP", "SSH")) {
            throw UnsupportedOperationException("POSIX chmod is supported on SFTP/SSH sessions")
        }
        withSftp(profile, onUnknownHostKey) { sftp ->
            sftp.chmod(permissions, safePath)
        }
        logHistory(profile, "CHMOD", safePath, octalMode, 0L, "SUCCESS", "")
    }

    private suspend fun <T> withSftp(
        profile: ServerProfileEntity,
        onUnknownHostKey: (SshHostKeyChallenge) -> Boolean,
        block: (ChannelSftp) -> T
    ): T {
        val session = sshClientManager.ensureConnectedSession(profile, onUnknownHostKey = onUnknownHostKey)
        val channel = session.openChannel("sftp") as ChannelSftp
        try {
            channel.connect(12000)
            return block(channel)
        } finally {
            runCatching { channel.disconnect() }
        }
    }

    private fun <T> withFtpClient(
        profile: ServerProfileEntity,
        block: (FTPClient) -> T
    ): T {
        val isPlain = profile.protocol.equals("FTP", ignoreCase = true)
        if (isPlain && !profile.allowInsecurePlainFtp) {
            throw SecurityException(
                "Plain unencrypted FTP is blocked by default. Enable explicit plain-FTP consent on the profile or switch to SFTP/FTPS."
            )
        }

        val host = profile.host.trim()
        require(host.isNotBlank()) { "FTP/FTPS host cannot be empty" }
        val port = profile.port.takeIf { it in 1..65535 } ?: 21

        val client: FTPClient = if (!isPlain) {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as KeyStore?)
            }
            val x509 = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
                ?: throw SecurityException("System X509TrustManager unavailable for strict FTPS verification")

            FTPSClient("TLS", port == 990).apply {
                // Enforce strict TLS certificate and hostname verification; never auto-trust
                trustManager = x509
                hostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
                isEndpointCheckingEnabled = true
            }
        } else {
            FTPClient()
        }

        client.connectTimeout = 10000
        client.defaultTimeout = 12000
        try {
            client.connect(host, port)
            if (!FTPReply.isPositiveCompletion(client.replyCode)) {
                throw IllegalStateException("FTP server refused connection: ${client.replyString.trim()}")
            }
            if (client is FTPSClient) {
                client.execPBSZ(0)
                client.execPROT("P")
            }
            val user = profile.username.ifBlank { "anonymous" }
            val pass = if (profile.encryptedPassword.isNotBlank()) {
                KeystoreCryptoManager.decrypt(profile.encryptedPassword)
            } else ""
            if (!client.login(user, pass)) {
                throw SecurityException("FTP/FTPS login rejected: ${client.replyString.trim()}")
            }
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            return block(client)
        } finally {
            runCatching {
                if (client.isConnected) {
                    client.logout()
                    client.disconnect()
                }
            }
        }
    }

    private fun copyStreamWithCancel(
        input: InputStream,
        output: OutputStream,
        cancelFlag: AtomicBoolean,
        onProgress: (Long) -> Unit
    ): Long {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            if (cancelFlag.get()) {
                throw InterruptedException("Transfer cancelled by user")
            }
            val read = input.read(buf)
            if (read < 0) break
            output.write(buf, 0, read)
            total += read
            onProgress(total)
        }
        output.flush()
        return total
    }

    private suspend fun logHistory(
        profile: ServerProfileEntity,
        direction: String,
        remotePath: String,
        localName: String,
        bytes: Long,
        status: String,
        errorDetail: String
    ) {
        transferHistoryDao.insert(
            FileTransferHistoryEntity(
                profileId = profile.id,
                profileName = profile.name,
                protocol = profile.protocol,
                direction = direction,
                remotePath = remotePath,
                localName = localName,
                bytesTransferred = bytes,
                status = status,
                errorDetail = errorDetail
            )
        )
    }
}
