package com.miguel.parejawidget.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.IdentityHashMap

/**
 * Borradores: el dibujo en curso se guarda solo en el teléfono para no perderlo si Android cierra la app
 * (p. ej. al irse al escritorio y tocar un widget). Cada borrador es una carpeta `filesDir/drafts/<id>/` con
 * `draft.json` (capas y trazos), las imágenes que usa (`img0.png`…), la foto original y una miniatura.
 * Nada de esto se envía a la pareja.
 */
object Drafts {
    /** Cuántos se guardan; al pasarse se borran los más viejos. */
    const val MAX = 10

    class Info(val id: String, val ts: Long, val thumb: File)

    class Loaded(val drawing: Drawing, val asPhoto: Boolean, val fromCamera: Boolean, val original: ByteArray?)

    private fun root(ctx: Context) = File(ctx.filesDir, "drafts").apply { mkdirs() }

    // Imágenes ya escritas del borrador en curso, para no volver a codificar una foto grande en cada trazo.
    private val written = IdentityHashMap<Bitmap, String>()
    private var writtenFor: String? = null
    private var counter = 0

    // Los ya borrados: un guardado que llegue tarde no debe resucitarlos.
    private val gone = mutableSetOf<String>()

    @Synchronized
    fun save(
        ctx: Context, id: String, drawing: Drawing, asPhoto: Boolean, fromCamera: Boolean,
        original: ByteArray?, thumb: Bitmap,
    ) {
        if (id in gone) return
        val dir = File(root(ctx), id).apply { mkdirs() }
        if (writtenFor != id) { written.clear(); counter = 0; writtenFor = id }
        val used = mutableSetOf("draft.json", "thumb.jpg", "orig.jpg")

        fun image(bitmap: Bitmap, jpeg: Boolean): String {
            val known = written[bitmap]?.takeIf { File(dir, it).exists() }
            val name = known ?: "img${counter++}.${if (jpeg) "jpg" else "png"}".also {
                File(dir, it).outputStream().use { out ->
                    bitmap.compress(if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG, 92, out)
                }
                written[bitmap] = it
            }
            used += name
            return name
        }

        val json = JSONObject()
            .put("asPhoto", asPhoto).put("fromCamera", fromCamera)
            .put("background", drawing.background).put("width", drawing.width.toDouble()).put("height", drawing.height.toDouble())
        drawing.photo?.let { json.put("photo", image(it, jpeg = true)) }
        json.put("layers", JSONArray().apply {
            drawing.layers.forEach { layer ->
                put(when (layer) {
                    is Strokes -> JSONObject().put("t", "strokes").put("lines", JSONArray().apply {
                        layer.lines.forEach { line ->
                            put(JSONObject().put("c", line.color).put("w", line.width.toDouble()).put("b", line.brush.name)
                                .put("p", JSONArray().apply { line.points.forEach { put(it.x.toDouble()); put(it.y.toDouble()) } }))
                        }
                    })
                    is Sticker -> JSONObject().put("t", "sticker").put("text", layer.text)
                        .put("x", layer.x.toDouble()).put("y", layer.y.toDouble()).put("size", layer.size.toDouble())
                        .put("color", layer.color).put("angle", layer.angle.toDouble())
                        .put("isPhoto", layer.isPhoto).put("flipped", layer.flipped)
                        .put("crop", JSONArray(listOf(layer.crop.left, layer.crop.top, layer.crop.right, layer.crop.bottom).map { it.toDouble() }))
                        .put("font", layer.font.name).put("decor", layer.decor.name)
                        .apply { layer.image?.let { put("image", image(it, jpeg = layer.isPhoto)) } }
                })
            }
        })
        if (original != null) {
            val file = File(dir, "orig.jpg")
            if (!file.exists()) file.writeBytes(original)
        }
        File(dir, "thumb.jpg").outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        // Se escribe aparte y se renombra: un corte a mitad no deja el borrador roto.
        val temp = File(dir, "draft.json.tmp").apply { writeText(json.toString()) }
        temp.renameTo(File(dir, "draft.json"))
        dir.listFiles()?.filter { it.name !in used && it.name != "draft.json.tmp" }?.forEach { it.delete() }
        written.keys.retainAll { written[it] in used }
        prune(ctx)
    }

    private fun prune(ctx: Context) {
        val all = root(ctx).listFiles { f -> File(f, "draft.json").exists() }.orEmpty().sortedByDescending { File(it, "draft.json").lastModified() }
        all.drop(MAX).forEach { delete(ctx, it.name) }
    }

    /** Del más reciente al más viejo. */
    @Synchronized
    fun list(ctx: Context): List<Info> = root(ctx).listFiles { f -> File(f, "draft.json").exists() }.orEmpty()
        .map { Info(it.name, File(it, "draft.json").lastModified(), File(it, "thumb.jpg")) }
        .sortedByDescending { it.ts }

    @Synchronized
    fun delete(ctx: Context, id: String, final: Boolean = true) {
        // Con [final] falso (el dibujo se vació pero sigue abierto) aún se puede volver a guardar.
        if (final) gone += id
        File(root(ctx), id).deleteRecursively()
        if (writtenFor == id) { written.clear(); writtenFor = null }
    }

    @Synchronized
    fun load(ctx: Context, id: String): Loaded? = runCatching {
        val dir = File(root(ctx), id)
        val json = JSONObject(File(dir, "draft.json").readText())
        fun bitmap(name: String) = BitmapFactory.decodeFile(File(dir, name).path) ?: error("falta $name")
        val layers = json.getJSONArray("layers").let { array ->
            (0 until array.length()).map { array.getJSONObject(it) }.map { o ->
                if (o.getString("t") == "strokes") {
                    val lines = o.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.map { l ->
                        val p = l.getJSONArray("p")
                        Line(
                            (0 until p.length() / 2).map { Point(p.getDouble(it * 2).toFloat(), p.getDouble(it * 2 + 1).toFloat()) },
                            l.getInt("c"), l.getDouble("w").toFloat(),
                            runCatching { Brush.valueOf(l.getString("b")) }.getOrDefault(Brush.PEN),
                        )
                    }
                    Strokes(lines)
                } else {
                    val c = o.getJSONArray("crop")
                    val font = runCatching { TextFont.valueOf(o.getString("font")) }.getOrDefault(TextFont.NORMAL)
                    Sticker(
                        o.getString("text"), o.getDouble("x").toFloat(), o.getDouble("y").toFloat(), o.getDouble("size").toFloat(),
                        o.getInt("color"), o.getDouble("angle").toFloat(),
                        image = if (o.has("image")) bitmap(o.getString("image")) else null,
                        isPhoto = o.getBoolean("isPhoto"),
                        crop = Crop(c.getDouble(0).toFloat(), c.getDouble(1).toFloat(), c.getDouble(2).toFloat(), c.getDouble(3).toFloat()),
                        flipped = o.getBoolean("flipped"),
                        font = font, typeface = font.res?.let { ctx.resources.getFont(it) },
                        decor = runCatching { Decor.valueOf(o.getString("decor")) }.getOrDefault(Decor.NONE),
                    )
                }
            }
        }
        val drawing = Drawing(
            background = json.getInt("background"),
            photo = if (json.has("photo")) bitmap(json.getString("photo")) else null,
            layers = layers,
            width = json.getDouble("width").toFloat(), height = json.getDouble("height").toFloat(),
        )
        Loaded(
            drawing, json.getBoolean("asPhoto"), json.getBoolean("fromCamera"),
            File(dir, "orig.jpg").takeIf { it.exists() }?.readBytes(),
        )
    }.getOrNull()
}
