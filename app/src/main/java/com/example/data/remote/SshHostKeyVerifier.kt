package com.example.data.remote

import com.example.data.local.SshHostFingerprintDao
import com.example.data.local.SshHostFingerprintEntity
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import java.util.Base64

class SshHostKeyChangedException(
    val hostPort: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
) : SecurityException(
    "SSH host key changed for $hostPort! Expected $expectedFingerprint but server presented $actualFingerprint. Refusing connection to prevent MITM."
)

class SshHostKeyUnverifiedException(
    val hostPort: String,
    val algorithm: String,
    val actualFingerprint: String
) : SecurityException(
    "SSH host key for $hostPort ($algorithm $actualFingerprint) was not trusted by user."
)

sealed interface HostKeyVerificationResult {
    data class TrustedMatch(val hostPort: String, val fingerprint: String) : HostKeyVerificationResult
    data class UnknownHost(val hostPort: String, val algorithm: String, val sha256Fingerprint: String) : HostKeyVerificationResult
    data class MismatchBlocked(
        val hostPort: String,
        val algorithm: String,
        val expectedFingerprint: String,
        val actualFingerprint: String
    ) : HostKeyVerificationResult
}

data class SshHostKeyChallenge(
    val hostPort: String,
    val algorithm: String,
    val sha256Fingerprint: String
)

/**
 * Trust-On-First-Use (TOFU) SSH host key verifier backed by Room.
 * Never auto-trusts changed host keys and never bypasses verification.
 */
object SshHostKeyVerifier {
    fun hostPortKey(host: String, port: Int): String = "${host.trim().lowercase()}:$port"

    fun computeSha256Fingerprint(rawHostKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(rawHostKey)
        val b64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
        return "SHA256:$b64"
    }

    suspend fun evaluateHostKey(
        dao: SshHostFingerprintDao,
        host: String,
        port: Int,
        algorithm: String,
        rawKey: ByteArray
    ): HostKeyVerificationResult {
        val key = hostPortKey(host, port)
        val fingerprint = computeSha256Fingerprint(rawKey)
        val stored = dao.getByHostPort(key)
        return when {
            stored == null -> HostKeyVerificationResult.UnknownHost(key, algorithm, fingerprint)
            stored.sha256Fingerprint == fingerprint -> {
                dao.upsert(stored.copy(lastSeenAt = System.currentTimeMillis(), algorithm = algorithm))
                HostKeyVerificationResult.TrustedMatch(key, fingerprint)
            }
            else -> HostKeyVerificationResult.MismatchBlocked(
                hostPort = key,
                algorithm = algorithm,
                expectedFingerprint = stored.sha256Fingerprint,
                actualFingerprint = fingerprint
            )
        }
    }

    suspend fun recordTrustedHostKey(
        dao: SshHostFingerprintDao,
        host: String,
        port: Int,
        algorithm: String,
        sha256Fingerprint: String
    ) {
        val now = System.currentTimeMillis()
        dao.upsert(
            SshHostFingerprintEntity(
                hostPort = hostPortKey(host, port),
                algorithm = algorithm,
                sha256Fingerprint = sha256Fingerprint,
                trustedAt = now,
                lastSeenAt = now
            )
        )
    }

    /**
     * JSch [HostKeyRepository] enforcing TOFU + Room persistence.
     * - If trusted & matching: OK
     * - If unknown: asks [onUnknownHost]; only trusts if explicitly approved by user
     * - If changed: strictly returns CHANGED and throws [SshHostKeyChangedException]
     */
    fun createRepository(
        dao: SshHostFingerprintDao,
        port: Int,
        onUnknownHost: (SshHostKeyChallenge) -> Boolean
    ): HostKeyRepository {
        return object : HostKeyRepository {
            override fun check(host: String?, key: ByteArray?): Int {
                if (host.isNullOrBlank() || key == null) return HostKeyRepository.NOT_INCLUDED
                val cleanHost = host.substringBefore(':').trim('[', ']')
                val result = runBlocking {
                    evaluateHostKey(dao, cleanHost, port, "ssh-host-key", key)
                }
                return when (result) {
                    is HostKeyVerificationResult.TrustedMatch -> HostKeyRepository.OK
                    is HostKeyVerificationResult.MismatchBlocked -> {
                        throw SshHostKeyChangedException(
                            hostPort = result.hostPort,
                            expectedFingerprint = result.expectedFingerprint,
                            actualFingerprint = result.actualFingerprint
                        )
                    }
                    is HostKeyVerificationResult.UnknownHost -> {
                        val approved = onUnknownHost(
                            SshHostKeyChallenge(
                                hostPort = result.hostPort,
                                algorithm = result.algorithm,
                                sha256Fingerprint = result.sha256Fingerprint
                            )
                        )
                        if (approved) {
                            runBlocking {
                                recordTrustedHostKey(
                                    dao = dao,
                                    host = cleanHost,
                                    port = port,
                                    algorithm = result.algorithm,
                                    sha256Fingerprint = result.sha256Fingerprint
                                )
                            }
                            HostKeyRepository.OK
                        } else {
                            throw SshHostKeyUnverifiedException(
                                hostPort = result.hostPort,
                                algorithm = result.algorithm,
                                actualFingerprint = result.sha256Fingerprint
                            )
                        }
                    }
                }
            }

            override fun add(hostkey: HostKey?, ui: UserInfo?) {
                // Handled strictly inside check() with Room persistence after explicit approval
            }

            override fun remove(host: String?, type: String?) {
                if (!host.isNullOrBlank()) {
                    runBlocking { dao.deleteByHostPort(hostPortKey(host, port)) }
                }
            }

            override fun remove(host: String?, type: String?, key: ByteArray?) {
                remove(host, type)
            }

            override fun getKnownHostsRepositoryID(): String = "goatxr-room-tofu"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }
    }
}
