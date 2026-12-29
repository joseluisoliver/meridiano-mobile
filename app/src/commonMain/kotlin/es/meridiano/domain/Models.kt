package es.meridiano.domain

import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*

/** Numeric fields use hundredths throughout, including in the local repository. */
object Decimal : KSerializer<Long> {
    override val descriptor = PrimitiveSerialDescriptor("Decimal", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Long {
        val raw = (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.content
        val parts = raw.removePrefix("-").split('.')
        require(parts.size <= 2 && parts[0].isNotEmpty())
        val fraction = parts.getOrElse(1) { "" }
        require(fraction.drop(2).all { it == '0' })
        return (if (raw.startsWith('-')) "-" else "").plus(parts.first())
            .plus(fraction.take(2).padEnd(2, '0')).toLong()
    }

    override fun serialize(encoder: Encoder, value: Long) {
        val digits = value.toString().removePrefix("-").padStart(3, '0')
        encoder.encodeString((if (value < 0) "-" else "") + digits.dropLast(2) + "." + digits.takeLast(2))
    }
}

typealias Amount = @Serializable(with = Decimal::class) Long

@Serializable
data class User(val id: Long, val name: String, val email: String, val role: String, val active: Boolean = true)

@Serializable
data class Project(
    val id: Long, val key: String, val name: String, val role: String,
    val budget: Amount, @SerialName("hourly_cost") val hourlyCost: Amount,
    val revenue: Amount = 0, val description: String? = null,
)

@Serializable
data class Member(
    @SerialName("user_id") val userId: Long, val name: String,
    val role: String, val active: Boolean = true,
)

@Serializable
data class Sprint(val id: Long, val name: String)

@Serializable
data class Issue(
    val id: Long, val key: String, val title: String, val status: String,
    @SerialName("estimate_hours") val estimateHours: Amount,
    @SerialName("actual_hours") val actualHours: Amount = 0,
    val type: String = "task", val priority: String = "medium",
    val description: String? = null,
    @SerialName("parent_id") val parentId: Long? = null,
    @SerialName("assignee_id") val assigneeId: Long? = null,
    @SerialName("sprint_id") val sprintId: Long? = null,
    @SerialName("due_date") val dueDate: String? = null,
)

@Serializable
data class Dependency(@SerialName("issue_id") val issueId: Long, @SerialName("depends_on_id") val dependsOnId: Long)

@Serializable
data class TimeEntry(
    val id: Long,
    @SerialName("issue_id") val issueId: Long,
    @SerialName("user_id") val userId: Long?,
    val hours: Amount,
    @SerialName("work_date") val workDate: String,
    @SerialName("hourly_cost") val hourlyCost: Amount,
    val note: String? = null,
)

@Serializable
data class Metrics(
    @SerialName("estimated_hours") val estimatedHours: Amount,
    @SerialName("actual_hours") val actualHours: Amount,
    val cost: Amount, val budget: Amount, val revenue: Amount, val profit: Amount,
    @SerialName("margin_percent") @Serializable(with = Decimal::class) val marginPercent: Long? = null,
    @SerialName("budget_variance") val budgetVariance: Amount,
    @SerialName("status_counts") val statusCounts: Map<String, Int>,
)

@Serializable
data class Workspace(
    val project: Project, val issues: List<Issue>, val sprints: List<Sprint>, val members: List<Member>,
    @SerialName("time_entries") val timeEntries: List<TimeEntry>,
    val dependencies: List<Dependency>, val metrics: Metrics,
)
