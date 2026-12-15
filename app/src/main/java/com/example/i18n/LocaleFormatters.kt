package com.example.i18n

import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date

object LocaleFormatters {
    fun formatCurrency(amountCents: Long, currencyCode: String, language: AppLanguage): String {
        val locale = language.locale
        return try {
            val nf = NumberFormat.getCurrencyInstance(locale)
            val code = currencyCode.trim().uppercase().ifBlank { "USD" }
            nf.currency = Currency.getInstance(code)
            nf.format(amountCents / 100.0)
        } catch (_: Exception) {
            String.format(locale, "%.2f %s", amountCents / 100.0, currencyCode.uppercase())
        }
    }

    fun formatDateTime(epochMs: Long, language: AppLanguage): String {
        if (epochMs <= 0L) return "—"
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, language.locale)
            .format(Date(epochMs))
    }

    fun formatNumber(value: Long, language: AppLanguage): String {
        return NumberFormat.getIntegerInstance(language.locale).format(value)
    }

    fun formatDecimal(value: Double, language: AppLanguage, decimals: Int = 1): String {
        val nf = NumberFormat.getNumberInstance(language.locale)
        nf.minimumFractionDigits = decimals
        nf.maximumFractionDigits = decimals
        return nf.format(value)
    }
}
