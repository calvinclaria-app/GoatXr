# GoatXr (V8.1)

**GoatXr** is an ad-free, open-source-first Android VPN/Proxy client, circumvention laboratory, remote Linux server operations hub, database center, remote web hosting studio, and Firebase-backed proxy & VPS/VDS marketplace built with Kotlin and Jetpack Compose.

---

## Key Capabilities

### 1. VPN & DNS Circumvention Core (`app/src/main/java/com/example/vpn/`)
- **P0 `VpnService.protect()` & TUN Lifecycle Guarantee**: Establishes the Android TUN interface (`VpnService.Builder.establish()`) before protected upstream handshakes, pre-allocates TCP file descriptors (`SocketFdInitializer.ensureTcpFd`) before `VpnService.protect(socket)`, tracks `ProtectFailureContext` diagnostics, and handles `onRevoke()` / `onDestroy()` cleanly without ever falling back to unprotected sockets.
- **Honest Tunnel vs. Exit-IP State**: Separates TUN/proxy handshake readiness from external exit-IP lookup verification, showing `"Connected — exit IP not verified"` (`Bağlandı — çıkış IP doğrulanmadı`) when the tunnel and upstream handshake succeed even if external IP-echo verification cannot complete.
- **Multi-Transport DNS Resolution (`DnsCircumventionResolver`)**: Supports RFC 8484 DNS-over-HTTPS (DoH), RFC 7858 DNS-over-TLS (DoT port 853 with strict hostname verification), and standard UDP/53 with an optional circumvention fallback chain (`Active -> Cloudflare DoH -> Google DoH -> Quad9 DoH -> DoT -> UDP`).
- **24-Category Connection Diagnostics (`ConnectionErrorClassifier` + `DiagnosticRedactor`)**: Assigns structured `V8_*` diagnostic codes across all 24 categories and pairs them with live lifecycle snapshots, `Socket Protect Self-Check`, and IPv4/IPv6 reachability probes in `ConnectionLabScreen`.
- **Honest Protocol Engine Reporting (`TunEngineAdapter`)**: Reports accurately whether native JNI engines (`libtun2socks`, `libwg-go`, `libovpnexec`, `libgojni`) are linked. On Android 10+, HTTP/HTTPS uses `VpnService.Builder.setHttpProxy` plus protected DNS relay with clear partial-relay status; protocols without a bundled native core never report a fake `CONNECTED` state.

### 2. GoatXr File Center (`Settings > GoatXr File Center`)
- **Zero-Permission SAF Document Picker**: Uses Android Storage Access Framework (`OpenDocument` / `CreateDocument`) without requesting `MANAGE_EXTERNAL_STORAGE` or broad media permissions.
- **Safe ZIP & Config Inspection**: Validates ZIP archives against Zip-Slip path traversal, nested archives, executables (`.apk`, `.dex`, `.so`, `.sh`, `.exe`, `.bat`), >32 entries, and >10 MiB uncompressed zip bombs; inspects `.ovpn`, `.conf`, `.json`, `.txt`, and `.wg` configs with masked previews, SHA-256 deduplication, Keystore encryption, and explicit confirmation (never auto-connects).
- **Cloud Storage Blaze Notice**: Cloud attachment uploads stay disabled by default and clearly note that Firebase Cloud Storage requires an active Blaze billing plan and provisioned bucket; all local File Center features operate offline.

### 3. GoatXr Hall of Fame (`Settings > Hall of Fame`)
- **Verified Uptime Tracking**: Records only verified `ConnectionState.CONNECTED` active sessions in Room (`VerifiedConnectionSessionEntity`) using unique session tokens, 30-second heartbeats, and startup orphan recovery (`RECOVERED`).
- **7 Progressive Tiers + Neutral Mode**: Tracks *Arpa Çırağı* (1st connection), *Şarap Ustası* (2h), *Viski Lordu* (5h), *Süper Ayyaş Kahramanı* (10h), *Müptezello* (50h), *GoatXr Efsanesi* (150h), and *Boynuzlu Efsane* (500h), with a toggle for neutral milestone labels.
- **Privacy-Safe Share Cards**: Generates 9:16 and 1:1 PNG share cards locally via Android `Bitmap`/`Canvas` and shares via `FileProvider` (`Intent.ACTION_SEND`) without including IP addresses, server hosts, or credentials.

### 4. Experimental App Convert Lab (`Settings > GoatXr Experimental Lab`)
- **Standard VpnService Per-App Routing**: Attempts selective app routing strictly via single-mode `VpnService.Builder.addAllowedApplication` OR `addDisallowedApplication` (never mixing both) across launcher-queryable installed packages, gated by a mandatory verbatim experimental disclosure dialog (`I UNDERSTAND` / `USE STANDARD PROXY INSTEAD` / `CANCEL`).
- **Play-Policy Compliant**: Never modifies, decompiles, patches, or re-signs third-party APKs and never requests `QUERY_ALL_PACKAGES` or `REQUEST_INSTALL_PACKAGES`.

### 5. Backend & Sync Audit (`Settings > Backend & Sync Status`)
- Live inspection of `google-services.json` package match (`com.aistudio.goatxrvpn.qwkzmp`), Google Sign-In state via Credential Manager, Cloud Firestore reachability, optional `BuildConfig.GOATXR_BACKEND_URL` (`UNCONFIGURED` reported honestly), and Firebase Cloud Storage billing requirements.

### 6. Server Hub, Database Center, Web Hosting Studio & Marketplace
- Retains full V5.0 SSH2/TOFU, SFTP/FTPS/FTP, honest RDP probe, MySQL/MariaDB/PostgreSQL/MongoDB management, remote Linux LAMP hosting studio, and Firebase Marketplace + `/backend` Express API capabilities.

---

## Configuration & Secrets

- **Android Environment (`.env.example`)**: Configure optional secrets via the AI Studio Secrets panel. Never hardcode private API keys or credentials.
- **Backend (`/backend/.env`)**: Configure `FIREBASE_PROJECT_ID`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`, `PAYPAL_CLIENT_ID`, `PAYPAL_CLIENT_SECRET`, and `ALLOWED_CORS_ORIGINS` before deploying `/backend`.
- **Firebase**: `firebase-blueprint.json` and `firestore.rules` define the schema and zero-trust rules.

---

## Building & Testing

```bash
# Run Android JVM unit & Robolectric tests
./gradlew :app:testDebugUnitTest --no-daemon

# Build Android debug APK
./gradlew :app:assembleDebug --no-daemon

# GitHub Actions Automated APK Build
# Workflow: .github/workflows/build-apk.yml (triggers on workflow_dispatch and push to main)
# Optional GitHub Secrets: DEBUG_KEYSTORE_BASE64, GOOGLE_SERVICES_JSON_BASE64, GOATXR_BACKEND_URL

# Run backend unit & HTTP tests (Node 20+)
cd backend && node --test test/marketplace.test.js

# Run Firestore rules tests (requires Firebase Emulator Suite running on 127.0.0.1:8085)
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

---

## License & Open Source Notice

- **License status**: License not yet declared (no root `LICENSE` file is currently committed in the repository).
- **Third-Party Libraries**: Detailed attributions are viewable inside the app under **Settings -> Open Source & Licenses**.
