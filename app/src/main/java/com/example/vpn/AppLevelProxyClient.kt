package com.example.vpn

import com.example.data.model.DiagnosticRedactor
import com.example.data.model.ProtocolType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class AppLevelProxyTestResult(
    val success: Boolean,
    val statusCode: Int? = null,
    val latencyMs: Int? = null,
    val summaryTr: String,
    val limitationNoticeTr: String = V17AdaptiveConnectionEngine.APP_LEVEL_PROXY_DISCLOSURE_TR
)

/**
 * MODE B — Real Application-Level Proxy client.
 * Routes ONLY explicit in-app HTTP requests made through this client.
 * NEVER labels itself as a full-device VPN or claims system-wide protection.
 */
object AppLevelProxyClient {
    suspend fun testHttpsRequestViaProxy(
        host: String,
        port: Int,
        protocol: ProtocolType,
        targetUrl: String = "https://api.ipify.org?format=text",
        timeoutMs: Long = 8_000L
    ): AppLevelProxyTestResult = withContext(Dispatchers.IO) {
        val javaProxyType = when (protocol) {
            ProtocolType.HTTP, ProtocolType.HTTPS -> Proxy.Type.HTTP
            ProtocolType.SOCKS4, ProtocolType.SOCKS5 -> Proxy.Type.SOCKS
            else -> return@withContext AppLevelProxyTestResult(
                success = false,
                summaryTr = "${protocol.displayName} uygulama düzeyi proxy istemcisinde desteklenmiyor."
            )
        }
        val safeUrl = targetUrl.trim()
        if (!safeUrl.startsWith("https://")) {
            return@withContext AppLevelProxyTestResult(
                success = false,
                summaryTr = "Yalnızca HTTPS doğrulama adresleri desteklenir."
            )
        }

        val proxy = Proxy(javaProxyType, InetSocketAddress(host.trim(), port))
        val client = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs + 2_000L, TimeUnit.MILLISECONDS)
            .build()

        val startNs = System.nanoTime()
        return@withContext runCatching {
            val req = Request.Builder().url(safeUrl).get().build()
            client.newCall(req).execute().use { resp ->
                val ms = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                val body = resp.body?.string().orEmpty().trim().take(64)
                AppLevelProxyTestResult(
                    success = resp.isSuccessful,
                    statusCode = resp.code,
                    latencyMs = ms,
                    summaryTr = if (resp.isSuccessful) {
                        "Uygulama içi istek başarılı (HTTP ${resp.code}, ${ms} ms) — Çıkış: ${DiagnosticRedactor.redact(body)}"
                    } else {
                        "Uygulama içi proxy HTTP ${resp.code} döndürdü (${ms} ms)."
                    }
                )
            }
        }.getOrElse { err ->
            AppLevelProxyTestResult(
                success = false,
                summaryTr = "Uygulama içi proxy isteği başarısız: ${DiagnosticRedactor.redact(err.message ?: "bilinmeyen hata")}"
            )
        }
    }
}
