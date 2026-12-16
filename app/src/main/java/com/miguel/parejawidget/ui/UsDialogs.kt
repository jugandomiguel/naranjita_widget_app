package com.miguel.parejawidget.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.emoji2.emojipicker.EmojiPickerView
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import com.miguel.parejawidget.data.Item
import com.miguel.parejawidget.data.Profile
import com.miguel.parejawidget.data.daysUntil
import com.miguel.parejawidget.data.parseDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val moods = listOf("😊", "🥰", "😘", "🥳", "😌", "😴", "🥺", "😢", "😤", "🤒")

@Composable
internal fun MoodDialog(me: Profile, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var emoji by remember { mutableStateOf(me.mood) }
    var text by remember { mutableStateOf(me.moodText) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Cómo estás?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                moods.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { m ->
                            FilterChip(emoji == m, { emoji = if (emoji == m) "" else m }, { Text(m) })
                        }
                    }
                }
                // El elegido entre todos se ve aquí, marcado.
                val other = emoji.takeIf { it.isNotEmpty() && it !in moods }
                FilterChip(other != null, { picking = true }, { Text(other?.let { "$it  Cambiar" } ?: "Más emojis…") })
                OutlinedTextField(text, { text = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Una frase (opcional)") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(emoji, text.trim()) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = { onSave("", "") }) { Text("Quitar") } },
    )
    if (picking) EmojiDialog({ picking = false }) { emoji = it; picking = false }
}

/** El selector del sistema de emojis; es una vista clásica, así que se le pasa el tema elegido en Ajustes. */
@Composable
private fun EmojiDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val dark = isDark()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            AndroidView(
                factory = { ctx ->
                    val themed = ContextThemeWrapper(ctx, android.R.style.Theme_DeviceDefault_DayNight)
                    themed.applyOverrideConfiguration(Configuration().apply {
                        uiMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    })
                    EmojiPickerView(themed).apply { setOnEmojiPickedListener { onPick(it.emoji) } }
                },
                modifier = Modifier.fillMaxWidth().height(420.dp).padding(8.dp),
            )
        }
    }
}

private val icons = listOf("❤️", "⏳", "✈️", "🏖️", "🍽️", "🍿", "🎵", "🎉", "🏠", "⭐")

private val repeats = listOf(Item.PLAN to "No", Item.MONTH to "Cada mes", Item.DATE to "Cada año")

/** Crear o cambiar una fecha, que se repite cada mes o cada año, o cuenta atrás una sola vez. [onRemove] nulo = es nueva. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ItemDialog(item: Item, onDismiss: () -> Unit, onRemove: (() -> Unit)?, onSave: (Item) -> Unit) {
    var kind by remember { mutableStateOf(item.kind) }
    var title by remember { mutableStateOf(item.title) }
    var date by remember { mutableStateOf(item.date) }
    var icon by remember { mutableStateOf(item.icon.ifEmpty { if (item.kind == Item.PLAN) "⏳" else "❤️" }) }
    var picking by remember { mutableStateOf(false) }
    // Una fecha pasada que no se repite no se vería en ningún sitio.
    val once = kind == Item.PLAN
    val valid = if (!once) date.isNotEmpty() else daysUntil(date, LocalDate.now()) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fecha") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    title, { title = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("¿Qué es?") },
                )
                OutlinedButton(onClick = { picking = true }) { Text(if (date.isEmpty()) "Elegir fecha" else longDate(date)) }
                Text("Se repite", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    repeats.forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            kind == value, { kind = value }, SegmentedButtonDefaults.itemShape(i, repeats.size), icon = {},
                        ) { Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                    }
                }
                if (!valid && date.isNotEmpty()) Text(
                    "Si no se repite, elige una fecha de hoy en adelante.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
                icons.chunked(5).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { i -> FilterChip(icon == i, { icon = i }, { Text(i) }) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(item.copy(kind = kind, title = title.trim(), date = date, icon = icon, deleted = false))
                },
                enabled = title.isNotBlank() && valid,
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                onRemove?.let { TextButton(onClick = it) { Text("Quitar") } }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
    // Lo que no se repite mira hacia delante; lo que se celebra puede haber empezado cualquier día.
    if (picking) DayPicker(date, future = if (once) true else null, { picking = false }) { date = it; picking = false }
}

/** El selector trabaja en medianoche UTC; aquí solo interesa el día. [future]: de hoy en adelante, hasta hoy o, nulo, cualquiera. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayPicker(current: String, future: Boolean?, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val allowed = remember(future) {
        val today = LocalDate.now()
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return future == null || if (future) day >= today else day <= today
            }
            override fun isSelectableYear(year: Int) = future == null || if (future) year >= today.year else year <= today.year
        }
    }
    val state = rememberDatePickerState(
        selectableDates = allowed,
        initialSelectedDateMillis = parseDay(current)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) } },
                enabled = state.selectedDateMillis != null,
            ) { Text("Aceptar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    ) { DatePicker(state) }
}

internal fun longDate(day: String): String =
    parseDay(day)?.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es"))).orEmpty()

/** Día y mes, para lo que se repite cada año. */
internal fun shortDate(day: String): String =
    parseDay(day)?.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.forLanguageTag("es"))).orEmpty()

internal fun inDays(n: Long) = if (n == 1L) "mañana" else "en $n días"
