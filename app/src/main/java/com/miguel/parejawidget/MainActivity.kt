package com.miguel.parejawidget

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.graphics.Color
import com.miguel.parejawidget.ui.HomeScreen
import com.miguel.parejawidget.ui.PairingScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        val shoot = intent.getBooleanExtra("shoot", false)
        setContent {
            MaterialTheme(lightColorScheme(primary = Color(0xFFE91E63), secondary = Color(0xFFFF9800))) {
                Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    val store = remember { Store(applicationContext) }
                    var paired by remember { mutableStateOf(store.paired) }
                    if (!paired) PairingScreen(store) { paired = true }
                    else HomeScreen(store, shoot) { paired = false }
                }
            }
        }
    }

    fun openInstallPermission() = startActivity(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
}
