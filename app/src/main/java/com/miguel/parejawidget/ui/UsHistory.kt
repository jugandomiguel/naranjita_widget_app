package com.miguel.parejawidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.Event
import com.miguel.parejawidget.data.Nudge
import com.miguel.parejawidget.data.ago

/** Los estados y toques de los dos, lo último arriba. */
@Composable
fun UsHistory(store: Store, version: Int, onClose: () -> Unit) {
    val events = remember(version) {
        val partnerName = store.partnerDisplay.ifBlank { "Tu pareja" }
        (store.me.log.map { "Tú" to it } + store.partner.log.map { partnerName to it }).sortedByDescending { it.second.at }
    }
    BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), "Cerrar") }
            Text("Historial", style = MaterialTheme.typography.headlineSmall)
        }
        if (events.isEmpty()) Text("Aquí van a salir sus estados y toques.", style = MaterialTheme.typography.bodyMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(events) { (who, e) ->
                if (e.kind == Event.MOOD) {
                    val detail = listOf(e.text, ago(e.at)).filter { it.isNotEmpty() }.joinToString(" · ")
                    Line(e.emoji.ifEmpty { "💭" }, "$who · Estado", detail)
                } else {
                    val kind = Nudge.of(e.kind)
                    Line(kind.emoji, "$who · ${kind.label}", ago(e.at))
                }
            }
        }
    }
}
