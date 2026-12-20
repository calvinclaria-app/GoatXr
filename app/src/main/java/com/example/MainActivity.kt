package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.i18n.GoatStringsRegistry
import com.example.i18n.LocalGoatStrings
import com.example.ui.navigation.GoatXrApp
import com.example.ui.theme.GoatXrTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.GoatXrViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase call
        configureAppCheck(this, intent)

        setContent {
            val viewModel: GoatXrViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val strings = remember(prefs.language) { GoatStringsRegistry.resolve(prefs.language) }
            val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            val useDarkIcons = when (prefs.themeConfig.themeMode) {
                ThemeMode.LIGHT -> true
                ThemeMode.SYSTEM -> !isSystemInDarkTheme()
                else -> false
            }

            SideEffect {
                val barStyle = if (useDarkIcons) {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            CompositionLocalProvider(
                LocalGoatStrings provides strings,
                LocalLayoutDirection provides layoutDirection
            ) {
                GoatXrTheme(config = prefs.themeConfig) {
                    GoatXrApp(viewModel = viewModel)
                }
            }
        }
    }
}
