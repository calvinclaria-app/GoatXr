package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.i18n.GoatStringsRegistry
import com.example.i18n.LocalGoatStrings
import com.example.ui.navigation.GoatXrApp
import com.example.ui.theme.GoatXrTheme
import com.example.ui.viewmodel.GoatXrViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: GoatXrViewModel = viewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val strings = remember(prefs.language) { GoatStringsRegistry.resolve(prefs.language) }
            val layoutDirection = if (prefs.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

            LaunchedEffect(Unit) {
                viewModel.attemptSilentSignIn(this@MainActivity)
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
