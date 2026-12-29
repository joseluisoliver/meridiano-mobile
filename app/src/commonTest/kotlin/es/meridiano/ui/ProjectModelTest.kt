package es.meridiano.ui

import es.meridiano.data.ApiError
import es.meridiano.data.LocalStore
import es.meridiano.data.Remote
import es.meridiano.data.Snapshot
import es.meridiano.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.*
import kotlin.test.*

private class MemoryStore : LocalStore {
    var saved: Snapshot? = null
    var style: String? = null
    override suspend fun readDemo() = saved
    override suspend fun saveDemo(value: Snapshot) { saved = value }
    override suspend fun theme() = style
    override suspend fun saveTheme(value: String) { style = value }
}

/** The two projects deliberately share task IDs to catch unscoped drafts and snapshots. */
private class Server(override val origin: String, var account: User = demoUser) : Remote {
    private val example = demoWorkspace()
    private val second = example.copy(project = example.project.copy(id = 2L, name = "Otro proyecto"))
    val data = mutableMapOf(1L to example, 2L to second)
    var readError: ApiError? = null
    var writeError: ApiError? = null
    var loseResponse = false
    var latency = 0L
    var writes = 0
    var closed = false

    override suspend fun login(email: String, password: String) = account
    override suspend fun me() = account
    override suspend fun projects() = data.values.map { it.project }
    override suspend fun workspace(projectId: Long): Workspace {
        delay(latency)
        readError?.let { throw it }
        return data.getValue(projectId)
    }

    override suspend fun addTime(projectId: Long, issueId: Long, hours: Long, date: String, note: String) {
        writes++
        delay(latency)
        writeError?.let { throw it }
        data[projectId] = data.getValue(projectId).logTime(issueId, hours, date, note)
        if (loseResponse) {
            readError = ApiError(0)
            throw ApiError(0, uncertain = true)
        }
    }

    override suspend fun changeStatus(projectId: Long, issueId: Long, status: String) {
        writes++
        data[projectId] = data.getValue(projectId).changeStatus(issueId, status)
    }

    override suspend fun deleteTime(projectId: Long, entryId: Long) {
        writes++
        data[projectId] = data.getValue(projectId).removeEntry(entryId)
    }

    override suspend fun logout() = close()
    override fun close() { closed = true }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectModelTest {
    private val store = MemoryStore()
    private var server = Server("https://a.example.test")
    private val part = Draft(4, "1,5", note = "Prueba")
    private lateinit var model: ProjectModel
    private val screen get() = model.state.value

    private fun scenario(connected: Boolean = true, test: TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            model = ProjectModel(store, debug = false) { origin ->
                check(connected && server.origin == origin)
                server
            }
            if (connected) model.login(server.origin, server.account.email, "test")
            advanceUntilIdle()
            test()
            advanceUntilIdle()
            assertFalse(screen.busy)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun demoJourneyPersistsLocallyAndResetsWithoutNetwork() = scenario(connected = false) {
        model.demo()
        advanceUntilIdle()
        assertTrue(screen.demo)
        assertEquals(2L, screen.workspace!!.ranking().items.first().issue.id)
        model.status(2, "done")
        advanceUntilIdle()
        assertEquals(listOf(0, 0), screen.workspace!!.ranking().items.map { it.immediate })
        model.status(3, "done")
        advanceUntilIdle()
        assertEquals(4L, screen.workspace!!.ranking().items.single().issue.id)
        model.prepare(part)
        advanceUntilIdle()
        assertEquals(part, screen.confirmation)
        model.submit()
        model.submit()
        advanceUntilIdle()
        val saved = screen.snapshot!!
        assertEquals(800L, saved.workspace.metrics.actualHours)
        assertEquals(37000L, saved.workspace.metrics.cost)
        assertEquals(-63000L, saved.workspace.metrics.budgetVariance)
        assertEquals(saved, store.saved)
        model.logout()
        advanceUntilIdle()
        model.demo()
        advanceUntilIdle()
        assertEquals(saved, screen.snapshot)
        model.demo(reset = true)
        advanceUntilIdle()
        assertEquals(demoWorkspace(), screen.workspace)
        assertEquals(0, server.writes)
    }

    @Test
    fun offlineDraftRequiresRefreshedPermissionsAndExplicitConfirmation() = scenario {
        val saved = screen.snapshot
        server.readError = ApiError(0)
        model.refresh()
        advanceUntilIdle()
        assertTrue(screen.offline)
        assertEquals(saved, screen.snapshot)
        model.saveDraft(part)
        model.status(2, "done")
        advanceUntilIdle()
        model.delete(1)
        advanceUntilIdle()
        assertEquals(0, server.writes)
        assertEquals(part, screen.drafts[4L])

        val full = server.data.getValue(1L)
        server.data[1] = full.copy(project = full.project.copy(role = "viewer"))
        server.readError = null
        model.prepare(part)
        advanceUntilIdle()
        assertFalse(screen.editable)
        assertNull(screen.confirmation)
        assertFalse(screen.offline)
        server.data[1] = full
        model.refresh()
        advanceUntilIdle()
        model.prepare(part)
        advanceUntilIdle()
        assertEquals(0, server.writes)
        assertEquals(part, screen.confirmation)
        model.cancelConfirmation()
        model.submit()
        advanceUntilIdle()
        assertEquals(0, server.writes)
        model.prepare(part)
        advanceUntilIdle()
        server.latency = 500
        model.submit()
        runCurrent()
        assertTrue(screen.busy)
        model.submit()
        advanceUntilIdle()
        assertEquals(1, server.writes)
        assertTrue(screen.drafts.isEmpty())
        assertEquals(800L, screen.workspace!!.metrics.actualHours)
        assertNull(store.saved)
    }

    @Test
    fun lostResponseNeverReplaysAndDraftIsLockedUntilVerified() = scenario {
        model.prepare(part)
        advanceUntilIdle()
        server.loseResponse = true
        model.submit()
        advanceUntilIdle()
        assertTrue(screen.offline)
        assertTrue(screen.drafts.getValue(4L).uncertain)
        model.discard(4)
        assertTrue(screen.drafts.containsKey(4L))
        server.readError = null
        model.refresh()
        advanceUntilIdle()
        assertEquals(800L, screen.workspace!!.metrics.actualHours)
        model.saveDraft(part)
        model.prepare(part)
        advanceUntilIdle()
        assertNull(screen.confirmation)
        model.submit()
        advanceUntilIdle()
        assertEquals(1, server.writes)
        model.discard(4)
        assertTrue(screen.drafts.isEmpty())
    }

    @Test
    fun fieldErrorsPreserveInputButRevocationDropsPrivateData() = scenario {
        model.prepare(part.copy(hours = "24,01"))
        advanceUntilIdle()
        assertNotNull(screen.fields["hours"])
        assertNull(screen.confirmation)
        model.prepare(part)
        advanceUntilIdle()
        server.writeError = ApiError(422, fields = mapOf("note" to "Nota demasiado larga"))
        model.submit()
        advanceUntilIdle()
        assertEquals("Nota demasiado larga", screen.fields["note"])
        assertEquals(part, screen.drafts[4L])
        server.readError = ApiError(403)
        model.refresh()
        advanceUntilIdle()
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())
        assertFalse(screen.projects.any { it.id == 1L })
        server.readError = ApiError(0)
        model.refresh()
        advanceUntilIdle()
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())
    }

    @Test
    fun projectSwitchScopesCacheAndSerializesConcurrentRequests() = scenario {
        val original = screen.snapshot
        model.saveDraft(part)
        server.latency = 100
        model.select(2)
        runCurrent()
        assertTrue(screen.busy)
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())
        model.select(1)
        advanceUntilIdle()
        assertEquals(2L, screen.workspace?.project?.id)
        model.saveDraft(part.copy(hours = "3"))
        server.readError = ApiError(0)
        model.select(1)
        advanceUntilIdle()
        assertEquals(original, screen.snapshot)
        assertEquals(part, screen.drafts[4L])
    }

    @Test
    fun onlyAValidServerChangeEndsTheSessionAndClearsPrivateData() = scenario {
        model.saveDraft(part)
        model.logout("http://server.example.test")
        advanceUntilIdle()
        assertFalse(server.closed)
        assertEquals(part, screen.drafts[4L])
        model.logout("https://NEW.example.test/")
        advanceUntilIdle()
        assertTrue(server.closed)
        assertEquals("https://new.example.test", screen.server)
        assertTrue(screen.showConnection)
        assertNull(screen.user)
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())
    }

    @Test
    fun logoutAccountChangeAndExpiryPurgeTheSession() = scenario {
        model.saveDraft(part)
        model.logout()
        advanceUntilIdle()
        assertTrue(server.closed)
        assertNull(screen.user)
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())

        val other = demoUser.copy(id = 8, name = "Luz", email = "luz@example.invalid")
        server = Server("https://b.example.test", other)
        server.readError = ApiError(0)
        model.login(server.origin, other.email, "test")
        advanceUntilIdle()
        assertEquals(other, screen.user)
        assertNull(screen.snapshot)
        assertTrue(screen.drafts.isEmpty())
        server.readError = null
        model.refresh()
        advanceUntilIdle()
        model.saveDraft(part)
        server.account = demoUser
        model.refresh()
        advanceUntilIdle()
        assertTrue(server.closed)
        assertNull(screen.user)
        assertTrue(screen.drafts.isEmpty())
        assertNull(screen.snapshot)
        assertNull(store.saved)
    }
}
