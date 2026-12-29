package es.meridiano

import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import es.meridiano.data.LocalDb
import es.meridiano.ui.Application
import es.meridiano.ui.ProjectModel
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

@OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)
fun MainViewController() = ComposeUIViewController {
    val model = viewModel<ProjectModel> {
        val folder = NSFileManager.defaultManager.URLForDirectory(
            NSDocumentDirectory, NSUserDomainMask, null, true, null,
        )?.path ?: error("No se pudo abrir la carpeta local")
        createModel(Room.databaseBuilder<LocalDb>(name = "$folder/meridiano.db"), Platform.isDebugBinary) {
            Darwin.create {
                configureSession {
                    HTTPCookieStorage = null
                    HTTPShouldSetCookies = false
                    URLCache = null
                }
            }
        }
    }
    Application(model)
}
