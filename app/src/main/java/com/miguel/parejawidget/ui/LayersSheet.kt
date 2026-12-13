package com.miguel.parejawidget.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.data.*
import kotlin.math.roundToInt

/** Las capas, la de más arriba primero, para subirlas, bajarlas o borrarlas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(drawing: Drawing, onDismiss: () -> Unit, onChange: (Drawing) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Capas", style = MaterialTheme.typography.titleMedium)
            if (drawing.layers.isEmpty()) Text("Todavía no hay capas.", style = MaterialTheme.typography.bodySmall)
            drawing.layers.indices.reversed().forEach { index ->
                val layer = drawing.layers[index]
                val name = when {
                    layer !is Sticker -> "Trazos"
                    layer.isPhoto -> "Foto"
                    layer.image != null -> "Sticker"
                    else -> "«${layer.text.replace('\n', ' ')}»"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // La capa sola sobre el color del fondo y en su sitio del lienzo.
                    val thumb = remember(layer, drawing.background) { drawing.thumbnail(layer).asImageBitmap() }
                    Image(thumb, null, Modifier.size(56.dp).border(1.dp, Color.LightGray))
                    Text(name, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LayerButton(R.drawable.ic_up, "Subir", index < drawing.layers.lastIndex) { onChange(drawing.moved(index, 1)) }
                    LayerButton(R.drawable.ic_down, "Bajar", index > 0) { onChange(drawing.moved(index, -1)) }
                    LayerButton(R.drawable.ic_delete, "Borrar capa", true) { onChange(drawing.withLayer(index, null)) }
                }
            }
            Text("El fondo se queda siempre abajo.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LayerButton(@DrawableRes icon: Int, label: String, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled) { Icon(painterResource(icon), label, Modifier.size(20.dp)) }

private fun Drawing.thumbnail(layer: Layer): Bitmap {
    val scale = 160f / maxOf(width, height)
    return Bitmap.createBitmap((width * scale).roundToInt(), (height * scale).roundToInt(), Bitmap.Config.ARGB_8888).also {
        val canvas = android.graphics.Canvas(it)
        canvas.drawColor(background)
        canvas.scale(scale, scale)
        drawLayer(canvas, layer)
    }
}
