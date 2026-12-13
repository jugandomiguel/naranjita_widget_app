package com.miguel.parejawidget.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

object Videos {
    const val MAX_SECONDS = 30
    private const val SHORT_SIDE = 720
    private const val BITRATE = 2_500_000 // unos 10 MB por 30 s

    private fun <T> read(file: File, block: (MediaMetadataRetriever) -> T): T {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(file.path); block(r) } finally { r.release() }
    }

    private fun MediaMetadataRetriever.int(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0

    fun durationMs(file: File): Int = read(file) { it.int(MediaMetadataRetriever.METADATA_KEY_DURATION) }

    /** Primer fotograma, ya girado, como JPEG. */
    fun poster(file: File): ByteArray = read(file) { r ->
        val frame = checkNotNull(r.getFrameAtTime(0)) { "no se pudo leer el video" }
        ByteArrayOutputStream().also { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    /** Alto de salida para que el lado corto quede en 720 (null si ya es igual o menor). */
    private fun targetHeight(file: File): Int? = read(file) { r ->
        var w = r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
        var h = r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
        if (r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0) w = h.also { h = w }
        if (w <= 0 || minOf(w, h) <= SHORT_SIDE) null
        else if (h <= w) SHORT_SIDE else (h.toLong() * SHORT_SIDE / w).toInt() / 2 * 2
    }

    /** MP4 H.264 a 720p con los primeros [MAX_SECONDS] segundos. */
    @OptIn(UnstableApi::class)
    suspend fun compress(ctx: Context, src: File, out: File, onProgress: suspend (Int) -> Unit = {}) {
        val height = targetHeight(src)
        val media = MediaItem.Builder().setUri(Uri.fromFile(src)).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder().setEndPositionMs(MAX_SECONDS * 1000L).build(),
        ).build()
        val item = EditedMediaItem.Builder(media)
            .setEffects(Effects(emptyList(), listOfNotNull(height?.let { Presentation.createForHeight(it) })))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence.Builder(item).build())
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        // Transformer exige un hilo con Looper.
        withContext(Dispatchers.Main) {
            val done = CompletableDeferred<Unit>()
            val transformer = Transformer.Builder(ctx)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(ctx)
                        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(BITRATE).build())
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { done.complete(Unit) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        done.completeExceptionally(exportException)
                    }
                })
                .build()
            transformer.start(composition, out.path)
            try {
                val progress = ProgressHolder()
                while (!done.isCompleted) {
                    if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(progress.progress)
                    withTimeoutOrNull(500) { done.join() }
                }
                done.await()
            } catch (e: CancellationException) {
                transformer.cancel()
                throw e
            }
        }
    }
}
