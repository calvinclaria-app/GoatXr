# GoatXr (V28.0)

**GoatXr** is an ad-free, open-source-first Android VPN/Proxy client, circumvention laboratory, remote Linux server operations hub, database center, remote web hosting studio, and Firebase-backed proxy & VPS/VDS marketplace built with Kotlin and Jetpack Compose.

---

## Key Capabilities

### 1. VPN, SOCKS5 UDP & DNS Circumvention Core (`app/src/main/java/com/example/vpn/`)
- **RFC 1928 SOCKS5 `UDP ASSOCIATE` (`Socks5UdpAssociateClient`)**: Real TCP control + bound UDP relay client with RFC 1929 optional auth, IPv4/Domain/IPv6 `ATYP` framing, wildcard bind resolution, relay source validation, non-zero `FRAG` rejection, and fail-fast `protect()`. `HTTP`/`HTTPS`/`SOCKS4` explicitly report no UDP support.
- **GOAT IP Intelligence (`GoatIpIntelligence` + `IpCheckService`)**: Multi-provider Exit IP verification prioritizing `checkip.amazonaws.com`, `api.ipify.org`, and `cloudflare.com/cdn-cgi/trace`, with strict public-IP validation, IPv4/IPv6 separation, and `AGREED`/`DISAGREED`/`INSUFFICIENT` cross-checks.
- **Privacy-Minimal VPN Notification (`VpnNotificationBuilder`)**: Displays only ISO-2 country code (`--`/`GX` fallback, never `UN`) and a single disconnect action, with `VISIBILITY_PRIVATE` and a generic lock-screen `publicVersion`.
- **P0 `VpnService.protect()` & TUN Lifecycle Guarantee**: Establishes the Android TUN interface (`VpnService.Builder.establish()`) before protected upstream handshakes, pre-allocates TCP file descriptors (`SocketFdInitializer.ensureTcpFd`) before `VpnService.protect(socket)`, tracks `ProtectFailureContext` diagnostics, and handles `onRevoke()` / `onDestroy()` cleanly without ever falling back to unprotected sockets.
- **Honest Tunnel vs. Exit-IP State**: Separates TUN/proxy handshake readiness from external exit-IP lookup verification, showing `"Connected — exit IP not verified"` (`Bağlandı — çıkış IP doğrulanmadı`) when the tunnel and upstream handshake succeed even if external IP-echo verification cannot complete.
- **Multi-Transport DNS Resolution (`DnsCircumventionResolver`)**: Supports RFC 8484 DNS-over-HTTPS (DoH), RFC 7858 DNS-over-TLS (DoT port 853 with strict hostname verification), and standard UDP/53 with an optional circumvention fallback chain (`Active -> Cloudflare DoH -> Google DoH -> Quad9 DoH -> DoT -> UDP`).
- **24-Category Connection Diagnostics (`ConnectionErrorClassifier` + `DiagnosticRedactor`)**: Assigns structured `V8_*` diagnostic codes across all 24 categories and pairs them with live lifecycle snapshots, `Socket Protect Self-Check`, and IPv4/IPv6 reachability probes in `ConnectionLabScreen`.
- **Honest Protocol Engine Reporting (`NativeCoreManager` + `EngineHealthManager` + `TunEngineAdapter`)**: Reports `PARTIAL READY` when WireGuard Go (`wireguard-android`) and the scoped local `HTTP`/`HTTPS`/`SOCKS4`/`SOCKS5` bridge are available while `libbox-android` (sing-box), `tun2socks`, and `OpenVPN 3` are unbundled (`CORE_MISSING`). Filters valid NDK ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and never downloads unverified binaries at runtime.

### Engine Matrix (Honest Status)
| Engine / Core | Upstream Reference | Status |
|---|---|---|
| WireGuard Go | `com.wireguard.android:tunnel` (bundled `.so` across 4 ABIs) | Bundled (`READY`) |
| Local Scoped Proxy Bridge | Built-in `LocalSocksHttpBridge` + `Socks5UdpAssociateClient` | Bundled (`HTTP/S`/`SOCKS4` TCP only; `SOCKS5` TCP + RFC 1928 `UDP ASSOCIATE`) |
| sing-box (`libbox.aar`) | `github.com/singbox-libbox/libbox-android` | `CORE_MISSING` (not bundled) |
| `tun2socks` | `github.com/xjasonlyu/tun2socks` | `CORE_MISSING` (not bundled) |
| OpenVPN 3 | `github.com/OpenVPN/openvpn3` | `CORE_MISSING` (not bundled) |

### Minecraft LAN / Bedrock, Goat Gaming Mesh & Transparent Region Policy
- **Minecraft LAN & Gaming Mesh (`MinecraftLanDiscovery` + `GoatGamingMesh`)**: Supports Java (`TCP/25565`) and Bedrock (`UDP/19132`), RakNet vs NetherNet (`BDS 26.60+`, UDP `7551`) detection, `server.properties` parsing, sequence-numbered `GXMS` UDP echo probe (real RTT, jitter, sliding-window loss, nullable unmeasured metrics), room lifecycle state machine, and an honest `RELAY NOT CONFIGURED` badge for WAN/CGNAT. Android 13+ RFC1918/link-local `excludeRoute` helper runs only on catch-all routes (never `allowBypass()`).
- **Transparent Region Policy (`GeoAccessService` + `GoatRegionDialog`)**: Blanket/hardcoded regional blocking is disabled by default (`policyEnabled = false`). Enforcement activates only with explicit operator configuration, supports an emergency kill-switch, references EU Geo-blocking Regulation `(EU) 2018/302`, collects zero covert locale/SIM/timezone fingerprints, and omits raw IPs from audit summaries.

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

# Verify APK checksum
sha256sum app/build/outputs/apk/debug/app-debug.apk

# GitHub Actions Automated APK/AAB Build
# Workflow: .github/workflows/build-apk.yml (triggers on workflow_dispatch, pull_request, and push to main)
# Optional GitHub Secrets: DEBUG_KEYSTORE_BASE64, GOOGLE_SERVICES_JSON_BASE64, GOATXR_BACKEND_URL,
# RELEASE_KEYSTORE_BASE64, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD
# Outputs: app-debug.apk, SHA256SUMS.txt, and conditionally signed app-release.apk / app-release.aab

# Run backend unit & HTTP tests (Node 20+)
cd backend && node --test test/marketplace.test.js

# Run Firestore rules tests (requires Firebase Emulator Suite running on 127.0.0.1:8085)
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

---

## License & Open Source Notice

- **License status**: License not yet declared (no root `LICENSE` file is currently committed in the repository).
- **Third-Party Libraries**: Detailed attributions are viewable inside the app under **Settings -> Open Source & Licenses**.
