package com.miguel.parejawidget.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.Show
import com.miguel.parejawidget.data.ago
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Glance deja viva la composición un rato y `updateAll` solo la recompone: lo que se lea fuera de ella queda
 * viejo. Por eso cada widget lee sus archivos dentro y vuelve a leerlos cuando cambia este contador.
 */
internal val version = MutableStateFlow(0)

/** Cualquier widget puede enseñar fotos o dibujos (y el de «Nosotros», lo del perfil): se refrescan todos a la vez. */
suspend fun refreshWidgets(context: Context) {
    version.update { it + 1 }
    PhotoWidget().updateAll(context)
    NotesWidget().updateAll(context)
    UsWidget().updateAll(context)
}

/** Qué eligió cada widget puesto; sin elegir, lo que mostraba antes de poder elegir. */
object WidgetChoice {
    private fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun get(context: Context, appWidgetId: Int, fallback: Show): Show =
        prefs(context).getString("$appWidgetId", null)?.let { name -> Show.entries.firstOrNull { it.name == name } } ?: fallback

    fun set(context: Context, appWidgetId: Int, show: Show) =
        prefs(context).edit().putString("$appWidgetId", show.name).apply()
}

/** Un widget de lo último de la pareja. [fallback] es lo que muestra si no se ha configurado. */
abstract class LatestWidget(private val fallback: Show) : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent { Content(context, appWidgetId) }
    }

    @Composable
    private fun Content(context: Context, appWidgetId: Int) {
        val v by version.collectAsState()
        val show = remember(v) { WidgetChoice.get(context, appWidgetId, fallback) }
        val last = remember(v) { LocalFiles.latest(context, show) }
        val drawing = last?.drawing ?: (show == Show.DRAWINGS)
        val background = if (drawing) DayNight(day = Color(0xFFFFFDE7), night = Color(0xFF2B283C))
            else ColorProvider(Color(0xFFE91E63))
        Box(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(background)
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
            contentAlignment = if (drawing) Alignment.Center else Alignment.BottomStart,
        ) {
            when {
                last == null -> Text(
                    when (show) {
                        Show.ALL -> "Aún no hay nada 💌"
                        Show.PHOTOS -> "Aún no hay fotos 💌"
                        Show.DRAWINGS -> "Sin dibujos todavía 🎨"
                    },
                    GlanceModifier.padding(12.dp),
                    style = TextStyle(
                        color = if (drawing) DayNight(day = Color.DarkGray, night = Color(0xFFF4EFE9)) else ColorProvider(Color.White),
                        fontSize = 14.sp,
                    ),
                )
                drawing -> Image(ImageProvider(last.image), "Dibujo de tu pareja", GlanceModifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else -> {
                    Image(ImageProvider(last.image), "Foto de tu pareja", GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (last.video) Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "▶", GlanceModifier.cornerRadius(24.dp).background(ColorProvider(Color(0x99000000))).padding(horizontal = 14.dp, vertical = 6.dp),
                            style = TextStyle(color = ColorProvider(Color.White), fontSize = 24.sp),
                        )
                    }
                    Text(
                        ago(last.ts), GlanceModifier.fillMaxWidth().background(ColorProvider(Color(0x99000000))).padding(6.dp),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                }
            }
        }
    }
}

class PhotoWidget : LatestWidget(Show.PHOTOS)

class PhotoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PhotoWidget()
}

/** El de dibujos. Conserva el nombre de la clase para no quitar los widgets ya puestos. */
class NotesWidget : LatestWidget(Show.DRAWINGS)

class NotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()
}
