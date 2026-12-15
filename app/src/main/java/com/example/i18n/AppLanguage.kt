package com.example.i18n

import java.util.Locale

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val locale: Locale,
    val isRtl: Boolean = false
) {
    TR("tr", "Türkçe", "Turkish", Locale("tr", "TR")),
    EN("en", "English", "English", Locale.US),
    DE("de", "Deutsch", "German", Locale.GERMANY),
    FR("fr", "Français", "French", Locale.FRANCE),
    ES("es", "Español", "Spanish", Locale("es", "ES")),
    PT("pt", "Português", "Portuguese", Locale("pt", "BR")),
    RU("ru", "Русский", "Russian", Locale("ru", "RU")),
    AR("ar", "العربية", "Arabic", Locale("ar", "SA"), isRtl = true),
    HI("hi", "हिन्दी", "Hindi", Locale("hi", "IN")),
    ID("id", "Bahasa Indonesia", "Indonesian", Locale("id", "ID")),
    ZH_CN("zh-CN", "简体中文", "Simplified Chinese", Locale.SIMPLIFIED_CHINESE);

    companion object {
        fun fromCode(code: String?): AppLanguage? {
            if (code.isNullOrBlank()) return null
            val norm = code.trim().replace('_', '-').lowercase()
            return entries.firstOrNull { it.code.lowercase() == norm }
                ?: when {
                    norm.startsWith("zh") -> ZH_CN
                    norm == "in" || norm.startsWith("in-") || norm.startsWith("id") -> ID
                    else -> entries.firstOrNull { it.locale.language.equals(norm.substringBefore('-'), ignoreCase = true) }
                }
        }

        /**
         * First-launch device preference detection with Turkish as controlled default.
         */
        fun detectFromDevice(deviceLocale: Locale = Locale.getDefault()): AppLanguage {
            val lang = deviceLocale.language.lowercase()
            return when {
                lang == "tr" -> TR
                lang == "en" -> EN
                lang == "de" -> DE
                lang == "fr" -> FR
                lang == "es" -> ES
                lang == "pt" -> PT
                lang == "ru" -> RU
                lang == "ar" -> AR
                lang == "hi" -> HI
                lang == "id" || lang == "in" -> ID
                lang == "zh" -> ZH_CN
                else -> TR
            }
        }
    }
}
