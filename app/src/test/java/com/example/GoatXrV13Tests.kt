package com.example

import com.example.data.model.MarketplaceListingDoc
import com.example.data.remote.CityVisualCatalog
import com.example.data.remote.GeoAccessService
import com.example.data.remote.GeoPolicyConfig
import com.example.data.remote.PaymentCheckoutResult
import com.example.data.remote.PaymentGatewayClient
import com.example.i18n.AppLanguage
import com.example.i18n.GoatStringsRegistry
import com.example.i18n.LocaleFormatters
import com.example.ui.theme.ContrastUtils
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GoatXrV13Tests {

    @Test
    fun `all 11 languages resolve cleanly with Arabic RTL and controlled fallback`() {
        assertEquals(11, AppLanguage.entries.size)
        AppLanguage.entries.forEach { lang ->
            val strings = GoatStringsRegistry.resolve(lang)
            assertTrue("Missing navHome for ${lang.code}", strings.navHome.isNotBlank())
            assertTrue("Missing geoBlockedTitle for ${lang.code}", strings.geoBlockedTitle.isNotBlank())
            assertTrue("Missing marketTitle for ${lang.code}", strings.marketTitle.isNotBlank())
            assertEquals(lang == AppLanguage.AR, lang.isRtl)
        }
        assertEquals(AppLanguage.TR, AppLanguage.detectFromDevice(Locale.forLanguageTag("xx-YY")))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromCode("zh_CN"))
        assertEquals(AppLanguage.ID, AppLanguage.fromCode("in-ID"))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("en-US"))
        assertEquals("TR", GoatStringsRegistry.fallbackText("", null, "TR"))
    }

    @Test
    fun `geo policy blocks default DE FR BE PL RU and never blocks on locale alone`() {
        val blockedDefaults = GeoPolicyConfig.DEFAULT_BLOCKED_ACCESS
        assertEquals(listOf("DE", "FR", "BE", "PL", "RU"), blockedDefaults)

        blockedDefaults.forEach { iso ->
            assertTrue("Expected $iso to be blocked", GeoAccessService.isCountryBlocked(iso, blockedDefaults))
        }
        assertFalse(GeoAccessService.isCountryBlocked("TR", blockedDefaults))
        assertFalse(GeoAccessService.isCountryBlocked("US", blockedDefaults))
        assertFalse(GeoAccessService.isCountryBlocked("JP", blockedDefaults))

        // Secondary device language signal (French) on an allowed country (TR) must not block
        val oldLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertFalse(GeoAccessService.isCountryBlocked("TR", blockedDefaults))
        } finally {
            Locale.setDefault(oldLocale)
        }
    }

    @Test
    fun `all 8 card colors and default meet WCAG AA contrast on dark and light modes`() {
        assertEquals(4, ThemeMode.entries.size)
        assertTrue(GoatCardColor.entries.size >= 9) // DEFAULT + 8 colored options
        GoatCardColor.entries.forEach { cardColor ->
            val darkText = ContrastUtils.bestTextOn(cardColor.darkFill)
            val lightText = ContrastUtils.bestTextOn(cardColor.lightFill)
            val darkRatio = ContrastUtils.contrastRatio(darkText, cardColor.darkFill)
            val lightRatio = ContrastUtils.contrastRatio(lightText, cardColor.lightFill)

            assertTrue(
                "Dark card contrast too low for ${cardColor.name}: $darkRatio",
                darkRatio >= 4.5
            )
            assertTrue(
                "Light card contrast too low for ${cardColor.name}: $lightRatio",
                lightRatio >= 4.5
            )
        }
    }

    @Test
    fun `locale formatters and capital catalog produce valid non-empty outputs`() {
        val usdTr = LocaleFormatters.formatCurrency(499, "USD", AppLanguage.TR)
        val usdDe = LocaleFormatters.formatCurrency(499, "USD", AppLanguage.DE)
        assertTrue(usdTr.isNotBlank())
        assertTrue(usdDe.isNotBlank())

        assertEquals("Berlin", CityVisualCatalog.resolveForCountry("DE")?.capitalCity)
        assertEquals("Ankara", CityVisualCatalog.resolveForCountry("TR")?.capitalCity)
        assertNotNull(CityVisualCatalog.resolveForCountry("JP")?.capitalImageUrl)
    }

    @Test
    fun `marketplace public listing exposes no secrets and unconfigured payment does not fake success`() = runBlocking {
        val publicFieldNames = MarketplaceListingDoc::class.java.declaredFields.map { it.name }
        assertFalse(publicFieldNames.contains("encryptedConfigPayload"))
        assertFalse(publicFieldNames.contains("password"))
        assertFalse(publicFieldNames.contains("secret"))

        val gateway = PaymentGatewayClient()
        if (!gateway.isBackendConfigured()) {
            val res = gateway.createCheckoutSession("STRIPE", "l1", "p1", "idem-1")
            assertTrue(res is PaymentCheckoutResult.NotConfigured)
        }
    }
}
