package com.miguel.parejawidget.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R

/** Alto que tapa el menú flotante: las pestañas lo dejan libre al final. */
val MenuSpace = 96.dp

data class MenuTab(@DrawableRes val icon: Int, val label: String)

data class MenuAction(@DrawableRes val icon: Int, val label: String, val run: () -> Unit)

/** Píldora flotante con las pestañas y un botón central que despliega las formas de enviar algo. */
@Composable
fun BoxScope.FloatingMenu(tabs: List<MenuTab>, current: Int, actions: List<MenuAction>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    BackHandler(open) { open = false }
    AnimatedVisibility(open, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0x66000000))
            .clickable(remember { MutableInteractionSource() }, indication = null) { open = false })
    }
    Column(
        Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AnimatedVisibility(open, enter = fadeIn() + slideInVertically { it / 3 }, exit = fadeOut() + slideOutVertically { it / 3 }) {
            Surface(shape = MaterialTheme.shapes.large, shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.width(220.dp).padding(8.dp)) {
                    actions.forEach { a ->
                        Row(
                            Modifier.fillMaxWidth().clip(CircleShape).clickable { open = false; a.run() }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), Alignment.Center) {
                                Icon(painterResource(a.icon), null, tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(a.label, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
        Surface(shape = CircleShape, shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                // Cada lado ocupa la mitad, para que el botón quede en el centro aunque no haya las mismas pestañas.
                val half = tabs.size / 2
                Row(Modifier.weight(1f)) {
                    tabs.take(half).forEachIndexed { i, t -> TabButton(t, current == i) { open = false; onSelect(i) } }
                }
                val turn by animateFloatAsState(if (open) 45f else 0f, label = "más")
                FloatingActionButton(
                    onClick = { open = !open }, shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                ) { Icon(painterResource(R.drawable.ic_add), if (open) "Cerrar" else "Enviar", Modifier.size(30.dp).rotate(turn)) }
                Row(Modifier.weight(1f)) {
                    tabs.drop(half).forEachIndexed { i, t -> TabButton(t, current == half + i) { open = false; onSelect(half + i) } }
                }
            }
        }
    }
}

@Composable
private fun RowScope.TabButton(tab: MenuTab, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.weight(1f).fillMaxHeight().selectable(selected, role = Role.Tab, onClick = onClick).animateContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(tab.icon), if (selected) null else tab.label, tint = color)
        if (selected) Text(tab.label, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
