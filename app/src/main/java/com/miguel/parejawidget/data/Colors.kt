package com.miguel.parejawidget.data

const val MAX_RECENT = 8

/** El color recién elegido pasa a ser el primero, sin repetirse. */
fun addRecent(recent: List<Int>, color: Int): List<Int> = (listOf(color) + (recent - color)).take(MAX_RECENT)

/** El color sin la opacidad, como RRGGBB. */
fun toHex(color: Int): String = "%06X".format(color and 0xFFFFFF)

/** El color opaco de un código RRGGBB, con o sin #; null si aún no está completo o no vale. */
fun parseHex(text: String): Int? = text.removePrefix("#")
    .takeIf { code -> code.length == 6 && code.all { it.digitToIntOrNull(16) != null } }
    ?.let { it.toInt(16) or (0xFF shl 24) }
