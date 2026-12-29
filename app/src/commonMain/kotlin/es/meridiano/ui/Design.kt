package es.meridiano.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

val Violet = Color(0xFF6558F5)
val Mint = Color(0xFF86F5D2)
val colors @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
val shape = RoundedCornerShape(20.dp)
val wide = Modifier.fillMaxWidth()
val spaced = Arrangement.spacedBy(14.dp)

@Composable
fun MeridianoTheme(theme: Theme, content: @Composable () -> Unit) {
    val dark = when (theme) {
        Theme.SYSTEM -> isSystemInDarkTheme()
        Theme.LIGHT -> false
        Theme.DARK -> true
    }
    val palette = if (dark) darkColorScheme(
        primary = Color(0xFFBFB8FF), onPrimary = Color(0xFF271C6A),
        primaryContainer = Color(0xFF383065), onPrimaryContainer = Color(0xFFE9E6FF),
        background = Color(0xFF11121B), surface = Color(0xFF1E202D),
        surfaceVariant = Color(0xFF292C3D), onSurfaceVariant = Color(0xFFB9BDCF),
        outlineVariant = Color(0xFF393B4A), secondary = Mint,
    ) else lightColorScheme(
        primary = Color(0xFF5444E1), onPrimary = Color.White,
        primaryContainer = Color(0xFFEEEBFF), onPrimaryContainer = Color(0xFF4834C4),
        background = Color(0xFFF6F7FB), surface = Color.White,
        onSurface = Color(0xFF171930), onBackground = Color(0xFF171930),
        surfaceVariant = Color(0xFFEFF0F6), onSurfaceVariant = Color(0xFF595E75),
        outlineVariant = Color(0xFFE6E7F0), secondary = Color(0xFF00765F),
    )
    MaterialTheme(colorScheme = palette, content = content)
}

@Composable
fun Mark(size: Dp = 40.dp) {
    Canvas(Modifier.size(size).background(Violet, RoundedCornerShape(size * .29f))) {
        val w = this.size.width
        val path = Path().apply {
            moveTo(.22f*w, .74f*w)
            lineTo(.22f*w, .26f*w)
            lineTo(.50f*w, .57f*w)
            lineTo(.78f*w, .26f*w)
            lineTo(.78f*w, .74f*w)
        }
        drawPath(path, Color.White, style = Stroke(.1f*w, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Mint, .05f*w, Offset(.5f*w, .76f*w))
    }
}

@Composable
fun Heading(text: String, large: Boolean = false) {
    Text(text, Modifier.semantics { heading() },
        style = if (large) type.headlineMedium else type.titleMedium,
        letterSpacing = if (large) (-0.8).sp else 0.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = type.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
fun Panel(modifier: Modifier = wide, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, shape, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun Action(label: String, enabled: Boolean = true, secondary: Boolean = false, onClick: () -> Unit) {
    val modifier = wide.heightIn(min = 54.dp)
    val corner = RoundedCornerShape(15.dp)
    if (secondary) OutlinedButton(onClick, modifier, enabled, corner) { Text(label) }
    else Button(onClick, modifier, enabled, corner) { Text(label, fontWeight = FontWeight.Bold) }
}

data class Stage(val id: String, val label: String, val icon: ImageVector, val tone: Color)
val stages = listOf(
    Stage("todo", "Pendiente", Icons.Outlined.RadioButtonUnchecked, Color(0xFF68708B)),
    Stage("in_progress", "En curso", Icons.Outlined.Timelapse, Color(0xFF3368C9)),
    Stage("review", "En revisión", Icons.Outlined.Visibility, Color(0xFFAA5800)),
    Stage("done", "Finalizada", Icons.Outlined.CheckCircle, Color(0xFF00765F)),
)

@Composable
fun StageLabel(stage: Stage, count: Int? = null) {
    val tone = if (colors.background.luminance() < .5f) lerp(stage.tone, Color.White, .55f) else stage.tone
    Row(Modifier.background(tone.copy(alpha = .10f), RoundedCornerShape(10.dp)).padding(9.dp, 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(stage.icon, null, Modifier.size(16.dp), tone)
        Text(stage.label + (count?.let { " · $it" } ?: ""), color = tone, style = type.labelMedium)
    }
}

@Composable
fun Confirm(title: String, text: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { Button(confirm) { Text(action) } },
        dismissButton = { TextButton(dismiss) { Text("Cancelar") } },
    )
}

@Composable
fun Page(scroll: ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 720.dp).fillMaxHeight().fillMaxWidth().verticalScroll(scroll)
        .padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = spaced, content = content)
}

@Composable
fun Line(label: String, value: String) {
    Row(wide, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(.42f), style = type.bodyMedium, color = colors.onSurfaceVariant)
        Text(value, Modifier.weight(.58f), style = type.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
