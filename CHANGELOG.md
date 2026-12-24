# Changelog

## Version 32.1 — Connection UX & Native Core Repair (local candidate; versionCode 54)

### P0 — Single Melissa Connection Card & State Machine
- Replaced duplicate status badge / `MelissaMascotStatusPill` / hero switch on `DashboardScreen` with a single unified **`MelissaConnectionCard`** featuring a blended PG-13 full/half-body vector Goat Man background scene (`NEUTRAL`, `RUNNING`, `PRAYING`, `LANDSCAPE_SUCCESS`, `CONCERNED`, `DISCONNECTING`).
- Added canonical 13-state **`ConnectionStateMachine`** (`IDLE`, `PREPARING`, `PERMISSION_REQUIRED`, `ENGINE_LOADING`, `CONNECTING`, `TUN_ESTABLISHING`, `HANDSHAKING`, `VERIFYING_EXIT_IP`, `CONNECTED`, `RETRYING`, `DISCONNECTING`, `FAILED`, `REVOKED`) with illegal-transition rejection and duplicate Connect tap guard.
- Fixed root-cause error masking in **`TunEngineAdapter.resolveEngineErrorCode`** and **`ConnectionFailureCard`** so network/proxy/auth/timeout errors are never replaced with generic `"VPN core initialization failed."`.
- Removed the manual `"Refresh IP"` button from the primary dashboard IP card (replaced with automatic debounced refresh via `NetworkChangeObserver`) and updated unmeasured packet loss to display `"Ölçülmedi"` instead of `0%`.

### P0 — Modular Native Core Adapters & Honest Registry
- Expanded `NativeCoreStatus` to all 9 canonical statuses (`CORE_READY`, `CORE_LOADING`, `CORE_MISSING`, `CORE_UNSUPPORTED_ABI`, `CORE_INTEGRITY_FAILED`, `CORE_LICENSE_BLOCKED`, `CORE_CONFIG_UNSUPPORTED`, `CORE_INITIALIZATION_FAILED`, `CORE_RUNTIME_FAILED`).
- Added unified `VpnEngineAdapter` contract, single-TUN-owner `EngineSessionController`, `LibboxEngineAdapter` (GPL-3.0 gate + JSON config builder + redaction), `Tun2SocksEngineAdapter` (TCP-only HTTP/SOCKS4 + SOCKS5 UDP echo gate), and `OpenVpn3EngineAdapter` (`.ovpn` parser + PEM redaction).
- Updated `OpenSourceRegistry` with accurate upstream licenses (`WireGuard Apache-2.0`, `sing-box GPL-3.0`, `tun2socks MIT`, `OpenVPN 3 AGPL-3.0 OR MPL-2.0`).

### P1 — Auto Plus Failover & NetworkChangeObserver
- Added permission-minimal debounced **`NetworkChangeObserver`** (zero location/SSID/BSSID permissions) wired into `GoatXrViewModel`.
- Added bounded **`AutoPlusCoordinator`** (max 5 attempts default, no duplicate candidates per cycle, skips non-retryable categories & unsupported cores, exponential backoff + cooldown, protects purchased/private `WEBSHARE` proxies unless opted in, cancel action, never hijacks an already-connected session).

### BLOCKED / Honest Gaps
- `sing-box/libbox`, `tun2socks`, and `OpenVPN 3 Core` native binaries **are NOT bundled** in this build (`go`, `gomobile`, `cmake`, `ninja`, and Android NDK are absent in the build environment; `sing-box` also requires GPL-3.0 root license resolution).
- Signed release (`my-upload-key.jks`), Git branch/PR (no `.git`), Play Console preflight, and live Android device/ADB tests remain `BLOCKED`.

---

## Version 32.0 — GoatXR Melissa (versionCode 54 — local debug candidate; Play Console preflight BLOCKED)

### P0 — Brand & Identity
- Rebranded primary visible app name and header to **`GoatXR Melissa`** (`strings.xml`, `values-en/strings.xml`, `metadata.json`, `settings.gradle.kts`, `AppVersionInfo.PRODUCT_NAME`).
- Added dynamic **App Information** card in `AboutGoatXrSubScreen` showing product name, `versionName` (`32.0`), `versionCode` (`54`), and `applicationId`.

### P1 — Home Dashboard, Melissa Mascot & Check IP
- Added lightweight PG-13 vector **`MelissaMascotBadge` / `MelissaMascotStatusPill`** (connected sunglasses goat, reconnecting hopeful goat, disconnected calm goat, error concerned goat; respects `ANIMATOR_DURATION_SCALE` and pauses in background; zero tobacco/alcohol/adult imagery).
- Separated pre-VPN baseline IP (**"Mevcut İnternet IP'si (VPN Öncesi)"**) from post-connect **"VPN Çıkış IP'si"** using Amazon Check IP primary + IPify + Cloudflare Trace fallback (`baselineIpState`, strictly in-memory, never saved to history).
- Added real network type (`Wi-Fi`/`Mobile`/`Ethernet`), route mode (`Cihaz Geneli` vs `Yalnızca Seçili Uygulama`), masked server host, and honest Kill Switch status (`Aktif Değil`).

### P2 — Oto Plus & NAT Traversal
- Created **`OtoPlusEngine`** and **`OtoPlusScreen`** (OFF by default behind explicit disclosure; excludes legacy PPTP; purchased/owned priority; free public sources OFF by default; bounded candidate cap, timeout, retries, daily data budget, cooldown, low-battery pause; credential-free summaries).
- Added honest **NAT Traversal / UDP Ulaşılabilirlik** card to `ProtocolsScreen` (`TURN: NOT CONFIGURED`, no fake "Proxy NAT" protocol).

### P3 — Web Proxy & Secondary Marketplace
- Replaced primary bottom-nav `MARKETPLACE` with **`WEB_PROXY`** (`WebProxyBrowserScreen`), a hardened ephemeral mobile browser (zero Google/Chrome branding, strict TLS cancelling invalid certs, blocks `javascript:`/`file:`/`content:`/`data:`/`intent:`, zero JS bridges, honest Direct vs Tunnel route indicator, reduced-data toggle, session wipe).
- Preserved full `MarketplaceScreen` and all data/models/Firebase/backend integrations under **`Settings > Marketplace`** and the Web Proxy toolbar button.

### P4/P5 — App-only Tunnel & Opt-in Boot Reminder
- Upgraded `AppConvertScreen` to **`App-only Tunnel`** with `"Diğer uygulamalar normal ağı kullanır"` disclosure, manual package validation via `PackageManager` (no `QUERY_ALL_PACKAGES`), and optional OFF-by-default status bubble toggle.
- Added strictly opt-in `GoatVpnBootReceiver` (`bootAutoStartEnabled` defaults OFF) that never bypasses `VpnService.prepare()` and posts a reconnect reminder notification.

### Known External Blockers
- Signed release (`my-upload-key.jks`), Git branch/PR (no `.git` directory), Play Console `versionCode` preflight, real Android device/ADB tests, and live TURN/Relay backend remain `BLOCKED` / `NOT CONFIGURED`.

---

## Version 28.0 (versionCode 53 — local candidate; Play Console max check BLOCKED)

### P0/P1 — Transport & GOAT IP Intelligence
- **RFC 1928 SOCKS5 `UDP ASSOCIATE`**: Added `Socks5UdpAssociateClient` with TCP control + bound UDP relay, RFC 1929 optional auth, IPv4/Domain/IPv6 `ATYP` round-trip, wildcard bind resolution, relay source validation, non-zero `FRAG` rejection, fail-fast `protect()`, and coupled TCP/UDP teardown.
- **Honest Per-Protocol UDP Capability**: Added `ProxyTester.probeUdpTransport(...)` and protocol matrix; `HTTP`/`HTTPS`/`SOCKS4` strictly report `udpSupported = false` and never claim UDP support.
- **GOAT IP Intelligence**: Added `GoatIpIntelligence` and `IpCheckService.verifyMultiProviderExitIp(...)` prioritizing **Amazon Check IP** (`checkip.amazonaws.com`), **IPify** (`api.ipify.org`), and **Cloudflare Trace** (`cloudflare.com/cdn-cgi/trace`). Rejects private, loopback, link-local, CGNAT, ULA, multicast, doc, and HTML responses; separates IPv4 and IPv6; classifies `VERIFIED`/`PARTIAL`/`MISMATCH`/`ROUTE_BYPASS_SUSPECTED`/`FAILED` honestly.

### P2 — Minecraft / Goat Gaming Mesh
- **Fixed Failed TCP Probe Bug**: `GoatGamingMesh.probePeerReachability(...)` no longer reports failed TCP connects as `RELAYED` with `100%` loss — sets `UNVERIFIED` with `null` RTT and `null` loss.
- **Minecraft Bedrock Profile & UDP Echo Probe**: Added `Minecraft (Bedrock)` (`UDP/19132`), sequence-numbered `GXMS` UDP echo probe (`probePeerUdpEcho`), `MeshMetricsCalculator` (RTT, jitter, sliding-window loss, byte-delta kbps), room lifecycle state machine (`MeshRoomLifecycleStage`), live peer metrics table UI, and explicit `RELAY NOT CONFIGURED` disclosure for WAN/CGNAT.

### P3 — Privacy-Minimal VPN Notification & UI
- **Minimal Private Notification**: `VpnNotificationBuilder` now shows ONLY the ISO-2 country code (`GX`/`--` fallback, never `UN`) and a single disconnect action, strips exit IP, city, full country name, protocol, ping, speeds, and `BigTextStyle`, and switches to `VISIBILITY_PRIVATE` with a generic `publicVersion` (`"GOATXR VPN"`).
- **Dashboard & Dialog System**: Added compact **GOAT IP INTELLIGENCE** card to `DashboardScreen` (real values only) and extended `GoatConfirmDialog` with `GoatDialogType` (`CONFIRMATION`, `ERROR`, `WARNING`, `INFORMATION`), expandable redacted `details`, `destructive`, `dismissible`, and `isLoading` options.

### Known External Blockers (Honest Status)
- **Signed Release (`my-upload-key.jks` / GitHub Secrets)**: Not present (`NO_UPLOAD_KEY`) — debug APK/AAB builds only.
- **Play Console `versionCode` Preflight**: `BLOCKED` (no Play Console access; local bumped from `52` to `53`).
- **Native Cores**: `sing-box` (`libbox.aar`), `tun2socks`, and `OpenVPN 3` remain `CORE_MISSING` (never downloaded at runtime).
- **WireGuard `kind == "VPN"` Service Hookup**: Bundled `.so` present, service path still requires device verification.
- **WAN/CGNAT Gaming Relay**: `RELAY NOT CONFIGURED` (external relay backend required).

---

## Version 8.1 (versionCode 51)

### Critical Fix (P0)
- **VPN Socket Protection & TUN Lifecycle**: Fixed `"VpnService.protect() returned false on upstream proxy socket"` by establishing the TUN interface (`builder.establish()`) before protected upstream handshakes, pre-allocating TCP socket file descriptors via `SocketFdInitializer.ensureTcpFd()` prior to calling `VpnService.protect()`, closing sockets immediately when protection fails without fallback, recording structured `ProtectFailureContext`, and handling `onRevoke()`/`onDestroy()` cleanly.
- **Honest Exit-IP Status**: Separated TUN/proxy handshake readiness from exit-IP verification so verified tunnels with unreachable IP-echo endpoints display `"Connected — exit IP not verified"` (`Bağlandı — çıkış IP doğrulanmadı`) rather than false disconnect errors or fabricated exit IPs.

### New Features
- **Connection Lab V8.1**: Added live `VpnDiagnosticSnapshot` observer, `Socket Protect Self-Check`, IPv4/IPv6 reachability checks, UDP forwarding disclosure, and enriched redacted diagnostic reports.
- **Backend & Sync Status (`Settings > Backend & Sync Status`)**: Live audit of Firebase Auth, Cloud Firestore, `google-services.json` (`com.aistudio.goatxrvpn.qwkzmp`), optional `GOATXR_BACKEND_URL`, and Cloud Storage Blaze billing disclosure.
- **GoatXr File Center (`Settings > GoatXr File Center`)**: Local-first SAF file workspace (`OpenDocument`/`CreateDocument`) with safe ZIP inspection (Zip-Slip, zip-bomb, nested-archive, and executable blocking), masked `.ovpn/.conf/.json/.txt/.wg` inspection with Keystore encryption and explicit confirmation (no auto-connect), SHA-256 deduplication, and disabled-by-default Cloud Attachment toggle with Blaze billing guard.
- **GoatXr Hall of Fame (`Settings > Hall of Fame`)**: Tracks verified `CONNECTED` VPN uptime in Room (`VerifiedConnectionSessionEntity`) with 30s heartbeats and orphan recovery across 7 tiers (*Arpa Çırağı* through *Boynuzlu Efsane*), neutral achievement label toggle, privacy-safe 9:16 & 1:1 PNG share cards via `FileProvider`, and honest `PlayGamesSyncAdapter` capability status.
- **GoatXr Experimental Lab (`Settings > GoatXr Experimental Lab`)**: Per-app routing via standard `VpnService.Builder.addAllowedApplication` / `addDisallowedApplication` (strict single-mode, installed-package filtered, zero APK patching) gated by the mandatory verbatim experimental disclosure dialog.

### Database & Compatibility
- Upgraded Room schema `version = 4 -> 5` with non-destructive `MIGRATION_4_5` preserving all existing V5.0 data.

### V24 Network & Core Repair (Same Release Track: 8.1 / versionCode 51)
- **Engine Health & ABI Matrix**: Consolidated `EngineHealthManager` on `NativeCoreManager.registry()`, replaced generic `ENGINE READY` with honest `PARTIAL READY` when only WireGuard Go and scoped proxy bridge are ready, removed stale `"wg-go.so unbundled"` text, filtered removed `armeabi` ABI, and updated upstream references (`singbox-libbox/libbox-android`, `xjasonlyu/tun2socks`, `OpenVPN/openvpn3`).
- **HTTP 405 Proxy Diagnostic Fix**: Replaced `OPTIONS /` in `V17AdaptiveConnectionEngine` with strict `CONNECT api.ipify.org:443 HTTP/1.1` (plus strict TLS + hostname verification for `HTTPS`) and explicit status classification for `200`, `407`, `403`, `405`, and malformed responses.
- **Minecraft LAN Discovery & Safe Routes**: Added `MinecraftLanDiscovery` (RakNet vs NetherNet `26.60+`/UDP `7551`, BDS `server.properties` parser, subnet info, AP/client isolation disclosure, 10-step world-load checklist, `NOT CONFIGURED` relay badge) and `VpnLanRouteHelper` (Android 13+ RFC1918/`fe80::/10` exclusion helper without `allowBypass()`).
- **Transparent Region Policy & Mascot Dialog**: Added `policyEnabled`, `emergencyDisable`, `legalReviewApproved`, `policyVersion`, `EU (EU) 2018/302` notice, and raw-IP-free audit summaries to `GeoAccessService`, removed covert locale transmission, and built reusable PG-13 compliant `GoatConfirmDialog` / `GoatRegionDialog`.
- **CI/CD Checksums & Release Gating**: Added `pull_request` trigger, `SHA256SUMS.txt` verification, and conditional secret-gated signed release APK/AAB jobs in `.github/workflows/build-apk.yml`.
- **Baphomet 9:16 Intro & Local Bridge Hardening**: Bundled `res/raw/baphomet_intro.mp4` with Mute/Unmute, Replay, and lifecycle pause/resume; upgraded `LocalSocksHttpBridge`, `ProxyTester`, and `IpCheckService` (removed global `Authenticator.setDefault`).

---

## Version 5.0

### New Features & Enhancements
- **VPN Core Hardening & Circumvention Laboratory**:
  - Added multi-transport DNS circumvention (`DnsCircumventionResolver`) supporting RFC 8484 DNS-over-HTTPS (DoH), RFC 7858 DNS-over-TLS (DoT port 853 with strict hostname verification), and standard UDP/53 with an optional circumvention fallback chain.
  - Enforced fail-fast `VpnService.protect()` guarantees (`SocketProtectionException`) so tunnel bypass sockets never silently fall back to unprotected connections.
  - Expanded structured connection diagnostics from 13 to 24 `ConnectionErrorCategory` variants with `DiagnosticRedactor` secret scrubbing and added `ConnectionLabScreen` (timeouts, retry policy, MTU presets, IPv4/IPv6 routing, DoH/DoT/UDP fallback controls, live endpoint diagnostics).
  - Added `OpenSourceScreen` in Settings transparently listing bundled libraries and current license declaration status.
- **Server Management Hub (SSH2, SFTP, FTPS, FTP, Honest RDP)**:
  - Integrated multi-session SSH2 client (`SshClientManager` backed by JSch) with Room-persisted Trust-On-First-Use (TOFU) host-key verification (`StrictHostKeyChecking = yes` + MITM mismatch blocking), non-root Linux system inspection, and `sudo`/destructive command risk gates.
  - Added `RemoteFileManager` supporting SFTP over verified SSH, explicit FTPS with strict TLS (`AndroidDefaultHostnameVerifier`), and opt-in-only FTP (`allowInsecurePlainFtp`), with POSIX path traversal clamping, atomic temp-file writes, and octal `chmod`.
  - Added `RdpEngineAdapter` to store Windows/`xrdp` profiles and run TCP reachability probes while honestly disclosing when no native FreeRDP JNI binary is linked.
- **Database Management Center**:
  - Added `DatabaseManagerRepository` and `DatabaseManagerScreen` supporting MySQL, MariaDB, PostgreSQL, and MongoDB (`mongodb://` + DoH-resolved `mongodb+srv://`), read-only default mode, bounded `LIMIT 100` `SELECT` queries, strict TLS verification, and optional `-L` SSH local port forwarding.
- **Remote Web Hosting Studio**:
  - Added `WebHostingStudioRepository` and `WebHostingStudioScreen` for remote Linux Apache/PHP/MariaDB inspection, distro-aware (APT/DNF/Pacman) installation planning with user approval, VirtualHost generation, service lifecycle control, tar.gz backups, diffed code editing, and sandboxed static-only HTML preview.
- **Marketplace V5.0 VPS/VDS Extensions & Inquiries**:
  - Added `MarketplaceCategory.VPS_VDS` and non-secret VPS hardware/SLA fields (`cpuCores`, `ramGb`, `storageGb`, `storageType`, `networkSpeed`, `trafficAllowance`, `datacenterLocation`, `virtualizationType`, `availableOs`, `rootAccessIncluded`, `billingPeriod`, `availabilityStatus`) to listings with RAM/Virt quick filters.
  - Added protected buyer-seller `marketplace_inquiries` collection, Firestore zero-trust rules, inquiry/reply UI dialogs, and `/backend` v5.0 endpoints (`/v1/health`, `/v1/marketplace/validate-vps`, `/v1/inquiries`).

### Security & Localization
- Upgraded Room database schema `version = 3 -> 4` with non-destructive `MIGRATION_3_4` adding server, SSH fingerprint, transfer history, terminal history, database profile/history, and web hosting deployment tables.
- Verified full Turkish (`AppLanguage.TR`) and English (`AppLanguage.EN`) translation parity across all V5.0 screens, diagnostics, and resource strings.

---

## Version 2.8

### New Features & Enhancements
- **SVG Country Flags**: Replaced country emoji flags across Locations, Proxy Hub, Server Detail, Marketplace, and Security Settings with cached RestCountries v5 SVG flags (`https://flags.restcountries.com/v5/svg/{country_code}.svg`), strict ISO 3166-1 alpha-2 validation, and ISO/globe fallbacks.
- **ProxyScrape Provider Integration**: Replaced the legacy single built-in proxy feed with two independent, deduplicated ProxyScrape feeds (Plain Text API & JSON CDN), Room v2→v3 migration preserving user profiles/favorites, rate-limit/timeout handling, and `"Unknown"` metadata honesty.
- **Compact Proxy Cards & Controlled Auto-Ping**: Redesigned Free Proxy cards into compact mobile cards matching Locations with filtering/sorting, cancellable concurrent TCP latency measurement (`Semaphore(4)`) with 60-second caching, and strict separation between TCP reachability and protocol verification.
- **Material UI Default Theme**: Introduced `GoatThemeStyle.MATERIAL_UI` (dark navy surfaces `#060B18`/`#081124`/`#0F1B35` with cyan, teal, and violet accents) as the default theme for new installs without overwriting existing user preferences.
- **Complete Turkish Localization**: Set Turkish (`AppLanguage.TR`) as the default application language with full localization across UI screens, dialogs, enums, ViewModel banners, Android XML strings (`values/strings.xml` + `values-en/strings.xml`), and foreground notifications, while retaining English and multi-language fallbacks (`target -> EN -> TR`).
- **13-Category Connection Diagnostics**: Added structured diagnostic classification covering all 13 failure modes (including country restrictions, timeouts, auth failures, DNS failures, TLS errors, permission denials, TUN failures, and unsupported protocols) with localized Turkish/English explanations and one-tap recovery actions on the Dashboard.

### Bug Fixes & VPN Engine Hardening
- Synchronized `GoatXrVpnService` start/rebuild/disconnect operations with mutex + connection generation tokens to prevent overlapping intents and TUN file-descriptor leaks.
- Fixed Dashboard throughput calculation to measure per-second byte deltas instead of dividing cumulative bytes.
- Eliminated global `java.net.Authenticator` credential leaks in `IpCheckService` and added response bounds + socket protection validation.
- Enhanced `TunPacketProcessor` with `TunDnsPacketCodec` supporting IPv4 & IPv6 UDP/53 DNS parsing/framing, secondary DNS fallback, socket cleanup, and honest non-DNS packet counters.
- Enforced honest tunnel capability gating: HTTP/HTTPS on Android 10+ uses `VpnService.Builder.setHttpProxy` + scoped protected DNS relay (explicitly badged as partial HTTP+DNS relay rather than full TCP/UDP VPN), while SOCKS4/SOCKS5/WireGuard/OpenVPN/V2Ray/Shadowsocks refuse to falsely report `CONNECTED` without native `tun2socks`/protocol cores.
