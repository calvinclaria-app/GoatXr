# Third-Party Notices — GoatXR Vanilla

Repository: `https://github.com/calvinclaria-app/GoatXr`

> **Root Repository License Status:** No root `LICENSE` file is currently declared in this repository (`HAS_DECLARED_ROOT_LICENSE = false`). Do **not** distribute GPL-3.0 or AGPL-3.0 binaries in production until a compatible root license and complete Corresponding Source distribution process are published.

## Bundled Native & Runtime Dependencies

| Component | Version / Artifact | License | Status in Current APK | Notes |
| --- | --- | --- | --- | --- |
| WireGuard Android Tunnel | `com.wireguard.android:tunnel:1.0.20230427` | Apache-2.0 | **Bundled** (`libwg-go.so`, `libwg-quick.so`, `libwg.so` across 4 ABIs) | Official Maven Central artifact. |
| AndroidX / Jetpack Compose / Material 3 / Room / DataStore / WorkManager / Credential Manager | Pinned via `gradle/libs.versions.toml` | Apache-2.0 | **Bundled** | Standard Android Jetpack libraries. |
| Kotlin / Coroutines / Kotlinx Serialization | Pinned via `gradle/libs.versions.toml` | Apache-2.0 | **Bundled** | Runtime & serialization. |
| OkHttp / Retrofit / Moshi / Coil | Pinned via `gradle/libs.versions.toml` | Apache-2.0 | **Bundled** | Networking, DoH transport, SVG/image rendering. |
| Firebase Android SDK (Auth, Firestore, AI, App Check) | Pinned via Firebase BoM | Apache-2.0 | **Bundled** | Optional cloud sync & AI diagnostics. |
| JSch (mwiede fork) | Pinned via `gradle/libs.versions.toml` | Revised BSD / ISC | **Bundled** | SSH2 / SFTP client. |
| Apache Commons Net | Pinned via `gradle/libs.versions.toml` | Apache-2.0 | **Bundled** | FTP/FTPS transfer client. |
| MariaDB Connector/J | Pinned via `gradle/libs.versions.toml` | LGPL-2.1 | **Bundled** | MySQL/MariaDB JDBC client. |
| PostgreSQL JDBC Driver | Pinned via `gradle/libs.versions.toml` | BSD-2-Clause | **Bundled** | PostgreSQL JDBC client. |
| MongoDB Java Driver (Sync) | Pinned via `gradle/libs.versions.toml` | Apache-2.0 | **Bundled** | MongoDB sync client. |
| ProxMint Free Proxy Directory | API feed | CC BY 4.0 | Data source only | Independent public directory; no security/privacy guarantee. |

## Unbundled / CI-Gated Native VPN Cores (NOT in Current APK)

| Component | Upstream / Artifact | License | Status | Integrity / Obligations |
| --- | --- | --- | --- | --- |
| **sing-box / libbox** | `com.github.singbox-libbox:libbox-android:1.14.10` (successor to deprecated `singbox-android/libbox`) | **GPL-3.0** | `CORE_MISSING` / `CORE_LICENSE_BLOCKED` | Release asset SHA-256: `f5cc11c29327651560d78cb1d70d46625d9da042c72099148e97b1215eca0fa7` (~120 MB, 4 ABIs, minSdk 24). Distributing this AAR requires GPL-3.0 compatibility and Corresponding Source access for the exact shipped version, including any local modifications and build scripts. |
| **tun2socks** | `github.com/xjasonlyu/tun2socks/v2` (`v2.5.2`) via `native/tun2socks-mobile` | **MIT** | `CORE_MISSING` (CI wrapper added) | Built via `gomobile bind` in `.github/workflows/native-cores.yml`. Retain MIT copyright & permission notice. |
| **OpenVPN 3 Core** | `github.com/OpenVPN/openvpn3` | **AGPL-3.0 OR MPL-2.0** | `CORE_MISSING` | Requires C++/NDK/CMake/Ninja/OpenSSL/ASIO build and JNI/SWIG wrapper (`libovpnexec.so` is NOT present). Never rename unrelated binaries to `libovpnexec.so`. |
