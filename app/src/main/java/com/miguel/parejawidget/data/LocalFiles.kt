package com.miguel.parejawidget.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
        val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
    }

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
