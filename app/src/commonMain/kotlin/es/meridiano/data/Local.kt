package es.meridiano.data

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Upsert
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import es.meridiano.domain.Workspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Snapshot(val workspace: Workspace, val updated: String)

/** Only the local demo and the UI preference may outlive a session. */
interface LocalStore {
    suspend fun readDemo(): Snapshot?
    suspend fun saveDemo(value: Snapshot)
    suspend fun theme(): String?
    suspend fun saveTheme(value: String)
}

@Entity(tableName = "local_values")
data class LocalValue(@PrimaryKey val name: String, val payload: String)

@Dao
interface LocalDao {
    @Query("SELECT payload FROM local_values WHERE name = :name LIMIT 1")
    suspend fun read(name: String): String?

    @Upsert
    suspend fun put(value: LocalValue)
}

@Database(entities = [LocalValue::class], version = 1)
@ConstructedBy(LocalDbConstructor::class)
abstract class LocalDb : RoomDatabase() {
    abstract fun dao(): LocalDao
}

// Room's compiler supplies the actual constructor on each target.
@Suppress("KotlinNoActualForExpect")
expect object LocalDbConstructor : RoomDatabaseConstructor<LocalDb> {
    override fun initialize(): LocalDb
}

fun openDatabase(builder: RoomDatabase.Builder<LocalDb>): LocalDb =
    builder.setDriver(BundledSQLiteDriver()).build()

class RoomStore(private val dao: LocalDao) : LocalStore {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun readDemo(): Snapshot? = withContext(Dispatchers.Default) {
        dao.read("demo")?.let { json.decodeFromString(Snapshot.serializer(), it) }
    }

    override suspend fun saveDemo(value: Snapshot) = withContext(Dispatchers.Default) {
        // One atomic row keeps tasks, entries, metrics and the update time consistent.
        dao.put(LocalValue("demo", json.encodeToString(Snapshot.serializer(), value)))
    }

    override suspend fun theme(): String? = dao.read("theme")

    override suspend fun saveTheme(value: String) = dao.put(LocalValue("theme", value))
}
