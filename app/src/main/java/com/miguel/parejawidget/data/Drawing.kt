package com.miguel.parejawidget.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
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

/** Lo que se apila en el lienzo: lo nuevo va encima, como en papel, y se puede reordenar. */
sealed interface Layer

/** Una tanda de trazos seguidos. */
data class Strokes(val lines: List<Line>) : Layer

/**
 * Un texto, un sticker o una foto centrado en (x, y), que se puede mover, agrandar y girar ([angle] en grados).
 * En los textos [size] es el tamaño de letra; en las imágenes, lo que mide su lado más largo.
 */
data class Sticker(
    val text: String, val x: Float, val y: Float, val size: Float, val color: Int = 0, val angle: Float = 0f,
    val image: Bitmap? = null,
    val isPhoto: Boolean = false, // con esquinas redondeadas, recorte y menú
    val crop: Crop = Crop(), // solo fotos
    val flipped: Boolean = false,
    // Solo textos: [typeface] es [font] ya cargada, como [image] en los stickers.
    val font: TextFont = TextFont.NORMAL,
    val typeface: Typeface? = null,
    val decor: Decor = Decor.NONE,
) : Layer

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
    val layers: List<Layer> = emptyList(), // de abajo arriba
    val width: Float = CANVAS_SIZE,
    val height: Float = CANVAS_SIZE,
) {
    val isEmpty get() = photo == null && layers.isEmpty() && background == -1

    /**
     * El trazo sigue en la capa de arriba si es de trazos, o estrena una. El borrador quita de todas las capas
     * de trazos y no toca fotos, textos ni stickers.
     */
    fun draw(line: Line): Drawing {
        if (line.brush == Brush.ERASER) {
            return copy(layers = layers.map { if (it is Strokes) Strokes(it.lines + line) else it })
        }
        val top = layers.lastOrNull() as? Strokes
        return copy(layers = if (top != null) layers.dropLast(1) + Strokes(top.lines + line) else layers + Strokes(listOf(line)))
    }

    fun add(layer: Layer) = copy(layers = layers + layer)

    /** Cambia la capa [index], o la quita si [layer] es null. */
    fun withLayer(index: Int, layer: Layer?) = copy(
        layers = layers.toMutableList().apply { if (layer == null) removeAt(index) else set(index, layer) },
    )

    /** Sube (1) o baja (-1) la capa [index]; en los extremos no hace nada. */
    fun moved(index: Int, by: Int): Drawing {
        val to = index + by
        if (index !in layers.indices || to !in layers.indices) return this
        return copy(layers = layers.toMutableList().apply { add(to, removeAt(index)) })
    }

    fun toFront(index: Int) = copy(layers = layers.toMutableList().apply { add(removeAt(index)) })

    /** Índice del texto, sticker o foto de más arriba que toca (x, y). */
    fun stickerAt(x: Float, y: Float): Int? = layers.indices.reversed().firstOrNull {
        (layers[it] as? Sticker)?.contains(x, y) == true
    }

    private fun Sticker.contains(px: Float, py: Float): Boolean {
        val (halfWidth, halfHeight) = if (image != null) {
            imageSize(image).let { (w, h) -> w / 2 to h / 2 }
        } else {
            textBox(this).let { (w, h) -> maxOf(w, size) / 2 to maxOf(h, size * 1.4f) / 2 }
        }
        val p = unrotate(px, py, x, y, angle)
        return p.x in (x - halfWidth)..(x + halfWidth) && p.y in (y - halfHeight)..(y + halfHeight)
    }

    /**
     * Pinta igual en pantalla y al exportar. [canvas] ya debe estar en unidades del lienzo. [strokes] pinta las
     * líneas de la capa de trazos que está en el índice que recibe.
     */
    fun render(
        canvas: Canvas,
        strokes: (Canvas, Int, List<Line>) -> Unit = { c, _, lines -> lines.forEach { c.drawStroke(it) } },
    ) {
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
        layers.forEachIndexed { index, layer -> drawLayer(canvas, layer) { strokes(it, index, (layer as Strokes).lines) } }
    }

    /** Una sola capa, sin fondo: para la lista de capas. */
    fun drawLayer(
        canvas: Canvas, layer: Layer,
        strokes: (Canvas) -> Unit = { c -> (layer as Strokes).lines.forEach { c.drawStroke(it) } },
    ) {
        when (layer) {
            is Sticker -> canvas.drawSticker(layer)
            is Strokes -> {
                // Cada tanda va en su propia capa para que el borrador no agujeree lo que hay debajo.
                val saved = canvas.saveLayer(RectF(0f, 0f, width, height), null)
                strokes(canvas)
                canvas.restoreToCount(saved)
            }
        }
    }
}

private fun Canvas.drawSticker(s: Sticker) {
    save()
    rotate(s.angle, s.x, s.y)
    if (s.flipped) scale(-1f, 1f, s.x, s.y)
    val image = s.image
    if (image == null) {
        drawLabel(s)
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
