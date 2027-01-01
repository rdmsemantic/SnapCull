package com.snapcull.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.snapcull.app.data.ThemeMode
import com.snapcull.app.ui.SnapCullApp
import com.snapcull.app.ui.theme.SnapCullTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as SnapCullApplication
        setContent {
            val themeMode by app.settings.themeMode.collectAsState()
            val appPalette by app.settings.appPalette.collectAsState()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SnapCullTheme(darkTheme = darkTheme, palette = appPalette) {
                SnapCullApp()
            }
        }
    }
}
