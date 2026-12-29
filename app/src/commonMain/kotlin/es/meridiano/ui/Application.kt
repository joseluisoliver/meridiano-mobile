package es.meridiano.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import es.meridiano.domain.*

private enum class Section(val label: String, val icon: ImageVector) {
    HOME("Resumen", SummaryIcon),
    BOARD("Tablero", BoardIcon),
    TIME("Horas", ClockIcon)
}

@Composable
fun Application(model: ProjectModel, systemBack: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> }) {
    val s by model.state.collectAsState()
    MeridianoTheme(s.theme) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                if (s.busy) LinearProgressIndicator(wide)
                if (s.user == null) {
                    Access(model, s, systemBack)
                } else key(s.user?.id, s.revision) {
                    Dashboard(model, s, systemBack)
                }
            }
        }
    }
}

@Composable
private fun Notice(s: Screen, model: ProjectModel) {
    val message = s.message ?: return
    Row(wide.heightIn(max = 132.dp).background(colors.primaryContainer).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(message, Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = type.bodyMedium, color = colors.onPrimaryContainer)
        IconButton(model::dismiss) { Icon(Icons.Outlined.Close, "Cerrar aviso") }
    }
}

@Composable
private fun Access(model: ProjectModel, s: Screen, systemBack: @Composable (Boolean, () -> Unit) -> Unit) {
    var login by remember { mutableStateOf(s.showConnection) }
    var server by remember { mutableStateOf(s.server) }
    fun back() {
        login = false
        model.dismiss()
    }
    systemBack(login && !s.busy, ::back)
    Notice(s, model)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 490.dp).verticalScroll(rememberScrollState()).padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (login) {
                var email by remember { mutableStateOf("") }
                var password by remember { mutableStateOf("") }
                IconButton(::back, enabled = !s.busy) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver") }
                Heading("Conectar con Meridiano", true)
                Hint("Usa el servidor y la cuenta de tu equipo. La sesión solo dura mientras la aplicación esté abierta.")
                OutlinedTextField(server, { server = it }, wide, enabled = !s.busy, singleLine = true,
                    label = { Text("Servidor") }, placeholder = { Text("https://proyectos.ejemplo.es") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(email, { email = it }, wide, singleLine = true, enabled = !s.busy,
                    isError = "email" in s.fields, label = { Text("Correo electrónico") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
                OutlinedTextField(password, { password = it }, wide, singleLine = true, enabled = !s.busy,
                    label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(),
                    isError = "password" in s.fields, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Action("Iniciar sesión", !s.busy && server.isNotBlank() && email.isNotBlank() && password.isNotEmpty()) {
                    model.login(server, email, password)
                    password = ""
                }
                if (model.debug) Hint("Desarrollo local · Se permite HTTP en localhost y en el host del emulador Android.")
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Mark(46.dp)
                    Text("Meridiano", style = type.headlineSmall, fontWeight = FontWeight.Bold, letterSpacing = (-.8).sp)
                }
                Journey()
                Text("Tu próxima entrega,\nmás cerca.", style = type.headlineLarge,
                    fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                Text("Descubre qué tarea abre el camino, actualiza el tablero y registra tus horas.",
                    color = colors.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Action("Probar la demo", !s.busy) { model.demo() }
                Action("Conectar con Meridiano", !s.busy, secondary = true) { model.dismiss(); login = true }
                Hint("La demo funciona sin cuenta y sin conexión.", Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

// A branching route echoes the prerequisite graph, drawn locally at the available size.
@Composable
private fun Journey() {
    val tint = colors.primaryContainer
    Canvas(wide.aspectRatio(1.65f).clip(shape).background(tint)) {
        fun point(x: Float, y: Float) = Offset(size.width*x, size.height*y)
        val r = size.minDimension * .095f
        val middle = point(.35f,.51f)
        val fork = listOf(point(.61f,.25f), point(.61f,.77f))
        val end = point(.87f,.51f)
        val start = point(.12f,.51f)
        repeat(5) { drawCircle(Violet.copy(alpha = .09f), r*(it+2), middle, style = Stroke(1.4.dp.toPx())) }
        drawLine(Violet,start,middle,3.dp.toPx())
        for (split in fork) {
            val path = Path().apply {
                moveTo(middle.x,middle.y)
                cubicTo(split.x-r*2,middle.y,middle.x+r*2,split.y,split.x,split.y)
                cubicTo(split.x+r*2,split.y,end.x-r*2,end.y,end.x,end.y)
            }
            drawPath(path, Violet, style = Stroke(3.dp.toPx()))
        }
        for (p in fork + end) {
            drawCircle(Color.White,r,p)
            drawCircle(Violet,r,p,style = Stroke(2.5.dp.toPx()))
            drawCircle(if (p == end) Violet else Mint, r*.4f,p)
        }
        for (p in listOf(start,middle)) {
            val radius = if (p == middle) r*1.52f else r
            drawCircle(Violet,radius,p)
            val a = p + Offset(-.39f,0f)*radius
            val b = p + Offset(-.1f,.29f)*radius
            val c = p + Offset(.4f,-.27f)*radius
            drawLine(Color.White,a,b,radius*.18f,StrokeCap.Round)
            drawLine(Color.White,b,c,radius*.18f,StrokeCap.Round)
        }
    }
}

@Composable
private fun Dashboard(model: ProjectModel, s: Screen, systemBack: @Composable (Boolean, () -> Unit) -> Unit) {
    var section by remember { mutableStateOf(Section.HOME) }
    var stack by remember { mutableStateOf(listOf<Long>()) }
    var settings by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(BoardFilter()) }
    var mine by remember { mutableStateOf(false) }
    val summaryScroll = rememberScrollState()
    val boardScroll = rememberLazyListState()
    val timeScroll = rememberLazyListState()
    val w = s.workspace
    val issue = w?.issues?.find { it.id == stack.lastOrNull() }
    val nested = settings || stack.isNotEmpty()
    val open: (Long) -> Unit = { stack = stack + it; model.dismiss() }
    fun back() {
        when {
            settings -> settings = false
            form -> form = false
            stack.isNotEmpty() -> stack = stack.dropLast(1)
            else -> section = Section.HOME
        }
        model.dismiss()
    }
    systemBack((nested || section != Section.HOME) && !s.busy, ::back)
    Column(Modifier.fillMaxSize()) {
        Header(s, model, nested, ::back) { settings = true }
        Notice(s, model)
        if (s.offline) Row(wide.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Hint("Sin conexión · " + (s.snapshot?.updated ?: "Sin copia local"), Modifier.weight(1f))
            TextButton(model::refresh, enabled = !s.busy) { Text("Reintentar") }
        }
        Box(wide.weight(1f), contentAlignment = Alignment.TopCenter) {
            when {
                settings -> Settings(model, s)
                w == null -> Page {
                    Heading(if (s.busy) "Cargando proyectos…" else "Sin proyecto disponible", true)
                    if (!s.busy) Action("Actualizar proyectos") { model.refresh() }
                }
                stack.isNotEmpty() && issue == null -> Page { Heading("Esta tarea ya no está disponible.") }
                issue != null && form -> EntryForm(model, s, issue) { form = false }
                issue != null -> key(stack.size) { Detail(model, s, w, issue, open) { form = true } }
                section == Section.HOME -> Summary(w, s.snapshot!!.updated, summaryScroll, open) {
                    filter = BoardFilter(stage = it)
                    section = Section.BOARD
                }
                section == Section.BOARD -> Board(model, s, w, filter, { filter = it }, boardScroll, open)
                else -> Hours(model, s, w, mine, { mine = it }, timeScroll, open)
            }
        }
        if (!nested && w != null) {
            HorizontalDivider(color = colors.outlineVariant)
            NavigationBar(containerColor = colors.surface, windowInsets = WindowInsets(0)) {
                Section.entries.forEach { tab ->
                    NavigationBarItem(selected = tab == section, onClick = { section = tab; model.dismiss() },
                        icon = { Icon(tab.icon, null) }, label = { Text(tab.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = colors.primary,
                            selectedTextColor = colors.primary, indicatorColor = colors.primaryContainer))
                }
            }
        }
    }
}

@Composable
private fun Header(s: Screen, model: ProjectModel, nested: Boolean, back: () -> Unit, settings: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Surface {
        Row(wide.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (nested) IconButton(back, enabled = !s.busy) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Volver")
            } else Box(Modifier.padding(horizontal = 6.dp)) { Mark(34.dp) }
            Box(Modifier.weight(1f)) {
                Row(Modifier.heightIn(min = 48.dp).clickable(enabled = !nested && !s.busy && s.projects.size > 1,
                    onClickLabel = "Cambiar de proyecto") { expanded = true }.padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f, fill = false)) {
                        Text(if (s.demo) "DEMO · LOCAL" else s.server, color = colors.primary,
                            style = type.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.workspace?.project?.name ?: "Meridiano", style = type.titleSmall,
                            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (!nested && s.projects.size > 1) Icon(Icons.Outlined.KeyboardArrowDown, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    s.projects.forEach { project ->
                        DropdownMenuItem({ Text(project.name) }, { expanded = false; model.select(project.id) })
                    }
                }
            }
            if (!nested) {
                if (!s.demo) IconButton(model::refresh, enabled = !s.busy) { Icon(Icons.Outlined.Refresh, "Actualizar") }
                IconButton(settings, enabled = !s.busy) { Icon(Icons.Outlined.Settings, "Ajustes y sesión") }
            }
        }
    }
}

@Composable
private fun Settings(model: ProjectModel, s: Screen) {
    var reset by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var destination by remember { mutableStateOf(s.server) }
    Page {
        Heading("Ajustes", true)
        Panel {
            Heading(s.user!!.name)
            Text(s.user.email)
            Line("Origen", if (s.demo) "Demo local" else s.server)
            Line("Actualización", s.snapshot?.updated ?: "Pendiente")
            if (!s.demo) Hint("Los borradores se borrarán al cerrar sesión.")
        }
        Panel {
            Heading("Servidor")
            OutlinedTextField(destination, { destination = it }, wide, enabled = !s.busy,
                singleLine = true, label = { Text("Dirección del servidor") },
                placeholder = { Text("https://proyectos.ejemplo.es") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Action("Cambiar servidor", !s.busy && destination.isNotBlank(), secondary = true) { changing = true }
        }
        Panel {
            Heading("Apariencia")
            Theme.entries.forEach { theme ->
                Row(wide.heightIn(min = 48.dp).clickable(enabled = !s.busy) { model.theme(theme) },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.theme == theme, null)
                    Text(theme.label, Modifier.padding(start = 12.dp))
                }
            }
        }
        if (s.demo) Action("Reiniciar la demo", !s.busy, secondary = true) { reset = true }
        Action(if (s.demo) "Salir de la demo" else "Cerrar sesión", !s.busy) { model.logout() }
    }
    if (changing) Confirm("¿Cambiar servidor?",
        if (s.demo) "Saldrás de la demo. Tus cambios quedarán en este dispositivo."
        else "Se cerrará la sesión actual y se descartarán los borradores.",
        "Continuar", { changing = false }) { changing = false; model.logout(destination) }
    if (reset) Confirm("¿Reiniciar la demo?", "Se restaurarán las tareas y los partes de ejemplo.",
        "Reiniciar", { reset = false }) { reset = false; model.demo(reset = true) }
}
