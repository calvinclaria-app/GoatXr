package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.FileUploadMetadataEntity
import com.example.data.local.GoatXrDatabase
import com.example.data.local.LocalFileMetadataEntity
import com.example.data.local.ProxyProfileEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ImportCandidate
import com.example.data.model.ImportPreviewResult
import com.example.data.model.ProtocolType
import com.example.data.model.ServerSourceType
import com.example.data.model.VerificationStatus
import com.example.data.remote.ProfileImportParser
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

data class SafeZipEntryInfo(
    val entryName: String,
    val extension: String,
    val uncompressedSize: Long
)

sealed interface ZipInspectionResult {
    data class Safe(
        val entries: List<SafeZipEntryInfo>,
        val totalUncompressedBytes: Long
    ) : ZipInspectionResult

    data class Blocked(val reason: String) : ZipInspectionResult
}

data class FileConfigInspectionResult(
    val fileName: String,
    val extension: String,
    val sha256: String,
    val sizeBytes: Long,
    val isDuplicateFile: Boolean,
    val maskedPreview: String,
    val rawConfigText: String,
    val importPreview: ImportPreviewResult
)

sealed interface FileImportOutcome {
    data class SavedAttachment(val entity: LocalFileMetadataEntity) : FileImportOutcome
    data class DuplicateSkipped(val existingName: String, val sha256: String) : FileImportOutcome
    data class InspectedConfig(val inspection: FileConfigInspectionResult) : FileImportOutcome
    data class Rejected(val reason: String) : FileImportOutcome
}

object FileCenterPolicy {
    const val MAX_ATTACHMENT_BYTES: Long = 10L * 1024L * 1024L // 10 MiB
    const val MAX_CONFIG_BYTES: Long = 2L * 1024L * 1024L // 2 MiB
    const val MAX_ZIP_ENTRIES: Int = 32
    const val MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES: Long = 10L * 1024L * 1024L // 10 MiB

    val ALLOWED_ATTACHMENT_EXTENSIONS = setOf("pdf", "png", "jpg", "jpeg", "txt", "csv", "zip")
    val ALLOWED_CONFIG_EXTENSIONS = setOf("ovpn", "conf", "json", "txt", "wg")
    val BLOCKED_EXECUTABLE_EXTENSIONS = setOf("apk", "dex", "so", "sh", "exe", "bat", "cmd", "msi", "jar", "zip")

    fun extractSafeExtension(fileName: String): String {
        val clean = fileName.substringAfterLast('/').substringAfterLast('\\')
        return clean.substringAfterLast('.', "").lowercase().trim()
    }

    fun sanitizeFileName(rawName: String, fallback: String = "document.bin"): String {
        val stripped = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "")
            .replace(Regex("[<>:\"|?*]"), "_")
            .trim()
        return stripped.ifBlank { fallback }.take(120)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object ZipFileInspector {
    fun inspectZipBytes(zipBytes: ByteArray): ZipInspectionResult {
        if (zipBytes.isEmpty()) return ZipInspectionResult.Blocked("ZIP archive is empty.")
        if (zipBytes.size > FileCenterPolicy.MAX_ATTACHMENT_BYTES) {
            return ZipInspectionResult.Blocked("ZIP archive exceeds 10 MiB limit.")
        }

        val sandboxRoot = File("/virtual_zip_root").canonicalFile
        val entries = mutableListOf<SafeZipEntryInfo>()
        var totalUncompressed = 0L

        return try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                val buf = ByteArray(8192)
                var entry = zis.nextEntry
                while (entry != null) {
                    val rawName = entry.name.orEmpty()
                    if (rawName.contains('\u0000') ||
                        rawName.startsWith("/") ||
                        rawName.startsWith("\\") ||
                        rawName.contains("..") ||
                        Regex("^[A-Za-z]:").containsMatchIn(rawName)
                    ) {
                        return ZipInspectionResult.Blocked("Blocked unsafe ZIP path (Zip-Slip protection): $rawName")
                    }

                    val canonicalTarget = File(sandboxRoot, rawName).canonicalFile
                    val rootPrefix = sandboxRoot.path + File.separator
                    if (!canonicalTarget.path.startsWith(rootPrefix) && canonicalTarget != sandboxRoot) {
                        return ZipInspectionResult.Blocked("Blocked path traversal outside archive sandbox: $rawName")
                    }

                    if (!entry.isDirectory) {
                        if (entries.size >= FileCenterPolicy.MAX_ZIP_ENTRIES) {
                            return ZipInspectionResult.Blocked("ZIP exceeds maximum ${FileCenterPolicy.MAX_ZIP_ENTRIES} files (zip bomb protection).")
                        }
                        val ext = FileCenterPolicy.extractSafeExtension(rawName)
                        if (ext in FileCenterPolicy.BLOCKED_EXECUTABLE_EXTENSIONS) {
                            return ZipInspectionResult.Blocked("Blocked nested archive or executable inside ZIP (.$ext): $rawName")
                        }

                        var entryRead = 0L
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            entryRead += n
                            totalUncompressed += n
                            if (totalUncompressed > FileCenterPolicy.MAX_ZIP_TOTAL_UNCOMPRESSED_BYTES) {
                                return ZipInspectionResult.Blocked("ZIP uncompressed contents exceed 10 MiB safety cap (zip bomb protection).")
                            }
                        }

                        entries.add(
                            SafeZipEntryInfo(
                                entryName = rawName,
                                extension = ext,
                                uncompressedSize = entryRead
                            )
                        )
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (entries.isEmpty()) {
                ZipInspectionResult.Blocked("ZIP contains no readable files.")
            } else {
                ZipInspectionResult.Safe(entries = entries, totalUncompressedBytes = totalUncompressed)
            }
        } catch (e: Exception) {
            ZipInspectionResult.Blocked("Invalid or corrupt ZIP archive: ${e.localizedMessage ?: "unreadable"}")
        }
    }
}

class FileCenterRepository(
    private val context: Context,
    private val db: GoatXrDatabase
) {
    private val sandboxDir: File by lazy {
        File(context.filesDir, "goatxr_file_center").apply { mkdirs() }
    }

    fun observeFiles(): Flow<List<LocalFileMetadataEntity>> = db.localFileMetadataDao().observeAll()

    fun observeUploadMetadata(): Flow<List<FileUploadMetadataEntity>> = db.fileUploadMetadataDao().observeAll()

    suspend fun inspectConfigFromSafUri(
        uri: Uri,
        existingKeys: Set<String>
    ): FileImportOutcome = withContext(Dispatchers.IO) {
        val meta = queryUriMeta(uri)
        val ext = FileCenterPolicy.extractSafeExtension(meta.first)
        if (ext !in FileCenterPolicy.ALLOWED_CONFIG_EXTENSIONS) {
            return@withContext FileImportOutcome.Rejected("Unsupported config extension '.$ext'. Allowed: .ovpn, .conf, .json, .txt, .wg")
        }
        val bytes = readUriBytesBounded(uri, FileCenterPolicy.MAX_CONFIG_BYTES)
            ?: return@withContext FileImportOutcome.Rejected("Config file could not be read or exceeds 2 MiB limit.")

        val sha = FileCenterPolicy.sha256Hex(bytes)
        val existingDup = db.localFileMetadataDao().findBySha256(sha)
        val rawText = bytes.toString(Charsets.UTF_8)
        val preview = ProfileImportParser.parseContent(rawText, meta.first, existingKeys)
        val masked = DiagnosticRedactor.redact(rawText)
            .lines()
            .take(40)
            .joinToString("\n")

        FileImportOutcome.InspectedConfig(
            FileConfigInspectionResult(
                fileName = meta.first,
                extension = ext,
                sha256 = sha,
                sizeBytes = bytes.size.toLong(),
                isDuplicateFile = existingDup != null,
                maskedPreview = masked,
                rawConfigText = rawText,
                importPreview = preview
            )
        )
    }

    suspend fun confirmAndSaveInspectedConfig(
        inspection: FileConfigInspectionResult,
        cloudOptInRequested: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = inspection.rawConfigText.toByteArray(Charsets.UTF_8)
            val existingFile = db.localFileMetadataDao().findBySha256(inspection.sha256)
            if (existingFile == null) {
                val id = UUID.randomUUID().toString()
                val localFile = File(sandboxDir, "${id}.${inspection.extension}")
                localFile.writeBytes(bytes)
                val encryptedPayload = KeystoreCryptoManager.encrypt(inspection.rawConfigText)
                val entity = LocalFileMetadataEntity(
                    id = id,
                    displayName = inspection.fileName,
                    extension = inspection.extension,
                    category = "CONFIG",
                    mimeType = "text/plain",
                    sizeBytes = inspection.sizeBytes,
                    localSandboxPath = localFile.absolutePath,
                    encryptedSecretPayload = encryptedPayload,
                    redactedSummary = inspection.maskedPreview.take(400),
                    sha256 = inspection.sha256,
                    syncPreference = if (cloudOptInRequested) "CLOUD_OPT_IN" else "LOCAL_ONLY"
                )
                db.localFileMetadataDao().upsert(entity)
                recordCloudGuardIfRequested(entity.id, entity.sizeBytes, cloudOptInRequested)
            }

            // Save valid parsed profiles into Room (NEVER auto-connects)
            var savedProfiles = 0
            for (cand: ImportCandidate in inspection.importPreview.candidates) {
                if (!cand.isValid || cand.isDuplicate || cand.isUnsupported) continue
                val proto = cand.protocol ?: ProtocolType.SOCKS5
                if (proto in listOf(ProtocolType.SOCKS5, ProtocolType.SOCKS4, ProtocolType.HTTP, ProtocolType.HTTPS)) {
                    db.proxyProfileDao().upsert(
                        ProxyProfileEntity(
                            name = cand.name,
                            protocol = proto.name,
                            host = cand.host,
                            port = cand.port,
                            username = cand.username,
                            encryptedPassword = KeystoreCryptoManager.encrypt(cand.password),
                            sourceType = ServerSourceType.IMPORTED.name,
                            verificationStatus = VerificationStatus.UNCHECKED.name,
                            notes = "Imported via File Center (${inspection.fileName})"
                        )
                    )
                    savedProfiles++
                } else if (proto in listOf(ProtocolType.WIREGUARD, ProtocolType.OPENVPN, ProtocolType.V2RAY, ProtocolType.SHADOWSOCKS)) {
                    db.vpnProfileDao().upsert(
                        VpnProfileEntity(
                            name = cand.name,
                            protocol = proto.name,
                            host = cand.host,
                            port = cand.port,
                            sourceType = ServerSourceType.IMPORTED.name,
                            sourceLabel = inspection.fileName,
                            encryptedConfigBlob = KeystoreCryptoManager.encrypt(cand.rawConfig),
                            notes = "Imported via File Center (${inspection.fileName})"
                        )
                    )
                    savedProfiles++
                }
            }
            savedProfiles
        }
    }

    suspend fun importAttachmentFromSafUri(
        uri: Uri,
        cloudOptInRequested: Boolean
    ): FileImportOutcome = withContext(Dispatchers.IO) {
        val (safeName, mime) = queryUriMeta(uri)
        val ext = FileCenterPolicy.extractSafeExtension(safeName)
        if (ext !in FileCenterPolicy.ALLOWED_ATTACHMENT_EXTENSIONS) {
            return@withContext FileImportOutcome.Rejected(
                "Extension '.$ext' is not permitted. Allowed: PDF, PNG, JPG, TXT, CSV, ZIP."
            )
        }
        val bytes = readUriBytesBounded(uri, FileCenterPolicy.MAX_ATTACHMENT_BYTES)
            ?: return@withContext FileImportOutcome.Rejected("File exceeds 10 MiB limit or cannot be read.")

        val sha = FileCenterPolicy.sha256Hex(bytes)
        val existing = db.localFileMetadataDao().findBySha256(sha)
        if (existing != null) {
            return@withContext FileImportOutcome.DuplicateSkipped(existing.displayName, sha)
        }

        var zipSummary = ""
        if (ext == "zip") {
            when (val zipCheck = ZipFileInspector.inspectZipBytes(bytes)) {
                is ZipInspectionResult.Blocked -> return@withContext FileImportOutcome.Rejected(zipCheck.reason)
                is ZipInspectionResult.Safe -> {
                    zipSummary = zipCheck.entries.joinToString("\n") {
                        "${it.entryName} (${it.uncompressedSize} B)"
                    }
                }
            }
        }

        val id = UUID.randomUUID().toString()
        val destFile = File(sandboxDir, "$id.$ext")
        destFile.writeBytes(bytes)

        val category = when (ext) {
            "zip" -> "ARCHIVE"
            "png", "jpg", "jpeg" -> "IMAGE"
            else -> "DOCUMENT"
        }
        val redacted = when (ext) {
            "zip" -> zipSummary.take(800)
            "txt", "csv" -> DiagnosticRedactor.redact(bytes.toString(Charsets.UTF_8)).take(400)
            else -> "${ext.uppercase()} • ${bytes.size} bytes"
        }

        val entity = LocalFileMetadataEntity(
            id = id,
            displayName = safeName,
            extension = ext,
            category = category,
            mimeType = mime,
            sizeBytes = bytes.size.toLong(),
            localSandboxPath = destFile.absolutePath,
            encryptedSecretPayload = "",
            redactedSummary = redacted,
            sha256 = sha,
            syncPreference = if (cloudOptInRequested) "CLOUD_OPT_IN" else "LOCAL_ONLY"
        )
        db.localFileMetadataDao().upsert(entity)
        recordCloudGuardIfRequested(entity.id, entity.sizeBytes, cloudOptInRequested)
        FileImportOutcome.SavedAttachment(entity)
    }

    private suspend fun recordCloudGuardIfRequested(localFileId: String, sizeBytes: Long, cloudOptIn: Boolean) {
        if (!cloudOptIn) return
        db.fileUploadMetadataDao().upsert(
            FileUploadMetadataEntity(
                localFileId = localFileId,
                uploadStatus = "PENDING_BLAZE_BILLING",
                statusDetail = "Firebase Cloud Storage requires Blaze plan + provisioned bucket. Stored safely offline.",
                sizeBytes = sizeBytes,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameFile(fileId: String, newName: String) = withContext(Dispatchers.IO) {
        val current = db.localFileMetadataDao().getById(fileId) ?: return@withContext
        val sanitized = FileCenterPolicy.sanitizeFileName(newName, current.displayName)
        db.localFileMetadataDao().upsert(
            current.copy(displayName = sanitized, updatedAtMs = System.currentTimeMillis())
        )
    }

    suspend fun deleteFile(fileId: String) = withContext(Dispatchers.IO) {
        val current = db.localFileMetadataDao().getById(fileId) ?: return@withContext
        runCatching { File(current.localSandboxPath).delete() }
        db.localFileMetadataDao().deleteById(fileId)
        db.fileUploadMetadataDao().deleteByLocalFileId(fileId)
    }

    suspend fun exportFileToSafStream(fileId: String, outputStream: OutputStream): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val current = db.localFileMetadataDao().getById(fileId) ?: error("File not found")
            val src = File(current.localSandboxPath)
            if (!src.exists()) error("Local sandbox file missing")
            src.inputStream().use { input -> input.copyTo(outputStream) }
            Unit
        }
    }

    private fun queryUriMeta(uri: Uri): Pair<String, String> {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "imported_file"
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx) ?: displayName
                }
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return FileCenterPolicy.sanitizeFileName(displayName) to mime
    }

    private fun readUriBytesBounded(uri: Uri, maxBytes: Long): ByteArray? {
        return runCatching {
            val stream = context.contentResolver.openInputStream(uri)
                ?: if (uri.scheme == "file") uri.path?.let { path -> File(path).takeIf { it.exists() }?.inputStream() } else null
            stream?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return@use null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        }.getOrNull()
    }
}
