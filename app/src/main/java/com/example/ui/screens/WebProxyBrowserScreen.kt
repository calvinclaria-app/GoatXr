package com.example.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.net.http.SslError
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DataSaverOn
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.ConnectionState
import com.example.data.model.ConnectionTelemetry
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.LocalGoatTokens
import java.net.URLEncoder
import java.util.UUID

/**
 * Pure, testable URL guard for GoatXR Melissa Web Proxy Browser.
 * Strictly blocks dangerous schemes (javascript, file, content, data, intent, vbscript).
 */
object WebProxyUrlGuard {
    const val HOME_URL = "https://checkip.amazonaws.com/"
    private const val SEARCH_BASE = "https://duckduckgo.com/?q="

    private val BLOCKED_SCHEMES = setOf("javascript", "file", "content", "data", "intent", "vbscript", "blob", "about")

    sealed interface Resolution {
        data class Allowed(val url: String, val isHttps: Boolean) : Resolution
        data class Blocked(val reason: String) : Resolution
    }

    fun resolveInput(rawInput: String): Resolution {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return Resolution.Allowed(HOME_URL, isHttps = true)

        val lower = trimmed.lowercase()
        val scheme = if (lower.contains(':')) lower.substringBefore(':').trim() else ""
        if (scheme in BLOCKED_SCHEMES) {
            return Resolution.Blocked("Güvenlik nedeniyle '$scheme:' şeması engellendi.")
        }
        if (scheme.isNotEmpty() && scheme != "http" && scheme != "https") {
            return Resolution.Blocked("Desteklenmeyen bağlantı şeması: $scheme:")
        }

        val normalized = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> trimmed
            looksLikeHost(trimmed) -> "https://$trimmed"
            else -> "$SEARCH_BASE${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        return Resolution.Allowed(normalized, isHttps = normalized.startsWith("https://", ignoreCase = true))
    }

    fun isRequestUrlAllowed(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        val scheme = if (lower.contains(':')) lower.substringBefore(':') else return false
        return scheme == "http" || scheme == "https"
    }

    fun extractDisplayHost(url: String): String = runCatching {
        Uri.parse(url).host.orEmpty().ifBlank { url }
    }.getOrDefault(url)

    private fun looksLikeHost(input: String): Boolean {
        if (input.contains(' ')) return false
        val hostPart = input.substringBefore('/')
        return hostPart.contains('.') && hostPart.length >= 4 && !hostPart.startsWith('.') && !hostPart.endsWith('.')
    }
}

private data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Yeni Sekme",
    val url: String = WebProxyUrlGuard.HOME_URL
)

/**
 * GoatXR Melissa V32 — Ephemeral Web Proxy Browser.
 * Clean, modern mobile browser UI with zero Google/Chrome branding or logos.
 * - Strict TLS (never ignores SSL certificate errors).
 * - Zero JavaScript bridges, zero file/content access, third-party cookies disabled.
 * - Honest routing indicator: clearly states Direct vs active GoatXR VPN/Proxy tunnel.
 * - Clears only WebView session data (history, cookies, WebStorage, cache, form data) on reset.
 */
@Composable
fun WebProxyBrowserScreen(
    telemetry: ConnectionTelemetry,
    reducedDataEnabled: Boolean,
    isTurkish: Boolean,
    onToggleReducedData: (Boolean) -> Unit,
    onOpenMarketplace: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGoatTokens.current

    val tabs = remember { mutableStateListOf(BrowserTab(title = if (isTurkish) "IP Kontrol" else "Check IP")) }
    var activeTabIndex by remember { mutableIntStateOf(0) }
    val safeIndex = activeTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    val activeTab = tabs.getOrNull(safeIndex) ?: BrowserTab()

    var addressText by remember(activeTab.id) { mutableStateOf(activeTab.url) }
    var progress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var sslWarning by remember { mutableStateOf<String?>(null) }
    var blockedReason by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var showBookmarks by remember { mutableStateOf(false) }
    val sessionBookmarks = remember { mutableStateListOf<Pair<String, String>>() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val isTunnelActive = telemetry.state == ConnectionState.CONNECTED
    val routeBadgeText = if (isTunnelActive) {
        val proto = telemetry.protocol?.displayName ?: "GoatXR"
        if (isTurkish) "$proto Tünel Aktif" else "$proto Tunnel Active"
    } else {
        if (isTurkish) "Doğrudan / GoatXR tüneli yok" else "Direct / No GoatXR tunnel"
    }
    val routeBadgeColor = if (isTunnelActive) EmeraldSafe else AmberWarn

    fun clearEphemeralWebSession() {
        webViewRef?.apply {
            stopLoading()
            clearHistory()
            clearFormData()
            clearCache(true)
            clearSslPreferences()
            loadUrl(WebProxyUrlGuard.HOME_URL)
        }
        runCatching { CookieManager.getInstance().removeAllCookies(null) }
        runCatching { CookieManager.getInstance().flush() }
        runCatching { WebStorage.getInstance().deleteAllData() }
        sessionBookmarks.clear()
        sslWarning = null
        loadError = null
        blockedReason = null
        tabs.clear()
        tabs.add(BrowserTab(title = if (isTurkish) "IP Kontrol" else "Check IP"))
        activeTabIndex = 0
        addressText = WebProxyUrlGuard.HOME_URL
        onShowMessage(
            if (isTurkish) "Web Proxy oturum verileri temizlendi (VPN ve profil verileriniz korundu)."
            else "Web Proxy session cleared (VPN and profile data preserved)."
        )
    }

    fun navigateTo(input: String) {
        when (val res = WebProxyUrlGuard.resolveInput(input)) {
            is WebProxyUrlGuard.Resolution.Blocked -> {
                blockedReason = res.reason
            }
            is WebProxyUrlGuard.Resolution.Allowed -> {
                blockedReason = null
                loadError = null
                sslWarning = null
                addressText = res.url
                tabs[safeIndex] = activeTab.copy(url = res.url)
                webViewRef?.loadUrl(res.url)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                clearHistory()
                clearFormData()
                clearCache(true)
                destroy()
            }
            runCatching { CookieManager.getInstance().removeAllCookies(null) }
            runCatching { WebStorage.getInstance().deleteAllData() }
            webViewRef = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("web_proxy_browser_screen")
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        // Header + honest routing banner + Marketplace secondary entry
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = routeBadgeColor, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Column {
                    Text(
                        text = "Web Proxy",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                    Text(
                        text = routeBadgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = routeBadgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOpenMarketplace,
                    modifier = Modifier.testTag("web_proxy_open_marketplace_btn")
                ) {
                    Icon(Icons.Rounded.Storefront, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isTurkish) "Pazar" else "Market", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(
                    onClick = { clearEphemeralWebSession() },
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("web_proxy_clear_session_btn")
                ) {
                    Icon(
                        Icons.Rounded.DeleteSweep,
                        contentDescription = if (isTurkish) "Oturumu Temizle" else "Clear Session",
                        tint = CrimsonAlert
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = if (isTurkish) {
                "Geçici gizli oturum: Yerel geçmiş tutulmaz; uzak siteler ve proxy sağlayıcıları kendi kayıtlarını tutabilir."
            } else {
                "Ephemeral private session: no local history is saved; remote sites and proxy providers may log traffic."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )

        Spacer(Modifier.height(6.dp))

        // Clean Browser Address / Search Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val isHttps = activeTab.url.startsWith("https://", ignoreCase = true)
            OutlinedTextField(
                value = addressText,
                onValueChange = { addressText = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("web_proxy_address_bar"),
                singleLine = true,
                placeholder = { Text(if (isTurkish) "HTTPS adres veya arama..." else "HTTPS address or search...") },
                leadingIcon = {
                    Icon(
                        imageVector = if (isHttps && sslWarning == null) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = if (isHttps) "HTTPS" else "HTTP",
                        tint = if (isHttps && sslWarning == null) EmeraldSafe else AmberWarn,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { if (isLoading) webViewRef?.stopLoading() else navigateTo(addressText) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = if (isLoading) "Durdur" else "Git"
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { navigateTo(addressText) }),
                shape = RoundedCornerShape(24.dp)
            )
        }

        if (isLoading && progress in 1..99) {
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = CyanElectric
            )
        }

        // Tab strip + reduced data toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                FilterChip(
                    selected = idx == safeIndex,
                    onClick = {
                        activeTabIndex = idx
                        addressText = tab.url
                        webViewRef?.loadUrl(tab.url)
                    },
                    label = {
                        Text(
                            text = "${idx + 1}. ${tab.title.take(12)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    trailingIcon = if (tabs.size > 1) {
                        {
                            IconButton(
                                onClick = {
                                    tabs.removeAt(idx)
                                    activeTabIndex = (activeTabIndex - 1).coerceAtLeast(0)
                                    addressText = tabs[activeTabIndex].url
                                    webViewRef?.loadUrl(addressText)
                                },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Sekmeyi Kapat", modifier = Modifier.size(14.dp))
                            }
                        }
                    } else null
                )
            }
            FilterChip(
                selected = false,
                onClick = {
                    val newTab = BrowserTab(title = if (isTurkish) "Yeni" else "New")
                    tabs.add(newTab)
                    activeTabIndex = tabs.lastIndex
                    addressText = newTab.url
                    webViewRef?.loadUrl(newTab.url)
                },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("${tabs.size}") }
            )
            FilterChip(
                selected = reducedDataEnabled,
                onClick = {
                    onToggleReducedData(!reducedDataEnabled)
                    webViewRef?.settings?.loadsImagesAutomatically = reducedDataEnabled
                },
                leadingIcon = { Icon(Icons.Rounded.DataSaverOn, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (isTurkish) "Veri Tasarrufu" else "Data Saver") }
            )
        }

        // Security / Error Banners
        blockedReason?.let { reason ->
            GoatGlassCard(highlightBorder = CrimsonAlert.copy(alpha = 0.6f), contentPadding = 10.dp) {
                Text(reason, style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
            }
            Spacer(Modifier.height(4.dp))
        }
        sslWarning?.let { msg ->
            GoatGlassCard(highlightBorder = CrimsonAlert, contentPadding = 10.dp) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = CrimsonAlert)
            }
            Spacer(Modifier.height(4.dp))
        }
        loadError?.let { msg ->
            GoatGlassCard(highlightBorder = AmberWarn, contentPadding = 10.dp) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = AmberWarn)
            }
            Spacer(Modifier.height(4.dp))
        }

        // Hardened WebView Viewport
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, tokens.cardBorder, RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            @SuppressLint("SetJavaScriptEnabled")
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            @Suppress("DEPRECATION")
                            saveFormData = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            loadsImagesAutomatically = !reducedDataEnabled
                            setSupportMultipleWindows(false)
                            javaScriptCanOpenWindowsAutomatically = false
                            cacheMode = WebSettings.LOAD_NO_CACHE
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                isLoading = newProgress in 1..99
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                val cleanTitle = title?.trim().orEmpty()
                                if (cleanTitle.isNotEmpty() && safeIndex in tabs.indices) {
                                    tabs[safeIndex] = tabs[safeIndex].copy(title = cleanTitle.take(24))
                                }
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString() ?: return true
                                if (!WebProxyUrlGuard.isRequestUrlAllowed(url)) {
                                    blockedReason = if (isTurkish) {
                                        "Güvensiz veya desteklenmeyen bağlantı engellendi."
                                    } else {
                                        "Unsafe or unsupported link scheme blocked."
                                    }
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                isLoading = false
                                canGoBack = view?.canGoBack() == true
                                canGoForward = view?.canGoForward() == true
                                if (!url.isNullOrBlank()) {
                                    addressText = url
                                    if (safeIndex in tabs.indices) {
                                        tabs[safeIndex] = tabs[safeIndex].copy(url = url)
                                    }
                                }
                            }

                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler?,
                                error: SslError?
                            ) {
                                // Strict TLS: NEVER proceed on invalid SSL certificates!
                                handler?.cancel()
                                sslWarning = if (isTurkish) {
                                    "TLS sertifika hatası: Bağlantı güvenliğiniz için engellendi."
                                } else {
                                    "TLS certificate error: blocked to protect your security."
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loadError = if (isTurkish) {
                                        "Sayfa yüklenemedi (${error?.description ?: "ağ hatası"})."
                                    } else {
                                        "Page failed to load (${error?.description ?: "network error"})."
                                    }
                                }
                            }
                        }
                        loadUrl(activeTab.url)
                    }
                },
                update = { view ->
                    view.settings.loadsImagesAutomatically = !reducedDataEnabled
                }
            )
        }

        // Bottom Browser Action Bar
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { webViewRef?.goBack() },
                    enabled = canGoBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (isTurkish) "Geri" else "Back")
                }
                IconButton(
                    onClick = { webViewRef?.goForward() },
                    enabled = canGoForward,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = if (isTurkish) "İleri" else "Forward")
                }
                IconButton(
                    onClick = { navigateTo(WebProxyUrlGuard.HOME_URL) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Home, contentDescription = if (isTurkish) "Ana Sayfa" else "Home")
                }
                val isBookmarked = sessionBookmarks.any { it.second == activeTab.url }
                IconButton(
                    onClick = {
                        if (isBookmarked) {
                            sessionBookmarks.removeAll { it.second == activeTab.url }
                        } else {
                            sessionBookmarks.add(WebProxyUrlGuard.extractDisplayHost(activeTab.url) to activeTab.url)
                        }
                        showBookmarks = true
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isTurkish) "Oturum Yer İmleri" else "Session Bookmarks"
                    )
                }
                StatusBadge(text = "${tabs.size} ${if (isTurkish) "Sekme" else "Tab"}", color = CyanElectric)
            }
        }
    }

    if (showBookmarks) {
        AlertDialog(
            onDismissRequest = { showBookmarks = false },
            title = { Text(if (isTurkish) "Oturum Yer İmleri (Geçici)" else "Session Bookmarks (Ephemeral)") },
            text = {
                if (sessionBookmarks.isEmpty()) {
                    Text(
                        if (isTurkish) "Bu oturumda kayıtlı yer imi yok. Uygulama kapandığında temizlenir."
                        else "No session bookmarks saved. Cleared when session closes."
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sessionBookmarks.forEach { (host, url) ->
                            TextButton(onClick = {
                                showBookmarks = false
                                navigateTo(url)
                            }) {
                                Text(host, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showBookmarks = false }) { Text(if (isTurkish) "Tamam" else "OK") }
            }
        )
    }
}
