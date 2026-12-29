package es.meridiano.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import es.meridiano.domain.*

data class BoardFilter(
    val stage: String = "todo", val query: String = "",
    val sprint: Long? = null, val owner: Long? = null,
)

fun Workspace.owner(id: Long?) = members.find { it.userId == id }?.name ?: if (id == null) "Sin asignar" else "Miembro anterior"

@Composable
private fun Selector(name: String, all: String, choices: List<Pair<Long, String>>, selected: Long?, set: (Long?) -> Unit) {
    var show by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ show = true }, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(choices.find { it.first == selected }?.second ?: name, Modifier.weight(1f, fill = false))
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
        }
        DropdownMenu(show, { show = false }) {
            DropdownMenuItem({ Text(all) }, { show = false; set(null) })
            choices.forEach { (id, value) ->
                DropdownMenuItem({ Text(value) }, { show = false; set(id) })
            }
        }
    }
}

@Composable
fun Board(model: ProjectModel, s: Screen, w: Workspace, f: BoardFilter, change: (BoardFilter) -> Unit,
          list: LazyListState, open: (Long) -> Unit) {
    val result = remember(w, f) { w.filterIssues(f.query, f.sprint, f.owner).groupBy { it.status } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = maxWidth >= 1000.dp
        Column(Modifier.fillMaxSize()) {
            Column(wide.padding(16.dp, 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(f.query, { change(f.copy(query = it)) }, wide, singleLine = true,
                    label = { Text("Buscar por clave o título") }, shape = shape,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = { if (f.query.isNotEmpty()) IconButton({ change(f.copy(query = "")) }) {
                        Icon(Icons.Outlined.Close, "Borrar búsqueda")
                    } })
                Row(wide, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Selector("Sprint", "Todos los sprints", w.sprints.map { it.id to it.name }, f.sprint) {
                            change(f.copy(sprint = it))
                        }
                    }
                    Box(Modifier.weight(1.3f)) {
                        Selector("Responsable", "Todo el equipo", w.members.map { it.userId to it.name }, f.owner) {
                            change(f.copy(owner = it))
                        }
                    }
                }
            }
            if (columns) {
                Row(wide.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    stages.forEach { stage ->
                        val issues = result[stage.id].orEmpty()
                        Column(Modifier.weight(1f)) {
                            StageLabel(stage, issues.size)
                            TaskList(issues, model, s, w, rememberLazyListState(), open)
                        }
                    }
                }
            } else {
                val tab = stages.indexOfFirst { it.id == f.stage }
                @Suppress("DEPRECATION")
                ScrollableTabRow(tab, edgePadding = 8.dp, containerColor = colors.background, contentColor = colors.primary) {
                    stages.forEach { stage ->
                        Tab(stage.id == f.stage, { change(f.copy(stage = stage.id)) },
                            text = { Text(stage.label + " · " + result[stage.id].orEmpty().size) })
                    }
                }
                Box(wide.padding(horizontal = 16.dp)) {
                    TaskList(result[f.stage].orEmpty(), model, s, w, list, open)
                }
            }
        }
    }
}

@Composable
private fun TaskList(issues: List<Issue>, model: ProjectModel, s: Screen, w: Workspace,
                     list: LazyListState, open: (Long) -> Unit) {
    LazyColumn(wide, list, contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = spaced) {
        if (issues.isEmpty()) item { Hint("No hay tareas con estos filtros.") }
        items(issues, key = { it.id }) { issue ->
            Panel(wide.clip(shape).clickable(onClickLabel = "Abrir tarea") { open(issue.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(issue.key, Modifier.weight(1f), color = colors.primary, style = type.labelLarge)
                    Text(formatNumber(issue.actualHours) + " / " + formatNumber(issue.estimateHours) + " h",
                        style = type.labelMedium, color = colors.onSurfaceVariant)
                }
                Heading(issue.title)
                val missing = w.requirements(issue.id).filter { it.status != "done" }
                if (missing.isNotEmpty()) Hint("Espera a " + missing.joinToString { it.key })
                Hint(w.owner(issue.assigneeId) + (issue.dueDate?.let { "  ·  " + dateEs(it) } ?: ""))
                Status(model, s, issue)
            }
        }
    }
}

@Composable
fun Status(model: ProjectModel, s: Screen, issue: Issue) {
    var show by remember { mutableStateOf(false) }
    val editable = s.editable && !s.offline
    Box {
        Row(Modifier.heightIn(min = 48.dp).clip(CircleShape)
            .clickable(enabled = editable && !s.busy, role = Role.Button, onClickLabel = "Cambiar estado") { show = true }
            .semantics { contentDescription = "Estado de " + issue.key }, verticalAlignment = Alignment.CenterVertically) {
            StageLabel(stages.first { it.id == issue.status })
            if (editable) Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
        }
        DropdownMenu(show, { show = false }) {
            stages.forEach { stage ->
                DropdownMenuItem(text = { Text(stage.label) }, leadingIcon = { Icon(stage.icon, null) },
                    enabled = stage.id != issue.status, onClick = {
                        show = false
                        model.status(issue.id, stage.id)
                    })
            }
        }
    }
}

private fun String.translate() = when (this) {
    "task" -> "Tarea"
    "epic" -> "Épica"
    "subtask" -> "Subtarea"
    "urgent" -> "Urgente"
    "high" -> "Alta"
    "medium" -> "Media"
    "low" -> "Baja"
    else -> this
}

@Composable
private fun Link(issue: Issue, open: (Long) -> Unit) {
    Row(wide.heightIn(min = 48.dp).clickable { open(issue.id) }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val stage = stages.first { it.id == issue.status }
        Icon(stage.icon, stage.label, Modifier.size(19.dp), tint = colors.primary)
        Text(issue.key + " · " + issue.title, Modifier.weight(1f), style = type.bodyMedium)
        Icon(Icons.Outlined.ChevronRight, null)
    }
}

@Composable
fun Detail(model: ProjectModel, s: Screen, w: Workspace, issue: Issue, open: (Long) -> Unit, log: () -> Unit) {
    val needs = w.requirements(issue.id)
    val next = w.dependents(issue.id)
    val pending = needs.filter { it.status != "done" }
    val draft = s.drafts[issue.id]
    Page {
        Text(issue.key + "   /   " + issue.type.translate(), style = type.labelLarge, color = colors.primary)
        Heading(issue.title, true)
        Status(model, s, issue)
        Text(issue.description?.takeIf { it.isNotBlank() } ?: "Sin descripción.", color = colors.onSurfaceVariant)
        if (pending.isNotEmpty()) Text("Espera a " + pending.joinToString { it.key } + ". Puedes cambiar el estado igualmente.")
        if (s.editable && draft?.uncertain != true) {
            Action(if (draft == null) "Registrar horas" else "Continuar borrador", !s.busy, onClick = log)
        } else if (draft?.uncertain == true) Hint("Pendiente de comprobar. Revisa el parte en Horas.")
        Panel {
            Line("Responsable", w.owner(issue.assigneeId))
            Line("Prioridad", issue.priority.translate())
            Line("Sprint", w.sprints.find { it.id == issue.sprintId }?.name ?: "Sin sprint")
            Line("Vencimiento", issue.dueDate?.let(::dateEs) ?: "Sin fecha")
            Line("Horas reales", formatNumber(issue.actualHours) + " h")
            Line("Previstas", formatNumber(issue.estimateHours) + " h")
        }
        Panel {
            Heading("Actividad superior")
            val parent = w.issues.find { it.id == issue.parentId }
            if (parent == null) Hint("Sin actividad superior disponible.") else Link(parent, open)
            HorizontalDivider()
            Heading("Requisitos")
            if (needs.isEmpty()) Hint("Sin requisitos.")
            needs.forEach { Link(it, open) }
            Heading("Dependen de esta tarea")
            if (next.isEmpty()) Hint("Ninguna tarea depende de ella.")
            next.forEach { child ->
                Link(child, open)
                val others = w.requirements(child.id).filter { it.id != issue.id && it.status != "done" }
                if (child.status != "done" && issue.status != "done")
                    Hint(if (others.isEmpty()) "Es el último requisito pendiente."
                        else "También espera a " + others.joinToString { it.key } + ".")
            }
        }
    }
}
