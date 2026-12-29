package es.meridiano.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import es.meridiano.data.*
import es.meridiano.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

enum class Theme(val label: String) { SYSTEM("Automático"), LIGHT("Claro"), DARK("Oscuro") }

data class Draft(
    val issueId: Long,
    val hours: String = "",
    val date: String = today(),
    val note: String = "",
    val uncertain: Boolean = false,
)

data class Screen(
    val theme: Theme = Theme.SYSTEM,
    val server: String = "",
    val showConnection: Boolean = false,
    val user: User? = null,
    val demo: Boolean = false,
    val projects: List<Project> = emptyList(),
    val selected: Long? = null,
    val snapshot: Snapshot? = null,
    val drafts: Map<Long, Draft> = emptyMap(),
    val busy: Boolean = false,
    val offline: Boolean = false,
    val message: String? = null,
    val fields: Map<String, String> = emptyMap(),
    val confirmation: Draft? = null,
    val revision: Int = 0,
) {
    val workspace get() = snapshot?.workspace
    val editable get() = user != null && workspace?.let { canEdit(it.project, user) } == true
}

private fun stamp() = Clock.System.now().toLocalDateTime(TimeZone.of("Europe/Madrid")).let {
    dateEs(it.date.toString()) + " · " + it.time.toString().take(5)
}

// Belongs exclusively to the current authenticated session. Never written to the demo DB.
private class SessionCache {
    val data = mutableMapOf<Long, Snapshot>()
    val drafts = mutableMapOf<Long, Map<Long, Draft>>()
    fun revoke(id: Long) {
        data.remove(id)
        drafts.remove(id)
    }
}

class ProjectModel(
    private val store: LocalStore,
    val debug: Boolean,
    private val connect: (String) -> Remote,
) : ViewModel() {
    private val mutable = MutableStateFlow(Screen())
    val state = mutable.asStateFlow()
    private var s: Screen
        get() = mutable.value
        set(value) { mutable.value = value }
    private var remote: Remote? = null
    private var cache = SessionCache()

    init {
        viewModelScope.launch {
            val name = runCatching { store.theme() }.getOrNull()
            Theme.entries.find { it.name == name }?.let { s = s.copy(theme = it) }
        }
    }

    // Only one session/project operation may be in flight. All entry points run on Main.
    private fun runOnce(block: suspend () -> Unit) {
        if (s.busy) return
        s = s.copy(busy = true, message = null, fields = emptyMap(), confirmation = null)
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                failure(e)
            } catch (_: Exception) {
                s = s.copy(message = "No se pudo completar la operación local. Vuelve a intentarlo.")
            } finally {
                s = s.copy(busy = false)
            }
        }
    }

    private fun failure(e: ApiError) {
        when (e.status) {
            401, 419 -> clear(e.message)
            403, 404 -> {
                s.selected?.let { cache.revoke(it) }
                s = s.copy(
                    projects = s.projects.filterNot { it.id == s.selected }, selected = null,
                    snapshot = null, drafts = emptyMap(), message = e.message, offline = false,
                )
            }
            else -> s = s.copy(
                message = e.message, fields = e.fields,
                offline = s.offline || (s.user != null && (e.status <= 0 || e.status >= 500)),
            )
        }
    }

    fun dismiss() { s = s.copy(message = null, fields = emptyMap()) }
    fun theme(value: Theme) = runOnce {
        store.saveTheme(value.name)
        s = s.copy(theme = value)
    }

    fun demo(reset: Boolean = false) = runOnce {
        if (s.user != null && !s.demo) return@runOnce
        val saved = if (reset) null else store.readDemo()
        val snapshot = saved ?: Snapshot(demoWorkspace(), stamp()).also { store.saveDemo(it) }
        val project = snapshot.workspace.project
        cache = SessionCache()
        s = Screen(
            theme = s.theme, server = s.server, user = demoUser, demo = true, busy = true,
            projects = listOf(project), selected = project.id, snapshot = snapshot, revision = s.revision + 1,
        )
    }

    fun login(server: String, email: String, password: String) = runOnce {
        if (s.user != null) return@runOnce
        val origin = try { serverOrigin(server, debug) } catch (e: IllegalArgumentException) {
            s = s.copy(message = e.message)
            return@runOnce
        }
        val api = connect(origin)
        val user = try { api.login(email, password) } catch (e: Exception) {
            api.close()
            throw e
        }
        remote = api
        s = s.copy(server = origin, user = user)
        refreshProjects(api)
    }

    private suspend fun refreshProjects(api: Remote) {
        val user = api.me()
        if (!user.active || user.id != s.user?.id) throw ApiError(401)
        val projects = api.projects()
        val ids = projects.map { it.id }.toSet()
        cache.data.keys.toList().filterNot(ids::contains).forEach(cache::revoke)
        s = s.copy(user = user, projects = projects)
        val id = s.selected?.takeIf(ids::contains) ?: projects.firstOrNull()?.id
        if (id == null) {
            s = s.copy(selected = null, snapshot = null, drafts = emptyMap(), offline = false)
        } else load(api, id)
    }

    fun refresh() = runOnce { remote?.let { refreshProjects(it) } }
    fun select(id: Long) = runOnce {
        if (s.projects.any { it.id == id }) remote?.let { load(it, id) }
    }

    private suspend fun load(api: Remote, id: Long) {
        if (s.selected != id) {
            s = s.copy(
                selected = id, snapshot = cache.data[id], drafts = cache.drafts[id].orEmpty(),
                offline = true, revision = s.revision + 1,
            )
        }
        val workspace = api.workspace(id)
        val current = Snapshot(workspace, stamp())
        cache.data[id] = current
        val drafts = s.drafts.filterKeys { key -> workspace.issues.any { it.id == key } }
        cache.drafts[id] = drafts
        s = s.copy(snapshot = current, drafts = drafts, offline = false)
    }

    private fun clear(message: String? = null) {
        remote?.close()
        remote = null
        cache = SessionCache()
        s = Screen(theme = s.theme, server = s.server, message = message, busy = s.busy)
    }

    fun logout(nextServer: String? = null) = runOnce {
        val origin = nextServer?.let {
            try { serverOrigin(it, debug) } catch (e: IllegalArgumentException) {
                s = s.copy(message = e.message)
                return@runOnce
            }
        }
        val api = remote
        remote = null
        clear()
        if (origin != null) s = s.copy(server = origin, showConnection = true)
        if (api != null) {
            try {
                withTimeout(5_000) { api.logout() }
            } catch (_: Exception) {
                api.close()
                s = s.copy(message = "Sesión local cerrada. No se pudo confirmar la salida en el servidor.")
            }
        }
    }

    override fun onCleared() { remote?.close() }

    private fun draft(id: Long, value: Draft?) {
        val next = if (value == null) s.drafts - id else s.drafts + (id to value)
        s.selected?.let { cache.drafts[it] = next }
        s = s.copy(drafts = next, confirmation = null)
    }

    fun discard(id: Long) {
        if (!s.busy && (!s.offline || s.drafts[id]?.uncertain != true)) draft(id, null)
    }

    fun saveDraft(value: Draft) {
        if (!s.busy && accepts(value)) {
            draft(value.issueId, value)
            s = s.copy(message = "Borrador guardado en este dispositivo durante la sesión.")
        }
    }

    private fun accepts(value: Draft) = s.editable && !value.uncertain &&
        s.drafts[value.issueId]?.uncertain != true && s.workspace?.issues?.any { it.id == value.issueId } == true

    // Fetch current roles and data BEFORE presenting confirmation, including after offline edits.
    fun prepare(value: Draft) = runOnce {
        if (!accepts(value)) return@runOnce
        val errors = entryErrors(value.hours, value.date, value.note)
        if (errors.isNotEmpty()) {
            s = s.copy(fields = errors)
            return@runOnce
        }
        draft(value.issueId, value)
        val project = s.selected
        remote?.let { refreshProjects(it) }
        if (s.selected == project && accepts(value)) s = s.copy(confirmation = value)
        else s = s.copy(message = "La tarea o tus permisos han cambiado. Revisa el proyecto.")
    }

    fun cancelConfirmation() { s = s.copy(confirmation = null) }

    fun submit() {
        val value = s.confirmation ?: return
        if (!accepts(value) || s.offline) return
        val amount = parseHours(value.hours) ?: return
        mutate(
            local = { logTime(value.issueId, amount, value.date, value.note) },
            request = { addTime(it, value.issueId, amount, value.date, value.note) },
            entry = value,
        )
    }

    fun status(id: Long, status: String) {
        val issue = s.workspace?.issues?.find { it.id == id } ?: return
        if (s.editable && status != issue.status)
            mutate({ changeStatus(id, status) }, { changeStatus(it, id, status) })
    }

    fun delete(id: Long) {
        val workspace = s.workspace ?: return
        val entry = workspace.timeEntries.find { it.id == id } ?: return
        if (canDelete(workspace.project, s.user ?: return, entry))
            mutate({ removeEntry(id) }, { deleteTime(it, id) })
    }

    private fun mutate(
        local: Workspace.() -> Workspace,
        request: suspend Remote.(Long) -> Unit,
        entry: Draft? = null,
    ) = runOnce {
        val workspace = s.workspace ?: return@runOnce
        if (s.offline) return@runOnce
        val api = remote
        val id = workspace.project.id
        if (s.demo) {
            val snapshot = Snapshot(workspace.local(), stamp())
            store.saveDemo(snapshot)
            s = s.copy(snapshot = snapshot)
        } else {
            checkNotNull(api)
            try {
                api.request(id)
            } catch (e: ApiError) {
                if (!e.uncertain) throw e
                if (entry != null) draft(entry.issueId, entry.copy(uncertain = true))
                try {
                    load(api, id)
                } catch (read: ApiError) {
                    if (read.status in listOf(401, 419, 403, 404)) throw read
                    s = s.copy(offline = true)
                }
                s = s.copy(message = "Pendiente de comprobar. Revisa los datos actualizados antes de repetir la operación.")
                return@runOnce
            }
        }
        if (entry != null) draft(entry.issueId, null)
        if (api != null) {
            try {
                load(api, id)
            } catch (read: ApiError) {
                if (read.status in listOf(401, 419, 403, 404)) throw read
                s = s.copy(offline = true, message = "Cambio guardado. Actualiza para ver el resultado.")
                return@runOnce
            }
        }
        if (entry != null) s = s.copy(message = "Parte registrado.")
    }
}
