package es.meridiano.ui

import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.dp

private fun symbol(name: String, data: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            stroke = SolidColor(Color.Black), strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()

private const val ring = "M12 3 A9 9 0 1 1 12 21 A9 9 0 1 1 12 3 Z"
val ArrowRight = symbol("Siguiente", "M9 6 L15 12 9 18")
val OpenArrow = symbol("Abrir", "M5 19 L19 5 M6 5 H19 V18")
val ClockIcon = symbol("Horas", ring + " M12 7 V12 L16 14")
val BoardIcon = symbol("Tablero", "M3 4 H21 V20 H3 Z M7.5 8 V14 M12 8 V16 M16.5 8 V11")
val SummaryIcon = symbol("Resumen", "M3 3 H10 V12 H3 Z M14 3 H21 V8 H14 Z M3 16 H10 V21 H3 Z M14 12 H21 V21 H14 Z")
val PendingIcon = symbol("Pendiente", ring)
val ProgressIcon = symbol("En curso", ring + " M12 7 A5 5 0 0 1 12 17 Z")
val ReviewIcon = symbol("En revisión", "M2 12 Q12 -2 22 12 Q12 26 2 12 Z M9 12 A3 3 0 1 0 15 12 A3 3 0 1 0 9 12 Z")
