package com.miguel.parejawidget.data

import android.content.Context
import android.net.Uri
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.miguel.parejawidget.MainActivity
import com.miguel.parejawidget.Notifier
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.crypto.Chunker
import com.miguel.parejawidget.crypto.Crypto
import com.miguel.parejawidget.work.Scheduler
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/** El mismo archivo visto desde el otro teléfono: lo que allí se envió aquí se recibió. `null` si no es de Naranjita. */
fun mirrorName(name: String, tag: String): String? {
    val own = canonicalName(name) ?: return null
    val ts = tsFromName(own) ?: return null
    return when {
        own.startsWith("naranjita_enviada_") -> receivedName(ts, tag, own.endsWith(".mp4"))
        own.startsWith("naranjita_recibida_") -> "naranjita_enviada_$ts." + own.substringAfterLast('.')
        else -> own // La 0.1 no distinguía.
    }
}

/** Para comparar nombres sin la marca de la pareja, que antes de la 0.13.1 no se ponía. */
fun nameKey(name: String) = name.replace(Regex("""_[0-9a-f]{8}(?=\.)"""), "")

/** Algo de este teléfono que se le puede mandar a la pareja. [name] ya es el nombre que tendrá allí. */
data class RestoreItem(val id: String, val source: String, val name: String, val kind: Kind, val size: Long, val hash: String)

/** Lo que le falta a quien pide, sin repetidos: fotos y dibujos primero, y de lo más nuevo a lo más viejo. */
fun missingItems(items: List<RestoreItem>, have: Set<String>): List<RestoreItem> =
    items.filter { nameKey(it.name) !in have && it.hash !in have }.distinctBy { it.hash }
        .sortedWith(compareBy<RestoreItem> { it.kind == Kind.VIDEO }.thenByDescending { tsFromName(it.name) ?: 0 })

/** Un pedido de recuperación, propio o de la pareja. */
data class RestoreRequest(val requester: String, val at: Long, val state: String, val total: Int, val sent: Int) {
    companion object {
        const val ASKED = "asked"
        const val ACCEPTED = "accepted"
        const val DENIED = "denied"
        const val DONE = "done"
    }
}

/**
 * Recupera del teléfono de la pareja lo que se borró en este. Usa el buzón de las fotos, pero sus fichas no llevan
 * `ts`: la consulta de siempre ordena por ese campo y no las ve, así que nadie las toma por algo recién enviado.
 */
object PartnerRestore {
    /** Lo que puede estar esperando en Firestore a la vez, y lo que se sube por día: la cuota gratuita es de los dos. */
    private const val MAX_WAITING = 40L * 1024 * 1024
    private const val MAX_CHUNKS_PER_DAY = 1500
    private const val NOTIFY_EVERY = 10

    private val db get() = FirebaseFirestore.getInstance()
    private val lock = Mutex()
    val requests = MutableStateFlow<List<RestoreRequest>>(emptyList())
    /** Cambia cada vez que se guarda algo recuperado. */
    val saved = MutableStateFlow(0)

    private fun photos(s: Store) = db.collection("couples").document(s.coupleId!!).collection("photos")
    private fun requestDoc(s: Store, requester: String) = photos(s).document("restore-$requester")
    private fun requestsQuery(s: Store) = photos(s).whereGreaterThan("restoreReq", "")
    private fun filesFor(s: Store, requester: String) = photos(s).whereEqualTo("restoreFor", requester)

    private fun parse(d: DocumentSnapshot): RestoreRequest? = RestoreRequest(
        d.getString("restoreReq") ?: return null, d.getLong("at") ?: return null, d.getString("state") ?: return null,
        d.getLong("total")?.toInt() ?: 0, d.getLong("sent")?.toInt() ?: 0,
    )

    fun listen(ctx: Context): ListenerRegistration =
        requestsQuery(Store(ctx)).addSnapshotListener { snap, _ -> snap?.let { requests.value = it.documents.mapNotNull(::parse) } }

    // ---------- Quien pide ----------

    /** Con transacciones, que fallan sin conexión en vez de quedarse en cola. */
    suspend fun ask(ctx: Context) = lock.withLock {
        val s = Store(ctx); Cloud.ensureAuth()
        val at = System.currentTimeMillis()
        val have = JSONArray()
        library(ctx).forEach { (p, _, hash) -> have.put(nameKey(p.name)); have.put(hash) }
        val data = mapOf(
            "restoreReq" to s.deviceId, "at" to at, "state" to RestoreRequest.ASKED,
            "have" to Blob.fromBytes(Crypto.encrypt(s.key!!, have.toString().toByteArray(), haveAad(s.deviceId, at))),
        )
        db.runTransaction { it.set(requestDoc(s, s.deviceId), data); null }.await()
        s.startRestore(at) // Con el candado puesto, nadie toma el pedido por uno cancelado.
        Push.notifyPartner(s)
    }

    /** Deja de esperar; lo ya recuperado se queda. Sin conexión, Firestore se limpia en la siguiente sincronización. */
    suspend fun cancelAsk(ctx: Context) {
        Store(ctx).endRestore("") // Fuera del candado: lo que se esté recogiendo para tras el archivo en curso.
        saved.value++
        runCatching { lock.withLock { cleanCancelled(ctx) } }
    }

    /** Borra el pedido propio que ya no se espera y lo que hubiera llegado para él. */
    private suspend fun cleanCancelled(ctx: Context) {
        val s = Store(ctx)
        if (s.restoreAt != 0L) return
        Cloud.ensureAuth()
        if (!requestDoc(s, s.deviceId).get(Source.SERVER).await().exists()) return
        // El pedido al final: mientras siga ahí, se sabe que falta limpiar.
        filesFor(s, s.deviceId).get(Source.SERVER).await().documents.forEach { deleteFile(it) }
        db.runTransaction { it.delete(requestDoc(s, s.deviceId)); null }.await()
        File(ctx.cacheDir, "restore-in").deleteRecursively()
        Push.notifyPartner(s)
    }

    /** Recoge lo que ya mandó la pareja. Solo con Wi‑Fi. */
    private suspend fun collect(ctx: Context) = lock.withLock {
        val s = Store(ctx)
        val at = s.restoreAt
        if (at == 0L) return@withLock cleanCancelled(ctx)
        // El estado se lee antes que los archivos: si ya terminó, están todos.
        val request = requestDoc(s, s.deviceId).get(Source.SERVER).await().let(::parse)
        if (request == null || request.at != at) { s.endRestore(""); return@withLock }
        if (request.state == RestoreRequest.DENIED) return@withLock finish(ctx, s, "Tu pareja no aceptó mandarlas.")
        if (request.state == RestoreRequest.ASKED) return@withLock
        val files = filesFor(s, s.deviceId).get(Source.SERVER).await().documents.sortedBy { it.getLong("order") }
        if (files.isNotEmpty() && isMetered(ctx)) { Scheduler.syncOnWifi(ctx); return@withLock }
        val names = LocalFiles.all(ctx).mapTo(mutableSetOf()) { it.name }
        for (d in files) {
            if (s.restoreAt != at) return@withLock cleanCancelled(ctx)
            if (d.getLong("req") != at) { deleteFile(d); continue }
            val ok = receive(ctx, s, d, names)
            deleteFile(d)
            s.countRestored(ok)
            saved.value++
        }
        if (s.restoreAt != at) return@withLock cleanCancelled(ctx)
        if (request.state == RestoreRequest.DONE) {
            val n = s.restoreGot; val failed = s.restoreFailed
            finish(ctx, s, when {
                n == 0 && failed == 0 -> "Tu pareja no tiene nada que te falte."
                n == 1 -> "1 archivo recuperado."
                else -> "$n archivos recuperados."
            } + if (failed > 0) " $failed no se pudieron leer." else "")
        } else if (files.isNotEmpty()) Push.notifyPartner(s) // Hay sitio: que mande la tanda siguiente.
    }

    private suspend fun finish(ctx: Context, s: Store, result: String) {
        db.runTransaction { it.delete(requestDoc(s, s.deviceId)); null }.await()
        s.endRestore(result)
        saved.value++
        if (!MainActivity.visible) Notifier.restore(ctx, "Recuperar fotos", result)
    }

    /** Devuelve false si venía alterado o no se puede leer; los fallos de red o de espacio se lanzan y se reintenta. */
    private suspend fun receive(ctx: Context, s: Store, d: DocumentSnapshot, names: MutableSet<String>): Boolean {
        val key = s.key!!
        val n = d.getLong("parts")?.toInt() ?: return false
        val meta = runCatching { JSONObject(String(Crypto.decrypt(key, d.getBlob("meta")!!.toBytes(), "restore:${d.id}"))) }.getOrNull() ?: return false
        val name = meta.optString("name").takeIf { canonicalName(it) == it } ?: return false
        val kind = Kind.of(meta.optString("kind"))
        if ((kind == Kind.VIDEO) != name.endsWith(".mp4")) return false
        if (name in names) return true
        val dir = File(ctx.cacheDir, "restore-in/${d.id}").apply { mkdirs() }
        for (i in 0 until n) {
            val part = File(dir, "$i")
            if (part.exists()) continue
            val bytes = d.reference.collection("chunks").document(Cloud.chunkName(i)).get(Source.SERVER).await()
                .getBlob("data")?.toBytes() ?: return false.also { dir.deleteRecursively() }
            val plain = runCatching { Chunker.decryptPart(key, d.id, i, n, bytes) }.getOrNull()
                ?: return false.also { dir.deleteRecursively() }
            File(dir, "$i.tmp").apply { writeBytes(plain) }.renameTo(part)
        }
        val full = File(dir, "full")
        full.outputStream().use { out -> for (i in 0 until n) File(dir, "$i").inputStream().use { it.copyTo(out) } }
        when (kind) {
            Kind.VIDEO -> LocalFiles.saveToGallery(ctx, full, name, true)
            // Solo en la copia interna: así no aparece también suelta en la galería del teléfono.
            else -> Vault.add(ctx, name, kind == Kind.DRAWING) { full.inputStream() }
        }
        names += name
        dir.deleteRecursively()
        return true
    }

    // ---------- Quien manda ----------

    /** Lo que le falta a quien pide, para enseñarlo antes de aceptar. */
    suspend fun review(ctx: Context, r: RestoreRequest): List<RestoreItem> {
        val s = Store(ctx); Cloud.ensureAuth()
        val d = requestDoc(s, r.requester).get(Source.SERVER).await()
        check(d.getLong("at") == r.at) { "el pedido cambió" }
        val list = JSONArray(String(Crypto.decrypt(s.key!!, d.getBlob("have")!!.toBytes(), haveAad(r.requester, r.at))))
        val have = (0 until list.length()).mapTo(mutableSetOf()) { list.getString(it) }
        val tag = s.partnerTag!!
        return missingItems(library(ctx).mapNotNull { (p, size, hash) ->
            // Lo de una pareja anterior no es de quien pide.
            if (p.former) return@mapNotNull null
            RestoreItem(UUID.randomUUID().toString(), sourceKey(p), mirrorName(p.name, tag) ?: return@mapNotNull null, kindOf(p), size, hash)
        }, have)
    }

    /** Acepta y empieza a mandar. El permiso queda en este teléfono: lo que diga Firestore no basta. */
    suspend fun accept(ctx: Context, r: RestoreRequest, items: List<RestoreItem>) {
        val s = Store(ctx)
        if (items.isEmpty()) return answer(s, r, RestoreRequest.DONE, 0)
        stopSending(ctx, s)
        planFile(ctx).writeText(JSONObject().put("requester", r.requester).put("at", r.at).put("next", 0).put("items", JSONArray().apply {
            items.forEach {
                put(JSONObject().put("id", it.id).put("source", it.source).put("name", it.name).put("kind", it.kind.name.lowercase()).put("size", it.size))
            }
        }).toString())
        try {
            answer(s, r, RestoreRequest.ACCEPTED, items.size)
        } catch (e: Exception) {
            planFile(ctx).delete(); throw e
        }
        Scheduler.restoreSend(ctx)
    }

    suspend fun deny(ctx: Context, r: RestoreRequest) = answer(Store(ctx), r, RestoreRequest.DENIED, 0)

    /** Deja de mandar: a la pareja le queda lo que ya salió. */
    suspend fun stop(ctx: Context, r: RestoreRequest) {
        val s = Store(ctx); Cloud.ensureAuth()
        Scheduler.cancelRestoreSend(ctx)
        db.runTransaction { it.update(requestDoc(s, r.requester), "state", RestoreRequest.DONE); null }.await()
        stopSending(ctx, s)
        Push.notifyPartner(s)
    }

    private suspend fun answer(s: Store, r: RestoreRequest, state: String, total: Int) {
        Cloud.ensureAuth()
        val doc = requestDoc(s, r.requester)
        db.runTransaction {
            check(it.get(doc).getLong("at") == r.at) { "el pedido ya no está" }
            it.update(doc, mapOf("state" to state, "total" to total)); null
        }.await()
        Push.notifyPartner(s)
    }

    private fun planFile(ctx: Context) = File(ctx.filesDir, "restore-plan.json")
    fun sending(ctx: Context) = planFile(ctx).exists()
    fun forget(ctx: Context) { planFile(ctx).delete() }

    /** Sube la tanda que quepa. Lo siguiente sale cuando la pareja recoge y avisa, o en la revisión periódica. */
    suspend fun sendBatch(ctx: Context) {
        val s = Store(ctx)
        if (!s.paired || !sending(ctx)) return
        Cloud.ensureAuth()
        val plan = JSONObject(planFile(ctx).readText())
        val requester = plan.getString("requester"); val at = plan.getLong("at")
        val items = plan.getJSONArray("items")
        val library = LocalFiles.all(ctx).associateBy(::sourceKey)
        var waiting = filesFor(s, requester).get(Source.SERVER).await().documents.sumOf { it.getLong("size") ?: 0 }
        var sent = false
        for (i in plan.getInt("next") until items.length()) {
            val request = requestDoc(s, requester).get(Source.SERVER).await().let(::parse)
            if (request?.at != at || request.state != RestoreRequest.ACCEPTED) {
                // Lo canceló quien lo pidió: se recoge lo que pudo quedar a medias.
                stopSending(ctx, s)
                filesFor(s, requester).get(Source.SERVER).await().documents.filter { it.getLong("req") == at }.forEach { deleteFile(it) }
                return
            }
            val o = items.getJSONObject(i)
            val id = o.getString("id")
            val size = o.getLong("size")
            if ((waiting > 0 && waiting + size > MAX_WAITING) || s.restoreChunks(today()) >= MAX_CHUNKS_PER_DAY) {
                if (sent) Push.notifyPartner(s)
                return
            }
            // Si se borró después de aceptar, se salta.
            library[o.getString("source")]?.let { p ->
                upload(ctx, s, p.uri, id, requester, at, i, o)
                waiting += size; sent = true
            }
            plan.put("next", i + 1)
            File(ctx.filesDir, "restore-plan.tmp").apply { writeText(plan.toString()) }.renameTo(planFile(ctx))
            s.forgetSend(id)
            requestDoc(s, requester).update("sent", i + 1).await()
            // De vez en cuando, para que lo vaya recogiendo aunque tenga la app cerrada.
            if ((i + 1) % NOTIFY_EVERY == 0) Push.notifyPartner(s)
        }
        db.runTransaction { it.update(requestDoc(s, requester), "state", RestoreRequest.DONE); null }.await()
        planFile(ctx).delete()
        Push.notifyPartner(s)
    }

    private suspend fun upload(ctx: Context, s: Store, uri: Uri, id: String, requester: String, at: Long, order: Int, o: JSONObject) {
        val tmp = File(ctx.cacheDir, "restore-out")
        try {
            checkNotNull(ctx.contentResolver.openInputStream(uri)) { "no se pudo abrir" }.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            val doc = photos(s).document(id)
            val n = Cloud.sendChunks(s, doc, tmp, id) { s.countRestoreChunk(today()) }
            val meta = JSONObject().put("name", o.getString("name")).put("kind", o.getString("kind"))
            doc.set(mapOf(
                "restoreFor" to requester, "req" to at, "sender" to s.deviceId, "order" to order, "parts" to n, "size" to tmp.length(),
                "meta" to Blob.fromBytes(Crypto.encrypt(s.key!!, meta.toString().toByteArray(), "restore:$id")),
            )).await()
        } finally {
            tmp.delete()
        }
    }

    /** Olvida lo que faltaba por mandar y borra los trozos del archivo que iba a medias. */
    private suspend fun stopSending(ctx: Context, s: Store) {
        if (!sending(ctx)) return
        val plan = JSONObject(planFile(ctx).readText())
        val id = plan.getJSONArray("items").optJSONObject(plan.getInt("next"))?.getString("id")
        if (id != null) {
            val doc = photos(s).document(id)
            // Con ficha está completo y lo borra quien lo recibe.
            if (!doc.get(Source.SERVER).await().exists()) deleteChunks(doc, s.uploaded(id) + 1)
            s.forgetSend(id)
        }
        planFile(ctx).delete()
    }

    // ---------- Los dos ----------

    /** En cada sincronización: avisa de un pedido, recoge lo que llegó y sigue mandando. */
    suspend fun sync(ctx: Context) = Cloud.reconnecting { syncOnce(ctx) }

    private suspend fun syncOnce(ctx: Context) {
        val s = Store(ctx)
        if (!s.paired) return
        val asked = requestsQuery(s).get(Source.SERVER).await().documents.mapNotNull(::parse)
            .filter { it.requester != s.deviceId && it.state == RestoreRequest.ASKED }
        asked.forEach {
            val mark = "restore-${it.at}"
            if (!s.wasNotified(mark)) {
                s.markNotified(mark)
                if (!MainActivity.visible) Notifier.restore(
                    ctx, "${s.partnerDisplay.ifBlank { "Tu pareja" }} quiere recuperar sus fotos", "Toca para ver qué le falta y decidir")
            }
        }
        if (sending(ctx)) Scheduler.restoreSend(ctx)
        collect(ctx)
    }

    /** Para cuando la app está abierta y cambia el pedido propio. */
    suspend fun collectNow(ctx: Context) = Cloud.reconnecting { collect(ctx) }

    private fun today() = LocalDate.now().toString()
    private fun haveAad(requester: String, at: Long) = "restore-have:$requester:$at"
    private fun kindOf(p: GalleryPhoto) = if (p.video) Kind.VIDEO else if (p.drawing) Kind.DRAWING else Kind.PHOTO
    private fun sourceKey(p: GalleryPhoto) = "${kindOf(p)}/${p.name}"

    /** Lo que hay en la Galería, con su tamaño y su huella. Lee cada archivo entero. */
    private fun library(ctx: Context): List<Triple<GalleryPhoto, Long, String>> = LocalFiles.all(ctx).mapNotNull { p ->
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            ctx.contentResolver.openInputStream(p.uri)!!.use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n); size += n }
            }
            Triple(p, size, digest.digest().take(16).joinToString("") { "%02x".format(it) })
        }.getOrNull()
    }

    private suspend fun deleteFile(d: DocumentSnapshot) {
        deleteChunks(d.reference, d.getLong("parts")?.toInt() ?: 0)
        d.reference.delete().await()
    }

    private suspend fun deleteChunks(doc: DocumentReference, n: Int) = (0 until n).chunked(400).forEach { part ->
        db.batch().also { b -> part.forEach { b.delete(doc.collection("chunks").document(Cloud.chunkName(it))) } }.commit().await()
    }
}
