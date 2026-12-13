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
import androidx.compose.ui.graphics.Color
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

data class Note(val id: String, val text: String, val color: Int, val ts: Long)

val NOTE_COLORS = listOf(Color(0xFFFFF59D), Color(0xFFF8BBD0), Color(0xFFB3E5FC), Color(0xFFC8E6C9), Color(0xFFFFE0B2))

fun ago(ts: Long): String {
    val m = (System.currentTimeMillis() - ts) / 60000
    return when { m < 1 -> "ahora"; m < 60 -> "hace $m min"; m < 1440 -> "hace ${m / 60} h"; else -> "hace ${m / 1440} d" }
}

data class GalleryPhoto(val uri: Uri, val sent: Boolean, val ts: Long)

object LocalFiles {
    private fun dir(ctx: Context) = File(ctx.filesDir, "partner").apply { mkdirs() }

    fun savePartnerThumb(ctx: Context, jpeg: ByteArray, ts: Long) {
        File(dir(ctx), "latest.jpg").writeBytes(jpeg)
        File(dir(ctx), "latest.ts").writeText(ts.toString())
    }
    fun partnerThumb(ctx: Context): Bitmap? =
        File(dir(ctx), "latest.jpg").takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun partnerTs(ctx: Context): Long = File(dir(ctx), "latest.ts").takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0

    /** Fotos hechas que aún no terminan de subirse. */
    fun outbox(ctx: Context) = File(ctx.filesDir, "outbox").apply { mkdirs() }

    private fun sentFile(ctx: Context) = File(ctx.filesDir, "sent.jpg")
    fun saveSentThumb(ctx: Context, photo: ByteArray) = sentFile(ctx).writeBytes(makeThumb(photo))
    fun sentThumb(ctx: Context): Bitmap? =
        sentFile(ctx).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    /** Guarda el original en Imágenes/Naranjita (sin permisos: Android 10+). */
    fun saveToGallery(ctx: Context, bytes: ByteArray, name: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Naranjita")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("no se pudo crear la imagen")
        checkNotNull(ctx.contentResolver.openOutputStream(uri)) { "no se pudo escribir la imagen" }.use { it.write(bytes) }
    }

    /** Fotos de Imágenes/Naranjita, de la más nueva a la más vieja. Sin permisos solo se ven las creadas por la app. */
    fun gallery(ctx: Context): List<GalleryPhoto> = buildList {
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_ADDED),
            "${MediaStore.Images.Media.RELATIVE_PATH} = ?", arrayOf("Pictures/Naranjita/"), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(1).orEmpty()
                add(
                    GalleryPhoto(
                        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)),
                        sent = name.startsWith("naranjita_enviada_"),
                        ts = tsFromName(name) ?: (c.getLong(2) * 1000),
                    ),
                )
            }
        }
    }.sortedByDescending { it.ts }

    // ---------- Fotos de perfil ----------

    private fun avatarFile(ctx: Context, mine: Boolean) = File(ctx.filesDir, if (mine) "avatar_me.jpg" else "avatar_partner.jpg")
    fun saveAvatar(ctx: Context, mine: Boolean, jpeg: ByteArray) = avatarFile(ctx, mine).writeBytes(jpeg)
    fun avatar(ctx: Context, mine: Boolean): Bitmap? =
        avatarFile(ctx, mine).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
    fun avatarBytes(ctx: Context): ByteArray? = avatarFile(ctx, true).takeIf { it.exists() }?.readBytes()
    fun clearAvatars(ctx: Context) { avatarFile(ctx, true).delete(); avatarFile(ctx, false).delete() }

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

    private fun decodeScaled(ctx: Context, uri: Uri, max: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val long = maxOf(info.size.width, info.size.height)
            if (long > max) decoder.setTargetSize(info.size.width * max / long, info.size.height * max / long)
        }

    private fun jpeg(bmp: Bitmap, quality: Int): ByteArray =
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

    fun writeNotes(ctx: Context, notes: List<Note>) {
        val arr = JSONArray()
        notes.forEach { arr.put(JSONObject().put("id", it.id).put("t", it.text).put("c", it.color).put("ts", it.ts)) }
        File(ctx.filesDir, "notes.json").writeText(arr.toString())
    }
    fun readNotes(ctx: Context): List<Note> = runCatching {
        val arr = JSONArray(File(ctx.filesDir, "notes.json").readText())
        (0 until arr.length()).map { arr.getJSONObject(it).let { o -> Note(o.getString("id"), o.getString("t"), o.getInt("c"), o.getLong("ts")) } }
    }.getOrDefault(emptyList())
}
