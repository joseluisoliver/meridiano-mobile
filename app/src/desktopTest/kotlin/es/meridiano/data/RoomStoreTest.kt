package es.meridiano.data

import androidx.room.Room
import es.meridiano.domain.changeStatus
import es.meridiano.domain.demoWorkspace
import es.meridiano.domain.logTime
import es.meridiano.domain.today
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RoomStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun open(block: suspend (LocalStore) -> Unit) {
        val path = folder.root.resolve("meridiano.db").absolutePath
        val db = openDatabase(Room.databaseBuilder<LocalDb>(name = path))
        try {
            block(RoomStore(db.dao()))
        } finally {
            db.close()
        }
    }

    @Test
    fun demoSurvivesProcessRestartAndResetKeepsTheme() = runBlocking {
        val original = Snapshot(demoWorkspace(), "2026-03-16T14:00:00Z")
        val edited = Snapshot(
            original.workspace.changeStatus(2, "done")
                .changeStatus(3, "done")
                .logTime(4, 150, today(), "Verificación en iPhone"),
            "2026-03-17T14:00:00Z",
        )
        open { store ->
            assertNull(store.readDemo())
            assertNull(store.theme())
            store.saveDemo(original)
            store.saveTheme("dark")
            store.saveDemo(edited)
        }
        open { store ->
            assertEquals(edited, store.readDemo())
            assertEquals("dark", store.theme())
            store.saveDemo(original)
        }
        open { store ->
            assertEquals(original, store.readDemo())
            assertEquals("dark", store.theme())
        }
    }
}
