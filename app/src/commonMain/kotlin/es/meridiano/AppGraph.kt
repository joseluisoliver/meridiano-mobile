package es.meridiano

import androidx.room.RoomDatabase
import es.meridiano.data.*
import es.meridiano.ui.ProjectModel
import io.ktor.client.engine.HttpClientEngine
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/** One isolated graph per Android ViewModel or root iOS controller. */
fun createModel(builder: RoomDatabase.Builder<LocalDb>, debug: Boolean, engine: () -> HttpClientEngine): ProjectModel {
    val graph = koinApplication {
        modules(module {
            single { openDatabase(builder) }
            single<LocalStore> { RoomStore(get<LocalDb>().dao()) }
            factory { ProjectModel(get(), debug) { origin -> LaravelApi(origin, engine(), debug) } }
        })
    }
    return graph.koin.get<ProjectModel>().also {
        it.addCloseable(object : AutoCloseable {
            override fun close() {
                graph.koin.get<LocalDb>().close()
                graph.close()
            }
        })
    }
}
