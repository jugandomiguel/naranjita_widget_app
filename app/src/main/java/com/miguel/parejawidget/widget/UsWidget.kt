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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNight
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.daysSince
import java.time.LocalDate

/** Los días juntos, la fecha más cercana y el estado de la pareja; al tocarlo se abre «Nosotros». */
class UsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(context: Context) {
        val v by version.collectAsState()
        val store = remember(v) { Store(context) }
        val me = remember(v) { store.me }
        val partner = remember(v) { store.partner }
        val name = remember(v) { store.partnerDisplay.ifBlank { "Tu pareja" } }
        val today = LocalDate.now()
        val ink = DayNight(day = Color(0xFF2D2A45), night = Color(0xFFF4EFE9))
        val orange = DayNight(day = Color(0xFFD9661C), night = Color(0xFFFFA45C))
        fun style(size: Int, color: androidx.glance.unit.ColorProvider = ink, bold: Boolean = false) = TextStyle(
            color = color, fontSize = size.sp, textAlign = TextAlign.Center,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp)
                .background(DayNight(day = Color(0xFFFFE3CC), night = Color(0xFF5A3418)))
                .padding(10.dp)
                // La acción lo distingue del toque en los otros widgets.
                .clickable(actionStartActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.OPEN_US)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))),
            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!store.paired) {
                Text("Abre Naranjita para vincular 🍊", style = style(14))
                return@Column
            }
            val together = daysSince(me.since, today)
            if (together == null) Text("Pongan desde cuándo están juntos", style = style(13))
            else {
                Text("$together", style = style(34, orange, bold = true))
                Text(if (together == 1L) "día juntos 💗" else "días juntos 💗", style = style(13))
            }
            me.nextDate(partner, name, today)?.let { (title, days) ->
                val wait = when (days) { 0L -> "¡Hoy!"; 1L -> "Mañana"; else -> "En $days días" }
                Text("$wait · $title", GlanceModifier.padding(top = 4.dp), style = style(12, bold = true), maxLines = 1)
            }
            val mood = listOf(partner.mood, partner.moodText).filter { it.isNotEmpty() }.joinToString(" ")
            if (mood.isNotEmpty()) Text("$name: $mood", GlanceModifier.padding(top = 2.dp), style = style(12), maxLines = 2)
        }
    }
}

class UsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UsWidget()
}
