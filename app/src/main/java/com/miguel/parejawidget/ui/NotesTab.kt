package com.miguel.parejawidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.data.*
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun NotesTab() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes by remember { Cloud.notesFlow(ctx) }.collectAsState(initial = LocalFiles.readNotes(ctx))
    var editing by remember { mutableStateOf<Note?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(notes, key = { it.id }) { n ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(NOTE_COLORS[n.color.coerceIn(0, NOTE_COLORS.lastIndex)])
                    .clickable { editing = n }.padding(14.dp)) {
                    Text(n.text, color = androidx.compose.ui.graphics.Color.Black)
                }
            }
        }
        FloatingActionButton(onClick = { editing = Note(UUID.randomUUID().toString(), "", 0, 0) },
            Modifier.align(Alignment.BottomEnd).padding(20.dp)) { Text("＋") }
    }
    editing?.let { n ->
        var text by remember(n.id) { mutableStateOf(n.text) }
        var color by remember(n.id) { mutableIntStateOf(n.color) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (n.text.isEmpty()) "Nueva nota" else "Editar nota") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NOTE_COLORS.forEachIndexed { i, c ->
                            Box(Modifier.size(if (i == color) 36.dp else 28.dp).clip(CircleShape).background(c).clickable { color = i })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) scope.launch { runCatching { Cloud.saveNote(ctx, n.copy(text = text.trim(), color = color)) } }
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                Row {
                    if (n.text.isNotEmpty()) TextButton(onClick = { scope.launch { runCatching { Cloud.deleteNote(ctx, n.id) } }; editing = null }) { Text("Borrar") }
                    TextButton(onClick = { editing = null }) { Text("Cancelar") }
                }
            },
        )
    }
}
