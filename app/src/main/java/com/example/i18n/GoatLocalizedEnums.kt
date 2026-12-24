package com.example.i18n

import com.example.data.model.ApiResponseFormat
import com.example.data.model.AppCategoryGroup
import com.example.data.model.AppRoutingMode
import com.example.data.model.ConnectionState
import com.example.data.model.DnsMode
import com.example.data.model.LatencyTier
import com.example.data.model.LauncherIconOption
import com.example.data.model.MarketplaceCategory
import com.example.data.model.NetworkStatus
import com.example.data.model.ServerLiveStatus
import com.example.data.model.ServerSourceType
import com.example.data.model.VerificationStatus
import com.example.ui.screens.ProtocolCenterTab
import com.example.ui.screens.ServerAvailabilityFilter
import com.example.ui.screens.ServerSortMode
import com.example.ui.screens.SettingsSubRoute
import com.example.ui.theme.GoatAccent
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.GoatThemeStyle
import com.example.ui.theme.InterfaceDensity
import com.example.ui.theme.ThemeMode

private fun isTr(strings: GoatStrings): Boolean = strings.languageCode == "tr"

fun VerificationStatus.localized(strings: GoatStrings): String = when (this) {
    VerificationStatus.UNCHECKED -> strings.verifyUnchecked
    VerificationStatus.PORT_REACHABLE -> strings.verifyPortReachable
    VerificationStatus.HANDSHAKE_OK -> strings.verifyHandshakeOk
    VerificationStatus.AUTH_OK -> strings.verifyAuthOk
    VerificationStatus.TUNNEL_VERIFIED -> strings.verifyTunnelVerified
    VerificationStatus.UNAVAILABLE -> strings.verifyUnavailable
}

fun NetworkStatus.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        NetworkStatus.UNKNOWN -> "BİLİNMİYOR"
        NetworkStatus.ONLINE -> "ÇEVRİMİÇİ"
        NetworkStatus.TCP_REACHABLE -> "TCP ERİŞİLEBİLİR"
        NetworkStatus.UDP_TESTED -> "UDP TEST EDİLDİ"
        NetworkStatus.CONNECTION_FAILED -> "BAĞLANTI BAŞARISIZ"
        NetworkStatus.TIMEOUT -> "ZAMAN AŞIMI"
    }
} else label

fun ServerLiveStatus.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        ServerLiveStatus.ONLINE -> "ÇEVRİMİÇİ"
        ServerLiveStatus.HIGH_LATENCY -> "YÜKSEK GECİKME"
        ServerLiveStatus.TESTING -> "TEST EDİLİYOR"
        ServerLiveStatus.OFFLINE -> "ÇEVRİMDIŞI"
        ServerLiveStatus.UNKNOWN -> "BİLİNMİYOR"
    }
} else label

fun LatencyTier.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        LatencyTier.EXCELLENT -> "Mükemmel"
        LatencyTier.GOOD -> "İyi"
        LatencyTier.MODERATE -> "Orta"
        LatencyTier.HIGH_LATENCY -> "Yüksek Gecikme"
    }
} else label

fun ConnectionState.localized(strings: GoatStrings): String = when (this) {
    ConnectionState.DISCONNECTED -> strings.stateDisconnected
    ConnectionState.SCANNING -> if (isTr(strings)) "Taranıyor" else "Scanning"
    ConnectionState.SERVER_SELECTED -> if (isTr(strings)) "Sunucu Seçildi" else "Server Selected"
    ConnectionState.CONNECTING -> strings.stateConnecting
    ConnectionState.AUTHENTICATING -> if (isTr(strings)) "Kimlik Doğrulanıyor" else "Authenticating"
    ConnectionState.HANDSHAKE_VERIFICATION -> if (isTr(strings)) "El Sıkışma Doğrulaması" else "Handshake Verification"
    ConnectionState.CONNECTED -> strings.stateConnected
    ConnectionState.RECONNECTING -> strings.stateReconnecting
    ConnectionState.DISCONNECTING -> strings.stateDisconnecting
    ConnectionState.CONNECTION_FAILED,
    ConnectionState.CONNECTION_ERROR -> if (isTr(strings)) "Bağlantı Başarısız" else "Connection Failed"
    ConnectionState.REGION_RESTRICTED -> if (isTr(strings)) "Yasaklı Bölge" else "Region Restricted"
    ConnectionState.PROFILE_BLOCKED -> if (isTr(strings)) "Profil Engelli" else "Profile Blocked"
}

fun ServerSourceType.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        ServerSourceType.OFFICIAL_GOATXR -> "Resmi GoatXr"
        ServerSourceType.USER_OWNED -> "Kullanıcı Profili"
        ServerSourceType.COMMUNITY -> "Topluluk"
        ServerSourceType.FREE_PROXY_API -> "Ücretsiz Proxy API"
        ServerSourceType.WEBSHARE -> "Webshare Sağlayıcı"
        ServerSourceType.IMPORTED -> "İçe Aktarıldı"
    }
} else label

fun ServerSortMode.localized(strings: GoatStrings): String = when (this) {
    ServerSortMode.DEFAULT_ONLINE_PING -> strings.locSortDefault
    ServerSortMode.LOWEST_PING -> strings.locSortLowestPing
    ServerSortMode.HIGHEST_PING -> strings.locSortHighestPing
    ServerSortMode.RECENTLY_ADDED -> strings.locSortRecent
}

fun ServerAvailabilityFilter.localized(strings: GoatStrings): String = when (this) {
    ServerAvailabilityFilter.ALL -> strings.locFilterAll
    ServerAvailabilityFilter.ONLINE_ONLY -> strings.locFilterOnline
    ServerAvailabilityFilter.OFFLINE_ONLY -> strings.locFilterOffline
    ServerAvailabilityFilter.FAVORITES -> strings.locFilterFavorites
}

fun ProtocolCenterTab.localized(strings: GoatStrings): String = when (this) {
    ProtocolCenterTab.VPN_ENGINES -> strings.protoTabVpnEngines
    ProtocolCenterTab.PROXY_TYPES -> strings.protoTabProxyTypes
    ProtocolCenterTab.TRANSPORT -> strings.protoTabTransport
    ProtocolCenterTab.LEGACY -> strings.protoTabLegacy
}

fun AppRoutingMode.localizedLabel(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        AppRoutingMode.BYPASS_SELECTED -> "Seçilen Uygulamaları Hariç Tut"
        AppRoutingMode.INCLUDE_SELECTED -> "Yalnızca Seçilen Uygulamalar"
    }
} else label

fun AppRoutingMode.localizedDesc(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        AppRoutingMode.BYPASS_SELECTED -> "Seçilen uygulamalar dışındaki tüm uygulamalar tüneli kullanır"
        AppRoutingMode.INCLUDE_SELECTED -> "Yalnızca seçilen uygulamalar tünel üzerinden yönlendirilir"
    }
} else description

fun AppCategoryGroup.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        AppCategoryGroup.STREAMING -> "Yayın / Video"
        AppCategoryGroup.SOCIAL_MEDIA -> "Sosyal Medya"
        AppCategoryGroup.MESSAGING -> "Mesajlaşma"
        AppCategoryGroup.GAMING -> "Oyun"
        AppCategoryGroup.BROWSER -> "Tarayıcı"
        AppCategoryGroup.CUSTOM -> "Özel Uygulamalar"
    }
} else label

fun ApiResponseFormat.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        ApiResponseFormat.AUTO -> "Otomatik Algıla"
        ApiResponseFormat.PLAIN_TEXT -> "Düz Metin (IP:PORT)"
        ApiResponseFormat.JSON_ARRAY -> "JSON Dizisi"
        ApiResponseFormat.JSON_OBJECT -> "JSON Nesnesi"
        ApiResponseFormat.CUSTOM_MAPPING -> "Özel JSON Eşleme"
    }
} else label

fun DnsMode.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        DnsMode.STANDARD_DNS -> "Standart DNS (UDP/53)"
        DnsMode.DOH_CONFIGURED -> "HTTPS Üzerinden DNS (DoH)"
        DnsMode.DOT_CONFIGURED -> "TLS Üzerinden DNS (DoT)"
    }
} else label

fun GoatThemeStyle.localizedName(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        GoatThemeStyle.MATERIAL_UI -> "Material UI (Varsayılan)"
        GoatThemeStyle.IOS -> "iOS Cam"
        GoatThemeStyle.GLASS_AERO -> "GlassAero"
        GoatThemeStyle.METRO_UI -> "Metro UI"
        GoatThemeStyle.FRUTIGER_AERO -> "Frutiger Aero"
    }
} else displayName

fun GoatThemeStyle.localizedSubtitle(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        GoatThemeStyle.MATERIAL_UI -> "Modern Material 3 koyu lacivert ve camgöbeği yüzeyler"
        GoatThemeStyle.IOS -> "Buzlu lacivert cam ve yumuşak köşe derinliği"
        GoatThemeStyle.GLASS_AERO -> "Yarı saydam buz dokusu ve parlak kenarlar"
        GoatThemeStyle.METRO_UI -> "Keskin geometrik kutular ve yüksek kontrast"
        GoatThemeStyle.FRUTIGER_AERO -> "Parlak aqua vurgular ve aurora ışıltısı"
    }
} else subtitle

fun ThemeMode.localized(strings: GoatStrings): String = when (this) {
    ThemeMode.SYSTEM -> strings.settingsThemeSystem
    ThemeMode.DARK -> strings.settingsThemeDark
    ThemeMode.LIGHT -> strings.settingsThemeLight
    ThemeMode.COLORED_CARDS -> strings.settingsThemeColored
}

fun GoatAccent.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        GoatAccent.CYAN -> "Elektrik Camgöbeği"
        GoatAccent.TURQUOISE -> "Turkuaz Nabız"
        GoatAccent.VIOLET -> "Kuantum Moru"
        GoatAccent.EMERALD -> "Zümrüt Kalkan"
        GoatAccent.AMBER -> "Kehribar Ufuk"
    }
} else label

fun InterfaceDensity.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        InterfaceDensity.COMFORTABLE -> "Rahat"
        InterfaceDensity.COMPACT -> "Kompakt"
    }
} else label

fun GoatCardColor.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        GoatCardColor.DEFAULT -> "Varsayılan Lacivert"
        GoatCardColor.CYAN -> "Camgöbeği"
        GoatCardColor.TURQUOISE -> "Turkuaz"
        GoatCardColor.PURPLE -> "Mor"
        GoatCardColor.BLUE -> "Mavi"
        GoatCardColor.GREEN -> "Yeşil"
        GoatCardColor.ORANGE -> "Turuncu"
        GoatCardColor.PINK -> "Pembe"
        GoatCardColor.NEUTRAL_GRAY -> "Nötr Gri"
    }
} else label

fun LauncherIconOption.localizedLabel(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        LauncherIconOption.ORIGINAL -> "Orijinal GoatXr"
        LauncherIconOption.MINIMAL -> "Minimal Goat"
        LauncherIconOption.NEON -> "Neon Goat"
        LauncherIconOption.DARK_PREMIUM -> "Koyu Premium"
        LauncherIconOption.VIP_EDITION -> "VIP Sürüm"
    }
} else label

fun LauncherIconOption.localizedDesc(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        LauncherIconOption.ORIGINAL -> "Derin lacivert üzerinde camgöbeği-mor imza simgesi"
        LauncherIconOption.MINIMAL -> "Temiz tek renkli minimal çizgiler"
        LauncherIconOption.NEON -> "Yüksek kontrastlı siber neon çift çizgi"
        LauncherIconOption.DARK_PREMIUM -> "Gizli obsidyen ve turkuaz amblem"
        LauncherIconOption.VIP_EDITION -> "Altın ve obsidyen destekçi amblemi"
    }
} else description

fun MarketplaceCategory.localized(strings: GoatStrings): String = if (isTr(strings)) {
    when (this) {
        MarketplaceCategory.VPS_VDS -> "VPS / VDS Sunucu"
        MarketplaceCategory.OTHER -> "Diğer Desteklenen Profiller"
        MarketplaceCategory.HTTP_PROXY -> "HTTP / HTTPS Proxy"
        MarketplaceCategory.MTPROTO -> "Telegram MTProto Proxy"
        else -> label
    }
} else label

fun SettingsSubRoute.localizedTitle(strings: GoatStrings): String = when (this) {
    SettingsSubRoute.HUB -> strings.settingsTitle
    SettingsSubRoute.LANGUAGE -> strings.setRouteLanguageTitle
    SettingsSubRoute.ACCOUNT -> strings.setRouteAccountTitle
    SettingsSubRoute.VIP -> strings.setRouteVipTitle
    SettingsSubRoute.DNS -> strings.setRouteDnsTitle
    SettingsSubRoute.CONNECTION_LAB -> strings.setRouteLabTitle
    SettingsSubRoute.APP_FILTER -> strings.setRouteAppFilterTitle
    SettingsSubRoute.EXPERIMENTAL_LAB -> "App-only Tunnel"
    SettingsSubRoute.OTO_PLUS -> "Oto Plus"
    SettingsSubRoute.MARKETPLACE -> strings.navMarketplace
    SettingsSubRoute.API_MANAGER -> strings.setRouteApiTitle
    SettingsSubRoute.WEBSHARE -> strings.setRouteWebshareTitle
    SettingsSubRoute.FILE_CENTER -> strings.v81.setRouteFileCenterTitle
    SettingsSubRoute.HALL_OF_FAME -> strings.v81.setRouteHallOfFameTitle
    SettingsSubRoute.BACKEND_STATUS -> strings.v81.setRouteBackendTitle
    SettingsSubRoute.BACKUP_SYNC -> strings.setRouteBackupTitle
    SettingsSubRoute.APPEARANCE -> strings.setRouteAppearanceTitle
    SettingsSubRoute.APP_ICON -> strings.setRouteAppIconTitle
    SettingsSubRoute.SECURITY -> strings.setRouteSecurityTitle
    SettingsSubRoute.ADMIN -> strings.setRouteAdminTitle
    SettingsSubRoute.ABOUT -> strings.setRouteAboutTitle
    SettingsSubRoute.ROADMAP_V122 -> if (isTr(strings)) "V12.2 Yol Haritası" else "V12.2 Roadmap"
    SettingsSubRoute.ADVANCED_PING -> if (isTr(strings)) "Gelişmiş Ping Laboratuvarı" else "Advanced Ping Lab"
    SettingsSubRoute.GAMING_MESH -> "Goat Gaming Mesh"
    SettingsSubRoute.GOAT_HOST -> "Goat Host Mode"
    SettingsSubRoute.LAN_PORT_SERVER -> "LAN Port Server"
    SettingsSubRoute.ENGINE_HEALTH -> if (isTr(strings)) "Çekirdek Sağlığı & Test" else "Engine Health & Test"
    SettingsSubRoute.AI_ASSISTANT -> if (isTr(strings)) "AI Ağ Asistanı" else "AI Network Assistant"
    SettingsSubRoute.OPEN_SOURCE -> strings.setRouteOpenSourceTitle
}

fun SettingsSubRoute.localizedSubtitle(strings: GoatStrings): String = when (this) {
    SettingsSubRoute.HUB -> strings.settingsSubtitle
    SettingsSubRoute.LANGUAGE -> strings.setRouteLanguageSub
    SettingsSubRoute.ACCOUNT -> strings.setRouteAccountSub
    SettingsSubRoute.VIP -> strings.setRouteVipSub
    SettingsSubRoute.DNS -> strings.setRouteDnsSub
    SettingsSubRoute.CONNECTION_LAB -> strings.setRouteLabSub
    SettingsSubRoute.APP_FILTER -> strings.setRouteAppFilterSub
    SettingsSubRoute.EXPERIMENTAL_LAB -> if (isTr(strings)) "Yalnızca seçili uygulamaları tünelden yönlendir" else "Route only selected apps via tunnel"
    SettingsSubRoute.OTO_PLUS -> if (isTr(strings)) "Sınırlı otomatik proxy tarama ve sıralama" else "Bounded automatic proxy scanning & ranking"
    SettingsSubRoute.MARKETPLACE -> if (isTr(strings)) "Pazar, alıcı/satıcı ve ilan yönetimi (ikincil alan)" else "Listings, buyer/seller & moderation (secondary)"
    SettingsSubRoute.API_MANAGER -> strings.setRouteApiSub
    SettingsSubRoute.WEBSHARE -> strings.setRouteWebshareSub
    SettingsSubRoute.FILE_CENTER -> strings.v81.setRouteFileCenterSub
    SettingsSubRoute.HALL_OF_FAME -> strings.v81.setRouteHallOfFameSub
    SettingsSubRoute.BACKEND_STATUS -> strings.v81.setRouteBackendSub
    SettingsSubRoute.BACKUP_SYNC -> strings.setRouteBackupSub
    SettingsSubRoute.APPEARANCE -> strings.setRouteAppearanceSub
    SettingsSubRoute.APP_ICON -> strings.setRouteAppIconSub
    SettingsSubRoute.SECURITY -> strings.setRouteSecuritySub
    SettingsSubRoute.ADMIN -> strings.setRouteAdminSub
    SettingsSubRoute.ABOUT -> strings.setRouteAboutSub
    SettingsSubRoute.ROADMAP_V122 -> if (isTr(strings)) "Planlanan modüller ve özellik bayrakları (aktif değil)" else "Planned modules and feature flags (not operational)"
    SettingsSubRoute.ADVANCED_PING -> if (isTr(strings)) "Gerçek TCP, HTTP/HTTPS, ICMP ve SOCKS ölçümleri + CSV/JSON" else "Real TCP, HTTP/HTTPS, ICMP & SOCKS probes + CSV/JSON"
    SettingsSubRoute.GAMING_MESH -> if (isTr(strings)) "Yetkili arkadaşlar için özel sanal oyun odaları" else "Private virtual gaming rooms for authorized peers"
    SettingsSubRoute.GOAT_HOST -> if (isTr(strings)) "Kimlik doğrulamalı özel yerel proxy/röle sunucusu" else "Authenticated private local proxy/relay server"
    SettingsSubRoute.LAN_PORT_SERVER -> if (isTr(strings)) "Minecraft Bedrock/Java ve özel oyunlar için özel ağ" else "Private mesh host/join for Minecraft & compatible games"
    SettingsSubRoute.ENGINE_HEALTH -> if (isTr(strings)) "CORE_NOT_FOUND analizi, ABI, modlar ve uç nokta testi" else "CORE_NOT_FOUND diagnosis, ABIs, modes & endpoint test"
    SettingsSubRoute.AI_ASSISTANT -> if (isTr(strings)) "Gemini destekli maskelenmiş ağ tanı asistanı" else "Gemini-powered redacted network diagnostics assistant"
    SettingsSubRoute.OPEN_SOURCE -> strings.setRouteOpenSourceSub
}
