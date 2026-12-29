package es.meridiano.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val demoUser = User(1, "Inés Vega", "ines@example.invalid", "member")

// demo.json supplies the graph, hours, rates and workflow. Only the localised copy
// and attributes missing from the example are supplied by the app.
private data class Details(
    val title: String, val description: String, val owner: Long, val sprint: Long,
    val priority: String = "medium", val dueIn: Int? = null, val note: String? = null,
)

private val translations = mapOf(
    "Design" to Details(
        "Diseño", "Preparar los iconos y las capturas para las fichas de las tiendas.",
        owner = 2, sprint = 1, note = "Iconos y capturas",
    ),
    "Deploy API" to Details(
        "Desplegar API",
        "Revisar el despliegue en producción y comprobar que el inicio de sesión responde antes de validar las apps.",
        owner = 1, sprint = 1, priority = "urgent", dueIn = 0, note = "Despliegue inicial",
    ),
    "Check Android" to Details(
        "Validar Android", "Instalar la versión candidata en Android y probar el acceso y las notificaciones.",
        owner = 3, sprint = 2, priority = "high", dueIn = 1,
    ),
    "Check iOS" to Details(
        "Validar iOS", "Probar la versión candidata en iPhone y verificar la sincronización con la API.",
        owner = 1, sprint = 2, priority = "high", dueIn = 1,
    ),
    "Release to stores" to Details(
        "Publicar en tiendas", "Enviar las versiones validadas a Google Play y App Store y revisar las fichas públicas.",
        owner = 2, sprint = 2, dueIn = 2,
    ),
)

@Serializable
private data class Export(
    val version: Int,
    val project: ExportProject,
    val issues: List<ExportIssue>,
    val dependencies: List<ExportDependency>,
    @SerialName("time_entries") val entries: List<ExportEntry>,
)

@Serializable
private data class ExportProject(
    val key: String, val name: String, val budget: Amount,
    @SerialName("hourly_cost") val rate: Amount,
)

@Serializable
private data class ExportIssue(
    val key: String, val title: String, val status: String,
    @SerialName("estimate_hours") val estimate: Amount,
)

@Serializable
private data class ExportDependency(
    @SerialName("issue_key") val issue: String,
    @SerialName("depends_on_key") val parent: String,
)

@Serializable
private data class ExportEntry(
    @SerialName("issue_key") val issue: String,
    @SerialName("work_date") val date: String,
    val hours: Amount,
    @SerialName("hourly_cost") val rate: Amount,
    val note: String? = null,
)

fun demoWorkspace(): Workspace {
    val data = Json { ignoreUnknownKeys = true }.decodeFromString(Export.serializer(), DEMO)
    require(data.version == 1)
    val project = with(data.project) {
        val label = if (name == "Spring release") "Lanzamiento de la app" else name
        Project(1, key, label, "manager", budget, rate)
    }
    val details = data.issues.associate { it.key to translations[it.title] }
    val start = LocalDate.parse(today())
    val issues = data.issues.mapIndexed { index, task ->
        val extra = details[task.key]
        Issue(
            id = index + 1L, key = task.key, title = extra?.title ?: task.title, status = task.status,
            estimateHours = task.estimate, priority = extra?.priority ?: "medium", description = extra?.description,
            assigneeId = extra?.owner, sprintId = extra?.sprint,
            dueDate = extra?.dueIn?.let { (start + DatePeriod(days = it)).toString() },
        )
    }
    val byKey = issues.associateBy { it.key }
    val edges = data.dependencies.map {
        // Preserve invalid references outside the ID space so ranking() can warn.
        Dependency(byKey[it.issue]?.id ?: 0L, byKey[it.parent]?.id ?: 0L)
    }
    val entries = data.entries.mapIndexed { index, entry ->
        val issue = byKey.getValue(entry.issue)
        val note = entry.note ?: details[entry.issue]?.note
        TimeEntry(index + 1L, issue.id, issue.assigneeId, entry.hours, entry.date, entry.rate, note)
    }
    return Workspace(
        project, issues.withTotals(entries),
        listOf(Sprint(1, "Preparación"), Sprint(2, "Publicación")),
        listOf(
            Member(demoUser.id, demoUser.name, "manager"),
            Member(2, "Lía Molina", "editor"),
            Member(3, "Nico Sol", "editor"),
        ),
        entries.sortedByDescending { it.workDate }, edges, localMetrics(project, issues, entries),
    )
}

private val statuses = listOf("todo", "in_progress", "review", "done")

// Inputs are hundredths. Sum hours × historical rate at scale 4 and round once, half up.
internal fun localMetrics(project: Project, issues: List<Issue>, entries: List<TimeEntry>): Metrics {
    val cost = (entries.sumOf { it.hours * it.hourlyCost } + 50L) / 100L
    val profit = project.revenue - cost
    val margin = if (project.revenue > 0) {
        val half = project.revenue / 2
        (profit * 10_000L + if (profit < 0) -half else half) / project.revenue
    } else null
    return Metrics(
        estimatedHours = issues.sumOf { it.estimateHours },
        actualHours = entries.sumOf { it.hours },
        cost = cost, budget = project.budget, revenue = project.revenue,
        profit = profit, marginPercent = margin, budgetVariance = cost - project.budget,
        statusCounts = statuses.associateWith { status -> issues.count { it.status == status } },
    )
}

private fun List<Issue>.withTotals(entries: List<TimeEntry>): List<Issue> {
    val totals = entries.groupBy { it.issueId }.mapValues { (_, rows) -> rows.sumOf { it.hours } }
    return map { it.copy(actualHours = totals[it.id] ?: 0L) }
}

private fun Workspace.withEntries(entries: List<TimeEntry>) = copy(
    issues = issues.withTotals(entries),
    timeEntries = entries.sortedWith(compareByDescending<TimeEntry> { it.workDate }.thenByDescending { it.id }),
    metrics = localMetrics(project, issues, entries),
)

fun Workspace.changeStatus(issueId: Long, status: String): Workspace {
    require(canEdit(project, demoUser) && status in statuses)
    val current = issues.single { it.id == issueId }
    if (current.status == status) return this
    // A status-only PATCH in IssueController moves the task to the end of the destination.
    val updated = issues.filterNot { it.id == issueId } + current.copy(status = status)
    return copy(issues = updated, metrics = localMetrics(project, updated, timeEntries))
}

fun Workspace.logTime(issueId: Long, hours: Long, date: String, note: String = ""): Workspace {
    require(canEdit(project, demoUser) && issues.any { it.id == issueId })
    require(entryErrors(formatNumber(hours), date, note).isEmpty())
    val next = (timeEntries.maxOfOrNull { it.id } ?: 0L) + 1L
    val row = TimeEntry(next, issueId, demoUser.id, hours, date, project.hourlyCost, note.trim())
    return withEntries(timeEntries + row)
}

fun Workspace.removeEntry(entryId: Long): Workspace {
    val entry = timeEntries.single { it.id == entryId }
    require(canDelete(project, demoUser, entry))
    return withEntries(timeEntries - entry)
}
