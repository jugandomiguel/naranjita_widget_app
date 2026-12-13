package com.miguel.parejawidget.data

import android.content.Context
import android.net.ConnectivityManager

/** Datos móviles o un Wi‑Fi marcado como de uso medido. */
fun isMetered(ctx: Context) = ctx.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
