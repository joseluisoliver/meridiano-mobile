package es.meridiano.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class RulesTest {
    private val w = demoWorkspace()

    @Test
    fun projectRoleAndOwnership() {
        val viewer = w.project.copy(role = "viewer")
        val editor = w.project.copy(role = "editor")
        val manager = w.project.copy(role = "manager")
        val admin = demoUser.copy(role = "admin")
        val own = w.timeEntries.single { it.userId == demoUser.id }
        val other = w.timeEntries.single { it.userId != demoUser.id }
        assertFalse(canEdit(viewer, demoUser))
        assertFalse(canDelete(viewer, demoUser, own))
        assertTrue(canEdit(editor, demoUser))
        assertTrue(canDelete(editor, demoUser, own))
        assertFalse(canDelete(editor, demoUser, other))
        assertFalse(canDelete(editor, demoUser, other.copy(userId = null)))
        assertTrue(canEdit(manager, demoUser))
        assertTrue(canDelete(manager, demoUser, other))
        assertTrue(canEdit(viewer, admin))
        assertTrue(canDelete(viewer, admin, other))
    }

    @Test
    fun filtersCombineWithoutReordering() {
        val custom = w.copy(issues = w.issues.reversed())
        assertEquals(custom.issues, custom.filterIssues())
        assertEquals(listOf(4L, 3L), custom.filterIssues(" VALIdar ").map { it.id })
        assertEquals(listOf(4L), custom.filterIssues("app-", 2, demoUser.id).map { it.id })
        assertTrue(custom.filterIssues("ios", 1).isEmpty())
    }

    @Test
    fun decimalValidationAndFormatting() {
        for (text in listOf("1,5", "1.5", "1,50", " 1.50 ")) assertEquals(150L, parseHours(text))
        assertEquals(1L, parseHours("0,01"))
        assertEquals(2400L, parseHours("24"))
        for (text in listOf("", " ", "0", "24.01", "-1", "1,000", "1e1", "1.", "1,2.3", "100")) {
            assertNull(parseHours(text), text)
        }
        assertEquals("1.000\u00A0€", euros(100_000))
        assertEquals("-0,05", formatNumber(-5))
        assertEquals("6,5", formatNumber(650))
        assertEquals("29/02/2024", dateEs("2024-02-29"))
    }

    @Test
    fun validCalendarDateAndLengthByCodePoint() {
        val max = "2024-02-29"
        for (date in listOf("0000-01-01", "2024-03-01", "2023-02-29", "2024-2-2", "2024-04-31", "")) {
            assertNotNull(entryErrors("1", date, "", max)["work_date"], date)
        }
        assertTrue(entryErrors("0,01", max, "🙂".repeat(2000), max).isEmpty())
        assertEquals(
            setOf("work_date", "hours", "note"),
            entryErrors("0", "", "a".repeat(2001), max).keys,
        )
    }

    @Test
    fun historicalRatesAreSummedBeforeRounding() {
        val entries = w.timeEntries.map { it.copy(hours = 25L, hourlyCost = 102L) }
        val project = w.project.copy(budget = 0, hourlyCost = 20000)
        // 0,255 + 0,255 = 0,51. Rounding each row separately would yield 0,52.
        val total = localMetrics(project, w.issues, entries)
        assertEquals(51L, total.cost)
        assertEquals(51L, total.budgetVariance)
        assertEquals(-51L, total.profit)
        assertEquals(26L, localMetrics(project, w.issues, entries.take(1)).cost)
    }

    @Test
    fun incomeAndBudgetAreIndependentAndNullableMarginRoundTrips() {
        for ((revenue, expectedMargin) in listOf(0L to null, 30000L to 167L, 27000L to -926L)) {
            val m = localMetrics(w.project.copy(revenue = revenue), w.issues, w.timeEntries)
            assertEquals(expectedMargin, m.marginPercent)
            assertEquals(-70500L, m.budgetVariance)
            assertEquals(revenue - 29500L, m.profit)
            val json = Json.encodeToString(Metrics.serializer(), m)
            assertEquals(m, Json.decodeFromString(Metrics.serializer(), json))
        }
    }

    @Test
    fun laravelJsonNumbersAreHundredths() {
        val json = """
            {
                "estimated_hours": 12, "actual_hours": 6.5,
                "cost": 295, "budget": 1000, "revenue": 270,
                "profit": -25, "budget_variance": -705,
                "margin_percent": -9.26, "status_counts": {}
            }
        """
        val m = Json.decodeFromString(Metrics.serializer(), json)
        assertEquals(650L, m.actualHours)
        assertEquals(-926L, m.marginPercent)
        assertNull(Json.decodeFromString(Metrics.serializer(), json.replace("-9.26", "null")).marginPercent)
    }
}
