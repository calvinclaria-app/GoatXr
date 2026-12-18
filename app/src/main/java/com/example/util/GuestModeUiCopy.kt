package com.example.util

import com.example.i18n.AppLanguage

object GuestModeUiCopy {
    private fun isTurkish(language: AppLanguage): Boolean = language == AppLanguage.TR
    private fun isTurkishCode(languageCode: String): Boolean = languageCode.equals("tr", ignoreCase = true)

    fun cloudUnavailableBanner(language: AppLanguage): String = if (isTurkish(language)) {
        "Uygulama Misafir Modunda çalışıyor. Bu sürümde Google Girişi ve bulut senkronizasyonu devre dışıdır; tüm yerel VPN ve proxy özellikleri aktif kalır."
    } else {
        "Guest Mode is active. Google Sign-In and cloud sync are disabled in this build; all local VPN and proxy features remain active."
    }

    fun accountDisabledNote(language: AppLanguage): String = if (isTurkish(language)) {
        "GoatXr şu anda Misafir Modunda çalışmaktadır. Bu sürümde Google Girişi, bulut hesap senkronizasyonu ve Firebase kimlik doğrulama devre dışıdır. Tüm yerel VPN profilleri, manuel proxy'ler, MTProto, DNS kuralları, tema ve şifreli .gxbackup dışa aktarma özellikleri tam çalışır."
    } else {
        "GoatXr is running in Guest Mode. Google Sign-In and cloud account sync are disabled in this build. All local VPN profiles, manual proxies, MTProto, DNS rules, themes, and local .gxbackup exports remain fully available."
    }

    fun cloudBackupDisabledNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Bulut senkronizasyonu bu Misafir Modu sürümünde devre dışıdır. Yukarıdan cihazınıza AES-256-GCM şifreli .gxbackup dosyası dışa ve içe aktarmaya devam edebilirsiniz."
    } else {
        "Cloud sync is disabled in this Guest Mode build. You can still export and restore AES-256-GCM encrypted .gxbackup archives locally above."
    }

    fun backendDisabledNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Misafir Modu aktif — Firebase Auth ve Cloud Firestore başlatılmadı"
    } else {
        "Guest Mode active — Firebase Auth and Cloud Firestore are disabled"
    }

    fun communityDisabledNotice(languageCode: String): String = if (isTurkishCode(languageCode)) {
        "GoatXr Misafir Modunda çalışıyor. Bulut topluluk paylaşımı ve Google Girişi bu sürümde devre dışıdır; Ücretsiz Proxy, Manuel, MTProto, Webshare ve İçe/Dışa Aktarma sekmeleri tam çalışır."
    } else {
        "GoatXr is running in Guest Mode. Cloud community sharing and Google Sign-In are disabled in this build; Free Proxy, Manual, MTProto, Webshare, and Import/Export remain fully functional."
    }

    fun marketplaceBrowseGuestNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Misafir Modu aktif: Pazar hesabı işlemleri ve Google Girişi bu sürümde devre dışıdır."
    } else {
        "Guest Mode active: Marketplace cloud accounts and Google Sign-In are disabled in this build."
    }

    fun marketplaceEmptyGuestNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Bulut pazarı şu anda Misafir Modunda devre dışıdır. Yerel sunucu, proxy, MTProto ve File Center özelliklerini giriş yapmadan kullanabilirsiniz."
    } else {
        "Cloud Marketplace is disabled in Guest Mode. All local server, proxy, MTProto, and File Center tools remain available without signing in."
    }

    fun marketplaceSellerGuestNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Satıcı Merkezi ve ilan yayınlama bulut hesabı gerektirir; bu Misafir Modu sürümünde devre dışıdır."
    } else {
        "Seller Hub and listing publishing require a cloud account and are disabled in this Guest Mode build."
    }

    fun marketplaceBuyerGuestNote(language: AppLanguage): String = if (isTurkish(language)) {
        "Alıcı siparişleri ve bulut teslimatları bu Misafir Modu sürümünde devre dışıdır."
    } else {
        "Buyer orders and cloud profile deliveries are disabled in this Guest Mode build."
    }

    fun signInDisabledButtonLabel(language: AppLanguage): String = if (isTurkish(language)) {
        "Misafir Modu — Bulut Devre Dışı"
    } else {
        "Guest Mode — Cloud Disabled"
    }
}
