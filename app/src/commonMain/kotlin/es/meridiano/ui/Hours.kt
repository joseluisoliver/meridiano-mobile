package es.meridiano.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import es.meridiano.domain.*

@Composable
fun Hours(model: ProjectModel, s: Screen, w: Workspace, mine: Boolean, toggle: (Boolean) -> Unit,
          list: LazyListState, open: (Long) -> Unit) {
    var deleting by remember { mutableStateOf<TimeEntry?>(null) }
    var month by remember { mutableStateOf(false) }
    val user = s.user!!
    val issues = remember(w) { w.issues.associateBy { it.id } }
    val period = today().take(7)
    val entries = remember(w, mine, month, period) {
        w.timeEntries.filter { (!mine || it.userId == user.id) && (!month || it.workDate.startsWith(period)) }
            .sortedByDescending { it.workDate }
    }
    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(), list, contentPadding = PaddingValues(16.dp),
        verticalArrangement = spaced) {
        item {
            Panel {
                Hint(if (month) "Total de este mes" else "Total de todos los partes")
                Heading(formatNumber(entries.sumOf { it.hours }) + " h", true)
                Row(wide, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(mine, { toggle(!mine) }, { Text("Mis horas") }, Modifier.heightIn(min = 48.dp))
                    FilterChip(month, { month = !month }, { Text("Este mes") }, Modifier.heightIn(min = 48.dp))
                }
            }
        }
        items(s.drafts.values.toList()) { draft ->
            Panel {
                Heading(if (draft.uncertain) "Pendiente de comprobar" else "Borrador")
                Text(issues[draft.issueId]?.key.orEmpty() + " · " + draft.hours + " h · " + dateEs(draft.date))
                if (draft.note.isNotBlank()) Text(draft.note)
                if (draft.uncertain) {
                    Hint("Comprueba los partes registrados antes de volver a introducir estas horas. No se reenviarán.")
                    Action("Ya lo he comprobado", !s.busy && !s.offline) { model.discard(draft.issueId) }
                } else {
                    if (s.editable) Action("Abrir tarea", !s.busy) { open(draft.issueId) }
                    TextButton({ model.discard(draft.issueId) }, enabled = !s.busy) { Text("Descartar borrador") }
                }
            }
        }
        if (entries.isEmpty()) item {
            Hint("Sin partes en este periodo. Para registrar horas, abre una tarea en el tablero.")
        }
        entries.groupBy { it.workDate }.forEach { (date, rows) ->
            item { Heading(dateEs(date) + "  ·  " + formatNumber(rows.sumOf { it.hours }) + " h") }
            items(rows, key = { "entry-" + it.id }) { row ->
                val issue = issues[row.issueId]
                Panel(wide.clip(shape).clickable(enabled = issue != null) { open(row.issueId) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text((issue?.key ?: "Tarea") + " · Registrado", style = type.labelLarge, color = colors.secondary)
                            Heading(issue?.title ?: "Sin título")
                        }
                        Text(formatNumber(row.hours) + " h", fontWeight = FontWeight.Bold)
                    }
                    row.note?.takeIf { it.isNotBlank() }?.let { Text(it, style = type.bodyMedium) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint(w.owner(row.userId) + "  ·  " + euros(row.hourlyCost) + "/h", Modifier.weight(1f))
                        if (canDelete(w.project, user, row)) {
                            IconButton({ deleting = row }, enabled = !s.busy && !s.offline) {
                                Icon(Icons.Outlined.DeleteOutline, "Eliminar parte de " + issue?.key, tint = colors.error)
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { row ->
        Confirm("¿Eliminar el parte?", issues[row.issueId]?.key.orEmpty() + " · " + formatNumber(row.hours) +
            " h del " + dateEs(row.workDate), "Eliminar", { deleting = null }) {
            deleting = null
            model.delete(row.id)
        }
    }
}

@Composable
fun EntryForm(model: ProjectModel, s: Screen, issue: Issue, close: () -> Unit) {
    val saved = s.drafts[issue.id]
    var value by remember { mutableStateOf(saved ?: Draft(issue.id)) }
    var sending by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(dateEs(value.date)) }
    LaunchedEffect(s.busy, sending, saved, s.editable) {
        if (!s.busy && (!s.editable || saved?.uncertain == true || (sending && saved == null))) close()
        if (!s.busy && sending) sending = false
    }
    fun edit(draft: Draft) {
        value = draft
        model.dismiss()
    }
    Page {
        Heading("Registrar horas", true)
        Text(issue.key + " · " + issue.title, color = colors.primary, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value.hours, { edit(value.copy(hours = it)) }, wide,
            enabled = !s.busy, label = { Text("Horas") }, placeholder = { Text("1,5") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = "hours" in s.fields)
        FieldError(s, "hours")
        OutlinedTextField(date, {
            date = it
            edit(value.copy(date = it.split('/').reversed().joinToString("-")))
        }, wide, enabled = !s.busy, label = { Text("Fecha · DD/MM/AAAA") }, singleLine = true,
            isError = "work_date" in s.fields)
        FieldError(s, "work_date")
        OutlinedTextField(value.note, { edit(value.copy(note = it)) }, wide,
            enabled = !s.busy, minLines = 3, maxLines = 6, isError = "note" in s.fields,
            label = { Text("Nota opcional") })
        FieldError(s, "note")
        if (s.offline) Hint("Para enviar, actualiza el proyecto y comprueba tus permisos.")
        Action(if (s.offline) "Reconectar y revisar" else "Revisar parte", !s.busy) { model.prepare(value) }
        Action("Guardar borrador", !s.busy, secondary = true) { model.saveDraft(value); close() }
        Hint("El borrador solo está disponible durante esta sesión.")
    }
    s.confirmation?.let { part ->
        Confirm("¿Registrar " + formatNumber(parseHours(part.hours)!!) + " h?",
            issue.key + " · " + issue.title + "\n" + dateEs(part.date),
            "Guardar", model::cancelConfirmation) {
            sending = true
            model.submit()
        }
    }
}

@Composable
private fun FieldError(s: Screen, key: String) {
    s.fields[key]?.let { Text(it, color = colors.error, style = type.bodySmall) }
}
