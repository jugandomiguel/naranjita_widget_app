package com.miguel.parejawidget.data

import android.content.Context
import java.io.File
import java.io.InputStream

/**
 * Copia interna de las fotos y los dibujos: nada de fuera de la app («Liberar espacio» de Google Fotos, por ejemplo)
 * puede borrarla. Los videos no se copian, por lo que ocupan. Se pierde al desinstalar.
 */
object Vault {
    private fun dir(ctx: Context, drawing: Boolean) =
        File(ctx.filesDir, if (drawing) "vault/drawings" else "vault/photos").apply { mkdirs() }

    fun file(ctx: Context, name: String, drawing: Boolean) = File(dir(ctx, drawing), name)

    fun list(ctx: Context, drawing: Boolean): List<File> =
        dir(ctx, drawing).listFiles().orEmpty().filter { it.extension == "jpg" }

    /** Se escribe aparte y se renombra, para que no quede una copia a medias. */
    fun add(ctx: Context, name: String, drawing: Boolean, source: () -> InputStream) {
        val tmp = File.createTempFile("vault", ".tmp", dir(ctx, drawing))
        try {
            source().use { i -> tmp.outputStream().use { i.copyTo(it) } }
            check(tmp.renameTo(file(ctx, name, drawing))) { "no se pudo guardar la copia" }
        } finally {
            tmp.delete()
        }
    }

    /** Copia lo que ya está en los álbumes y todavía no tiene copia. */
    fun backfill(ctx: Context) {
        // Restos de una copia cortada; los recientes pueden ser de una que está en marcha.
        listOf(false, true).flatMap { dir(ctx, it).listFiles().orEmpty().toList() }
            .filter { it.extension == "tmp" && System.currentTimeMillis() - it.lastModified() > 3_600_000 }.forEach { it.delete() }
        LocalFiles.all(ctx).filter { !it.video && canonicalName(it.name) == it.name }.forEach { p ->
            if (!file(ctx, p.name, p.drawing).exists()) runCatching {
                add(ctx, p.name, p.drawing) { checkNotNull(ctx.contentResolver.openInputStream(p.uri)) { "no se pudo abrir" } }
            }
        }
    }
}
