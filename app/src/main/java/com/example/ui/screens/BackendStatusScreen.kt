package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.example.ui.theme.EmeraldSafe
import com.example.ui.theme.MonoMetricStyle
import com.example.util.FirebaseAvailability
import com.example.util.GuestModeUiCopy
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

data class BackendAuditSnapshot(
    val firebaseInitialized: Boolean = false,
    val projectId: String = "",
    val gcmSenderId: String = "",
    val packageName: String = "",
    val firestoreReachable: Boolean? = null,
    val firestoreNote: String = "",
    val optionalBackendConfigured: Boolean = false
)

@Composable
fun BackendStatusScreen(
    currentUser: FirebaseUser?,
    language: AppLanguage,
    backupCount: Int
) {
    val context = LocalContext.current
    val strings = LocalGoatStrings.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf(BackendAuditSnapshot()) }
    var isRefreshing by remember { mutableStateOf(false) }

    suspend fun inspectStatus() {
        isRefreshing = true
        val backendUrl = BuildConfig.GOATXR_BACKEND_URL.trim()
        val backendConfigured = backendUrl.startsWith("https://", true) || backendUrl.startsWith("http://", true)

        if (!BuildConfig.GOOGLE_SIGN_IN_ENABLED) {
            snapshot = BackendAuditSnapshot(
                firebaseInitialized = false,
                projectId = "",
                gcmSenderId = "",
                packageName = context.packageName,
                firestoreReachable = false,
                firestoreNote = GuestModeUiCopy.backendDisabledNote(language),
                optionalBackendConfigured = backendConfigured
            )
            isRefreshing = false
            return
        }

        val app = if (FirebaseAvailability.isFirebaseAppAvailable(context)) {
            runCatching { FirebaseApp.getInstance() }.getOrNull()
        } else {
            null
        }
        val projectId = app?.options?.projectId.orEmpty()
        val senderId = app?.options?.gcmSenderId.orEmpty()

        var firestoreOk: Boolean? = null
        var firestoreNote = ""
        if (app != null) {
            val res = withTimeoutOrNull(5000L) {
                runCatching {
                    Firebase.firestore.collection("app_config").document("geo_access_policy").get().await()
                }
            }
            when {
                res == null -> {
                    firestoreOk = false
                    firestoreNote = if (language == AppLanguage.TR) "Zaman aşımı (çevrimdışı veya kısıtlı)" else "Timed out (offline or restricted)"
                }
                res.isSuccess -> {
                    firestoreOk = true
                    firestoreNote = if (language == AppLanguage.TR) "Okunabilir • Politika erişilebilir" else "Reachable • Policy readable"
                }
                else -> {
                    firestoreOk = false
                    firestoreNote = res.exceptionOrNull()?.localizedMessage?.take(90)
                        ?: if (language == AppLanguage.TR) "Erişim kısıtlı" else "Access restricted"
                }
            }
        }
        snapshot = BackendAuditSnapshot(
            firebaseInitialized = app != null,
            projectId = projectId,
            gcmSenderId = senderId,
            packageName = context.packageName,
            firestoreReachable = firestoreOk,
            firestoreNote = firestoreNote,
            optionalBackendConfigured = backendConfigured
        )
        isRefreshing = false
    }

    LaunchedEffect(Unit) { inspectStatus() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("backend_status_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                SectionHeader(
                    title = strings.v81.backendTitle,
                    subtitle = strings.v81.backendSubtitle
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { scope.launch { inspectStatus() } },
                    enabled = !isRefreshing,
                    modifier = Modifier.testTag("backend_refresh_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.v81.backendRefreshBtn)
                }
            }
        }

        item {
            GoatGlassCard(modifier = Modifier.widthIn(max = 640.dp)) {
                StatusRow(
                    label = strings.v81.backendGoogleServicesLabel,
                    badge = when {
                        !BuildConfig.GOOGLE_SIGN_IN_ENABLED -> "GUEST MODE"
                        snapshot.firebaseInitialized -> "MATCHED (${snapshot.projectId})"
                        else -> "NOT INITIALIZED"
                    },
                    badgeColor = if (snapshot.firebaseInitialized) EmeraldSafe else AmberWarn,
                    detail = "package=${snapshot.packageName}"
                )
                Spacer(Modifier.height(10.dp))
                StatusRow(
                    label = strings.v81.backendFirebaseAuthLabel,
                    badge = if (currentUser != null) strings.settingsGoogleLinked else strings.settingsGuestLabel,
                    badgeColor = if (currentUser != null) EmeraldSafe else CyanElectric,
                    detail = currentUser?.email ?: if (language == AppLanguage.TR) "Misafir modu aktif — yerel özellikler tam çalışır" else "Guest session — local features fully active"
                )
                Spacer(Modifier.height(10.dp))
                StatusRow(
                    label = strings.v81.backendFirestoreLabel,
                    badge = when {
                        !BuildConfig.GOOGLE_SIGN_IN_ENABLED -> "DISABLED (GUEST)"
                        snapshot.firestoreReachable == true -> "CONNECTED"
                        snapshot.firestoreReachable == false -> "OFFLINE / RESTRICTED"
                        else -> strings.loading
                    },
                    badgeColor = when {
                        !BuildConfig.GOOGLE_SIGN_IN_ENABLED -> AmberWarn
                        snapshot.firestoreReachable == true -> EmeraldSafe
                        snapshot.firestoreReachable == false -> AmberWarn
                        else -> CyanElectric
                    },
                    detail = "${snapshot.firestoreNote} • Local backup entries: $backupCount"
                )
                Spacer(Modifier.height(10.dp))
                StatusRow(
                    label = strings.v81.backendOptionalApiLabel,
                    badge = if (snapshot.optionalBackendConfigured) "CONFIGURED" else "UNCONFIGURED",
                    badgeColor = if (snapshot.optionalBackendConfigured) EmeraldSafe else AmberWarn,
                    detail = if (snapshot.optionalBackendConfigured) {
                        if (language == AppLanguage.TR) "Ödeme/API uç noktası ayarlandı (anahtarlar gizli tutulur)" else "Custom backend endpoint configured (URL hidden)"
                    } else {
                        if (language == AppLanguage.TR) "GOATXR_BACKEND_URL=UNCONFIGURED — sahte ödeme veya sunucu uydurulmaz" else "GOATXR_BACKEND_URL=UNCONFIGURED — no fake checkout or endpoints"
                    }
                )
            }
        }

        item {
            GoatGlassCard(
                modifier = Modifier.widthIn(max = 640.dp),
                highlightBorder = AmberWarn.copy(alpha = 0.45f)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = AmberWarn)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.v81.backendStorageBillingTitle, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.v81.backendStorageBillingBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun StatusRow(
    label: String,
    badge: String,
    badgeColor: androidx.compose.ui.graphics.Color,
    detail: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = if (badgeColor == EmeraldSafe) Icons.Rounded.CloudDone else if (badgeColor == AmberWarn) Icons.Rounded.CloudOff else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = badgeColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            StatusBadge(text = badge, color = badgeColor)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = detail,
            style = MonoMetricStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
