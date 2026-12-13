package com.miguel.parejawidget.widget

import android.content.Context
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
import com.miguel.parejawidget.data.ago
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Glance deja viva la composición un rato y `updateAll` solo la recompone: lo que se lea fuera de ella queda
 * viejo. Por eso cada widget lee sus archivos dentro y vuelve a leerlos cuando cambia este contador.
 */
private val version = MutableStateFlow(0)

suspend fun refreshPhotoWidget(context: Context) {
    version.update { it + 1 }
    PhotoWidget().updateAll(context)
}

suspend fun refreshDrawingWidget(context: Context) {
    version.update { it + 1 }
    NotesWidget().updateAll(context)
}

class PhotoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val v by version.collectAsState()
            val bmp = remember(v) { LocalFiles.partnerThumb(context) }
            val ts = remember(v) { LocalFiles.partnerTs(context) }
            val video = remember(v) { LocalFiles.partnerIsVideo(context) }
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(ColorProvider(Color(0xFFE91E63)))
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
                contentAlignment = Alignment.BottomStart,
            ) {
                if (bmp != null) {
                    Image(ImageProvider(bmp), null, GlanceModifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    if (video) Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "▶", GlanceModifier.cornerRadius(24.dp).background(ColorProvider(Color(0x99000000))).padding(horizontal = 14.dp, vertical = 6.dp),
                            style = TextStyle(color = ColorProvider(Color.White), fontSize = 24.sp),
                        )
                    }
                    Text(
                        ago(ts), GlanceModifier.fillMaxWidth().background(ColorProvider(Color(0x99000000))).padding(6.dp),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    )
                } else {
                    Text("Aún no hay fotos 💌", GlanceModifier.fillMaxSize().padding(12.dp),
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 14.sp))
                }
            }
        }
    }
}

class PhotoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PhotoWidget()
}

/** El último dibujo recibido. Conserva el nombre de la clase para no quitar los widgets ya puestos. */
class NotesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val v by version.collectAsState()
            val bmp = remember(v) { LocalFiles.drawingThumb(context) }
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(DayNight(day = Color(0xFFFFFDE7), night = Color(0xFF2B283C)))
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
                contentAlignment = Alignment.Center,
            ) {
                if (bmp != null) Image(ImageProvider(bmp), "Dibujo de tu pareja", GlanceModifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Text("Sin dibujos todavía 🎨", GlanceModifier.padding(12.dp),
                    style = TextStyle(color = DayNight(day = Color.DarkGray, night = Color(0xFFF4EFE9)), fontSize = 14.sp))
            }
        }
    }
}

class NotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()
}
