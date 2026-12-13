package com.miguel.parejawidget.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF

/** El lienzo es cuadrado; todas las medidas van en estas unidades, sea cual sea la pantalla. */
const val CANVAS_SIZE = 1080f

data class Point(val x: Float, val y: Float)
data class Line(val points: List<Point>, val color: Int, val width: Float, val eraser: Boolean = false)
/** Texto o emoji centrado en (x, y), que se puede mover y agrandar. */
data class Sticker(val text: String, val x: Float, val y: Float, val size: Float, val color: Int)

data class Drawing(
    val background: Int = -1, // blanco
    val photo: Bitmap? = null,
    val lines: List<Line> = emptyList(),
    val stickers: List<Sticker> = emptyList(),
) {
    val isEmpty get() = photo == null && lines.isEmpty() && stickers.isEmpty() && background == -1

    fun withSticker(index: Int, sticker: Sticker?) = copy(
        stickers = stickers.toMutableList().apply { if (sticker == null) removeAt(index) else set(index, sticker) },
    )

    /** Índice del texto de más arriba que toca (x, y). */
    fun stickerAt(x: Float, y: Float): Int? {
        val paint = Paint()
        return stickers.indices.reversed().firstOrNull {
            val s = stickers[it]
            paint.textSize = s.size
            val halfWidth = maxOf(paint.measureText(s.text), s.size) / 2
            x in (s.x - halfWidth)..(s.x + halfWidth) && y in (s.y - s.size * 0.7f)..(s.y + s.size * 0.7f)
        }
    }

    /** Pinta igual en pantalla y al exportar. [canvas] ya debe estar en unidades del lienzo. */
    fun render(canvas: Canvas) {
        val area = RectF(0f, 0f, CANVAS_SIZE, CANVAS_SIZE)
        canvas.drawRect(area, Paint().apply { color = background })
        photo?.let {
            val side = minOf(it.width, it.height)
            val source = android.graphics.Rect((it.width - side) / 2, (it.height - side) / 2, (it.width + side) / 2, (it.height + side) / 2)
            canvas.drawBitmap(it, source, area, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        // Los trazos van en su propia capa para que el borrador no agujeree el fondo ni la foto.
        val layer = canvas.saveLayer(area, null)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        for (line in lines) {
            pen.color = if (line.eraser) Color.BLACK else line.color
            pen.strokeWidth = line.width
            pen.xfermode = if (line.eraser) PorterDuffXfermode(PorterDuff.Mode.CLEAR) else null
            val path = Path()
            val first = line.points.first()
            path.moveTo(first.x, first.y)
            line.points.forEach { path.lineTo(it.x, it.y) }
            if (line.points.size == 1) path.lineTo(first.x + 0.1f, first.y)
            canvas.drawPath(path, pen)
        }
        canvas.restoreToCount(layer)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        for (s in stickers) {
            text.color = s.color
            text.textSize = s.size
            canvas.drawText(s.text, s.x, s.y - (text.ascent() + text.descent()) / 2, text)
        }
    }
}

/** El dibujo actual y los pasos para deshacer. */
class History<T>(initial: T, private val limit: Int = 50) {
    private val past = ArrayDeque<T>()
    var current: T = initial
        private set
    val canUndo get() = past.isNotEmpty()

    fun change(next: T) {
        if (next == current) return
        past.addLast(current)
        if (past.size > limit) past.removeFirst()
        current = next
    }

    fun undo() { past.removeLastOrNull()?.let { current = it } }
}
