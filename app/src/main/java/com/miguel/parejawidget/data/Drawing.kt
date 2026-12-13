package com.miguel.parejawidget.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.roundToInt

/**
 * Lado largo del lienzo; todas las medidas van en estas unidades, sea cual sea la pantalla. En blanco es cuadrado
 * y al retocar una foto toma su forma.
 */
const val CANVAS_SIZE = 1080f

/** Ancho y alto del lienzo para una foto de [width]×[height] píxeles. */
fun canvasSize(width: Int, height: Int): Pair<Float, Float> = fit(width, height, CANVAS_SIZE)

data class Point(val x: Float, val y: Float)
data class Line(val points: List<Point>, val color: Int, val width: Float, val brush: Brush = Brush.PEN)
/**
 * Un texto, un sticker o una foto centrado en (x, y), que se puede mover, agrandar y girar ([angle] en grados).
 * En los textos [size] es el tamaño de letra; en las imágenes, lo que mide su lado más largo.
 */
data class Sticker(
    val text: String, val x: Float, val y: Float, val size: Float, val color: Int = 0, val angle: Float = 0f,
    val image: Bitmap? = null,
    val isPhoto: Boolean = false, // las fotos van debajo de los trazos, para poder dibujarles encima
    val crop: Crop = Crop(), // solo fotos
    val flipped: Boolean = false,
)

/** Ancho y alto en el lienzo de un sticker con imagen, contando su recorte. */
fun Sticker.imageSize(image: Bitmap): Pair<Float, Float> = fit(
    (image.width * crop.width).roundToInt().coerceAtLeast(1), (image.height * crop.height).roundToInt().coerceAtLeast(1), size,
)

/** Ancho y alto de una imagen de [width]×[height] cuyo lado más largo mide [size]. */
fun fit(width: Int, height: Int, size: Float): Pair<Float, Float> {
    val long = maxOf(width, height).toFloat()
    return size * width / long to size * height / long
}

/** (x, y) visto desde un objeto centrado en (cx, cy) y girado [angle] grados: deshace el giro. */
fun unrotate(x: Float, y: Float, cx: Float, cy: Float, angle: Float): Point {
    val rad = Math.toRadians(-angle.toDouble())
    val cos = kotlin.math.cos(rad).toFloat()
    val sin = kotlin.math.sin(rad).toFloat()
    return Point(cx + (x - cx) * cos - (y - cy) * sin, cy + (x - cx) * sin + (y - cy) * cos)
}

/** Cerca de un ángulo recto se queda recto, para poder enderezar sin pulso de cirujano. */
fun snapAngle(angle: Float, margin: Float = 5f): Float {
    val straight = Math.round(angle / 90f) * 90f
    return if (kotlin.math.abs(angle - straight) <= margin) straight else angle
}

data class Drawing(
    val background: Int = -1, // blanco
    val photo: Bitmap? = null,
    val lines: List<Line> = emptyList(),
    val stickers: List<Sticker> = emptyList(),
    val width: Float = CANVAS_SIZE,
    val height: Float = CANVAS_SIZE,
) {
    val isEmpty get() = photo == null && lines.isEmpty() && stickers.isEmpty() && background == -1

    fun withSticker(index: Int, sticker: Sticker?) = copy(
        stickers = stickers.toMutableList().apply { if (sticker == null) removeAt(index) else set(index, sticker) },
    )

    /** Índice del texto o sticker de más arriba (o foto, con [photos]) que toca (x, y). */
    fun stickerAt(x: Float, y: Float, photos: Boolean = false): Int? = stickers.indices.reversed().firstOrNull {
        val s = stickers[it]
        s.isPhoto == photos && s.contains(x, y)
    }

    private fun Sticker.contains(px: Float, py: Float): Boolean {
        val (halfWidth, halfHeight) = if (image != null) {
            imageSize(image).let { (w, h) -> w / 2 to h / 2 }
        } else {
            maxOf(Paint().also { it.textSize = size }.measureText(text), size) / 2 to size * 0.7f
        }
        val p = unrotate(px, py, x, y, angle)
        return p.x in (x - halfWidth)..(x + halfWidth) && p.y in (y - halfHeight)..(y + halfHeight)
    }

    /** Pinta igual en pantalla y al exportar. [canvas] ya debe estar en unidades del lienzo. */
    fun render(canvas: Canvas, strokes: (Canvas) -> Unit = { c -> lines.forEach { c.drawStroke(it) } }) {
        val area = RectF(0f, 0f, width, height)
        canvas.drawRect(area, Paint().apply { color = background })
        photo?.let {
            // Llena el lienzo sin deformarse; solo se recorta si no tienen la misma forma.
            val scale = maxOf(width / it.width, height / it.height)
            val w = (width / scale).roundToInt()
            val h = (height / scale).roundToInt()
            val source = android.graphics.Rect((it.width - w) / 2, (it.height - h) / 2, (it.width + w) / 2, (it.height + h) / 2)
            canvas.drawBitmap(it, source, area, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        stickers.filter { it.isPhoto }.forEach { canvas.drawSticker(it) }
        // Los trazos van en su propia capa para que el borrador no agujeree el fondo ni las fotos.
        val layer = canvas.saveLayer(area, null)
        strokes(canvas)
        canvas.restoreToCount(layer)
        stickers.filterNot { it.isPhoto }.forEach { canvas.drawSticker(it) }
    }
}

private fun Canvas.drawSticker(s: Sticker) {
    save()
    rotate(s.angle, s.x, s.y)
    if (s.flipped) scale(-1f, 1f, s.x, s.y)
    val image = s.image
    if (image == null) {
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = s.color; textSize = s.size }
        drawText(s.text, s.x, s.y - (text.ascent() + text.descent()) / 2, text)
    } else {
        val (width, height) = s.imageSize(image)
        val box = RectF(s.x - width / 2, s.y - height / 2, s.x + width / 2, s.y + height / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (s.isPhoto) {
            // Con un shader y no con un recorte, para que las esquinas salgan suaves.
            paint.shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setTranslate(-s.crop.left * image.width, -s.crop.top * image.height)
                    postScale(width / (image.width * s.crop.width), height / (image.height * s.crop.height))
                    postTranslate(box.left, box.top)
                })
            }
            val corner = minOf(width, height) * 0.07f
            drawRoundRect(box, corner, corner, paint)
        } else drawBitmap(image, null, box, paint)
    }
    restore()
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
