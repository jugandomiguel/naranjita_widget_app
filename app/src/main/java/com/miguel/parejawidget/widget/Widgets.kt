package com.miguel.parejawidget.widget

import android.content.Context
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
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.data.LocalFiles
import com.miguel.parejawidget.data.NOTE_COLORS
import com.miguel.parejawidget.data.ago

class PhotoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val bmp = LocalFiles.partnerThumb(context)
        val ts = LocalFiles.partnerTs(context)
        val video = LocalFiles.partnerIsVideo(context)
        provideContent {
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

class NotesWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val notes = LocalFiles.readNotes(context).take(4)
        provideContent {
            Column(
                GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(ColorProvider(Color(0xFFFFFDE7))).padding(8.dp)
                    .clickable(actionStartActivity(android.content.Intent(context, MainActivity::class.java))),
            ) {
                if (notes.isEmpty()) {
                    Text("Sin notas todavía 📝", style = TextStyle(color = ColorProvider(Color.DarkGray), fontSize = 14.sp))
                }
                notes.forEach { n ->
                    Text(
                        n.text.take(80), GlanceModifier.fillMaxWidth().cornerRadius(8.dp)
                            .background(ColorProvider(NOTE_COLORS[n.color.coerceIn(0, NOTE_COLORS.lastIndex)])).padding(6.dp),
                        style = TextStyle(color = ColorProvider(Color.Black), fontSize = 13.sp),
                        maxLines = 2,
                    )
                    Spacer(GlanceModifier.height(4.dp))
                }
            }
        }
    }
}

class NotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()
}
