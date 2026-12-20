package com.example.features

/**
 * Modular compatibility contracts and feature flags for planned GoatXr V12.2 capabilities.
 * All modules honestly report availability status — planned/experimental modules are NEVER
 * presented as operational or absolute security/anonymity guarantees.
 */
enum class FeatureAvailabilityStatus(val badgeTr: String, val badgeEn: String) {
    PLANNED("Planlandı (V12.2)", "Planned (V12.2)"),
    PARTIAL("Kısmi / Deneysel", "Partial / Experimental"),
    AVAILABLE("Kullanılabilir", "Available")
}

interface GoatXrFeatureModule {
    val id: String
    val name: String
    val targetVersion: String
    val status: FeatureAvailabilityStatus
    val enabledByDefault: Boolean
    val descriptionTr: String
    val descriptionEn: String
    val limitationNoteTr: String
    val limitationNoteEn: String
}

data class RoadmapFeatureSpec(
    override val id: String,
    override val name: String,
    override val targetVersion: String,
    override val status: FeatureAvailabilityStatus,
    override val enabledByDefault: Boolean,
    override val descriptionTr: String,
    override val descriptionEn: String,
    override val limitationNoteTr: String,
    override val limitationNoteEn: String
) : GoatXrFeatureModule

object V122FeatureRoadmap {
    val FLAG_GHOST_MODE = "v12_2_ghost_mode"
    val FLAG_DIMENSION_SWITCH = "v12_2_dimension_switch"
    val FLAG_KILL_SWITCH = "v12_2_kill_switch"
    val FLAG_DOUBLE_TUNNEL = "v12_2_double_tunnel"
    val FLAG_GOAT_SHIELD = "v12_2_goat_shield"
    val FLAG_WINE_PROTOCOL = "v12_2_wine_protocol"

    val modules: List<GoatXrFeatureModule> = listOf(
        RoadmapFeatureSpec(
            id = FLAG_GHOST_MODE,
            name = "Ghost Mode",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PLANNED,
            enabledByDefault = false,
            descriptionTr = "Trafik görünürlüğünü ve gereksiz meta veri sızıntısını azaltmaya yönelik gizlilik profili arayüzü.",
            descriptionEn = "Privacy profile interface designed to reduce metadata exposure during sessions.",
            limitationNoteTr = "Bu derlemede aktif değildir; tam anonimlik garantisi verilmez.",
            limitationNoteEn = "Not operational in this build; absolute anonymity is never promised."
        ),
        RoadmapFeatureSpec(
            id = FLAG_DIMENSION_SWITCH,
            name = "Dimension Switch",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PLANNED,
            enabledByDefault = false,
            descriptionTr = "Doğrulanmış sunucu profilleri arasında kontrollü hızlı geçiş planı.",
            descriptionEn = "Controlled quick-switch orchestration across verified server profiles.",
            limitationNoteTr = "Yalnızca modül sözleşmesi ve özellik bayrağı tanımlandı; şu an devre dışı.",
            limitationNoteEn = "Module contract and feature flag only; currently disabled."
        ),
        RoadmapFeatureSpec(
            id = FLAG_KILL_SWITCH,
            name = "Kill Switch",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PARTIAL,
            enabledByDefault = false,
            descriptionTr = "Tünel beklenmedik şekilde koptuğunda sızıntıyı azaltmak için sistem Always-On VPN/engelleme entegrasyonu.",
            descriptionEn = "System Always-On VPN integration plan to reduce traffic leakage if a tunnel drops.",
            limitationNoteTr = "Bu derlemede tam çekirdek seviyesinde paket kilitleme bağlı değildir; Android sistem ayarlarındaki 'VPN olmadan bağlantıları engelle' kullanılabilir.",
            limitationNoteEn = "Full kernel-level lockdown is not linked in this build; use Android system 'Block connections without VPN'."
        ),
        RoadmapFeatureSpec(
            id = FLAG_DOUBLE_TUNNEL,
            name = "Double Tunnel",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PLANNED,
            enabledByDefault = false,
            descriptionTr = "İki bağımsız uyumlu düğüm üzerinden zincirleme yönlendirme mimarisi.",
            descriptionEn = "Chained multi-hop routing architecture across two compatible nodes.",
            limitationNoteTr = "Bu derlemede etkin değildir; çoklu sıçrama aktarım motoru henüz entegre edilmedi.",
            limitationNoteEn = "Not active in this build; multi-hop forwarding engine is not yet integrated."
        ),
        RoadmapFeatureSpec(
            id = FLAG_GOAT_SHIELD,
            name = "Goat Shield",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PARTIAL,
            enabledByDefault = false,
            descriptionTr = "DoH/DoT korumalı DNS, TLS sıkı doğrulama ve maskelenmiş tanılama güvenlik katmanı.",
            descriptionEn = "Protected DoH/DoT DNS, strict TLS verification, and redacted diagnostics layer.",
            limitationNoteTr = "DNS ve TLS doğrulama aktif; tam zararlı alan adı filtreleme ve cihaz koruma motoru planlama aşamasında.",
            limitationNoteEn = "DNS and strict TLS verification are active; full domain threat filtering is still planned."
        ),
        RoadmapFeatureSpec(
            id = FLAG_WINE_PROTOCOL,
            name = "Wine Protocol",
            targetVersion = "V12.2",
            status = FeatureAvailabilityStatus.PLANNED,
            enabledByDefault = false,
            descriptionTr = "Kısıtlı ağ koşullarına dayanıklı özel aktarım katmanı araştırma modülü.",
            descriptionEn = "Research module for resilient custom transport framing under constrained networks.",
            limitationNoteTr = "Protokol şartnamesi ve arayüz taslağı aşamasındadır; üretim kullanımına hazır değildir.",
            limitationNoteEn = "Protocol specification and interface draft only; not ready for production."
        )
    )

    fun isOperational(flagId: String): Boolean {
        val mod = modules.firstOrNull { it.id == flagId } ?: return false
        return mod.status == FeatureAvailabilityStatus.AVAILABLE && mod.enabledByDefault
    }
}
