package com.miguel.parejawidget.data

const val MAX_RECENT = 8

/** El color recién elegido pasa a ser el primero, sin repetirse. */
fun addRecent(recent: List<Int>, color: Int): List<Int> = (listOf(color) + (recent - color)).take(MAX_RECENT)
