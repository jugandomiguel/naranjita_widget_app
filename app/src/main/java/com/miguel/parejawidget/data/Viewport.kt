package com.miguel.parejawidget.data

const val MAX_ZOOM = 4f

/**
 * Qué parte del lienzo se ve: ([x], [y]) es el punto del lienzo en la esquina superior izquierda.
 * [side] es el lado en píxeles de la vista cuadrada. Solo afecta a la pantalla, nunca al dibujo.
 */
data class Viewport(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    /** Píxeles de pantalla por unidad del lienzo. */
    fun scale(side: Float) = side / CANVAS_SIZE * zoom

    fun toCanvas(screenX: Float, screenY: Float, side: Float) = Point(x + screenX / scale(side), y + screenY / scale(side))

    /** El centro de lo que se ve. */
    val center get() = Point(x + CANVAS_SIZE / zoom / 2, y + CANVAS_SIZE / zoom / 2)

    /** Pellizco: lo que estaba bajo ([cx], [cy]) queda bajo los dedos después de moverlos ([panX], [panY]). */
    fun transform(cx: Float, cy: Float, factor: Float, panX: Float, panY: Float, side: Float): Viewport {
        val anchor = toCanvas(cx, cy, side)
        val next = copy(zoom = (zoom * factor).coerceIn(1f, MAX_ZOOM))
        val max = CANVAS_SIZE - CANVAS_SIZE / next.zoom
        return next.copy(
            x = (anchor.x - (cx + panX) / next.scale(side)).coerceIn(0f, max),
            y = (anchor.y - (cy + panY) / next.scale(side)).coerceIn(0f, max),
        )
    }
}
