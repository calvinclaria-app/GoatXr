package com.example.data.remote

/**
 * Strict POSIX remote path and filename validation helpers for SFTP / FTPS / FTP / Hosting.
 */
object RemotePathUtils {
    private val OCTAL_MODE_REGEX = Regex("^[0-7]{3,4}$")

    fun validateSingleFileName(name: String): String {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Filename cannot be empty" }
        require(trimmed != "." && trimmed != "..") { "Relative segments '.' and '..' are not allowed as filenames" }
        require(!trimmed.contains('/') && !trimmed.contains('\\')) { "Filename cannot contain path separators" }
        require(trimmed.none { it == '\u0000' || it.code < 0x20 }) { "Filename contains invalid control characters" }
        return trimmed
    }

    fun normalizeRemotePath(rawPath: String, baseDir: String = "/"): String {
        val input = rawPath.trim()
        require(input.none { it == '\u0000' || it.code < 0x20 }) { "Remote path contains invalid control characters" }
        require(!input.contains('\\')) { "Backslashes are not valid in remote POSIX paths" }

        val resolvedRaw = when {
            input.isEmpty() -> baseDir
            input.startsWith("/") -> input
            else -> "${baseDir.trimEnd('/')}/$input"
        }

        val stack = ArrayDeque<String>()
        for (segment in resolvedRaw.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> {
                    if (stack.isNotEmpty()) {
                        stack.removeLast()
                    }
                }
                else -> stack.addLast(segment)
            }
        }
        return if (stack.isEmpty()) "/" else "/" + stack.joinToString("/")
    }

    fun joinRemotePath(parentDir: String, childName: String): String {
        val safeChild = validateSingleFileName(childName)
        val normalizedParent = normalizeRemotePath(parentDir)
        return if (normalizedParent == "/") "/$safeChild" else "$normalizedParent/$safeChild"
    }

    fun parentDirectory(path: String): String {
        val normalized = normalizeRemotePath(path)
        if (normalized == "/") return "/"
        val idx = normalized.lastIndexOf('/')
        return if (idx <= 0) "/" else normalized.substring(0, idx)
    }

    fun validateOctalChmod(modeText: String): Int {
        val trimmed = modeText.trim()
        require(OCTAL_MODE_REGEX.matches(trimmed)) {
            "Permissions must be a 3- or 4-digit octal value (e.g. 644, 755)"
        }
        return trimmed.toInt(8)
    }

    fun shellSingleQuote(value: String): String {
        require(value.none { it == '\u0000' }) { "Null byte is prohibited in shell arguments" }
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }
}
