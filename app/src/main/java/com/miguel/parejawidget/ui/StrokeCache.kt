package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import com.miguel.parejawidget.data.*
import kotlin.math.roundToInt

/**
 * Los trazos terminados, ya pintados a la resolución de la pantalla, para no repetirlos en cada fotograma
 * (con texturas como el spray se nota). El que se está dibujando va aparte.
 */
class StrokeCache {
    private var bitmap: Bitmap? = null
    private var lines: List<Line> = emptyList()
    private var view = Viewport()

    /**
     * Pinta [next] sobre [canvas], que está en unidades del lienzo. Con [moving] (a media pellizcada) se estira
     * la imagen que ya había, y se repinta nítida al soltar.
     */
    fun draw(canvas: Canvas, next: List<Line>, viewport: Viewport, side: Int, moving: Boolean) {
        val tall = (side * viewport.height / viewport.width).roundToInt().coerceAtLeast(1)
        val old = bitmap?.takeIf { it.width == side && it.height == tall }
        val image = old ?: Bitmap.createBitmap(side, tall, Bitmap.Config.ARGB_8888).also { bitmap = it }
        val stale = old == null || (!moving && view != viewport)
        if (stale || next !== lines) {
            // Si solo hay un trazo más, se añade encima; si no (deshacer, zoom), se pinta todo de nuevo.
            val appended = !stale && view == viewport && next.size == lines.size + 1 &&
                lines.indices.all { next[it] === lines[it] }
            val target = Canvas(image)
            if (!appended) {
                view = viewport
                target.drawColor(0, PorterDuff.Mode.CLEAR)
            }
            target.scale(view.scale(side.toFloat()), view.scale(side.toFloat()))
            target.translate(-view.x, -view.y)
            (if (appended) listOf(next.last()) else next).forEach { target.drawStroke(it) }
            lines = next
        }
        val shown = RectF(view.x, view.y, view.x + view.width / view.zoom, view.y + view.height / view.zoom)
        canvas.drawBitmap(image, null, shown, Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
