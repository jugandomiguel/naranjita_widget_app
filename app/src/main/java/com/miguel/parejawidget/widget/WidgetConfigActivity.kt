package com.miguel.parejawidget.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Show
import com.miguel.parejawidget.ui.NaranjitaTheme
import com.miguel.parejawidget.ui.ThemeMode
import com.miguel.parejawidget.ui.themeMode
import kotlinx.coroutines.launch

/** Se abre al poner un widget, o al reconfigurarlo, para elegir qué muestra. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        // Salir sin elegir cancela: un widget nuevo no llega a ponerse.
        setResult(RESULT_CANCELED, result)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider?.className
        val fallback = if (provider == NotesWidgetReceiver::class.java.name) Show.DRAWINGS else Show.PHOTOS
        val current = WidgetChoice.get(this, id, fallback)
        themeMode = ThemeMode.of(Store(applicationContext).theme)

        fun choose(show: Show) {
            WidgetChoice.set(this, id, show)
            lifecycleScope.launch {
                refreshWidgets(applicationContext)
                setResult(RESULT_OK, result)
                finish()
            }
        }
        setContent {
            NaranjitaTheme {
                Surface(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("¿Qué muestra este widget?", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Show.entries.forEach { show ->
                            Row(
                                Modifier.fillMaxWidth().clickable { choose(show) }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(show == current, { choose(show) })
                                Text(show.label)
                            }
                        }
                    }
                }
            }
        }
    }
}
