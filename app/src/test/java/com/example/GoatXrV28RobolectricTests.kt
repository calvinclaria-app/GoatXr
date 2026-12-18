package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.GoatXrDatabase
import com.example.data.local.PreferencesRepository
import com.example.i18n.AppLanguage
import com.example.ui.theme.GoatCardColor
import com.example.ui.theme.GoatThemeStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoatXrV28RobolectricTests {

    @Test
    fun `preferences repository defaults to Turkish and Material UI and persists theme and language updates`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PreferencesRepository(context)

        val initial = repo.preferencesFlow.first()
        assertEquals(AppLanguage.TR, initial.language)
        assertFalse(initial.languageExplicitlySelected)
        assertEquals(GoatThemeStyle.MATERIAL_UI, initial.themeConfig.themeStyle)

        repo.setLanguage(AppLanguage.EN)
        repo.updateThemeConfig(
            initial.themeConfig.copy(
                themeStyle = GoatThemeStyle.GLASS_AERO,
                cardColor = GoatCardColor.CYAN
            )
        )

        val updated = repo.preferencesFlow.first()
        assertEquals(AppLanguage.EN, updated.language)
        assertTrue(updated.languageExplicitlySelected)
        assertEquals(GoatThemeStyle.GLASS_AERO, updated.themeConfig.themeStyle)
        assertEquals(GoatCardColor.CYAN, updated.themeConfig.cardColor)
    }

    @Test
    fun `built-in ProxyScrape source URLs match expected endpoints and exclude ChillyProxy`() {
        assertTrue(GoatXrDatabase.PROXYSCRAPE_TEXT_URL.contains("api.proxyscrape.com/v4/free-proxy-list"))
        assertTrue(GoatXrDatabase.PROXYSCRAPE_JSON_URL.contains("cdn.jsdelivr.net/gh/proxyscrape/free-proxy-list"))
        assertFalse(GoatXrDatabase.PROXYSCRAPE_TEXT_URL.contains("chilly", ignoreCase = true))
        assertFalse(GoatXrDatabase.PROXYSCRAPE_JSON_URL.contains("chilly", ignoreCase = true))
    }
}
