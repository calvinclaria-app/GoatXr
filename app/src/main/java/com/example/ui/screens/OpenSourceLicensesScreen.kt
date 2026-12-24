package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.LocalGoatTokens
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura
import com.example.util.AppVersionInfo

data class ThirdPartyLibraryNotice(
    val name: String,
    val license: String,
    val purpose: String
)

object OpenSourceRegistry {
    const val REPOSITORY_URL = "https://github.com/calvinclaria-app/GoatXr"
    const val RELEASES_URL = "https://github.com/calvinclaria-app/GoatXr/releases"
    const val ISSUES_URL = "https://github.com/calvinclaria-app/GoatXr/issues"
    const val SECURITY_URL = "https://github.com/calvinclaria-app/GoatXr/security/advisories"

    // Honest repository license check: no root LICENSE file exists in this repo unless added explicitly.
    const val HAS_DECLARED_ROOT_LICENSE = false

    val dependencyNotices = listOf(
        ThirdPartyLibraryNotice("Jetpack Compose & AndroidX", "Apache-2.0", "Declarative UI, Navigation, Room, DataStore, WorkManager, Credential Manager"),
        ThirdPartyLibraryNotice("Kotlin & Kotlinx Serialization / Coroutines", "Apache-2.0", "Language runtime, async concurrency, JSON serialization"),
        ThirdPartyLibraryNotice("OkHttp & Retrofit & Moshi", "Apache-2.0", "HTTP/TLS networking, DoH RFC 8484 transport, REST client"),
        ThirdPartyLibraryNotice("Coil & Coil SVG", "Apache-2.0", "Image and flag SVG rendering"),
        ThirdPartyLibraryNotice("Firebase Android SDK (Auth / Firestore / AI)", "Apache-2.0", "Authentication, cloud sync & diagnostics"),
        ThirdPartyLibraryNotice("JSch (mwiede fork)", "Revised BSD / ISC", "SSH2 terminal sessions, SFTP file management, local port forwarding"),
        ThirdPartyLibraryNotice("Apache Commons Net", "Apache-2.0", "FTP and strict-TLS FTPS file transfer client"),
        ThirdPartyLibraryNotice("MariaDB Connector/J", "LGPL-2.1", "MySQL and MariaDB JDBC connectivity"),
        ThirdPartyLibraryNotice("PostgreSQL JDBC Driver", "BSD-2-Clause", "PostgreSQL database connectivity"),
        ThirdPartyLibraryNotice("MongoDB Java Driver (Sync)", "Apache-2.0", "MongoDB collection and document operations"),
        ThirdPartyLibraryNotice("WireGuard Android Tunnel (1.0.20230427)", "Apache-2.0", "Bundled via Maven Central — com.wireguard.android:tunnel:1.0.20230427 (libwg-go.so)"),
        ThirdPartyLibraryNotice("sing-box / libbox (1.14.10 — unbundled)", "GPL-3.0", "CI-gated only; NOT bundled in current APK — github.com/singbox-libbox/libbox-android (requires GPL-3.0 root license & Corresponding Source)"),
        ThirdPartyLibraryNotice("tun2socks (v2.5.2 — unbundled)", "MIT", "CI wrapper in native/tun2socks-mobile; NOT bundled in current APK — github.com/xjasonlyu/tun2socks"),
        ThirdPartyLibraryNotice("OpenVPN 3 Core (unbundled)", "AGPL-3.0 OR MPL-2.0", "Not bundled in current APK — github.com/OpenVPN/openvpn3 (pending Android NDK/JNI bridge)"),
        ThirdPartyLibraryNotice("ProxMint Free Proxy Data", "CC BY 4.0", "Independent public proxy directory — https://proxmint.com/free-proxies#api")
    )
}

@Composable
fun OpenSourceLicensesScreen() {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val tokens = LocalGoatTokens.current
    val isTr = strings.languageCode == AppLanguage.TR.code
    var noticesExpanded by remember { mutableStateOf(false) }

    fun openExternal(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("open_source_licenses_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Compact single header card with single clean repository link
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(
                    text = "Open Source & Licenses",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.cardContentColor
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = AppVersionInfo.technicalVersionLabel(),
                    style = MonoMetricStyle,
                    color = tokens.cardSecondaryContentColor
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = OpenSourceRegistry.REPOSITORY_URL,
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { openExternal(OpenSourceRegistry.REPOSITORY_URL) },
                    modifier = Modifier.testTag("open_source_repo_button")
                ) {
                    Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isTr) "GitHub Deposu" else "GitHub Repository")
                }
            }
        }

        // Compact honest license status card
        item {
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("license_status_card"),
                highlightBorder = AmberWarn.copy(alpha = 0.55f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Gavel, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.openSourceLicenseStatusTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    StatusBadge(
                        text = strings.openSourceLicenseUndeclared,
                        color = AmberWarn
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.openSourceLicenseNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.cardSecondaryContentColor
                )
            }
        }

        // Collapsible compact third-party notices card retaining all required attributions
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Surface(
                    onClick = { noticesExpanded = !noticesExpanded },
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_source_notices_toggle")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${strings.openSourceThirdPartyTitle} (${OpenSourceRegistry.dependencyNotices.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.cardContentColor
                        )
                        Icon(
                            imageVector = if (noticesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (noticesExpanded) "Collapse" else "Expand",
                            tint = tokens.cardSecondaryContentColor
                        )
                    }
                }
                AnimatedVisibility(visible = noticesExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OpenSourceRegistry.dependencyNotices.forEachIndexed { index, lib ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = lib.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.cardContentColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    StatusBadge(text = lib.license, color = VioletAura)
                                }
                                Text(
                                    text = lib.purpose,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.cardSecondaryContentColor
                                )
                            }
                            if (index < OpenSourceRegistry.dependencyNotices.lastIndex) {
                                HorizontalDivider(
                                    color = tokens.cardBorder.copy(alpha = 0.30f),
                                    thickness = 0.75.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
