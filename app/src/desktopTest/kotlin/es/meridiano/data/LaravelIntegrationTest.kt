package es.meridiano.data

import es.meridiano.domain.today
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Opt in ONLY against a disposable local Laravel instance loaded with DemoSeeder. */
class LaravelIntegrationTest {
    @Test
    fun localLaravelSession() {
        val url = System.getenv("MERIDIANO_TEST_URL").orEmpty()
        assumeTrue("Requiere Laravel local desechable", url.isNotBlank())
        require(Regex("""http://(localhost|127\.0\.0\.1):[0-9]+""").matches(url))
        val email = checkNotNull(System.getenv("MERIDIANO_TEST_EMAIL"))
        val password = checkNotNull(System.getenv("MERIDIANO_TEST_PASSWORD"))
        val api = LaravelApi(url, OkHttp.create {
            config { retryOnConnectionFailure(false) }
        }, debug = true)

        runBlocking {
            try {
                val user = api.login(email, password)
                assertEquals(user.id, api.me().id)
                val project = api.projects().single { it.key == "ATL" && it.role == "manager" }
                val id = project.id
                val initial = api.workspace(id)
                val issue = initial.issues.last()
                val status = if (issue.status == "done") "review" else "done"
                api.changeStatus(id, issue.id, status)
                try {
                    assertEquals(status, api.workspace(id).issues.single { it.id == issue.id }.status)
                    val invalid = assertFailsWith<ApiError> {
                        api.addTime(id, issue.id, 150, "9999-12-31", "")
                    }
                    assertEquals(422, invalid.status)
                    assertTrue("work_date" in invalid.fields)
                    api.addTime(id, issue.id, 150, today(), "Prueba de integración móvil")
                    val updated = api.workspace(id)
                    val previousIds = initial.timeEntries.map { it.id }.toSet()
                    val entry = updated.timeEntries.single { it.id !in previousIds }
                    try {
                        assertEquals(user.id, entry.userId)
                        assertEquals(project.hourlyCost, entry.hourlyCost)
                        assertEquals(150L, entry.hours)
                        assertEquals(initial.metrics.actualHours + 150L, updated.metrics.actualHours)
                    } finally {
                        api.deleteTime(id, entry.id)
                    }
                } finally {
                    api.changeStatus(id, issue.id, issue.status)
                }
                val restored = api.workspace(id)
                assertEquals(initial.timeEntries, restored.timeEntries)
                assertEquals(initial.metrics, restored.metrics)
                api.logout()
            } finally {
                api.close()
            }
        }
    }
}
