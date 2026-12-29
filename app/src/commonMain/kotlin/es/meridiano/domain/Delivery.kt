package es.meridiano.domain

data class Impact(val issue: Issue, val affected: Int, val immediate: Int)

data class Ranking(val items: List<Impact>, val warning: String? = null)

fun Workspace.requirements(issueId: Long): List<Issue> {
    val ids = dependencies.filter { it.issueId == issueId }.map { it.dependsOnId }.toSet()
    return issues.filter { it.id in ids }
}

fun Workspace.dependents(issueId: Long): List<Issue> {
    val ids = dependencies.filter { it.dependsOnId == issueId }.map { it.issueId }.toSet()
    return issues.filter { it.id in ids }
}

/** Detect cycles across the complete graph, even if they involve completed tasks. */
private fun hasCycle(needs: Map<Long, Set<Long>>, children: Map<Long, Set<Long>>): Boolean {
    val degree = needs.mapValues { it.value.size }.toMutableMap()
    val queue = ArrayDeque(degree.filterValues { it == 0 }.keys)
    var visited = 0
    while (queue.isNotEmpty()) {
        visited++
        for (child in children.getValue(queue.removeFirst())) {
            val remaining = degree.getValue(child) - 1
            degree[child] = remaining
            if (remaining == 0) queue.addLast(child)
        }
    }
    return visited != needs.size
}

/**
 * Equivalent to tools/delivery_report.py. Traverse only from actionable prerequisites,
 * keeping one visited set at a time to avoid storing the whole transitive closure.
 */
fun Workspace.ranking(): Ranking {
    val needs = issues.associate { it.id to mutableSetOf<Long>() }
    val children = issues.associate { it.id to mutableSetOf<Long>() }
    if (needs.size != issues.size) return Ranking(emptyList(), "Hay identificadores de tarea repetidos.")
    for (edge in dependencies) {
        if (edge.issueId !in needs || edge.dependsOnId !in children) {
            return Ranking(emptyList(), "Una dependencia hace referencia a una tarea desconocida.")
        }
        if (!needs.getValue(edge.issueId).add(edge.dependsOnId)) {
            return Ranking(emptyList(), "Hay una dependencia repetida.")
        }
        children.getValue(edge.dependsOnId).add(edge.issueId)
    }
    if (hasCycle(needs, children)) {
        return Ranking(emptyList(), "Se ha detectado un ciclo entre las dependencias.")
    }

    val pending = issues.filter { it.status != "done" }.associateBy { it.id }
    val remaining = needs.mapValues { (_, parents) -> parents.count { it in pending } }
    val candidates = pending.values.filter { remaining.getValue(it.id) == 0 }
    val impacts = candidates.mapNotNull { root ->
        val direct = children.getValue(root.id).filter { it in pending }
        if (direct.isEmpty()) return@mapNotNull null
        val immediate = direct.count { remaining.getValue(it) == 1 }
        val affected = direct.toMutableSet()
        val queue = ArrayDeque(direct)
        while (queue.isNotEmpty()) {
            for (child in children.getValue(queue.removeFirst())) {
                if (child in pending && affected.add(child)) queue.addLast(child)
            }
        }
        Impact(root, affected.size, immediate)
    }
    return Ranking(
        impacts.sortedWith(
            compareByDescending<Impact> { it.affected }
                .thenByDescending { it.immediate }
                .thenBy { it.issue.key },
        )
    )
}
