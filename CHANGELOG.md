# Changelog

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
