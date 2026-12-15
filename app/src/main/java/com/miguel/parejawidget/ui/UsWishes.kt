package com.miguel.parejawidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Item
import java.util.UUID

private fun progress(wishes: List<Item>) = "${wishes.count { it.done }} de ${wishes.size} cumplidos"

/** La tarjeta de la pestaña: cuánto llevan y lo próximo por hacer. */
@Composable
internal fun WishCard(wishes: List<Item>, onOpen: () -> Unit) {
    Card(onClick = onOpen, Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Deseos", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (wishes.isEmpty()) Text("Anoten lo que quieren hacer juntos.", style = MaterialTheme.typography.bodyMedium)
            else {
                LinearProgressIndicator({ wishes.count { it.done } / wishes.size.toFloat() }, Modifier.fillMaxWidth())
                Text(progress(wishes), style = MaterialTheme.typography.bodySmall)
                wishes.filterNot { it.done }.take(3).forEach {
                    Text("✨ ${it.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** La lista completa: agregar, marcar como cumplido y borrar. */
@Composable
fun UsWishes(store: Store, version: Int, onChanged: () -> Unit, onClose: () -> Unit) {
    val wishes = remember(version) { store.me.wishes() }
    var title by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<Item?>(null) }
    BackHandler(onBack = onClose)

    fun save(item: Item) {
        store.editMe { it.put(item) }
        onChanged()
    }
    val room = wishes.size < Item.MAX_WISHES
    fun add() {
        if (title.isBlank() || !room) return
        save(Item(UUID.randomUUID().toString(), Item.WISH, title.trim(), at = System.currentTimeMillis()))
        title = ""
    }

    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Row(
            Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Cerrar") }
            Text("Deseos", style = MaterialTheme.typography.headlineSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                title, { title = it.take(80) }, Modifier.weight(1f), singleLine = true,
                label = { Text("¿Qué quieren hacer?") },
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            FilledIconButton(onClick = { add() }, enabled = title.isNotBlank() && room) {
                Icon(painterResource(R.drawable.ic_add), "Agregar")
            }
        }
        Text(
            when {
                !room -> "Llegaron a ${Item.MAX_WISHES}: borren alguno para agregar más."
                wishes.isEmpty() -> "Un viaje, una peli, una receta… lo que quieran hacer juntos."
                else -> progress(wishes)
            },
            Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(wishes, key = { it.id }) { wish ->
                fun toggle() = save(wish.copy(done = !wish.done, at = System.currentTimeMillis()))
                Row(
                    Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(wish.done, { toggle() })
                    Text(
                        wish.title, Modifier.weight(1f),
                        textDecoration = if (wish.done) TextDecoration.LineThrough else null,
                        color = if (wish.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = { removing = wish }) { Icon(painterResource(R.drawable.ic_delete), "Borrar") }
                }
            }
        }
    }

    removing?.let { wish ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("¿Borrar este deseo?") },
            text = { Text("«${wish.title}» se borra para los dos.") },
            confirmButton = { TextButton(onClick = { removing = null; save(wish.removed(System.currentTimeMillis())) }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar") } },
        )
    }
}
