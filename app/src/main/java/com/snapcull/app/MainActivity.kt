package com.snapcull.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.snapcull.app.data.ThemeMode
import com.snapcull.app.domain.ScanManager
import com.snapcull.app.ui.SnapCullApp
import com.snapcull.app.ui.theme.SnapCullTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : AppCompatActivity() {

    private val pendingDeck = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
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
                SnapCullApp(
                    pendingDeck = pendingDeck,
                    onPendingDeckConsumed = { pendingDeck.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(ScanManager.EXTRA_OPEN_DECK)?.takeIf { it.isNotBlank() }?.let {
            pendingDeck.value = it
        }
    }
}
