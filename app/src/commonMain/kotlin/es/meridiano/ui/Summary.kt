package es.meridiano.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import es.meridiano.domain.*

@Composable
fun Summary(w: Workspace, updated: String, scroll: ScrollState, open: (Long) -> Unit, board: (String) -> Unit) {
    val ranking = remember(w) { w.ranking() }
    val top = ranking.items.firstOrNull()
    val m = w.metrics
    Page(scroll) {
        Column {
            Heading("Resumen", true)
            Hint("Actualizado el $updated")
        }
        if (top == null) {
            Panel {
                Heading("Qué desbloquea la entrega")
                Text(ranking.warning ?: when {
                    w.issues.isEmpty() -> "Todavía no hay tareas."
                    w.issues.all { it.status == "done" } -> "Todas las tareas están finalizadas."
                    else -> "No quedan dependencias pendientes."
                })
            }
        } else Decision(top, w) { open(top.issue.id) }
        Panel {
            Heading("Horas y presupuesto")
            Meter("Horas reales", m.actualHours, m.estimatedHours, false)
            Meter("Coste", m.cost, m.budget, true)
            HorizontalDivider(color = colors.outlineVariant)
            Row(wide, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Hint("Saldo disponible")
                    Text(euros(m.budget - m.cost), fontWeight = FontWeight.Bold,
                        style = type.titleLarge, color = if (m.budget >= m.cost) colors.secondary else colors.error)
                }
                Column(Modifier.weight(1f)) {
                    Hint("Margen")
                    Text(m.marginPercent?.let { formatNumber(it) + " %" } ?: "—", style = type.titleLarge,
                        fontWeight = FontWeight.Bold)
                }
            }
            Hint("Beneficio " + euros(m.profit) + "  ·  Ingresos " + euros(m.revenue))
        }
        Panel {
            Heading("Tareas por estado")
            if (w.issues.isNotEmpty()) {
                Row(wide.height(9.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    stages.forEach { stage ->
                        val count = m.statusCounts[stage.id] ?: 0
                        if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(stage.tone))
                    }
                }
            }
            stages.forEach { stage ->
                Row(wide.heightIn(min = 48.dp).clickable(onClickLabel = "Filtrar tablero") { board(stage.id) },
                    verticalAlignment = Alignment.CenterVertically) {
                    StageLabel(stage)
                    Spacer(Modifier.weight(1f))
                    Text((m.statusCounts[stage.id] ?: 0).toString(), fontWeight = FontWeight.Bold)
                    Icon(Icons.Outlined.ChevronRight, null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Decision(top: Impact, w: Workspace, open: () -> Unit) {
    val immediate = w.dependents(top.issue.id).filter { child ->
        child.status != "done" && w.requirements(child.id).all { it.id == top.issue.id || it.status == "done" }
    }
    val reason = when (top.immediate) {
        0 -> "Al finalizarla, quedarán otros requisitos por resolver."
        1 -> "Al finalizarla, desbloqueas ${immediate.first().key} de inmediato."
        else -> "Al finalizarla, desbloqueas ${top.immediate} tareas de inmediato."
    }
    val total = if (top.affected == 1) "Afecta a 1 tarea pendiente." else "Afecta a ${top.affected} tareas pendientes en total."
    Box(wide.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF604FEF), Color(0xFF4733BB))))
        .clickable(onClickLabel = "Abrir detalle", onClick = open)) {
        Canvas(Modifier.matchParentSize()) {
            repeat(5) {
                drawCircle(Color.White.copy(.08f), (it+1) * 28.dp.toPx(),
                    Offset(size.width, 22.dp.toPx()), style = Stroke(1.4.dp.toPx()))
            }
        }
        Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.AccountTree, null, tint = Mint, modifier = Modifier.size(19.dp))
                Text("Qué desbloquea la entrega", style = type.labelLarge, color = Color.White)
            }
            Text(top.issue.title, style = type.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Text("$reason $total", style = type.bodyMedium, color = Color.White)
            if (immediate.size in 2..3)
                Text(immediate.joinToString("  ·  ") { it.title }, color = Mint, style = type.labelLarge)
            Row(wide, verticalAlignment = Alignment.CenterVertically) {
                Text(top.issue.key + "   /   " + stages.first { it.id == top.issue.status }.label,
                    Modifier.weight(1f), color = Color.White, style = type.labelLarge)
                Icon(Icons.Outlined.ArrowOutward, "Abrir tarea", tint = Color.White,
                    modifier = Modifier.background(Color.White.copy(.15f), CircleShape).padding(7.dp).size(20.dp))
            }
        }
    }
}

@Composable
private fun Meter(title: String, actual: Long, limit: Long, money: Boolean) {
    val value = if (money) euros(actual) + " de " + euros(limit)
        else formatNumber(actual) + " de " + formatNumber(limit) + " h"
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(wide, verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(.42f), style = type.bodyMedium, color = colors.onSurfaceVariant)
            Text(value, Modifier.weight(.58f), fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End, style = type.bodyMedium)
        }
        val ratio = if (limit > 0) (actual.toFloat()/limit).coerceIn(0f,1f) else 0f
        Box(wide.height(8.dp).clip(CircleShape).background(colors.surfaceVariant)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(ratio).clip(CircleShape).background(when {
                actual > limit -> colors.error
                money -> colors.secondary
                else -> Violet
            }))
        }
    }
}
