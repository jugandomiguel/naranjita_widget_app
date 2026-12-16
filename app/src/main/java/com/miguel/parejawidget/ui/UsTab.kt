package com.miguel.parejawidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.miguel.parejawidget.R
import com.miguel.parejawidget.Store
import com.miguel.parejawidget.data.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.delay

private const val NUDGE_PAUSE_MS = 60_000L
private const val NUDGE_SHOWN_MS = 24 * 3_600_000L

/** Los dos: cabecera con fotos, estado y días juntos, los toques, y las fechas. */
@Composable
fun UsTab(store: Store, version: Int, onChanged: () -> Unit, onEdit: () -> Unit, onHistory: () -> Unit, onWishes: () -> Unit) {
    val ctx = LocalContext.current
    val me = remember(version) { store.me }
    val partner = remember(version) { store.partner }
    val myAvatar = remember(version) { LocalFiles.avatar(ctx, true) }
    val partnerAvatar = remember(version) { LocalFiles.avatar(ctx, false) }
    val partnerName = remember(version) { store.partnerDisplay.ifBlank { "Tu pareja" } }
    var editMood by remember { mutableStateOf(false) }
    // La fecha o cuenta atrás que se está creando o cambiando.
    var editing by remember { mutableStateOf<Item?>(null) }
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

    val items = me.visibleItems()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = MenuSpace),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Nosotros", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            FilledTonalIconButton(onClick = onEdit) { Icon(painterResource(R.drawable.ic_edit), "Editar mis datos") }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Top) {
                    Person(Modifier.weight(1f), me.name.ifBlank { "Yo" }, me, now, "Poner mi estado", { editMood = true }) {
                        Avatar(myAvatar, me.name.ifBlank { "Yo" }, 112.dp, Modifier.clickable(onClick = onEdit))
                    }
                    Text("💗", Modifier.padding(top = 40.dp), style = MaterialTheme.typography.headlineMedium)
                    Person(Modifier.weight(1f), partnerName, partner, now, "Sin estado", null) {
                        Avatar(partnerAvatar, partnerName, 112.dp)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
                val together = daysSince(me.since, today)
                Column(
                    Modifier.fillMaxWidth().clickable { pickSince = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (together == null) {
                        Text("¿Desde cuándo están juntos?", style = MaterialTheme.typography.titleMedium)
                        Text("Toca para elegir la fecha", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(
                            "$together", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(if (together == 1L) "día juntos" else "días juntos", style = MaterialTheme.typography.titleMedium)
                        Text("Desde el ${longDate(me.since)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        val rested = now - me.nudge >= NUDGE_PAUSE_MS
        fun send(kind: Nudge) = edit { it.withNudge(kind, System.currentTimeMillis()) }
        Button(onClick = { send(Nudge.THINK) }, Modifier.fillMaxWidth().height(52.dp), enabled = rested) {
            Text("${Nudge.THINK.label} ${Nudge.THINK.emoji}", style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (Nudge.entries - Nudge.THINK).forEach { kind ->
                FilledTonalButton(
                    onClick = { send(kind) }, Modifier.weight(1f).heightIn(min = 68.dp), enabled = rested,
                    shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(4.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(kind.emoji, style = MaterialTheme.typography.titleLarge)
                        Text(kind.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        val got = Nudge.of(partner.nudgeKind)
        Text(
            when {
                !rested -> "Enviado ✓ · ${Nudge.of(me.nudgeKind).label}"
                partner.nudge > 0 && now - partner.nudge < NUDGE_SHOWN_MS ->
                    "$partnerName ${got.notice} ${got.emoji} · ${ago(partner.nudge)}"
                else -> "Con la app cerrada, el aviso puede tardar 15 minutos o más."
            },
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onHistory, Modifier.align(Alignment.CenterHorizontally)) { Text("Ver historial") }

        val together = daysSince(me.since, today)
        // El día en que empezaron no es un aniversario todavía.
        val anniversary = together?.takeIf { it > 0 }?.let { daysUntilAnnual(me.since, today) }
        // Los dos cumpleaños salen siempre; sin fecha van al final, con lo que falta por hacer.
        fun birthday(icon: String, title: String, day: String, cheer: String, missing: String, onClick: (() -> Unit)?) =
            daysUntilAnnual(day, today).let {
                Upcoming(icon, title, it, cheer, it?.let { n -> "${wait(n)} · ${shortDate(day)}" } ?: missing, onClick, fixed = true)
            }
        // Las propias que ya pasaron y no se repiten no se muestran.
        val own = items.filter { it.kind != Item.WISH }.mapNotNull { item ->
            val days = when (item.kind) {
                Item.DATE -> daysUntilAnnual(item.date, today)
                Item.MONTH -> daysUntilMonthly(item.date, today)
                else -> daysUntil(item.date, today)
            } ?: return@mapNotNull null
            val every = when (item.kind) {
                Item.DATE -> "cada año"
                Item.MONTH -> "cada mes"
                else -> longDate(item.date)
            }
            val detail = "${wait(days)} · $every"
            Upcoming(item.icon.ifEmpty { if (item.kind == Item.PLAN) "⏳" else "❤️" }, item.title, days, "¡Hoy: ${item.title}!", detail, onClick = { editing = item })
        }
        // Lo más cercano primero.
        val dates = (listOfNotNull(
            anniversary?.let { Upcoming("💍", "Aniversario", it, "¡Hoy es su aniversario! 🎉", "${wait(it)} · ${shortDate(me.since)}", fixed = true) },
            birthday("🎂", "Tu cumpleaños", me.birthday, "¡Hoy es tu cumpleaños!", "Toca para ponerlo") { pickBirthday = true },
            birthday("🎁", "Cumpleaños de $partnerName", partner.birthday, "¡Hoy cumple años $partnerName!", "Aún no lo ha puesto", null),
            together?.takeIf { it > 0 }?.let {
                val (goal, left) = nextMilestone(it)
                Upcoming("🏆", "$goal días juntos", left, "¡Hoy cumplen $goal días juntos!", wait(left), fixed = true)
            },
        ) + own).sortedBy { it.days ?: Long.MAX_VALUE }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CardTitle("Fechas")
                dates.forEach { d ->
                    if (d.days == 0L) Line(d.icon, d.today, "Hoy", d.onClick, d.fixed) else Line(d.icon, d.title, d.detail, d.onClick, d.fixed)
                }
                TextButton(
                    onClick = { editing = Item(UUID.randomUUID().toString(), Item.DATE) },
                    Modifier.align(Alignment.End), enabled = own.size < Item.MAX,
                ) { Text("Agregar fecha") }
            }
        }
        WishCard(me.wishes(), onWishes)
    }

    if (editMood) MoodDialog(me, { editMood = false }) { emoji, text ->
        editMood = false
        edit { it.withMood(emoji, text, System.currentTimeMillis()) }
    }
    editing?.let { item ->
        fun save(changed: Item) {
            editing = null
            edit { it.put(changed) }
        }
        val exists = items.any { it.id == item.id }
        ItemDialog(item, { editing = null }, if (exists) { { save(item.removed(System.currentTimeMillis())) } } else null) {
            save(it.copy(at = System.currentTimeMillis()))
        }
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

/** Un renglón de «Fechas»; [days] nulo = falta ponerla y [today] es lo que se lee el mismo día. */
private class Upcoming(
    val icon: String, val title: String, val days: Long?, val today: String, val detail: String,
    val onClick: (() -> Unit)? = null,
    /** De las que trae la app; las agregadas a mano no lo son. */
    val fixed: Boolean = false,
)

private fun wait(days: Long) = inDays(days).replaceFirstChar(Char::uppercase)

@Composable
private fun CardTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

/** Renglón de tarjeta: icono en un círculo, título y detalle; con [onClick] se puede tocar. */
@Composable
internal fun Line(icon: String, title: String, detail: String, onClick: (() -> Unit)? = null, highlight: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val tap = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .then(if (highlight) Modifier.background(colors.primaryContainer) else Modifier)
            .then(tap).padding(horizontal = 8.dp, vertical = if (highlight) 8.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (highlight) colors.surface else colors.secondaryContainer),
            Alignment.Center,
        ) { Text(icon, style = MaterialTheme.typography.titleLarge) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (highlight) FontWeight.SemiBold else null)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onClick != null) Icon(
            painterResource(R.drawable.ic_edit), "Cambiar", Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
        Text(
            name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val has = profile.mood.isNotEmpty() || profile.moodText.isNotEmpty()
        Surface(
            Modifier.padding(top = 6.dp).then(if (onMood != null) Modifier.clip(MaterialTheme.shapes.small).clickable(onClick = onMood) else Modifier),
            shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!has) Text(
                    noMood, style = MaterialTheme.typography.bodySmall,
                    color = if (onMood != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else {
                    if (profile.mood.isNotEmpty()) Text(profile.mood, style = MaterialTheme.typography.headlineMedium)
                    if (profile.moodText.isNotEmpty()) Text(profile.moodText, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    // `now` obliga a recalcular el «hace x min».
                    val since = remember(now, profile.moodAt) { ago(profile.moodAt) }
                    Text(since, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
