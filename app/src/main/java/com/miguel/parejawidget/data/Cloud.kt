package com.miguel.parejawidget.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Chunker
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.widget.refreshNotesWidget
import com.miguel.parejawidget.widget.refreshPhotoWidget
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile

/** Descarga en curso de algo de la pareja, para la barra de la pestaña Foto. */
data class Incoming(val video: Boolean, val done: Int, val total: Int)

/** Todo lo que viaja a Firebase va cifrado de extremo a extremo con la clave del QR. */
object Cloud {
    private val db get() = FirebaseFirestore.getInstance()
    private val photoLock = Mutex()
    val incoming = MutableStateFlow<Incoming?>(null)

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
    suspend fun send(ctx: Context, file: File, id: String, video: Boolean, onProgress: suspend (Int) -> Unit = {}) {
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
        val poster = if (video) Videos.poster(file) else file.readBytes()
        val thumb = Crypto.encrypt(key, LocalFiles.makeThumb(poster), "thumb:$id")
        val data = mutableMapOf<String, Any>(
            "sender" to s.deviceId, "ts" to System.currentTimeMillis(), "size" to size, "thumb" to Blob.fromBytes(thumb),
        )
        if (video) { data["kind"] = "video"; data["parts"] = n } else data["n"] = n
        doc.set(data).await()
    }

    suspend fun fetchNewPhotos(ctx: Context): Int {
        if (!Store(ctx).paired) return 0
        ensureAuth()
        return processPhotos(ctx, photosQuery(ctx).get().await().documents)
    }

    /**
     * Miniaturas primero (el widget cambia ya), luego los originales a la galería. Lo descargado se borra
     * de Firestore: es un buzón, así lo anterior pendiente entra en la siguiente consulta.
     */
    suspend fun processPhotos(ctx: Context, docs: List<DocumentSnapshot>, onThumb: () -> Unit = {}): Int {
        val s = Store(ctx); val key = s.key ?: return 0
        val fresh = docs.filter {
            it.getString("sender") != s.deviceId && !s.isProcessed(it.id) && it.getLong("ts") != null && partsOf(it) != null
        }.sortedBy { it.getLong("ts") }
        for (d in fresh) runCatching {
            val ts = d.getLong("ts")!!
            val thumb = Crypto.decrypt(key, d.getBlob("thumb")!!.toBytes(), "thumb:${d.id}")
            if (ts >= LocalFiles.partnerTs(ctx)) { // una atrasada no debe tapar a la más nueva
                LocalFiles.savePartnerThumb(ctx, thumb, ts, d.getString("kind") == "video")
                refreshPhotoWidget(ctx)
                onThumb()
            }
        }
        return photoLock.withLock {
            fresh.count {
                !s.isProcessed(it.id) && try { download(ctx, s, key, it) } finally { incoming.value = null }
            }
        }
    }

    /** Baja los trozos que falten (se conservan en caché si se corta), arma el archivo y lo guarda. */
    private suspend fun download(ctx: Context, s: Store, key: ByteArray, d: DocumentSnapshot): Boolean {
        val n = partsOf(d)!!; val ts = d.getLong("ts")!!
        val video = d.getString("kind") == "video"
        val refs = (0 until n).map { d.reference.collection("chunks").document(chunkName(it)) }
        val dir = File(ctx.cacheDir, "incoming/${d.id}")
        fun report() { incoming.value = Incoming(video, (0 until n).count { File(dir, "$it").exists() }, n) }
        report()
        refs.forEachIndexed { i, ref ->
            val part = File(dir, "$i")
            if (part.exists()) return@forEachIndexed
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
        if (runCatching { LocalFiles.saveToGallery(ctx, full, name, video) }.isFailure) return false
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

    // ---------- Notas ----------

    private fun decodeNotes(ctx: Context, docs: List<DocumentSnapshot>): List<Note> {
        val key = Store(ctx).key ?: return emptyList()
        return docs.mapNotNull { d ->
            runCatching {
                val o = JSONObject(String(Crypto.decrypt(key, d.getBlob("enc")!!.toBytes(), "note:${d.id}")))
                Note(d.id, o.getString("t"), o.getInt("c"), d.getLong("ts") ?: 0)
            }.getOrNull()
        }.sortedByDescending { it.ts }
    }

    suspend fun syncNotes(ctx: Context) {
        if (!Store(ctx).paired) return
        ensureAuth()
        val docs = couple(Store(ctx)).collection("notes").get().await().documents
        LocalFiles.writeNotes(ctx, decodeNotes(ctx, docs))
        refreshNotesWidget(ctx)
    }

    fun notesFlow(ctx: Context): Flow<List<Note>> = callbackFlow {
        ensureAuth()
        val reg = couple(Store(ctx)).collection("notes").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = decodeNotes(ctx, snap.documents)
            LocalFiles.writeNotes(ctx, list)
            trySend(list)
            launch { refreshNotesWidget(ctx) }
        }
        awaitClose { reg.remove() }
    }

    suspend fun saveNote(ctx: Context, n: Note) {
        val s = Store(ctx); ensureAuth()
        val json = JSONObject().put("t", n.text).put("c", n.color).toString().toByteArray()
        couple(s).collection("notes").document(n.id)
            .set(mapOf("enc" to Blob.fromBytes(Crypto.encrypt(s.key!!, json, "note:${n.id}")), "ts" to System.currentTimeMillis())).await()
    }

    suspend fun deleteNote(ctx: Context, id: String) {
        ensureAuth(); couple(Store(ctx)).collection("notes").document(id).delete().await()
    }
}
