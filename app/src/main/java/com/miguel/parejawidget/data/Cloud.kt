package com.miguel.parejawidget.data

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.messaging.FirebaseMessaging
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Chunker
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.widget.refreshWidgets
import com.miguel.parejawidget.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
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

    /** Deja en la pareja la dirección de avisos de este teléfono; solo escribe cuando cambia. */
    suspend fun registerPush(ctx: Context) {
        val s = Store(ctx)
        if (!s.paired) return
        ensureAuth()
        val token = FirebaseMessaging.getInstance().token.await()
        val entry = "${s.coupleId}|$token"
        if (s.pushRegistered == entry) return
        couple(s).collection("tokens").document(s.deviceId)
            .set(mapOf("token" to token, "ts" to System.currentTimeMillis())).await()
        s.pushRegistered = entry
    }
    fun photosQuery(ctx: Context): Query =
        couple(Store(ctx)).collection("photos").orderBy("ts", Query.Direction.DESCENDING).limit(30)

    // ---------- Fotos ----------

    internal fun chunkName(i: Int) = i.toString().padStart(4, '0')
    /** La hora que se muestra; lo enviado por una versión anterior solo trae la de subida. */
    private fun shownAt(d: DocumentSnapshot, ts: Long) = d.getLong("at")?.coerceAtMost(ts) ?: ts
    /** Los videos usan "parts" en vez de "n": así una versión anterior los ignora en lugar de estropearlos. */
    private fun partsOf(d: DocumentSnapshot): Int? = (d.getLong("n") ?: d.getLong("parts"))?.toInt()

    /** Sube los trozos que falten y devuelve cuántos son en total. [onChunk] recibe los que ya están arriba. */
    internal suspend fun sendChunks(s: Store, doc: DocumentReference, file: File, id: String, onChunk: suspend (Int) -> Unit): Int {
        val key = s.key!!
        val size = file.length()
        val n = Chunker.count(size)
        RandomAccessFile(file, "r").use { f ->
            // De uno en uno para que la barra avance fino.
            for (i in s.uploaded(id) until n) {
                val part = ByteArray(minOf(Chunker.CHUNK.toLong(), size - i.toLong() * Chunker.CHUNK).toInt())
                f.seek(i.toLong() * Chunker.CHUNK); f.readFully(part)
                val enc = Chunker.encryptPart(key, id, i, n, part)
                doc.collection("chunks").document(chunkName(i)).set(mapOf("i" to i, "data" to Blob.fromBytes(enc))).await()
                s.setUploaded(id, i + 1)
                onChunk(i + 1)
            }
        }
        return n
    }

    /**
     * Sube el original en trozos cifrados y, al final, la "ficha" que avisa al otro teléfono.
     * Si se corta, continúa desde el último trozo confirmado.
     */
    suspend fun send(ctx: Context, file: File, id: String, kind: Kind, onProgress: suspend (Int) -> Unit = {}) {
        val s = Store(ctx); ensureAuth()
        val key = s.key!!
        val size = file.length()
        val doc = couple(s).collection("photos").document(id)
        fun percent(chunks: Int) = (minOf(chunks.toLong() * Chunker.CHUNK, size) * 100 / maxOf(size, 1)).toInt()
        onProgress(percent(s.uploaded(id)))
        val n = sendChunks(s, doc, file, id) { onProgress(percent(it)) }
        val poster = if (kind == Kind.VIDEO) Videos.poster(file) else file.readBytes()
        val thumb = Crypto.encrypt(key, LocalFiles.makeThumb(poster), "thumb:$id")
        val data = mutableMapOf<String, Any>(
            "sender" to s.deviceId, "ts" to System.currentTimeMillis(), "size" to size, "thumb" to Blob.fromBytes(thumb),
        )
        if (kind == Kind.VIDEO) data["parts"] = n else data["n"] = n
        if (kind != Kind.PHOTO) data["kind"] = kind.name.lowercase()
        // "ts" es la hora de subida y ordena el buzón; "at" es solo la que se muestra.
        s.sentAt(id).takeIf { it > 0 }?.let { data["at"] = it }
        doc.set(data).await()
        Push.notifyPartner(s)
    }

    /**
     * Tras un rato en segundo plano Firestore se da por desconectado y rechaza al momento lo que se le pida, aunque ya
     * haya red. Se le obliga a conectar de nuevo antes de reintentar.
     */
    internal suspend fun <T> reconnecting(action: suspend () -> T): T {
        repeat(2) {
            try { return action() } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.UNAVAILABLE) throw e
            }
            db.disableNetwork().await(); db.enableNetwork().await()
            delay(2_000)
        }
        return action()
    }

    /** Con [force] se baja todo aunque el ajuste pida Wi‑Fi. */
    suspend fun fetchNewPhotos(ctx: Context, force: Boolean = false): Int {
        if (!Store(ctx).paired) return 0
        ensureAuth()
        // Del servidor: de la caché saldría «nada nuevo» y el aviso se perdería hasta la siguiente revisión.
        return reconnecting { processPhotos(ctx, photosQuery(ctx).get(Source.SERVER).await().documents, force) }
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
            // Una atrasada no debe tapar a la más nueva. Fotos y dibujos se guardan aparte para los widgets.
            if (kind == Kind.DRAWING) {
                if (ts >= LocalFiles.drawingTs(ctx)) {
                    LocalFiles.saveDrawingThumb(ctx, thumb, ts, shownAt(d, ts))
                    refreshWidgets(ctx)
                    onThumb()
                }
            } else if (ts >= LocalFiles.partnerTs(ctx)) {
                LocalFiles.savePartnerThumb(ctx, thumb, ts, shownAt(d, ts), kind == Kind.VIDEO)
                refreshWidgets(ctx)
                onThumb()
            }
            if (s.notifyIncoming && !s.wasNotified(d.id)) {
                s.markNotified(d.id)
                if (!MainActivity.visible) Notifier.received(ctx, kind, s.partnerDisplay)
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
        val name = receivedName(shownAt(d, ts), s.partnerTag ?: return false, video)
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

    // ---------- Perfiles (foto y «Nosotros») ----------

    /** Sube la foto y los datos propios. Sin conexión queda en cola de Firestore y se manda al volver. */
    suspend fun publishProfile(ctx: Context): Unit = withContext(Dispatchers.IO) {
        val s = Store(ctx); if (!s.paired) return@withContext
        ensureAuth()
        val key = s.key!!
        val me = s.me
        val avatar = LocalFiles.avatarBytes(ctx)
        val data = mutableMapOf<String, Any>(
            "info" to Blob.fromBytes(Crypto.encrypt(key, me.toJson().toByteArray(), "info:${s.deviceId}")),
            "ts" to System.currentTimeMillis(),
        )
        avatar?.let { data["enc"] = Blob.fromBytes(Crypto.encrypt(key, it, "profile:${s.deviceId}")) }
        couple(s).collection("profiles").document(s.deviceId).set(data).await()
        // Si mientras tanto hubo otro cambio, sigue pendiente.
        if (s.me == me && LocalFiles.avatarBytes(ctx).contentEquals(avatar)) s.profileUploaded = true
        // Aunque se salga de la pantalla: lo publicado ya está arriba y falta avisar.
        withContext(NonCancellable) { Push.notifyPartner(s) }
    }

    /** El perfil de la pareja es el más reciente que no sea el propio (al reinstalar cambia el id). */
    /** Devuelve si cambió la foto o los datos de la pareja. */
    fun savePartner(ctx: Context, docs: List<DocumentSnapshot>): Boolean {
        val s = Store(ctx); val key = s.key ?: return false
        val d = docs.filter { it.id != s.deviceId }.maxByOrNull { it.getLong("ts") ?: 0 } ?: return false
        var changed = false
        runCatching {
            d.getBlob("enc")?.let {
                val jpeg = Crypto.decrypt(key, it.toBytes(), "profile:${d.id}")
                if (!jpeg.contentEquals(LocalFiles.avatarBytes(ctx, false))) {
                    LocalFiles.saveAvatar(ctx, false, jpeg); changed = true
                }
            }
        }
        val info = runCatching {
            d.getBlob("info")?.let { Profile.fromJson(String(Crypto.decrypt(key, it.toBytes(), "info:${d.id}"))) }
        }.getOrNull() ?: return changed
        if (info != s.partner) { s.receivePartner(info); changed = true }
        // Solo toques recientes: al vincular o reinstalar no se avisa de uno viejo.
        if (info.nudge > s.seenNudge && System.currentTimeMillis() - info.nudge < 24 * 3_600_000L) {
            s.seenNudge = info.nudge
            if (s.notifyIncoming && !MainActivity.visible) Notifier.nudge(ctx, s.partnerDisplay, Nudge.of(info.nudgeKind))
        }
        return changed
    }

    suspend fun syncProfiles(ctx: Context): Unit = withContext(Dispatchers.IO) {
        val s = Store(ctx)
        if (!s.paired) return@withContext
        ensureAuth()
        savePartner(ctx, couple(s).collection("profiles").get().await().documents)
        if (!s.profileUploaded) publishProfile(ctx)
    }

    fun listenProfiles(ctx: Context, onDocs: (List<DocumentSnapshot>) -> Unit): ListenerRegistration =
        couple(Store(ctx)).collection("profiles").addSnapshotListener { snap, _ -> snap?.let { onDocs(it.documents) } }

}
