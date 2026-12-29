package es.meridiano

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import es.meridiano.data.LocalDb
import es.meridiano.ui.Application
import es.meridiano.ui.ProjectModel
import io.ktor.client.engine.okhttp.OkHttp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model = viewModel<ProjectModel> {
                createModel(
                    Room.databaseBuilder<LocalDb>(applicationContext, "meridiano.db"),
                    BuildConfig.DEBUG,
                ) {
                    OkHttp.create {
                        config {
                            retryOnConnectionFailure(false)
                            followRedirects(false)
                            followSslRedirects(false)
                        }
                    }
                }
            }
            Application(model) { enabled, back -> BackHandler(enabled, back) }
        }
    }
}
