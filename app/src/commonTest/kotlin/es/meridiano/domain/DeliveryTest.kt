package es.meridiano.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class DeliveryTest {
    private val initial = demoWorkspace()

    @Test
    fun demoJourneyWithPersistenceRoundTripAndReset() {
        val api = initial.issues.single { it.key == "APP-2" }
        val android = initial.issues.single { it.key == "APP-3" }
        val ios = initial.issues.single { it.key == "APP-4" }
        val release = initial.issues.single { it.key == "APP-5" }
        assertEquals(listOf(Impact(api, affected = 3, immediate = 2)), initial.ranking().items)
        assertNull(initial.ranking().warning)
        assertEquals(listOf(android, ios), initial.dependents(api.id))
        assertEquals(listOf(android, ios), initial.requirements(release.id))
        with(initial.metrics) {
            assertEquals(650L, actualHours)
            assertEquals(1200L, estimatedHours)
            assertEquals(29500L, cost)
            assertEquals(70500L, budget - cost)
            assertNull(marginPercent)
        }

        val deployed = initial.changeStatus(api.id, "done")
        assertEquals(listOf(Impact(android, 1, 0), Impact(ios, 1, 0)), deployed.ranking().items)
        val checked = deployed.changeStatus(android.id, "done")
        assertEquals(listOf(Impact(ios, 1, 1)), checked.ranking().items)
        val logged = checked.logTime(ios.id, parseHours("1,5")!!, today(), "Prueba en dispositivo")
        val stored = Json.encodeToString(Workspace.serializer(), logged)
        val restored = Json.decodeFromString(Workspace.serializer(), stored)
        assertEquals(logged, restored)
        with(restored.metrics) {
            assertEquals(800L, actualHours)
            assertEquals(37000L, cost)
            assertEquals(63000L, budget - cost)
        }
        assertEquals(150L, restored.issues.single { it.id == ios.id }.actualHours)
        val entry = restored.timeEntries.single { it.issueId == ios.id }
        assertEquals(initial.project.hourlyCost, entry.hourlyCost)
        assertEquals(demoUser.id, entry.userId)
        val deleted = restored.removeEntry(entry.id)
        assertEquals(checked.metrics, deleted.metrics)
        assertEquals(checked.issues, deleted.issues)
        assertEquals(initial, demoWorkspace())
    }

    @Test
    fun completedTasksStopPropagation() {
        val workspace = initial.changeStatus(3, "done").changeStatus(4, "done")
        assertTrue(workspace.ranking().items.isEmpty())
        assertNull(workspace.ranking().warning)
    }

    @Test
    fun largerImpactBeatsAOneStepReleaseAndImmediateCountBreaksTies() {
        val edge = initial.dependencies.first()
        fun depends(child: Long, parent: Long) = edge.copy(issueId = child, dependsOnId = parent)
        val tasks = initial.issues.map { it.copy(status = "todo") }
        val equalReach = initial.copy(
            issues = tasks,
            dependencies = listOf(depends(4, 3), depends(5, 1), depends(5, 2)),
        )
        // Each candidate reaches one task. Only APP-3 immediately releases it.
        assertEquals(listOf(3L, 1L, 2L), equalReach.ranking().items.map { it.issue.id })
        val longer = equalReach.copy(dependencies = equalReach.dependencies + depends(4, 1))
        assertEquals(Impact(tasks.first(), 2, 0), longer.ranking().items.first())
    }

    @Test
    fun graphWarningsDoNotLoseTheRestOfTheSummary() {
        val edge = initial.dependencies.first()
        val invalid = listOf(
            edge,
            edge.copy(dependsOnId = 99L),
            edge.copy(issueId = 88L),
            edge.copy(issueId = 1L, dependsOnId = 5L), // cycle spanning a completed task
        )
        for (extra in invalid) {
            val workspace = initial.copy(dependencies = initial.dependencies + extra)
            assertNotNull(workspace.ranking().warning)
            assertTrue(workspace.ranking().items.isEmpty())
            assertEquals(29500L, workspace.metrics.cost)
        }
    }
}
