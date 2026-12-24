package com.example.vpn

import android.os.Build
import com.example.data.model.ProtocolType

enum class EngineHealthState(val badgeText: String, val labelTr: String) {
    ENGINE_READY("ENGINE READY", "Tüm Çekirdekler Hazır"),
    PARTIAL_READY("PARTIAL READY", "Kısmen Hazır"),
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
    val dnsSupported: Boolean,
    val licenseName: String,
    val sourceOrigin: String,
    val startupResult: String,
    val rootCauseNoteTr: String
)

data class ProtocolReadinessRow(
    val protocol: ProtocolType,
    val selectedEngineName: String,
    val installed: Boolean,
    val abiCompatible: Boolean,
    val tcpSupported: Boolean,
    val udpSupported: Boolean,
    val dnsSupported: Boolean,
    val fullDeviceTun: Boolean,
    val statusBadge: String,
    val detailTr: String
)

data class EngineSystemHealthSnapshot(
    val overallState: EngineHealthState,
    val deviceAbis: List<String>,
    val fullDeviceTunAvailable: Boolean,
    val scopedHttpProxyAvailable: Boolean,
    val reports: List<EngineHealthReport>,
    val protocolMatrix: List<ProtocolReadinessRow>,
    val coreNotFoundRootCauseTr: String,
    val inspectedAtMs: Long = System.currentTimeMillis()
)

/**
 * V24/V25 Engine Health Manager.
 * Uses [NativeCoreManager.registry] as the single source of truth.
 * Never reports a generic ENGINE READY badge when some protocol cores remain unbundled —
 * reports PARTIAL READY accurately with a per-protocol capability matrix.
 */
object EngineHealthManager {
    const val PARTIAL_READY_SUMMARY_TR =
        "WireGuard native çekirdeği (4 ABI: libwg-go.so, libwg-quick.so, libwg.so) ve Android 10+ kapsamlı HTTP/HTTPS + SOCKS4/4a/5 TCP köprüsü hazır. " +
            "sing-box/libbox, tun2socks ve OpenVPN 3 çekirdekleri bu APK'da paketlenmediği için tam cihaz UDP TUN (SOCKS/VLESS/VMess/OpenVPN) şu an kullanılamaz."

    const val CORE_NOT_FOUND_ROOT_CAUSE_TR =
        "Bu derlemede libbox.so (sing-box), libtun2socks.so ve libovpnexec.so (OpenVPN 3) paketlenmemiştir. " +
            "WireGuard profili ve TCP-only HTTP/HTTPS/SOCKS4/5 köprüsü hazır; eksik çekirdekler için Play uyumluluğu gereği çalışma zamanında keyfi .so indirme yapılmaz."

    fun inspectAll(
        sdkInt: Int = Build.VERSION.SDK_INT,
        deviceAbis: List<String> = TunEngineAdapter.detectDeviceAbis(),
        registry: List<NativeCoreDescriptor> = NativeCoreManager.registry(
            sdkInt = sdkInt,
            deviceAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        )
    ): EngineSystemHealthSnapshot {
        val validAbis = TunEngineAdapter.filterValidNdkAbis(deviceAbis)
        val activeAbi = validAbis.firstOrNull()
        val abiSupported = validAbis.isEmpty() || activeAbi != null
        val scopedHttpOk = sdkInt >= Build.VERSION_CODES.Q

        val reports = registry.map { core ->
            val state = when (core.status) {
                NativeCoreStatus.CORE_READY -> EngineHealthState.ENGINE_READY
                NativeCoreStatus.CORE_LOADING -> EngineHealthState.ENGINE_INITIALIZING
                NativeCoreStatus.CORE_MISSING -> EngineHealthState.ENGINE_MISSING
                NativeCoreStatus.CORE_UNSUPPORTED_ABI,
                NativeCoreStatus.CORE_LICENSE_BLOCKED,
                NativeCoreStatus.CORE_CONFIG_UNSUPPORTED -> EngineHealthState.ENGINE_UNSUPPORTED
                NativeCoreStatus.CORE_INITIALIZATION_FAILED,
                NativeCoreStatus.CORE_INTEGRITY_FAILED,
                NativeCoreStatus.CORE_TEST_FAILED,
                NativeCoreStatus.CORE_RUNTIME_FAILED -> EngineHealthState.ENGINE_FAILED
            }
            EngineHealthReport(
                engineId = core.id,
                engineName = core.displayName,
                healthState = state,
                version = core.version,
                supportedAbis = core.supportedAbis,
                activeAbi = activeAbi,
                supportedProtocols = core.supportedProtocols,
                installed = core.nativeLibraryPresent,
                initialized = core.status == NativeCoreStatus.CORE_READY,
                tunCapable = core.tunCapable,
                tcpSupported = core.tcpSupported,
                udpSupported = core.udpSupported,
                dnsSupported = core.dnsSupported,
                licenseName = core.licenseName,
                sourceOrigin = core.sourceOrigin,
                startupResult = core.detailTr,
                rootCauseNoteTr = if (state == EngineHealthState.ENGINE_MISSING) {
                    "Eksik yerel çekirdek (${core.sourceOrigin})."
                } else {
                    core.sourceOrigin
                }
            )
        }

        val matrixProtocols = listOf(
            ProtocolType.WIREGUARD,
            ProtocolType.HTTP,
            ProtocolType.HTTPS,
            ProtocolType.SOCKS5,
            ProtocolType.SOCKS4,
            ProtocolType.OPENVPN,
            ProtocolType.SHADOWSOCKS,
            ProtocolType.V2RAY
        )
        val matrix = matrixProtocols.map { proto ->
            val selection = NativeCoreManager.selectBestEngine(proto, registry)
            val core = selection.selectedCore
            val ready = selection.isReadyForTunnel && core != null
            val fullTun = ready && core.tunCapable
            val badge = when {
                fullTun -> "TUN READY"
                ready && selection.isScopedProxyFallback -> "TCP BRIDGE"
                core?.status == NativeCoreStatus.CORE_UNSUPPORTED_ABI -> "ABI_UNSUPPORTED"
                core?.status == NativeCoreStatus.CORE_INITIALIZATION_FAILED -> "INIT_FAILED"
                else -> "CORE_MISSING"
            }
            ProtocolReadinessRow(
                protocol = proto,
                selectedEngineName = core?.displayName ?: "Yok",
                installed = core?.nativeLibraryPresent == true,
                abiCompatible = abiSupported && (core?.supportedAbis?.isEmpty() != false || activeAbi == null || activeAbi in core.supportedAbis),
                tcpSupported = ready && core.tcpSupported,
                udpSupported = ready && core.udpSupported,
                dnsSupported = ready && core.dnsSupported,
                fullDeviceTun = fullTun,
                statusBadge = badge,
                detailTr = selection.explanationTr
            )
        }

        val readyCount = matrix.count { it.statusBadge == "TUN READY" || it.statusBadge == "TCP BRIDGE" }
        val fullTunAvailable = reports.any { it.tunCapable && it.healthState == EngineHealthState.ENGINE_READY }
        val overall = when {
            readyCount == matrix.size && fullTunAvailable -> EngineHealthState.ENGINE_READY
            readyCount > 0 -> EngineHealthState.PARTIAL_READY
            scopedHttpOk -> EngineHealthState.PARTIAL_READY
            else -> EngineHealthState.ENGINE_UNSUPPORTED
        }

        return EngineSystemHealthSnapshot(
            overallState = overall,
            deviceAbis = validAbis,
            fullDeviceTunAvailable = fullTunAvailable,
            scopedHttpProxyAvailable = scopedHttpOk,
            reports = reports,
            protocolMatrix = matrix,
            coreNotFoundRootCauseTr = when (overall) {
                EngineHealthState.ENGINE_READY -> "Tüm protokoller için uyumlu yerel TUN motoru yüklü."
                EngineHealthState.PARTIAL_READY -> PARTIAL_READY_SUMMARY_TR
                else -> CORE_NOT_FOUND_ROOT_CAUSE_TR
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
