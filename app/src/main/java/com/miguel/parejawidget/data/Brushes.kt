package com.miguel.parejawidget.data

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class Brush(val label: String) {
    PEN("Bolígrafo"), MARKER("Marcador"), HIGHLIGHTER("Resaltador"), ARROW("Flecha"), NEON("Neón"),
    CRAYON("Crayón"), SPRAY("Spray"), CALLIGRAPHY("Pluma"), RAINBOW("Arcoíris"),
    DASHED("Guiones"), DOTTED("Puntos"), HEARTS("Corazones"), ERASER("Borrador"),
}

/** Pinta un trazo con su estilo. Es la misma función en pantalla, en las muestras y al exportar. */
fun Canvas.drawStroke(line: Line) {
    if (line.points.isEmpty()) return
    val w = line.width
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = line.color
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        strokeWidth = w
    }
    when (line.brush) {
        Brush.PEN -> drawPath(pathOf(line.points), pen)
        Brush.ERASER -> drawPath(pathOf(line.points), pen.apply {
            color = Color.BLACK
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        })
        Brush.MARKER -> drawPath(pathOf(line.points), pen.apply { strokeWidth = w * 2; strokeCap = Paint.Cap.SQUARE })
        Brush.HIGHLIGHTER -> drawPath(pathOf(line.points), pen.apply {
            strokeWidth = w * 3; strokeCap = Paint.Cap.BUTT
            alpha = Color.alpha(line.color) * 2 / 5
        })
        Brush.ARROW -> {
            val path = pathOf(line.points)
            arrowHead(line.points, maxOf(w * 3.5f, 30f))?.let { (left, right) ->
                val tip = line.points.last()
                path.moveTo(left.x, left.y); path.lineTo(tip.x, tip.y); path.lineTo(right.x, right.y)
            }
            drawPath(path, pen) // todo en un trazado: con transparencia no se oscurece la punta
        }
        Brush.NEON -> {
            val path = pathOf(line.points)
            pen.strokeWidth = w * 1.7f
            pen.maskFilter = BlurMaskFilter(w, BlurMaskFilter.Blur.NORMAL)
            drawPath(path, pen)
            drawPath(path, pen)
            pen.maskFilter = null
            pen.color = Color.WHITE
            pen.strokeWidth = w * 0.6f
            drawPath(path, pen)
        }
        Brush.CRAYON -> drawGrain(line, pen, step = w * 0.25f, radius = w * 0.7f, dots = 9, size = w * 0.2f, opacity = 0.8f)
        Brush.SPRAY -> drawGrain(line, pen, step = w * 0.4f, radius = w * 1.3f, dots = 10, size = w * 0.15f, opacity = 1f)
        Brush.CALLIGRAPHY -> drawNib(line, pen)
        Brush.RAINBOW -> {
            val samples = resample(line.points, maxOf(w / 3, 4f))
            val hsv = floatArrayOf(0f, 0.9f, 1f)
            for (i in 0 until maxOf(samples.size - 1, 1)) {
                val a = samples[i]
                val b = samples.getOrElse(i + 1) { a }
                hsv[0] = (i * maxOf(w / 3, 4f) * 0.6f) % 360f // una vuelta de color cada 600 unidades
                pen.color = Color.HSVToColor(hsv)
                drawLine(a.x, a.y, b.x + 0.1f, b.y, pen)
            }
        }
        Brush.DASHED -> drawPath(pathOf(line.points), pen.apply { pathEffect = DashPathEffect(floatArrayOf(w * 1.5f, w * 2.5f), 0f) })
        Brush.DOTTED -> drawPath(pathOf(line.points), pen.apply { pathEffect = DashPathEffect(floatArrayOf(0.1f, w * 2), 0f) })
        Brush.HEARTS -> {
            val size = maxOf(w * 2, 16f)
            val hearts = Path()
            resample(line.points, size * 1.15f).forEach { addHeart(hearts, it, size) }
            drawPath(hearts, pen.apply { style = Paint.Style.FILL })
        }
    }
}

private fun pathOf(points: List<Point>) = Path().apply {
    val first = points.first()
    moveTo(first.x, first.y)
    points.forEach { lineTo(it.x, it.y) }
    if (points.size == 1) lineTo(first.x + 0.1f, first.y)
}

/** Motas repartidas alrededor del trazo (crayón y spray). */
private fun Canvas.drawGrain(line: Line, pen: Paint, step: Float, radius: Float, dots: Int, size: Float, opacity: Float) {
    // Semilla fija por trazo: el grano no parpadea al redibujar y sale igual al exportar.
    val random = Random(line.points.first().let { it.x.toRawBits() * 31 + it.y.toRawBits() })
    val samples = resample(line.points, maxOf(step, 1f))
    val xy = FloatArray(samples.size * dots * 2)
    var i = 0
    for (p in samples) repeat(dots) {
        val angle = random.nextFloat() * 6.2832f
        val distance = sqrt(random.nextFloat()) * radius // con raíz se reparten parejo en el círculo
        xy[i++] = p.x + cos(angle) * distance
        xy[i++] = p.y + sin(angle) * distance
    }
    pen.strokeWidth = size
    pen.alpha = (Color.alpha(line.color) * opacity).toInt()
    drawPoints(xy, pen)
}

/** Pluma de caligrafía: una punta plana inclinada 45°, así el grosor depende de hacia dónde va el trazo. */
private fun Canvas.drawNib(line: Line, pen: Paint) {
    val half = line.width * 0.75f
    val nx = half * 0.7071f
    val ny = -half * 0.7071f
    val path = Path()
    val points = if (line.points.size == 1) line.points + line.points else line.points
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        // Todos los tramos giran en el mismo sentido; si no, donde se cruzan quedarían huecos.
        val flip = if ((b.x - a.x) * ny - (b.y - a.y) * nx < 0) -1 else 1
        path.moveTo(a.x + nx * flip, a.y + ny * flip)
        path.lineTo(a.x - nx * flip, a.y - ny * flip)
        path.lineTo(b.x - nx * flip, b.y - ny * flip)
        path.lineTo(b.x + nx * flip, b.y + ny * flip)
        path.close()
    }
    drawPath(path, pen.apply { style = Paint.Style.FILL_AND_STROKE; strokeWidth = line.width * 0.2f })
}

/** Corazón de ancho [size] centrado en [c]. */
private fun addHeart(path: Path, c: Point, size: Float) {
    val s = size / 2
    path.moveTo(c.x, c.y + s * 0.85f)
    path.cubicTo(c.x - s * 1.6f, c.y - s * 0.15f, c.x - s * 0.65f, c.y - s * 1.3f, c.x, c.y - s * 0.4f)
    path.cubicTo(c.x + s * 0.65f, c.y - s * 1.3f, c.x + s * 1.6f, c.y - s * 0.15f, c.x, c.y + s * 0.85f)
    path.close()
}
