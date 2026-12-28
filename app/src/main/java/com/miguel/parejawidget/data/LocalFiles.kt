package com.miguel.parejawidget.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.miguel.parejawidget.BuildConfig
import com.miguel.parejawidget.Store
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.io.InputStream
import java.io.OutputStream

fun ago(ts: Long): String {
    val m = (System.currentTimeMillis() - ts) / 60000
    return when { m < 1 -> "ahora"; m < 60 -> "hace $m min"; m < 1440 -> "hace ${m / 60} h"; else -> "hace ${m / 1440} d" }
}

data class GalleryPhoto(
    /** Nombre canónico: une el archivo del álbum con su copia interna. */
    val name: String,
    val uri: Uri, val sent: Boolean, val ts: Long, val video: Boolean, val drawing: Boolean = false,
    /** Recibida de una pareja anterior: no se le pone la cara ni el nombre de la actual. */
    val former: Boolean = false,
    /** Duración en ms de un video; 0 en imágenes o si MediaStore no la sabe. */
    val duration: Long = 0,
)

/** Qué se enseña de la pareja: en la pestaña Foto es todo y cada widget elige lo suyo. */
enum class Show(val label: String) { ALL("Todo"), PHOTOS("Solo fotos"), DRAWINGS("Solo dibujos") }

/** Lo último que llegó de la pareja. */
/** [ts] es la hora que se muestra (cuándo le dio a enviar) y [uploaded] la de subida, que decide qué es lo último. */
data class Latest(val image: Bitmap, val ts: Long, val uploaded: Long, val video: Boolean, val drawing: Boolean)

object LocalFiles {
    /** La app de pruebas guarda en álbumes aparte para no mezclarse con las fotos reales. */
    private val ALBUM = if (BuildConfig.TEST_APP) "Naranjita Pruebas" else "Naranjita"

    private fun dir(ctx: Context) = File(ctx.filesDir, "partner").apply { mkdirs() }

    private fun shownTs(ctx: Context, name: String, uploaded: Long) =
        File(dir(ctx), "$name.at").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: uploaded

    fun savePartnerThumb(ctx: Context, jpeg: ByteArray, ts: Long, at: Long, video: Boolean) {
        File(dir(ctx), "latest.at").writeText(at.toString())
        File(dir(ctx), "latest.jpg").writeBytes(jpeg)
        File(dir(ctx), "latest.ts").writeText(ts.toString())
        File(dir(ctx), "latest.video").let { if (video) it.createNewFile() else it.delete() }
    }
    fun partnerIsVideo(ctx: Context) = File(dir(ctx), "latest.video").exists()
    fun partnerThumb(ctx: Context): Bitmap? =
        File(dir(ctx), "latest.jpg").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun partnerTs(ctx: Context): Long = File(dir(ctx), "latest.ts").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0

    // El último dibujo recibido.
    fun saveDrawingThumb(ctx: Context, jpeg: ByteArray, ts: Long, at: Long) {
        File(dir(ctx), "drawing.at").writeText(at.toString())
        File(dir(ctx), "drawing.jpg").writeBytes(jpeg)
        File(dir(ctx), "drawing.ts").writeText(ts.toString())
    }
    fun drawingThumb(ctx: Context): Bitmap? =
        File(dir(ctx), "drawing.jpg").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun drawingTs(ctx: Context): Long = File(dir(ctx), "drawing.ts").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0

    /** Lo más nuevo recibido de entre lo que pida [show]. */
    fun latest(ctx: Context, show: Show): Latest? {
        val photo = if (show == Show.DRAWINGS) null
            else partnerThumb(ctx)?.let { Latest(it, shownTs(ctx, "latest", partnerTs(ctx)), partnerTs(ctx), partnerIsVideo(ctx), drawing = false) }
        val drawing = if (show == Show.PHOTOS) null
            else drawingThumb(ctx)?.let { Latest(it, shownTs(ctx, "drawing", drawingTs(ctx)), drawingTs(ctx), video = false, drawing = true) }
        return listOfNotNull(photo, drawing).maxByOrNull { it.uploaded }
    }

    /** Fotos hechas que aún no terminan de subirse. */
    fun outbox(ctx: Context) = File(ctx.filesDir, "outbox").apply { mkdirs() }

    private fun sentFile(ctx: Context) = File(ctx.filesDir, "sent.jpg")
    fun saveSentThumb(ctx: Context, photo: ByteArray) = sentFile(ctx).writeBytes(makeThumb(photo))
    fun sentThumb(ctx: Context): Bitmap? =
        sentFile(ctx).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** Guarda en Imágenes/Naranjita o Películas/Naranjita (sin permisos: Android 10+). */
    fun saveToGallery(ctx: Context, bytes: ByteArray, name: String) = keep(ctx, name, false, { bytes.inputStream() }) {
        insert(ctx, name, false) { it.write(bytes) }
    }

    /** Tras guardar en el álbum deja la copia interna; si esta falla, no estorba (se reintenta al abrir la app). */
    private fun keep(ctx: Context, name: String, drawing: Boolean, source: () -> InputStream, save: () -> Unit) {
        save()
        runCatching { Vault.add(ctx, name, drawing, source) }
    }

    /** Los dibujos (lo que nace de un lienzo en blanco) van en su propio álbum. */
    private val DRAWINGS = "Pictures/$ALBUM Notas"
    fun saveDrawing(ctx: Context, bytes: ByteArray, name: String) = keep(ctx, name, true, { bytes.inputStream() }) {
        insert(ctx, name, false, DRAWINGS) { it.write(bytes) }
    }
    fun saveDrawing(ctx: Context, file: File, name: String) =
        keep(ctx, name, true, { file.inputStream() }) {
            insert(ctx, name, false, DRAWINGS) { out -> file.inputStream().use { it.copyTo(out) } }
        }
    fun drawings(ctx: Context): List<GalleryPhoto> =
        withVault(ctx, media(ctx, false, "$DRAWINGS/").map { it.copy(drawing = true) }, drawing = true).sortedByDescending { it.ts }

    /** La foto de antes de retocarla. En álbum aparte: en el principal la Galería la tomaría por una recibida. */
    fun saveOriginal(ctx: Context, bytes: ByteArray, ts: Long) =
        insert(ctx, "naranjita_original_$ts.jpg", false, "Pictures/$ALBUM Originales") { it.write(bytes) }

    fun saveToGallery(ctx: Context, file: File, name: String, video: Boolean) {
        val save = { insert(ctx, name, video) { out -> file.inputStream().use { it.copyTo(out) } } }
        if (video) save() else keep(ctx, name, false, { file.inputStream() }, save)
    }

    private fun collection(video: Boolean) =
        if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    private fun insert(
        ctx: Context, name: String, video: Boolean,
        folder: String = if (video) "Movies/$ALBUM" else "Pictures/$ALBUM", write: (OutputStream) -> Unit,
    ) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1) // no se ve a medio escribir
        }
        val uri = ctx.contentResolver.insert(collection(video), values) ?: error("no se pudo crear el archivo")
        try {
            checkNotNull(ctx.contentResolver.openOutputStream(uri)) { "no se pudo escribir el archivo" }.use(write)
        } catch (e: Exception) {
            ctx.contentResolver.delete(uri, null, null)
            throw e
        }
        ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    /** Fotos y videos de Naranjita, de lo más nuevo a lo más viejo. Sin permisos solo se ve lo creado por la app. */
    fun gallery(ctx: Context): List<GalleryPhoto> =
        (withVault(ctx, media(ctx, false, "Pictures/$ALBUM/"), drawing = false) + media(ctx, true, "Movies/$ALBUM/")).sortedByDescending { it.ts }

    /** Fotos, videos y dibujos. */
    fun all(ctx: Context): List<GalleryPhoto> = (gallery(ctx) + drawings(ctx)).sortedByDescending { it.ts }

    /** Añade lo que ya no está en el álbum pero sigue en la copia interna. */
    private fun withVault(ctx: Context, album: List<GalleryPhoto>, drawing: Boolean): List<GalleryPhoto> {
        val names = album.mapTo(mutableSetOf()) { it.name }
        val store = Store(ctx)
        val current = store.partnerTag; val legacy = store.legacyTag
        return album + Vault.list(ctx, drawing).filter { it.name !in names }.map {
            val uri = FileProvider.getUriForFile(ctx, "${BuildConfig.APPLICATION_ID}.files", it)
            photo(it.name, uri, it.lastModified(), video = false, 0, current, legacy).copy(drawing = drawing)
        }
    }

    /** Borra el archivo del álbum y su copia interna. Falla si algo de eso no se pudo borrar. */
    fun delete(ctx: Context, p: GalleryPhoto) {
        val folder = if (p.video) "Movies/$ALBUM/" else if (p.drawing) "$DRAWINGS/" else "Pictures/$ALBUM/"
        media(ctx, p.video, folder).filter { it.name == p.name }.forEach { ctx.contentResolver.delete(it.uri, null, null) }
        if (!p.video) Vault.file(ctx, p.name, p.drawing).let { check(!it.exists() || it.delete()) { "no se pudo borrar la copia" } }
    }

    private fun photo(
        name: String, uri: Uri, added: Long, video: Boolean, duration: Long, current: String?, legacy: String,
    ): GalleryPhoto {
        val sent = name.startsWith("naranjita_enviada_")
        return GalleryPhoto(
            canonicalName(name) ?: name, uri, sent = sent, ts = tsFromName(name) ?: added, video = video,
            duration = duration, former = !sent && !fromPartner(name, current, legacy),
        )
    }

    private fun media(ctx: Context, video: Boolean, path: String): List<GalleryPhoto> = buildList {
        val store = Store(ctx)
        val current = store.partnerTag; val legacy = store.legacyTag
        ctx.contentResolver.query(
            collection(video),
            arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns.DURATION),
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?", arrayOf(path), null,
        )?.use { c ->
            while (c.moveToNext()) {
                add(
                    photo(
                        c.getString(1).orEmpty(), ContentUris.withAppendedId(collection(video), c.getLong(0)),
                        c.getLong(2) * 1000, video, if (video) c.getLong(3) else 0, current, legacy,
                    ),
                )
            }
        }
    }

    // ---------- Fotos de perfil ----------

    private fun avatarFile(ctx: Context, mine: Boolean) = File(ctx.filesDir, if (mine) "avatar_me.jpg" else "avatar_partner.jpg")
    fun saveAvatar(ctx: Context, mine: Boolean, jpeg: ByteArray) = avatarFile(ctx, mine).writeBytes(jpeg)
    fun avatar(ctx: Context, mine: Boolean): Bitmap? =
        avatarFile(ctx, mine).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun avatarBytes(ctx: Context, mine: Boolean = true): ByteArray? = avatarFile(ctx, mine).takeIf { it.exists() }?.readBytes()
    fun clearPartnerAvatar(ctx: Context) { avatarFile(ctx, false).delete() }

    /** Un JPEG se envía tal cual; lo demás (PNG, HEIC…) se convierte, ya girado. */
    fun readAsJpeg(ctx: Context, uri: Uri): ByteArray {
        if (ctx.contentResolver.getType(uri) == "image/jpeg") {
            return checkNotNull(ctx.contentResolver.openInputStream(uri)) { "no se pudo abrir" }.use { it.readBytes() }
        }
        return jpeg(decodeScaled(ctx, uri, 4096), 92)
    }

    /** Recorte cuadrado centrado de 256 px para la foto de perfil. */
    fun makeAvatar(ctx: Context, uri: Uri): ByteArray {
        val bmp = decodeScaled(ctx, uri, 1024)
        val side = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        return jpeg(Bitmap.createScaledBitmap(square, 256, 256, true), 85)
    }

    fun decodeScaled(ctx: Context, uri: Uri, max: Int): Bitmap =
        decode(ImageDecoder.createSource(ctx.contentResolver, uri), max)

    fun decodeScaled(bytes: ByteArray, max: Int): Bitmap = decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), max)

    private fun decode(source: ImageDecoder.Source, max: Int): Bitmap =
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > max) decoder.setTargetSize(info.size.width * max / long, info.size.height * max / long)
        }

    fun jpeg(bmp: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    /** Miniatura JPEG de máx. 720 px, ya girada según EXIF (para widget y vista previa). */
    fun makeThumb(bytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 720) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        val rot = when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val out = if (rot == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }

}
