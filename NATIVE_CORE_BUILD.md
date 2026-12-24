# Native Core Build & Verification Guide (GoatXR Vanilla V98)

GoatXR Vanilla **never** compiles native code on the user's phone and **never** downloads `.so` or `.aar` binaries at runtime.
All native VPN engines must be built or fetched in **GitHub Actions CI**, checksum-verified, bundled into the APK/AAB, self-tested, and verified on real Android hardware before reporting `CORE_READY`.

## Core Status Model (`NativeCoreStatus`)

- `CORE_READY`: Native library packaged for the active ABI, loaded cleanly, initialized, self-tested, and verified.
- `CORE_LOADING`: Engine initialization in progress.
- `CORE_MISSING`: Required `.so`/`.aar` is not packaged in this build.
- `CORE_UNSUPPORTED_ABI`: Active device ABI is not supported by the packaged native binary.
- `CORE_INTEGRITY_FAILED`: Packaged binary failed checksum/signature verification.
- `CORE_LICENSE_BLOCKED`: License compatibility gate not satisfied (e.g., GPL-3.0 `libbox` without root GPL-3.0 license).
- `CORE_CONFIG_UNSUPPORTED`: Profile configuration cannot be handled by this engine.
- `CORE_INITIALIZATION_FAILED`: Class/library exists but `System.loadLibrary()` or initialization threw an error.
- `CORE_TEST_FAILED`: Library loaded, but smoke/self-test or real TCP/UDP verification failed.
- `CORE_RUNTIME_FAILED`: Active tunnel crashed or exited abnormally during runtime.

## 1. sing-box / libbox (`GPL-3.0`)

- **Artifact:** `com.github.singbox-libbox:libbox-android:1.14.10` (official release asset `libbox.aar`)
- **Expected release asset SHA-256:** `f5cc11c29327651560d78cb1d70d46625d9da042c72099148e97b1215eca0fa7`
- **ABIs:** `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` (`minSdk 24`, ~120 MB)
- **CI behavior (`.github/workflows/native-cores.yml`):** Downloads the pinned release asset (or verifies JitPack bytes match exact SHA-256 — never assumes JitPack bytes equal the release asset hash). Fails immediately on mismatch.
- **License gate:** Disabled by default for production until repository publishes a GPL-3.0-compatible root `LICENSE` and Corresponding Source offer.

## 2. tun2socks (`MIT`)

- **Wrapper module:** `native/tun2socks-mobile/` (`go.mod` + `mobile.go`)
- **Upstream:** `github.com/xjasonlyu/tun2socks/v2` (`v2.5.2`)
- **CI build command:**
  ```bash
  cd native/tun2socks-mobile
  gomobile bind -target=android/arm64,android/arm,android/amd64,android/386 -androidapi=24 -o ../../dist-native/tun2socks-mobile.aar .
  ```
- **Rules:**
  - Never rename a CLI binary to `libtun2socks.so`.
  - Caller (`VpnService`) must register `ProtectCallback` before `StartTun()` so proxy sockets bypass the TUN route.
  - Pass a detached/duplicated FD cleanly to avoid double-close crashes.

## 3. OpenVPN 3 Core (`AGPL-3.0 OR MPL-2.0`) — Honest Status

- **Current status:** `CORE_MISSING` (`BLOCKED` in this container and pending full Android JNI integration in CI).
- **Missing upstream requirements to complete OpenVPN 3 Core cleanly:**
  1. Pinned `openvpn3`, `asio`, `openssl`/`mbedtls`, `lz4`, and `jsoncpp` source checkouts (verified commits).
  2. Cross-compiled Android static libs for each ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) using NDK `27.2.12479018`, CMake, Ninja.
  3. Maintained SWIG/JNI wrapper exposing `ClientAPI::OpenVPNClient` (socket `protect(fd)` callback, `tun_builder_*` hooks, safe `.ovpn` parsing, clean stop).
  4. Licensing decision between `AGPL-3.0` and `MPL-2.0` recorded in `THIRD_PARTY_NOTICES.md`.
- Do **not** fake an OpenVPN build script or rename unrelated executables to `libovpnexec.so`.

## Local Container Reality (Why CI Runs Native Builds)

In the AI Studio build container: `go`, `gomobile`, `cmake`, `ninja`, and Android NDK are not preinstalled, and there is no physical device/emulator or ADB for live TUN/TCP/UDP packet testing. Run `.github/workflows/native-cores.yml` on GitHub Actions to build and checksum native artifacts, then validate on real Android hardware before promoting any core to `CORE_READY`.
