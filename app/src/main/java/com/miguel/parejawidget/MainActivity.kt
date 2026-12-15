package com.miguel.parejawidget

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import com.miguel.parejawidget.ui.DrawSession
import com.miguel.parejawidget.ui.HomeScreen
import com.miguel.parejawidget.ui.NaranjitaTheme
import com.miguel.parejawidget.ui.PairingScreen
import com.miguel.parejawidget.ui.ThemeMode
import com.miguel.parejawidget.ui.isDark
import com.miguel.parejawidget.ui.themeMode

class MainActivity : ComponentActivity() {
    /** Se tocó el widget «Nosotros» y falta ir a esa pestaña. */
    private var openUs by mutableStateOf(false)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == OPEN_US) openUs = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val shoot = intent.getBooleanExtra("shoot", false)
        themeMode = ThemeMode.of(Store(applicationContext).theme)
        // Al recrearse (girar, por ejemplo) no se vuelve a saltar de pestaña.
        if (savedInstanceState == null && intent.action == OPEN_US) openUs = true
        setContent {
            // Los iconos de las barras siguen al tema de la app, que puede no ser el del sistema.
            val dark = isDark()
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
                onDispose { }
            }
            NaranjitaTheme {
                // El fondo llega detrás de las barras; el contenido no.
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.systemBarsPadding()) {
                        val store = remember { Store(applicationContext) }
                        var paired by remember { mutableStateOf(store.paired) }
                        if (!paired) PairingScreen(store) { paired = true }
                        else HomeScreen(store, shoot, openUs, { openUs = false }) { paired = false }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        // Android puede cerrar la app en segundo plano: lo que haya en el editor queda guardado.
        runCatching { DrawSession.autosave(applicationContext) }
        super.onStop()
    }

    companion object {
        const val OPEN_US = "com.miguel.parejawidget.OPEN_US"

        /** Con la app en pantalla no hace falta avisar de lo que llega. */
        @Volatile var visible = false
            private set
    }

    fun openInstallPermission() = startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
}
