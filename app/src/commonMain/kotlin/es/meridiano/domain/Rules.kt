package es.meridiano.domain

import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private fun isManager(project: Project, user: User) =
    project.role == "manager" || user.role == "admin"

fun canEdit(project: Project, user: User): Boolean =
    isManager(project, user) || project.role == "editor"

fun canDelete(project: Project, user: User, entry: TimeEntry): Boolean =
    isManager(project, user) || (project.role == "editor" && entry.userId == user.id)

fun Workspace.filterIssues(
    query: String = "",
    sprintId: Long? = null,
    assigneeId: Long? = null,
): List<Issue> {
    val term = query.trim()
    return issues.filter { issue ->
        (sprintId == null || issue.sprintId == sprintId) &&
            (assigneeId == null || issue.assigneeId == assigneeId) &&
            (issue.key.contains(term, ignoreCase = true) || issue.title.contains(term, ignoreCase = true))
    }
}

fun today(zone: String = "Europe/Madrid"): String =
    Clock.System.now().toLocalDateTime(TimeZone.of(zone)).date.toString()

private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

private fun validDate(date: String): Boolean =
    datePattern.matches(date) && date >= "0001-01-01" && runCatching { LocalDate.parse(date) }.isSuccess

private val hourPattern = Regex("([0-9]{1,2})(?:[,.]([0-9]{1,2}))?")

/** Hundredths of an hour, never minutes or a floating-point approximation. */
fun parseHours(raw: String): Long? {
    val match = hourPattern.matchEntire(raw.trim()) ?: return null
    val (integer, fraction) = match.destructured
    val hundredths = integer.toLong() * 100 + fraction.padEnd(2, '0').toLong()
    return hundredths.takeIf { it in 1L..2400L }
}

fun entryErrors(
    hours: String,
    date: String,
    note: String,
    maxDate: String = today(),
): Map<String, String> = buildMap {
    if (parseHours(hours) == null) {
        put("hours", "Indica entre 0,01 y 24 horas con un máximo de dos decimales.")
    }
    when {
        !validDate(date) -> put("work_date", "Escribe una fecha válida en formato AAAA-MM-DD.")
        date > maxDate -> put("work_date", "La fecha no puede ser posterior al " + dateEs(maxDate) + ".")
    }
    // Laravel counts Unicode code points. A surrogate pair is a single character.
    if (note.count { !it.isLowSurrogate() } > 2_000) {
        put("note", "La nota admite un máximo de 2.000 caracteres.")
    }
}

fun formatNumber(value: Long): String {
    val digits = value.toString().removePrefix("-").padStart(3, '0')
    val integer = digits.dropLast(2).reversed().chunked(3).joinToString(".").reversed()
    val decimal = digits.takeLast(2).trimEnd('0')
    return buildString {
        if (value < 0) append('-')
        append(integer)
        if (decimal.isNotEmpty()) append(',').append(decimal)
    }
}

fun euros(value: Long): String = formatNumber(value) + "\u00A0€"

fun dateEs(iso: String): String {
    val date = iso.take(10)
    return if (validDate(date)) date.split('-').asReversed().joinToString("/") else iso
}
