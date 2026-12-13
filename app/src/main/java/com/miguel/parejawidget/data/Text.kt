package com.miguel.parejawidget.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.miguel.parejawidget.R

/**
 * Las fuentes de los textos. Van en el APK (licencia OFL, copias en `assets/licencias`) para verse igual en
 * todos los teléfonos. [res] es null en la del sistema; [variation] elige el grosor en las variables.
 */
enum class TextFont(val label: String, val res: Int?, val variation: String? = null) {
    NORMAL("Normal", null),
    REDONDA("Redonda", R.font.texto_redonda, "'wght' 600"),
    MANO("A mano", R.font.texto_mano, "'wght' 700"),
    CURSIVA("Cursiva", R.font.texto_cursiva),
    MAQUINA("Máquina", R.font.texto_maquina),
    CARTEL("Cartel", R.font.texto_cartel),
    PIXEL("Píxel", R.font.texto_pixel),
}

enum class Decor(val label: String) {
    NONE("Sin adorno"), BACKGROUND("Fondo"), OUTLINE("Contorno"), SHADOW("Sombra"), NEON("Neón"),
    RAINBOW("Arcoíris"), GLITTER("Purpurina"), SPARKLE("Brillos"),
}

/** Negro o blanco, lo que mejor se lea junto a [color]: para las letras sobre fondo y para el contorno. */
fun contrast(color: Int): Int {
    val light = 0.299 * (color shr 16 and 0xFF) + 0.587 * (color shr 8 and 0xFF) + 0.114 * (color and 0xFF)
    return if (light > 150) 0xFF000000.toInt() else -1
}

fun textPaint(s: Sticker) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textAlign = Paint.Align.CENTER
    textSize = s.size
    typeface = s.typeface
    s.font.variation?.let { fontVariationSettings = it }
}

/** Ancho y alto de un texto, con sus saltos de línea y, si lleva fondo, el margen de este. */
fun textBox(s: Sticker): Pair<Float, Float> {
    val paint = textPaint(s)
    val lines = s.text.lines()
    val pad = if (s.decor == Decor.BACKGROUND) s.size * 0.3f else 0f
    return lines.maxOf { paint.measureText(it) } + pad * 2 to lines.size * paint.fontSpacing + pad
}

fun Canvas.drawLabel(s: Sticker) {
    val paint = textPaint(s)
    val lines = s.text.lines()
    val (width, height) = textBox(s)
    val box = RectF(s.x - width / 2, s.y - height / 2, s.x + width / 2, s.y + height / 2)
    fun write() {
        val top = s.y - paint.fontSpacing * lines.size / 2
        lines.forEachIndexed { i, line ->
            drawText(line, s.x, top + paint.fontSpacing * (i + 0.5f) - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }
    paint.color = s.color
    when (s.decor) {
        Decor.NONE, Decor.SPARKLE -> Unit
        Decor.BACKGROUND -> {
            drawRoundRect(box, s.size * 0.3f, s.size * 0.3f, paint)
            paint.color = contrast(s.color)
        }
        Decor.OUTLINE -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s.size * 0.14f
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = contrast(s.color)
            write()
            paint.style = Paint.Style.FILL
            paint.color = s.color
        }
        Decor.SHADOW -> paint.setShadowLayer(s.size * 0.06f, s.size * 0.08f, s.size * 0.08f, 0x99000000.toInt())
        Decor.NEON -> {
            // El halo en dos pasadas y el tubo, casi blanco, encima.
            paint.setShadowLayer(s.size * 0.35f, 0f, 0f, s.color)
            write()
            write()
            paint.setShadowLayer(s.size * 0.1f, 0f, 0f, s.color)
            paint.color = whiten(s.color, 0.75f)
        }
        Decor.RAINBOW -> paint.shader = LinearGradient(box.left, 0f, box.right, 0f, RAINBOW, null, Shader.TileMode.CLAMP)
        Decor.GLITTER -> paint.shader = BitmapShader(glitter(s.color), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            .apply { setLocalMatrix(Matrix().apply { setScale(s.size / 110f * 2, s.size / 110f * 2) }) }
    }
    write()
    if (s.decor == Decor.SPARKLE) drawSparkles(RectF(box).apply { inset(-s.size * 0.22f, -s.size * 0.08f) }, s.size)
}

private val RAINBOW = intArrayOf(
    0xFFF44336.toInt(), 0xFFFF9800.toInt(), 0xFFFFC107.toInt(), 0xFF4CAF50.toInt(), 0xFF03A9F4.toInt(),
    0xFF3F51B5.toInt(), 0xFF9C27B0.toInt(),
)

/** [color] acercado al blanco en la proporción [amount]. */
fun whiten(color: Int, amount: Float): Int {
    fun channel(shift: Int) = (color shr shift and 0xFF).let { (it + (255 - it) * amount).toInt() } shl shift
    return (color and 0xFF000000.toInt()) or channel(16) or channel(8) or channel(0)
}

/** Motas claras, oscuras y blancas sobre [color]; con semilla fija para que no cambien al repintar. */
private fun glitter(color: Int): Bitmap {
    val random = java.util.Random(7)
    val dark = android.graphics.Color.rgb(
        (color shr 16 and 0xFF) * 6 / 10, (color shr 8 and 0xFF) * 6 / 10, (color and 0xFF) * 6 / 10,
    )
    val pixels = IntArray(48 * 48) {
        when (random.nextInt(12)) {
            0 -> -1
            1, 2 -> whiten(color, 0.55f)
            3, 4 -> dark
            else -> color
        }
    }
    return Bitmap.createBitmap(pixels, 48, 48, Bitmap.Config.ARGB_8888)
}

/** Destellos de cuatro puntas alrededor del texto: posición dentro de la caja (0 a 1) y tamaño. */
private val SPARKLES = listOf(
    Triple(0f, 0.1f, 0.3f), Triple(0.2f, -0.05f, 0.14f), Triple(0.72f, 0f, 0.2f), Triple(1f, 0.25f, 0.26f),
    Triple(0.05f, 0.85f, 0.18f), Triple(0.45f, 1.02f, 0.13f), Triple(0.93f, 0.95f, 0.3f),
)

private fun Canvas.drawSparkles(box: RectF, size: Float) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    SPARKLES.forEach { (fx, fy, scale) ->
        val x = box.left + box.width() * fx
        val y = box.top + box.height() * fy
        fun star(r: Float) = Path().apply {
            moveTo(x, y - r)
            quadTo(x, y, x + r, y)
            quadTo(x, y, x, y + r)
            quadTo(x, y, x - r, y)
            quadTo(x, y, x, y - r)
        }
        paint.color = 0xFFFFC107.toInt()
        paint.setShadowLayer(size * 0.08f, 0f, 0f, 0xFFFFC107.toInt())
        drawPath(star(size * scale), paint)
        paint.clearShadowLayer()
        paint.color = -1
        drawPath(star(size * scale * 0.45f), paint)
    }
}
