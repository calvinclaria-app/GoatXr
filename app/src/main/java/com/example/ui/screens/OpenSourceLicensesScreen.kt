package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.i18n.AppLanguage
import com.example.i18n.LocalGoatStrings
import com.example.ui.components.GoatGlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusBadge
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.VioletAura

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
        ThirdPartyLibraryNotice("Firebase Android SDK (Auth / Firestore)", "Apache-2.0", "Authentication and cloud data synchronization"),
        ThirdPartyLibraryNotice("JSch (mwiede fork)", "Revised BSD / ISC", "SSH2 terminal sessions, SFTP file management, local port forwarding (-L)"),
        ThirdPartyLibraryNotice("Apache Commons Net", "Apache-2.0", "FTP and strict-TLS FTPS file transfer client"),
        ThirdPartyLibraryNotice("MariaDB Connector/J", "LGPL-2.1", "MySQL and MariaDB JDBC connectivity"),
        ThirdPartyLibraryNotice("PostgreSQL JDBC Driver", "BSD-2-Clause", "PostgreSQL database connectivity"),
        ThirdPartyLibraryNotice("MongoDB Java Driver (Sync)", "Apache-2.0", "MongoDB collection and document operations"),
        ThirdPartyLibraryNotice("ProxMint Free Proxy Data", "CC BY 4.0", "Independent public proxy directory — https://proxmint.com/free-proxies#api (no security/privacy guarantee)")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenSourceLicensesScreen() {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val isTr = strings.languageCode == AppLanguage.TR.code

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
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.openSourceSectionTitle,
                    subtitle = String.format(strings.openSourceVersionFormat, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${strings.slogan} • ${strings.secondarySlogan}",
                    style = MaterialTheme.typography.labelLarge,
                    color = CyanElectric
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = OpenSourceRegistry.REPOSITORY_URL,
                    style = MonoMetricStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = { openExternal(OpenSourceRegistry.REPOSITORY_URL) }) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.openSourceSourceAccess)
                    }
                    OutlinedButton(onClick = { openExternal(OpenSourceRegistry.RELEASES_URL) }) {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.openSourceReleaseNotes)
                    }
                    OutlinedButton(onClick = { openExternal(OpenSourceRegistry.ISSUES_URL) }) {
                        Text(strings.openSourceIssueLink)
                    }
                }
            }
        }

        // Honest Repository License Status Card
        item {
            GoatGlassCard(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .testTag("license_status_card"),
                highlightBorder = AmberWarn.copy(alpha = 0.65f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Gavel, contentDescription = null, tint = AmberWarn)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.openSourceLicenseStatusTitle, style = MaterialTheme.typography.titleSmall)
                    }
                    StatusBadge(
                        text = strings.openSourceLicenseUndeclared,
                        color = AmberWarn
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.openSourceLicenseNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Contribution & Security Reporting Card
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Text(strings.openSourceContribInfo, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.openSourceSecurityContact,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (isTr) {
                        "V16 Sürüm Notları: ProxMint veri motoru (CC BY 4.0), Akıllı Yeniden Deneme & Yedek Sunucu Motoru, Çekirdek Yetenek Kayıt Defteri, Goat Host Mode (kimlik doğrulamalı yerel proxy), Gelişmiş Ping Laboratuvarı ve Goat Gaming Mesh eklendi. V8.1 özellikleri (VpnService.protect, Bağlantı Laboratuvarı, SAF Dosya Merkezi, Onur Tablosu) korundu."
                    } else {
                        "V16 Release Notes: Added ProxMint data engine (CC BY 4.0), Smart Failover Engine, Core Capability Registry, Goat Host Mode (authenticated local proxy), Advanced Ping Laboratory, and Goat Gaming Mesh while preserving all V8.1–V15 features."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { openExternal(OpenSourceRegistry.SECURITY_URL) }) {
                    Text("GitHub Security Advisories")
                }
            }
        }

        item {
            Column(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(title = strings.openSourceThirdPartyTitle)
            }
        }

        items(OpenSourceRegistry.dependencyNotices, key = { it.name }) { lib ->
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(lib.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusBadge(text = lib.license, color = VioletAura)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = lib.purpose,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
