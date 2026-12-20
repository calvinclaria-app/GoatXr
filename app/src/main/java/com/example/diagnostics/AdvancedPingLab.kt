package com.example.diagnostics

import com.example.data.model.DiagnosticRedactor
import com.example.data.model.LatencyColorThresholds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PingTestMethod(val label: String, val descTr: String) {
    TCP_CONNECT("TCP CONNECT", "Gerçek TCP soket bağlantı süresi (ICMP değildir)."),
    HTTP_HTTPS("HTTP/HTTPS", "Gerçek HTTP/HTTPS yanıt süresi."),
    ICMP_CHECK("ICMP", "Sistem erişilebilirlik denetimi (ICMP engellenebilir; çevrimdışı kanıtı değildir)."),
    SOCKS_HANDSHAKE("SOCKS HANDSHAKE", "SOCKS5 selamlama yanıt süresi.")
}

data class PingTargetConfig(
    val ipAddress: String = "",
    val webAddress: String = "",
    val port: Int = 443
) {
    val effectiveHost: String
        get() = webAddress.trim().ifBlank { ipAddress.trim() }

    val displayLabel: String
        get() = "$effectiveHost:$port"
}

data class TargetValidationResult(
    val valid: Boolean,
    val errorTr: String? = null,
    val resolvedHost: String = "",
    val isIpv4: Boolean = false,
    val isIpv6: Boolean = false
)

data class PingMeasurementEvent(
    val timestampMs: Long,
    val target: String,
    val method: PingTestMethod,
    val rttMs: Int?, // null on failure/timeout — never 0 ms
    val success: Boolean,
    val statusLabel: String,
    val errorCategory: String = ""
)

data class PingLabStats(
    val totalTests: Int = 0,
    val successCount: Int = 0,
    val timeoutCount: Int = 0,
    val failureCount: Int = 0,
    val averageMs: Int? = null,
    val minMs: Int? = null,
    val maxMs: Int? = null,
    val jitterMs: Int? = null,
    val packetLossPct: Int = 0,
    val successPct: Int = 0
)

/**
 * Advanced Ping Laboratory diagnostic engine.
 * - Strictly labels every measurement method (TCP CONNECT != ICMP).
 * - Never fabricates ping latency or terminal output.
 * - Exports redacted CSV, JSON, and plain text reports.
 */
object AdvancedPingLab {
    const val MAX_HISTORY_EVENTS = 250
    val AVAILABLE_INTERVALS_SEC = listOf(1, 2, 5, 10, 30, 60)

    private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)$")
    private val IPV6_REGEX = Regex("^[0-9a-fA-F:]+$")
    private val DOMAIN_REGEX = Regex("^(?=.{1,253}$)(?!-)[A-Za-z0-9-]{1,63}(?<!-)(\\.(?!-)[A-Za-z0-9-]{1,63}(?<!-))*\\.[A-Za-z]{2,63}$")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    fun validateTarget(target: PingTargetConfig): TargetValidationResult {
        if (target.port !in 1..65535) {
            return TargetValidationResult(false, "Port 1–65535 aralığında olmalıdır.")
        }
        val ip = target.ipAddress.trim()
        val web = target.webAddress.trim()
            .removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore('?')

        if (ip.isEmpty() && web.isEmpty()) {
            return TargetValidationResult(false, "IP Adres veya Web Adres alanlarından en az biri girilmelidir.")
        }
        if (ip.isNotEmpty()) {
            val v4 = IPV4_REGEX.matches(ip)
            val v6 = !v4 && ip.contains(':') && IPV6_REGEX.matches(ip)
            if (!v4 && !v6) {
                return TargetValidationResult(false, "Geçersiz IPv4 / IPv6 adresi: $ip")
            }
            if (web.isEmpty()) {
                return TargetValidationResult(true, resolvedHost = ip, isIpv4 = v4, isIpv6 = v6)
            }
        }
        if (web.isNotEmpty()) {
            val isIpInWeb = IPV4_REGEX.matches(web) || (web.contains(':') && IPV6_REGEX.matches(web))
            val isDomain = DOMAIN_REGEX.matches(web)
            if (!isIpInWeb && !isDomain) {
                return TargetValidationResult(false, "Geçersiz alan adı veya web adresi: $web")
            }
            return TargetValidationResult(
                valid = true,
                resolvedHost = web,
                isIpv4 = IPV4_REGEX.matches(web),
                isIpv6 = web.contains(':') && IPV6_REGEX.matches(web)
            )
        }
        return TargetValidationResult(false, "Geçersiz hedef yapılandırması.")
    }

    suspend fun runProbe(
        target: PingTargetConfig,
        method: PingTestMethod,
        timeoutMs: Int = 4000
    ): PingMeasurementEvent = withContext(Dispatchers.IO) {
        val validation = validateTarget(target)
        val now = System.currentTimeMillis()
        if (!validation.valid) {
            return@withContext PingMeasurementEvent(
                timestampMs = now,
                target = target.displayLabel,
                method = method,
                rttMs = null,
                success = false,
                statusLabel = "INVALID_TARGET",
                errorCategory = validation.errorTr ?: "Geçersiz hedef"
            )
        }
        val host = validation.resolvedHost
        return@withContext when (method) {
            PingTestMethod.TCP_CONNECT -> runTcpConnect(host, target.port, timeoutMs)
            PingTestMethod.HTTP_HTTPS -> runHttpProbe(host, target.port)
            PingTestMethod.ICMP_CHECK -> runIcmpCheck(host, timeoutMs)
            PingTestMethod.SOCKS_HANDSHAKE -> runSocks5Greeting(host, target.port, timeoutMs)
        }
    }

    private fun runTcpConnect(host: String, port: Int, timeoutMs: Int): PingMeasurementEvent {
        val socket = Socket()
        val start = System.currentTimeMillis()
        return try {
            socket.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(500, 10_000))
            val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.TCP_CONNECT, rtt, true, "SUCCESS")
        } catch (_: SocketTimeoutException) {
            PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.TCP_CONNECT, null, false, "TIMEOUT", "CONNECTION_TIMEOUT")
        } catch (e: Exception) {
            PingMeasurementEvent(
                System.currentTimeMillis(), "$host:$port", PingTestMethod.TCP_CONNECT, null, false, "FAILED",
                DiagnosticRedactor.redact(e.localizedMessage ?: "TCP_ERROR").take(80)
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun runHttpProbe(host: String, port: Int): PingMeasurementEvent {
        val scheme = if (port == 80 || port == 8080) "http" else "https"
        val url = "$scheme://$host:$port/"
        val req = Request.Builder().url(url).head().header("User-Agent", "GoatXr-PingLab/16").build()
        val start = System.currentTimeMillis()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                PingMeasurementEvent(
                    System.currentTimeMillis(), "$host:$port", PingTestMethod.HTTP_HTTPS, rtt,
                    true, "HTTP ${resp.code}"
                )
            }
        } catch (_: SocketTimeoutException) {
            PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.HTTP_HTTPS, null, false, "TIMEOUT", "HTTP_TIMEOUT")
        } catch (e: Exception) {
            PingMeasurementEvent(
                System.currentTimeMillis(), "$host:$port", PingTestMethod.HTTP_HTTPS, null, false, "FAILED",
                DiagnosticRedactor.redact(e.localizedMessage ?: "TLS/HTTP_ERROR").take(80)
            )
        }
    }

    private fun runIcmpCheck(host: String, timeoutMs: Int): PingMeasurementEvent {
        val start = System.currentTimeMillis()
        return try {
            val reachable = InetAddress.getByName(host).isReachable(timeoutMs.coerceIn(500, 8000))
            val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            if (reachable) {
                PingMeasurementEvent(System.currentTimeMillis(), host, PingTestMethod.ICMP_CHECK, rtt, true, "REACHABLE")
            } else {
                PingMeasurementEvent(
                    System.currentTimeMillis(), host, PingTestMethod.ICMP_CHECK, null, false,
                    "NO_REPLY", "ICMP engellenmiş olabilir"
                )
            }
        } catch (e: Exception) {
            PingMeasurementEvent(
                System.currentTimeMillis(), host, PingTestMethod.ICMP_CHECK, null, false, "FAILED",
                DiagnosticRedactor.redact(e.localizedMessage ?: "ICMP_UNAVAILABLE").take(80)
            )
        }
    }

    private fun runSocks5Greeting(host: String, port: Int, timeoutMs: Int): PingMeasurementEvent {
        val socket = Socket()
        val start = System.currentTimeMillis()
        return try {
            socket.soTimeout = timeoutMs.coerceIn(500, 8000)
            socket.connect(InetSocketAddress(host, port), timeoutMs.coerceIn(500, 8000))
            val out = socket.getOutputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val resp = ByteArray(2)
            val n = socket.getInputStream().read(resp)
            val rtt = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            if (n == 2 && resp[0] == 0x05.toByte()) {
                PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.SOCKS_HANDSHAKE, rtt, true, "SOCKS5_OK")
            } else {
                PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.SOCKS_HANDSHAKE, null, false, "MISMATCH", "SOCKS_VERSION_MISMATCH")
            }
        } catch (_: SocketTimeoutException) {
            PingMeasurementEvent(System.currentTimeMillis(), "$host:$port", PingTestMethod.SOCKS_HANDSHAKE, null, false, "TIMEOUT", "SOCKS_TIMEOUT")
        } catch (e: Exception) {
            PingMeasurementEvent(
                System.currentTimeMillis(), "$host:$port", PingTestMethod.SOCKS_HANDSHAKE, null, false, "FAILED",
                DiagnosticRedactor.redact(e.localizedMessage ?: "SOCKS_ERROR").take(80)
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    fun computeStats(events: List<PingMeasurementEvent>): PingLabStats {
        if (events.isEmpty()) return PingLabStats()
        val valid = events.mapNotNull { if (it.success) it.rttMs else null }
        val timeouts = events.count { it.statusLabel.contains("TIMEOUT", ignoreCase = true) }
        val failures = events.count { !it.success }
        val jitter = if (valid.size >= 2) {
            valid.zipWithNext { a, b -> abs(b - a) }.average().roundToInt()
        } else null
        return PingLabStats(
            totalTests = events.size,
            successCount = events.count { it.success },
            timeoutCount = timeouts,
            failureCount = failures,
            averageMs = if (valid.isNotEmpty()) valid.average().roundToInt() else null,
            minMs = valid.minOrNull(),
            maxMs = valid.maxOrNull(),
            jitterMs = jitter,
            packetLossPct = ((failures * 100.0) / events.size).roundToInt(),
            successPct = ((events.count { it.success } * 100.0) / events.size).roundToInt()
        )
    }

    fun formatTerminalLine(event: PingMeasurementEvent): String {
        val df = SimpleDateFormat("HH:mm:ss", Locale.US)
        val ts = df.format(Date(event.timestampMs))
        val metric = if (event.rttMs != null) "${event.rttMs} ms" else "TIMEOUT/ERR"
        val err = if (event.errorCategory.isNotBlank()) " (${DiagnosticRedactor.redact(event.errorCategory)})" else ""
        return "[$ts] ${event.method.label} ${event.target} -> $metric [${event.statusLabel}]$err"
    }

    fun exportCsv(events: List<PingMeasurementEvent>): String {
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        val sb = StringBuilder("timestamp,target,method,rtt_ms,success,status,error\n")
        events.forEach { e ->
            val err = DiagnosticRedactor.redact(e.errorCategory).replace(',', ';')
            sb.append("${df.format(Date(e.timestampMs))},${e.target},${e.method.label},${e.rttMs ?: ""},${e.success},${e.statusLabel},$err\n")
        }
        return sb.toString()
    }

    fun exportJson(events: List<PingMeasurementEvent>, thresholds: LatencyColorThresholds = LatencyColorThresholds()): String {
        val stats = computeStats(events)
        val obj = buildJsonObject {
            put("thresholdsGreenMs", thresholds.greenMaxMs)
            put("thresholdsAmberMs", thresholds.amberMaxMs)
            put("totalTests", stats.totalTests)
            put("successPct", stats.successPct)
            put("packetLossPct", stats.packetLossPct)
            put("averageMs", stats.averageMs)
            put("minMs", stats.minMs)
            put("maxMs", stats.maxMs)
            put("jitterMs", stats.jitterMs)
            put("events", buildJsonArray {
                events.forEach { e ->
                    add(buildJsonObject {
                        put("timestampMs", e.timestampMs)
                        put("target", e.target)
                        put("method", e.method.label)
                        put("rttMs", e.rttMs)
                        put("success", e.success)
                        put("status", e.statusLabel)
                        put("error", DiagnosticRedactor.redact(e.errorCategory))
                    })
                }
            })
        }
        return Json { prettyPrint = true }.encodeToString(obj)
    }

    fun exportTextReport(events: List<PingMeasurementEvent>): String {
        val stats = computeStats(events)
        return buildString {
            appendLine("GoatXr V16 — Gelişmiş Ping Laboratuvarı Raporu")
            appendLine("Toplam: ${stats.totalTests} | Başarılı: %${stats.successPct} | Kayıp: %${stats.packetLossPct}")
            appendLine("Ort: ${stats.averageMs ?: "—"} ms | Min: ${stats.minMs ?: "—"} ms | Maks: ${stats.maxMs ?: "—"} ms | Jitter: ${stats.jitterMs ?: "—"} ms")
            appendLine("---")
            events.takeLast(50).forEach { appendLine(formatTerminalLine(it)) }
        }
    }
}
