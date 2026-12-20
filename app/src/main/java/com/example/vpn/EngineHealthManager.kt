package com.example.vpn

import android.os.Build
import com.example.data.model.ProtocolType

enum class EngineHealthState(val badgeText: String, val labelTr: String) {
    ENGINE_READY("ENGINE READY", "Motor Hazır"),
    ENGINE_INITIALIZING("ENGINE INITIALIZING", "Başlatılıyor"),
    ENGINE_MISSING("ENGINE MISSING", "Çekirdek Eksik"),
    ENGINE_FAILED("ENGINE FAILED", "Başlatma Hatası"),
    ENGINE_UNSUPPORTED("ENGINE UNSUPPORTED", "Desteklenmiyor")
}

data class EngineHealthReport(
    val engineId: String,
    val engineName: String,
    val healthState: EngineHealthState,
    val version: String,
    val supportedAbis: List<String>,
    val activeAbi: String?,
    val supportedProtocols: List<ProtocolType>,
    val installed: Boolean,
    val initialized: Boolean,
    val tunCapable: Boolean,
    val tcpSupported: Boolean,
    val udpSupported: Boolean,
    val startupResult: String,
    val rootCauseNoteTr: String
)

data class EngineSystemHealthSnapshot(
    val overallState: EngineHealthState,
    val deviceAbis: List<String>,
    val fullDeviceTunAvailable: Boolean,
    val scopedHttpProxyAvailable: Boolean,
    val reports: List<EngineHealthReport>,
    val coreNotFoundRootCauseTr: String,
    val inspectedAtMs: Long = System.currentTimeMillis()
)

/**
 * V17 Engine Health Manager.
 * Reports exact runtime packaging status for every supported core engine without fabricating
 * unbundled native libraries or claiming unsupported protocol capabilities.
 */
object EngineHealthManager {
    const val CORE_NOT_FOUND_ROOT_CAUSE_TR =
        "Bu derlemede app/src/main/jniLibs altında yerel TUN çekirdek kütüphaneleri (libbox.so, tun2socks.so, wg-go.so, ovpnexec.so, gojni.so) paketlenmemiştir. " +
            "SOCKS5/SOCKS4/WireGuard/OpenVPN seçildiğinde bağlantı denemesi öncesinde CORE_NOT_FOUND oluşur. " +
            "Android 10+ üzerinde yalnızca HTTP/HTTPS için kapsamlı proxy + korumalı DNS rölesi kullanılabilir."

    fun inspectAll(
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis(),
        registry: List<CoreEngineSpec> = CoreCapabilityRegistry.snapshot(deviceAbis = deviceAbis)
    ): EngineSystemHealthSnapshot {
        val activeAbi = deviceAbis.firstOrNull {
            it in setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        }
        val scopedHttpOk = sdkInt >= Build.VERSION_CODES.Q

        val reports = registry.map { spec ->
            val isBuiltInScoped = spec.id == "android_scoped_http"
            val state = when {
                isBuiltInScoped && scopedHttpOk -> EngineHealthState.ENGINE_READY
                isBuiltInScoped && !scopedHttpOk -> EngineHealthState.ENGINE_UNSUPPORTED
                deviceAbis.isNotEmpty() && activeAbi == null -> EngineHealthState.ENGINE_UNSUPPORTED
                spec.initialized && spec.integrityStatus == EngineIntegrityStatus.VERIFIED_NATIVE ->
                    EngineHealthState.ENGINE_READY
                spec.integrityStatus == EngineIntegrityStatus.INTEGRITY_FAILED ->
                    EngineHealthState.ENGINE_FAILED
                else -> EngineHealthState.ENGINE_MISSING
            }
            val startupResult = when (state) {
                EngineHealthState.ENGINE_READY -> if (isBuiltInScoped) {
                    "Android VpnService.setHttpProxy + korumalı DNS hazır."
                } else {
                    "Yerel çekirdek başarıyla yüklendi (${activeAbi ?: "bilinen ABI"})."
                }
                EngineHealthState.ENGINE_INITIALIZING -> "Motor başlatılıyor..."
                EngineHealthState.ENGINE_MISSING -> "Yerel kütüphane bu APK'da paketlenmemiş."
                EngineHealthState.ENGINE_FAILED -> "Motor bütünlük veya başlatma kontrolünü geçemedi."
                EngineHealthState.ENGINE_UNSUPPORTED -> if (isBuiltInScoped) {
                    "Android 10 (API 29+) gerektirir."
                } else {
                    "Cihaz mimarisi (${deviceAbis.joinToString()}) desteklenmiyor."
                }
            }
            EngineHealthReport(
                engineId = spec.id,
                engineName = spec.name,
                healthState = state,
                version = spec.version,
                supportedAbis = spec.supportedAbis,
                activeAbi = activeAbi,
                supportedProtocols = spec.supportedProtocols,
                installed = spec.initialized || isBuiltInScoped,
                initialized = spec.initialized || (isBuiltInScoped && scopedHttpOk),
                tunCapable = spec.tunCapable,
                tcpSupported = spec.tcpSupported && (!isBuiltInScoped || scopedHttpOk),
                udpSupported = spec.udpSupported,
                startupResult = startupResult,
                rootCauseNoteTr = if (state == EngineHealthState.ENGINE_MISSING) {
                    "Uç nokta henüz denenmeden çekirdek eksikliği nedeniyle tam cihaz TUN başlatılamaz."
                } else {
                    spec.sourceNote
                }
            )
        }

        val fullTunAvailable = reports.any { it.tunCapable && it.healthState == EngineHealthState.ENGINE_READY }
        val overall = when {
            fullTunAvailable -> EngineHealthState.ENGINE_READY
            scopedHttpOk -> EngineHealthState.ENGINE_MISSING // Honest: scoped HTTP ready, full TUN core missing
            else -> EngineHealthState.ENGINE_UNSUPPORTED
        }

        return EngineSystemHealthSnapshot(
            overallState = overall,
            deviceAbis = deviceAbis,
            fullDeviceTunAvailable = fullTunAvailable,
            scopedHttpProxyAvailable = scopedHttpOk,
            reports = reports,
            coreNotFoundRootCauseTr = if (fullTunAvailable) {
                "Uyumlu yerel TUN motoru mevcut."
            } else {
                CORE_NOT_FOUND_ROOT_CAUSE_TR
            }
        )
    }

    fun inspectForProtocol(
        protocol: ProtocolType,
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis()
    ): EngineHealthReport? {
        val snap = inspectAll(sdkInt = sdkInt, deviceAbis = deviceAbis)
        return snap.reports.firstOrNull { protocol in it.supportedProtocols && it.tunCapable && it.initialized }
            ?: snap.reports.firstOrNull { protocol in it.supportedProtocols && it.initialized }
            ?: snap.reports.firstOrNull { protocol in it.supportedProtocols }
    }
}
