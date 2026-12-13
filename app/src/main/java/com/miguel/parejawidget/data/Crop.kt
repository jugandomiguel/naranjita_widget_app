package com.miguel.parejawidget.data

/** La parte de una foto que se ve, en fracciones (0 a 1) de la imagen original, que no se toca. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val width get() = right - left
    val height get() = bottom - top

    /** El mismo trozo en una foto vista en espejo. */
    fun mirrored() = Crop(1 - right, top, 1 - left, bottom)

    /**
     * Arrastra (dx, dy) los lados que se indiquen, sin salirse de la foto ni quedar de menos de [min].
     * Con los cuatro se mueve el marco entero.
     */
    fun drag(dx: Float, dy: Float, l: Boolean, t: Boolean, r: Boolean, b: Boolean, min: Float = MIN_CROP): Crop {
        if (l && t && r && b) {
            val x = dx.coerceIn(-left, maxOf(1 - right, -left))
            val y = dy.coerceIn(-top, maxOf(1 - bottom, -top))
            return Crop(left + x, top + y, right + x, bottom + y)
        }
        return Crop(
            if (l) (left + dx).coerceIn(0f, maxOf(right - min, 0f)) else left,
            if (t) (top + dy).coerceIn(0f, maxOf(bottom - min, 0f)) else top,
            if (r) (right + dx).coerceIn(minOf(left + min, 1f), 1f) else right,
            if (b) (bottom + dy).coerceIn(minOf(top + min, 1f), 1f) else bottom,
        )
    }
}

const val MIN_CROP = 0.1f

/** Dónde queda el centro y cuánto mide el lado largo de un sticker. */
data class Placement(val x: Float, val y: Float, val size: Float)

/**
 * La colocación de una foto de [width]×[height] píxeles al cambiar su recorte de [old] a [new]: lo que sigue
 * visible se queda donde estaba y a la misma escala, también girada ([angle]) o en espejo.
 */
fun recrop(at: Placement, angle: Float, flipped: Boolean, width: Int, height: Int, old: Crop, new: Crop): Placement {
    val scale = at.size / maxOf(width * old.width, height * old.height) // unidades del lienzo por píxel
    val dx = (new.left + new.right - old.left - old.right) / 2 * width * scale * (if (flipped) -1 else 1)
    val dy = (new.top + new.bottom - old.top - old.bottom) / 2 * height * scale
    val center = unrotate(at.x + dx, at.y + dy, at.x, at.y, -angle)
    return Placement(center.x, center.y, maxOf(width * new.width, height * new.height) * scale)
}
