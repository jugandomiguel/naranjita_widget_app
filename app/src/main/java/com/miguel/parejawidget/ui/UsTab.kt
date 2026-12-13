package com.miguel.parejawidget.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NUDGE_PAUSE_MS = 60_000L
private const val NUDGE_SHOWN_MS = 24 * 3_600_000L
private val moods = listOf("😊", "🥰", "😘", "🥳", "😌", "😴", "🥺", "😢", "😤", "🤒")

/** Los dos: fotos de perfil, estado, «Pienso en ti», fechas y cuenta atrás. [onChanged] publica lo editado. */
@Composable
fun UsTab(store: Store, version: Int, onChanged: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = remember(version) { store.me }
    val partner = remember(version) { store.partner }
    val myAvatar = remember(version) { LocalFiles.avatar(ctx, true) }
    val partnerAvatar = remember(version) { LocalFiles.avatar(ctx, false) }
    val partnerName = remember(version) { store.partnerDisplay.ifBlank { "Tu pareja" } }
    var error by remember { mutableStateOf("") }
    var editMood by remember { mutableStateOf(false) }
    var editPlan by remember { mutableStateOf(false) }
    var pickSince by remember { mutableStateOf(false) }
    var pickBirthday by remember { mutableStateOf(false) }
    // Para que los «hace x min» y la pausa del botón avancen solos.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(5_000); now = System.currentTimeMillis() } }
    val today = LocalDate.now()

    fun edit(change: (Profile) -> Profile) {
        store.editMe(change)
        now = System.currentTimeMillis()
        onChanged()
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            error = ""
            val jpeg = runCatching { withContext(Dispatchers.IO) { LocalFiles.makeAvatar(ctx, uri) } }
                .getOrElse { error = "No se pudo leer esa imagen"; return@launch }
            LocalFiles.saveAvatar(ctx, true, jpeg)
            edit { it }
        }
    }
    fun changePhoto() = pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = MenuSpace),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Person(Modifier.weight(1f), me.name.ifBlank { "Yo" }, me, now, "Poner mi estado", { editMood = true }) {
                Avatar(myAvatar, me.name.ifBlank { "Yo" }, 104.dp, Modifier.clickable { changePhoto() })
                TextButton(onClick = { changePhoto() }) { Text("Cambiar foto") }
            }
            Text("💗", Modifier.padding(top = 36.dp), style = MaterialTheme.typography.headlineMedium)
            Person(Modifier.weight(1f), partnerName, partner, now, "Sin estado", null) {
                Avatar(partnerAvatar, partnerName, 104.dp)
                Spacer(Modifier.height(48.dp))
            }
        }
        if (error.isNotEmpty()) Text(error, style = MaterialTheme.typography.bodySmall)

        val rested = now - me.nudge >= NUDGE_PAUSE_MS
        Button(onClick = { edit { it.copy(nudge = System.currentTimeMillis()) } }, Modifier.fillMaxWidth(), enabled = rested) {
            Text(if (rested) "Pienso en ti 💗" else "Enviado ✓")
        }
        Text(
            if (partner.nudge > 0 && now - partner.nudge < NUDGE_SHOWN_MS) "$partnerName pensó en ti ${ago(partner.nudge)} 💗"
            else "Con la app cerrada, el aviso puede tardar 15 minutos o más.",
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val together = daysSince(me.since, today)
                Text(
                    if (together == null) "¿Desde cuándo están juntos?"
                    else if (together == 1L) "1 día juntos" else "$together días juntos",
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary,
                )
                if (together != null) Text("Desde el ${longDate(me.since)}", style = MaterialTheme.typography.bodySmall)
                // El día en que empezaron no es un aniversario todavía.
                if (together != null && together > 0) daysUntilAnnual(me.since, today)?.let {
                    Text(if (it == 0L) "¡Hoy es su aniversario! 🎉" else "Aniversario ${inDays(it)}")
                }
                daysUntilAnnual(me.birthday, today)?.let {
                    Text(if (it == 0L) "¡Hoy es tu cumpleaños! 🎂" else "Tu cumpleaños ${inDays(it)}")
                }
                daysUntilAnnual(partner.birthday, today)?.let {
                    Text(if (it == 0L) "¡Hoy cumple años $partnerName! 🎂" else "Cumpleaños de $partnerName ${inDays(it)}")
                }
                TextButton(onClick = { pickSince = true }) { Text(if (together == null) "Elegir fecha" else "Cambiar fecha") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val left = daysUntil(me.planDate, today)
                Text("Cuenta atrás", style = MaterialTheme.typography.titleSmall)
                if (left == null) Text("Una cita, un viaje… algo que esperen los dos.", style = MaterialTheme.typography.bodySmall)
                else {
                    Text(
                        when (left) { 0L -> "¡Es hoy! 🎉"; 1L -> "Falta 1 día"; else -> "Faltan $left días" },
                        style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary,
                    )
                    Text("${me.plan} · ${longDate(me.planDate)}")
                }
                TextButton(onClick = { editPlan = true }) { Text(if (left == null) "Agregar" else "Cambiar") }
            }
        }

        Text("Mis datos", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        var name by remember { mutableStateOf(me.name) }
        OutlinedTextField(
            name, { v -> name = v.take(30); edit { it.copy(name = name.trim()) } }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Mi nombre") }, supportingText = { Text("Tu pareja lo ve.") },
        )
        OutlinedButton(onClick = { pickBirthday = true }) {
            Text(if (me.birthday.isEmpty()) "Poner mi cumpleaños" else "Mi cumpleaños: ${longDate(me.birthday)}")
        }
        var nickname by remember { mutableStateOf(store.partnerName) }
        OutlinedTextField(
            nickname, { nickname = it.take(30); store.partnerName = nickname.trim(); onChanged() }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("Apodo de tu pareja") },
            supportingText = { Text("Solo en este teléfono. Vacío = el nombre que se puso.") },
        )
    }

    if (editMood) MoodDialog(me, { editMood = false }) { emoji, text ->
        editMood = false
        edit { it.copy(mood = emoji, moodText = text, moodAt = System.currentTimeMillis()) }
    }
    if (editPlan) PlanDialog(me, { editPlan = false }) { title, date ->
        editPlan = false
        edit { it.copy(plan = title, planDate = date, planAt = System.currentTimeMillis()) }
    }
    if (pickSince) DayPicker(me.since, future = false, { pickSince = false }) { d ->
        pickSince = false
        edit { it.copy(since = d, sinceAt = System.currentTimeMillis()) }
    }
    if (pickBirthday) DayPicker(me.birthday, future = false, { pickBirthday = false }) { d ->
        pickBirthday = false
        edit { it.copy(birthday = d) }
    }
}

/** Foto, nombre y estado de uno; [onMood] nulo = no se puede editar. */
@Composable
private fun Person(
    modifier: Modifier, name: String, profile: Profile, now: Long, noMood: String, onMood: (() -> Unit)?,
    photo: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        photo()
        Text(name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 1)
        val has = profile.mood.isNotEmpty() || profile.moodText.isNotEmpty()
        Column(
            Modifier.fillMaxWidth().then(if (onMood != null) Modifier.clickable(onClick = onMood) else Modifier).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!has) Text(noMood, style = MaterialTheme.typography.bodySmall,
                color = if (onMood != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                if (profile.mood.isNotEmpty()) Text(profile.mood, style = MaterialTheme.typography.headlineMedium)
                if (profile.moodText.isNotEmpty()) Text(profile.moodText, textAlign = TextAlign.Center)
                // `now` obliga a recalcular el «hace x min».
                val since = remember(now, profile.moodAt) { ago(profile.moodAt) }
                Text(since, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MoodDialog(me: Profile, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var emoji by remember { mutableStateOf(me.mood) }
    var text by remember { mutableStateOf(me.moodText) }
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
                OutlinedTextField(text, { text = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Una frase (opcional)") })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(emoji, text.trim()) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = { onSave("", "") }) { Text("Quitar") } },
    )
}

@Composable
private fun PlanDialog(me: Profile, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember { mutableStateOf(me.plan) }
    var date by remember { mutableStateOf(me.planDate) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cuenta atrás") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("¿Qué esperan?") })
                OutlinedButton(onClick = { picking = true }) { Text(if (date.isEmpty()) "Elegir fecha" else longDate(date)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title.trim(), date) }, enabled = title.isNotBlank() && date.isNotEmpty()) { Text("Guardar") }
        },
        dismissButton = {
            if (me.planDate.isNotEmpty()) TextButton(onClick = { onSave("", "") }) { Text("Quitar") }
            else TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
    if (picking) DayPicker(date, future = true, { picking = false }) { date = it; picking = false }
}

/** El selector trabaja en medianoche UTC; aquí solo interesa el día. [future]: de hoy en adelante o hasta hoy. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(current: String, future: Boolean, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val allowed = remember(future) {
        val today = LocalDate.now()
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val day = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return if (future) day >= today else day <= today
            }
            override fun isSelectableYear(year: Int) = if (future) year >= today.year else year <= today.year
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

private fun longDate(day: String): String =
    parseDay(day)?.format(DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es"))).orEmpty()

private fun inDays(n: Long) = if (n == 1L) "mañana" else "en $n días"
