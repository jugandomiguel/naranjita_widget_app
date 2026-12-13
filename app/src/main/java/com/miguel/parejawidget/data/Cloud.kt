package com.miguel.parejawidget.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Chunker
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.widget.refreshDrawingWidget
import com.miguel.parejawidget.widget.refreshPhotoWidget
import com.miguel.parejawidget.work.Scheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.RandomAccessFile

/** Qué viaja por el buzón. Sin el campo "kind" en la ficha, es una foto. */
enum class Kind(val label: String) {
    PHOTO("foto"), VIDEO("video"), DRAWING("dibujo");

    companion object {
        fun of(value: String?) = when (value) { "video" -> VIDEO; "drawing" -> DRAWING; else -> PHOTO }
    }
}

/** Descarga en curso de algo de la pareja, para la barra de la pestaña Foto. */
data class Incoming(val kind: Kind, val done: Int, val total: Int)

/** Todo lo que viaja a Firebase va cifrado de extremo a extremo con la clave del QR. */
object Cloud {
    private val db get() = FirebaseFirestore.getInstance()
    private val photoLock = Mutex()
    val incoming = MutableStateFlow<Incoming?>(null)
    /** Lo que no se ha descargado porque su ajuste pide Wi‑Fi. */
    val waiting = MutableStateFlow<List<Kind>>(emptyList())

    suspend fun ensureAuth() {
        val a = FirebaseAuth.getInstance()
        if (a.currentUser == null) a.signInAnonymously().await()
    }

    private fun couple(s: Store) = db.collection("couples").document(s.coupleId!!)
    fun photosQuery(ctx: Context): Query =
        couple(Store(ctx)).collection("photos").orderBy("ts", Query.Direction.DESCENDING).limit(30)

    // ---------- Fotos ----------

    private fun chunkName(i: Int) = i.toString().padStart(4, '0')
    /** Los videos usan "parts" en vez de "n": así una versión anterior los ignora en lugar de estropearlos. */
    private fun partsOf(d: DocumentSnapshot): Int? = (d.getLong("n") ?: d.getLong("parts"))?.toInt()

    /**
     * Sube el original en trozos cifrados y, al final, la "ficha" que avisa al otro teléfono.
     * Si se corta, continúa desde el último trozo confirmado.
     */
    suspend fun send(ctx: Context, file: File, id: String, kind: Kind, onProgress: suspend (Int) -> Unit = {}) {
        val s = Store(ctx); ensureAuth()
        val key = s.key!!
        val size = file.length()
        val n = Chunker.count(size)
        val doc = couple(s).collection("photos").document(id)
        RandomAccessFile(file, "r").use { f ->
            fun percent(chunks: Int) = (minOf(chunks.toLong() * Chunker.CHUNK, size) * 100 / maxOf(size, 1)).toInt()
            onProgress(percent(s.uploaded(id)))
            // De uno en uno para que la barra avance fino.
            for (i in s.uploaded(id) until n) {
                val part = ByteArray(minOf(Chunker.CHUNK.toLong(), size - i.toLong() * Chunker.CHUNK).toInt())
                f.seek(i.toLong() * Chunker.CHUNK); f.readFully(part)
                val enc = Chunker.encryptPart(key, id, i, n, part)
                doc.collection("chunks").document(chunkName(i)).set(mapOf("i" to i, "data" to Blob.fromBytes(enc))).await()
                s.setUploaded(id, i + 1)
                onProgress(percent(i + 1))
            }
        }
        val poster = if (kind == Kind.VIDEO) Videos.poster(file) else file.readBytes()
        val thumb = Crypto.encrypt(key, LocalFiles.makeThumb(poster), "thumb:$id")
        val data = mutableMapOf<String, Any>(
            "sender" to s.deviceId, "ts" to System.currentTimeMillis(), "size" to size, "thumb" to Blob.fromBytes(thumb),
        )
        if (kind == Kind.VIDEO) data["parts"] = n else data["n"] = n
        if (kind != Kind.PHOTO) data["kind"] = kind.name.lowercase()
        doc.set(data).await()
    }

    /** Con [force] se baja todo aunque el ajuste pida Wi‑Fi. */
    suspend fun fetchNewPhotos(ctx: Context, force: Boolean = false): Int {
        if (!Store(ctx).paired) return 0
        ensureAuth()
        return processPhotos(ctx, photosQuery(ctx).get().await().documents, force)
    }

    /**
     * Miniaturas primero (el widget cambia ya), luego los originales a la galería. Lo descargado se borra
     * de Firestore: es un buzón, así lo anterior pendiente entra en la siguiente consulta.
     */
    suspend fun processPhotos(
        ctx: Context, docs: List<DocumentSnapshot>, force: Boolean = false, onThumb: () -> Unit = {},
    ): Int {
        val s = Store(ctx); val key = s.key ?: return 0
        val fresh = docs.filter {
            it.getString("sender") != s.deviceId && !s.isProcessed(it.id) && it.getLong("ts") != null && partsOf(it) != null
        }.sortedBy { it.getLong("ts") }
        for (d in fresh) runCatching {
            val ts = d.getLong("ts")!!
            val thumb = Crypto.decrypt(key, d.getBlob("thumb")!!.toBytes(), "thumb:${d.id}")
            val kind = Kind.of(d.getString("kind"))
            // Una atrasada no debe tapar a la más nueva. Los dibujos tienen su propio widget.
            if (kind == Kind.DRAWING) {
                if (ts >= LocalFiles.drawingTs(ctx)) {
                    LocalFiles.saveDrawingThumb(ctx, thumb, ts)
                    refreshDrawingWidget(ctx)
                }
            } else if (ts >= LocalFiles.partnerTs(ctx)) {
                LocalFiles.savePartnerThumb(ctx, thumb, ts, kind == Kind.VIDEO)
                refreshPhotoWidget(ctx)
                onThumb()
            }
            if (s.notifyIncoming && !s.wasNotified(d.id)) {
                s.markNotified(d.id)
                if (!MainActivity.visible) Notifier.received(ctx, kind, s.partnerName)
            }
        }
        return photoLock.withLock {
            val held = mutableListOf<Kind>()
            val count = fresh.count { d ->
                if (s.isProcessed(d.id)) return@count false
                val kind = Kind.of(d.getString("kind"))
                // Se consulta antes de cada trozo: el Wi‑Fi puede caerse a media descarga.
                val allowed = { force || !s.wifiOnly(kind == Kind.VIDEO, upload = false) || !isMetered(ctx) }
                val done = try { allowed() && download(ctx, s, key, d, allowed) } finally { incoming.value = null }
                if (!done && !allowed()) held += kind
                done
            }
            waiting.value = held
            if (held.isNotEmpty()) Scheduler.syncOnWifi(ctx)
            count
        }
    }

    /** Baja los trozos que falten (se conservan en caché si se corta), arma el archivo y lo guarda. */
    private suspend fun download(
        ctx: Context, s: Store, key: ByteArray, d: DocumentSnapshot, allowed: () -> Boolean,
    ): Boolean {
        val n = partsOf(d)!!; val ts = d.getLong("ts")!!
        val kind = Kind.of(d.getString("kind"))
        val video = kind == Kind.VIDEO
        val refs = (0 until n).map { d.reference.collection("chunks").document(chunkName(it)) }
        val dir = File(ctx.cacheDir, "incoming/${d.id}")
        fun report() { incoming.value = Incoming(kind, (0 until n).count { File(dir, "$it").exists() }, n) }
        report()
        refs.forEachIndexed { i, ref ->
            val part = File(dir, "$i")
            if (part.exists()) return@forEachIndexed
            if (!allowed()) return false
            val bytes = ref.get(Source.SERVER).await().getBlob("data")?.toBytes() ?: return false // incompleta
            dir.mkdirs() // solo si de verdad hay algo que guardar
            File(dir, "$i.tmp").apply { writeBytes(bytes) }.renameTo(part)
            report()
        }
        val full = File(dir, "full")
        val intact = runCatching {
            full.outputStream().use { out ->
                for (i in 0 until n) out.write(Chunker.decryptPart(key, d.id, i, n, File(dir, "$i").readBytes()))
            }
        }.onFailure { if (it is java.io.IOException) return false }.isSuccess
        if (!intact) { s.markProcessed(d.id); dir.deleteRecursively(); return false } // alterada: no se reintenta en bucle
        // Si falla el guardado (p. ej. sin espacio) queda en Firestore y se reintenta luego.
        val name = "naranjita_recibida_$ts" + if (video) ".mp4" else ".jpg"
        val saved = runCatching {
            if (kind == Kind.DRAWING) LocalFiles.saveDrawing(ctx, full, name) else LocalFiles.saveToGallery(ctx, full, name, video)
        }
        if (saved.isFailure) return false
        s.markProcessed(d.id)
        db.batch().also { b ->
            refs.forEach { b.delete(it) }
            b.delete(d.reference)
        }.commit().await()
        dir.deleteRecursively()
        return true
    }

    /** Escucha en vivo mientras la app está abierta (solo cobra lecturas de fichas nuevas). */
    fun listenPhotos(ctx: Context, onDocs: (List<DocumentSnapshot>) -> Unit): ListenerRegistration =
        photosQuery(ctx).addSnapshotListener { snap, _ -> snap?.let { onDocs(it.documents) } }

    // ---------- Fotos de perfil ----------

    suspend fun saveProfile(ctx: Context, jpeg: ByteArray) {
        val s = Store(ctx); ensureAuth()
        val enc = Crypto.encrypt(s.key!!, jpeg, "profile:${s.deviceId}")
        couple(s).collection("profiles").document(s.deviceId)
            .set(mapOf("enc" to Blob.fromBytes(enc), "ts" to System.currentTimeMillis())).await()
    }

    /** El perfil de la pareja es el más reciente que no sea el propio (al reinstalar cambia el id). */
    private fun savePartnerAvatar(ctx: Context, docs: List<DocumentSnapshot>) {
        val s = Store(ctx); val key = s.key ?: return
        val d = docs.filter { it.id != s.deviceId }.maxByOrNull { it.getLong("ts") ?: 0 } ?: return
        runCatching {
            LocalFiles.saveAvatar(ctx, false, Crypto.decrypt(key, d.getBlob("enc")!!.toBytes(), "profile:${d.id}"))
        }
    }

    suspend fun syncProfiles(ctx: Context) {
        if (!Store(ctx).paired) return
        ensureAuth()
        savePartnerAvatar(ctx, couple(Store(ctx)).collection("profiles").get().await().documents)
    }

    fun listenProfiles(ctx: Context, onChange: () -> Unit): ListenerRegistration =
        couple(Store(ctx)).collection("profiles").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            savePartnerAvatar(ctx, snap.documents)
            onChange()
        }

}
