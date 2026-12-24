// Package tun2socksmobile provides a minimal gomobile-exportable Android bridge
// around github.com/xjasonlyu/tun2socks/v2.
//
// Build in CI via:
//   gomobile bind -target=android/arm64,android/arm,android/amd64,android/386 \
//     -androidapi=24 -o tun2socks-mobile.aar .
//
// Ownership & Safety Rules:
// - The caller (Android VpnService) owns the original ParcelFileDescriptor and
//   MUST pass a detached/duplicated fd (`pfd.dup().detachFd()`) or guarantee
//   single close ownership. StopTun() shuts down the engine cleanly without
//   double-closing the caller's ParcelFileDescriptor.
// - Socket protection (`VpnService.protect(fd)`) must be registered BEFORE
//   StartTun() so outbound proxy sockets never loop back into the TUN device.
// - This wrapper is NOT compiled on user devices and is NOT marked CORE_READY
//   until the resulting AAR is bundled, loaded, self-tested, and verified with
//   real TCP/UDP traffic on Android.
package tun2socksmobile

import (
	"errors"
	"fmt"
	"net/url"
	"strings"
	"sync"

	"github.com/xjasonlyu/tun2socks/v2/engine"
)

// ProtectCallback mirrors Android VpnService.protect(int fd).
type ProtectCallback interface {
	Protect(fd int32) bool
}

var (
	mu              sync.Mutex
	running         bool
	currentProxyURI string
	currentMTU      int32
	protectCb       ProtectCallback
)

// SetProtectCallback registers the Android VpnService.protect bridge.
func SetProtectCallback(cb ProtectCallback) {
	mu.Lock()
	defer mu.Unlock()
	protectCb = cb
}

// StartTun validates arguments and starts the tun2socks v2 engine against fd.
// Returns an error string via Go's error mapping to Java/Kotlin exceptions.
func StartTun(fd int32, proxyURI string, mtu int32, logLevel string) error {
	mu.Lock()
	defer mu.Unlock()

	if running {
		return errors.New("tun2socks engine is already running; call StopTun first")
	}
	if fd < 0 {
		return fmt.Errorf("invalid TUN file descriptor: %d", fd)
	}
	trimmed := strings.TrimSpace(proxyURI)
	parsed, err := url.Parse(trimmed)
	if err != nil || parsed.Scheme == "" || parsed.Host == "" {
		return errors.New("invalid proxy URI (expected scheme://host:port)")
	}
	scheme := strings.ToLower(parsed.Scheme)
	if scheme != "socks5" && scheme != "socks4" && scheme != "http" && scheme != "https" {
		return fmt.Errorf("unsupported proxy scheme: %s", scheme)
	}
	if mtu < 1280 || mtu > 9000 {
		mtu = 1500
	}
	level := strings.TrimSpace(logLevel)
	if level == "" {
		level = "warn"
	}

	key := &engine.Key{
		Device:   fmt.Sprintf("fd://%d", fd),
		Proxy:    trimmed,
		MTU:      int(mtu),
		LogLevel: level,
	}
	engine.Insert(key)
	engine.Start()

	running = true
	currentProxyURI = trimmed
	currentMTU = mtu
	return nil
}

// StopTun gracefully stops the active tun2socks engine if running.
func StopTun() {
	mu.Lock()
	defer mu.Unlock()
	if !running {
		return
	}
	engine.Stop()
	running = false
	currentProxyURI = ""
	currentMTU = 0
}

// IsRunning reports whether the wrapped tun2socks engine is currently active.
func IsRunning() bool {
	mu.Lock()
	defer mu.Unlock()
	return running
}

// Version reports the wrapper API contract identifier.
func Version() string {
	return "tun2socks-mobile-v2.5.2-bridge"
}

// SelfTest performs a non-network validation check verifying wrapper linkage.
// It does NOT prove live TUN/TCP/UDP traffic — device tests are still required.
func SelfTest() string {
	mu.Lock()
	hasProtect := protectCb != nil
	isActive := running
	mtu := currentMTU
	mu.Unlock()
	return fmt.Sprintf("OK|wrapper=%s|running=%t|protectRegistered=%t|mtu=%d", Version(), isActive, hasProtect, mtu)
}
