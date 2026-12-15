package com.miguel.parejawidget.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.data.Drafts
import com.miguel.parejawidget.data.ago

/** Los dibujos a medias guardados solos: seguir uno, borrarlo o empezar de cero. */
@Composable
fun DraftsDialog(
    drafts: List<Drafts.Info>, onOpen: (Drafts.Info) -> Unit, onDelete: (Drafts.Info) -> Unit,
    onNew: () -> Unit, onDismiss: () -> Unit,
) {
    var deleting by remember { mutableStateOf<Drafts.Info?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Borradores (${drafts.size} de ${Drafts.MAX})") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(drafts, key = { it.id }) { draft ->
                    val thumb = remember(draft.id, draft.ts) {
                        runCatching { BitmapFactory.decodeFile(draft.thumb.path)?.asImageBitmap() }.getOrNull()
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpen(draft) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (thumb != null) Image(thumb, null, Modifier.size(64.dp), contentScale = ContentScale.Crop)
                        else Spacer(Modifier.size(64.dp))
                        Text("Guardado ${ago(draft.ts)}", Modifier.weight(1f))
                        TextButton(onClick = { deleting = draft }) { Text("Borrar") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onNew) { Text("Nuevo en blanco") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
    deleting?.let { draft ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar este borrador?") },
            text = { Text("No se podrá recuperar.") },
            confirmButton = { TextButton(onClick = { deleting = null; onDelete(draft) }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
}
