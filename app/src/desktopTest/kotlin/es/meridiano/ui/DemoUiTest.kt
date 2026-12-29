package es.meridiano.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import es.meridiano.data.LocalStore
import es.meridiano.data.Snapshot
import kotlinx.coroutines.*
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** Exercise the shared composables in a phone-sized desktop scene without a network or simulator. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class DemoUiTest {
    private val local = object : LocalStore {
        var row: Snapshot? = null
        override suspend fun readDemo() = row
        override suspend fun saveDemo(value: Snapshot) { row = value }
        override suspend fun theme() = "LIGHT"
        override suspend fun saveTheme(value: String) = Unit
    }

    @Test
    fun releaseWalkthrough() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val model = ProjectModel(local, false) { error("La demo no debe abrir una conexión") }
            runDesktopComposeUiTest(width = 390, height = 800) {
                setContent {
                    Box(Modifier.requiredSize(390.dp, 800.dp).testTag("mobile")) { Application(model) }
                }
                fun capture(name: String) {
                    val file = File("build/screens/$name.png")
                    file.parentFile.mkdirs()
                    ImageIO.write(onNodeWithTag("mobile").captureToImage().toAwtImage(), "png", file)
                }
                fun tap(label: String) = onNodeWithText(label).performClick()
                fun back() = onNodeWithContentDescription("Volver").performClick()
                fun finish(title: String, key: String) {
                    tap(title)
                    onNodeWithContentDescription("Estado de $key").performClick()
                    tap("Finalizada")
                    back()
                }
                capture("inicio")
                tap("Probar la demo")
                onNodeWithText("6,5 de 12 h").assertIsDisplayed()
                capture("resumen")
                finish("Desplegar API", "APP-2")
                finish("Validar Android", "APP-3")
                tap("Validar iOS")
                capture("tarea")
                tap("Registrar horas")
                onNodeWithText("Horas").performTextInput("1,5")
                tap("Revisar parte")
                tap("Guardar")
                back()
                onNodeWithText("8 de 12 h").assertExists()
                assertEquals(37000L, local.row!!.workspace.metrics.cost)
                tap("Tablero")
                capture("tablero")
                tap("Horas")
                capture("horas")
                onNodeWithContentDescription("Ajustes y sesión").performClick()
                onNodeWithText("Reiniciar la demo").performScrollTo().performClick()
                tap("Reiniciar")
                onNodeWithText("6,5 de 12 h").assertExists()
                assertEquals(29500L, local.row!!.workspace.metrics.cost)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
