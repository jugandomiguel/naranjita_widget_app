package com.miguel.parejawidget.data

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Puntos a [step] de distancia unos de otros a lo largo del trazo. Al alargar el trazo los primeros no cambian,
 * así las texturas no «bailan» mientras se dibuja.
 */
fun resample(points: List<Point>, step: Float): List<Point> {
    if (points.isEmpty() || step <= 0f) return points
    val out = mutableListOf(points.first())
    var left = step // lo que falta para la siguiente muestra
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        val length = hypot(b.x - a.x, b.y - a.y)
        var at = left
        while (at <= length) {
            out += Point(a.x + (b.x - a.x) * at / length, a.y + (b.y - a.y) * at / length)
            at += step
        }
        left = at - length
    }
    return out
}

/**
 * Las dos puntas de la flecha al final del trazo, de largo [length]. La dirección se toma desde atrás,
 * a esa misma distancia, para que el temblor del último punto no la tuerza. Null si el trazo es un punto.
 */
fun arrowHead(points: List<Point>, length: Float): Pair<Point, Point>? {
    val tip = points.lastOrNull() ?: return null
    val from = points.asReversed().firstOrNull { hypot(tip.x - it.x, tip.y - it.y) >= length }
        ?: points.first().takeIf { it != tip } ?: return null
    val back = kotlin.math.atan2(from.y - tip.y, from.x - tip.x)
    fun wing(turn: Float) = Point(tip.x + length * cos(back + turn), tip.y + length * sin(back + turn))
    return wing(0.55f) to wing(-0.55f)
}
