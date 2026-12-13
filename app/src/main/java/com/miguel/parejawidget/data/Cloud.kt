package com.miguel.parejawidget.data

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Chunker
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.widget.NotesWidget
import com.miguel.parejawidget.widget.PhotoWidget
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.io.File

/** Todo lo que viaja a Firebase va cifrado de extremo a extremo con la clave del QR. */
object Cloud {
    private val db get() = FirebaseFirestore.getInstance()
    private val photoLock = Mutex()

    suspend fun ensureAuth() {
        val a = FirebaseAuth.getInstance()
        if (a.currentUser == null) a.signInAnonymously().await()
    }

    private fun couple(s: Store) = db.collection("couples").document(s.coupleId!!)
    fun photosQuery(ctx: Context): Query =
        couple(Store(ctx)).collection("photos").orderBy("ts", Query.Direction.DESCENDING).limit(30)

    // ---------- Fotos ----------

    /** Sube la foto original en trozos cifrados y, al final, la "ficha" que avisa al otro teléfono. */
    suspend fun sendPhoto(ctx: Context, file: File, photoId: String) {
        val s = Store(ctx); ensureAuth()
        val key = s.key!!
        val bytes = file.readBytes()
        val parts = Chunker.encrypt(key, photoId, bytes)
        val photo = couple(s).collection("photos").document(photoId)
        parts.withIndex().chunked(2).forEach { group ->
            val batch = db.batch()
            group.forEach { (i, p) ->
                batch.set(photo.collection("chunks").document(i.toString().padStart(4, '0')), mapOf("i" to i, "data" to Blob.fromBytes(p)))
            }
            batch.commit().await()
        }
        val thumb = Crypto.encrypt(key, LocalFiles.makeThumb(bytes), "thumb:$photoId")
        photo.set(
            mapOf("sender" to s.deviceId, "ts" to System.currentTimeMillis(), "n" to parts.size,
                "size" to bytes.size, "thumb" to Blob.fromBytes(thumb)),
        ).await()
    }

    suspend fun fetchNewPhotos(ctx: Context): Int {
        if (!Store(ctx).paired) return 0
        ensureAuth()
        return processPhotos(ctx, photosQuery(ctx).get().await().documents)
    }

    /**
     * Miniatura primero (actualiza el widget ya), luego el original a la galería. Lo descargado se borra
     * de Firestore: es un buzón, así las fotos anteriores pendientes entran en la siguiente consulta.
     */
    suspend fun processPhotos(ctx: Context, docs: List<DocumentSnapshot>): Int = photoLock.withLock {
        val s = Store(ctx); val key = s.key ?: return 0
        var got = 0
        for (d in docs.sortedBy { it.getLong("ts") ?: 0 }) {
            if (d.getString("sender") == s.deviceId || s.isProcessed(d.id)) continue
            val ts = d.getLong("ts") ?: continue
            val n = d.getLong("n")?.toInt() ?: continue
            runCatching {
                val thumb = Crypto.decrypt(key, d.getBlob("thumb")!!.toBytes(), "thumb:${d.id}")
                if (ts >= LocalFiles.partnerTs(ctx)) { // una atrasada no debe tapar a la más nueva
                    LocalFiles.savePartnerThumb(ctx, thumb, ts)
                    PhotoWidget().updateAll(ctx)
                }
            }
            val chunks = d.reference.collection("chunks").orderBy("i").get().await()
            if (chunks.size() != n) continue // todavía subiendo o incompleta
            val full = runCatching {
                Chunker.decrypt(key, d.id, chunks.documents.map { it.getBlob("data")!!.toBytes() })
            }.getOrNull()
            if (full == null) { s.markProcessed(d.id); continue } // alterada: no se reintenta en bucle
            // Si falla el guardado (p. ej. sin espacio) queda en Firestore y se reintenta luego.
            if (runCatching { LocalFiles.saveToGallery(ctx, full, "naranjita_recibida_$ts.jpg") }.isFailure) continue
            s.markProcessed(d.id)
            db.batch().also { b ->
                chunks.documents.forEach { b.delete(it.reference) }
                b.delete(d.reference)
            }.commit().await()
            got++
        }
        got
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
        NotesWidget().updateAll(ctx)
    }

    fun notesFlow(ctx: Context): Flow<List<Note>> = callbackFlow {
        ensureAuth()
        val reg = couple(Store(ctx)).collection("notes").addSnapshotListener { snap, _ ->
            if (snap == null) return@addSnapshotListener
            val list = decodeNotes(ctx, snap.documents)
            LocalFiles.writeNotes(ctx, list)
            trySend(list)
            launch { NotesWidget().updateAll(ctx) }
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
