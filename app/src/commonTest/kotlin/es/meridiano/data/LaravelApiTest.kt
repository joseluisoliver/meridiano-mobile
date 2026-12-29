package es.meridiano.data

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.engine.mock.respondRedirect
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

private const val origin = "https://meridiano.test"
private const val csrfHeader = "X-CSRF-TOKEN"
private const val account = """{"user":{"id":8,"name":"Eva","email":"a@example.test","role":"member"},"csrf_token":"authenticated"}"""
private const val project = """{"id":28,"key":"APP","name":"Entrega","role":"editor","budget":1000,"hourly_cost":50,"color":"#6558F5"}"""
private val workspaceJson = """
    {
      "project": $project, "sprints": [], "members": [], "history": [{"user_name": null}],
      "dependencies": [{"id": 11, "project_id": 28, "issue_id": 4, "depends_on_id": 9}],
      "issues": [
        {"id":9,"key":"APP-1","title":"API","status":"review","estimate_hours":4,"assignee_id":null},
        {"id":4,"key":"APP-2","title":"Prueba","status":"todo","estimate_hours":3,"description":null}
      ],
      "time_entries": [
        {"id":77,"issue_id":9,"user_id":null,"hours":1.25,"hourly_cost":40,"note":null,"work_date":"2026-03-16"}
      ],
      "metrics": {
        "estimated_hours":7,"actual_hours":1.25,"cost":50.25,"budget":1000,
        "revenue":0,"profit":-50.25,"margin_percent":null,"budget_variance":-949.75,
        "status_counts":{"todo":1,"in_progress":0,"review":1,"done":0},"hours_by_day":[]
      },
      "future_field": true
    }
""".trimIndent()

private suspend fun HttpRequestData.json() =
    Json.parseToJsonElement(body.toByteArray().decodeToString()).jsonObject

private suspend fun withApi(engine: MockEngine, block: suspend LaravelApi.() -> Unit) {
    val api = LaravelApi(origin, engine)
    try {
        api.block()
    } finally {
        api.close()
    }
}

class LaravelApiTest {
    @Test
    fun completeSessionWithCookieRotationAndHistoricalPrices() = runTest {
        val engine = MockEngine { request ->
            assertEquals("application/json", request.headers[HttpHeaders.Accept])
            if (request.method == HttpMethod.Get) assertNull(request.headers[csrfHeader])
            when (request.url.encodedPath) {
                "/api/csrf" -> {
                    assertNull(request.headers[HttpHeaders.Cookie])
                    respond("""{"token":"initial"}""", headers = headersOf(
                        HttpHeaders.SetCookie, "session=first%3D; Path=/; Secure; HttpOnly; SameSite=Lax"
                    ))
                }
                "/api/login" -> {
                    assertEquals("session=first%3D", request.headers[HttpHeaders.Cookie])
                    assertEquals("initial", request.headers[csrfHeader])
                    assertEquals(ContentType.Application.Json, request.body.contentType?.withoutParameters())
                    assertEquals(setOf("email", "password"), request.json().keys)
                    respond(account, headers = headersOf(HttpHeaders.SetCookie, "session=second; Path=/; HttpOnly"))
                }
                "/api/me" -> {
                    assertEquals("session=second", request.headers[HttpHeaders.Cookie])
                    respondOk(account.replace("authenticated", "renewed"))
                }
                "/api/projects" -> respondOk("[$project]")
                "/api/projects/28/workspace" -> respondOk(workspaceJson)
                "/api/projects/28/issues/4" -> {
                    assertEquals("authenticated", request.headers[csrfHeader])
                    assertEquals("""{"status":"in_progress"}""", request.json().toString())
                    respondOk("{}")
                }
                "/api/projects/28/issues/4/time-entries" -> {
                    assertEquals("renewed", request.headers[csrfHeader])
                    assertEquals("session=second", request.headers[HttpHeaders.Cookie])
                    val body = request.json()
                    assertEquals(setOf("work_date", "hours", "note"), body.keys)
                    assertEquals("1.50", body["hours"].toString())
                    assertEquals("\"2026-03-16\"", body["work_date"].toString())
                    respond("""{"id":77}""", HttpStatusCode.Created)
                }
                "/api/projects/28/time-entries/77", "/api/logout" -> {
                    assertEquals("renewed", request.headers[csrfHeader])
                    respond("", HttpStatusCode.NoContent)
                }
                else -> fail("Ruta inesperada")
            }
        }
        withApi(engine) {
            assertEquals(8L, login("a@example.test", "fixture").id)
            assertEquals(5000L, projects().single().hourlyCost)
            val snapshot = workspace(28)
            assertNull(snapshot.metrics.marginPercent)
            assertEquals(-94975L, snapshot.metrics.budgetVariance)
            assertEquals(5025L, snapshot.metrics.cost)
            assertEquals(listOf(9L, 4L), snapshot.issues.map { it.id })
            assertEquals(9L, snapshot.dependencies.single().dependsOnId)
            assertEquals(4000L, snapshot.timeEntries.single().hourlyCost)
            assertEquals(125L, snapshot.timeEntries.single().hours)
            changeStatus(28, 4, "in_progress")
            assertEquals(8L, me().id)
            addTime(28, 4, 150, "2026-03-16", "Prueba")
            deleteTime(28, 77)
            logout()
        }
        assertEquals(
            listOf("GET", "POST", "GET", "GET", "PATCH", "GET", "POST", "DELETE", "POST"),
            engine.requestHistory.map { it.method.value }
        )
    }

    @Test
    fun retryExactlyOnceAfterExplicit419() = runTest {
        var renewals = 0
        var posts = 0
        val engine = MockEngine { request ->
            if (request.url.encodedPath == "/api/csrf") {
                renewals++
                respondOk("""{"token":"csrf-$renewals"}""")
            } else {
                posts++
                assertEquals("csrf-$posts", request.headers[csrfHeader])
                assertFalse("note" in request.json())
                if (posts == 1) respond("", HttpStatusCode.fromValue(419))
                else respond("{}", HttpStatusCode.Created)
            }
        }
        withApi(engine) { addTime(28, 4, 1, "2026-03-16", "") }
        assertEquals(2, renewals)
        assertEquals(2, posts)
    }

    @Test
    fun second419EndsSession() = runTest {
        val engine = MockEngine { request ->
            if (request.method == HttpMethod.Get) respondOk("""{"token":"csrf"}""")
            else respond("", HttpStatusCode.fromValue(419))
        }
        withApi(engine) {
            val error = assertFailsWith<ApiError> { login("a@example.test", "fixture") }
            assertEquals(419, error.status)
            assertFalse(error.uncertain)
        }
        assertEquals(4, engine.requestHistory.size)
    }

    @Test
    fun noReplayWhenPostResponseIsLost() = runTest {
        var attempts = 0
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/csrf" -> respondOk("""{"token":"csrf"}""")
                "/api/projects/28/workspace" -> respondOk(workspaceJson)
                else -> {
                    attempts++
                    error("Respuesta perdida")
                }
            }
        }
        withApi(engine) {
            val result = assertFailsWith<ApiError> { addTime(28, 4, 150, "2026-03-16", "") }
            assertEquals(0, result.status)
            assertTrue(result.uncertain)
            assertEquals(28L, workspace(28).project.id)
        }
        assertEquals(1, attempts)
    }

    @Test
    fun validationErrorsPreserveFieldAndTranslateDefaultLaravelMessage() = runTest {
        val engine = MockEngine { request ->
            if (request.method == HttpMethod.Get) respondOk("""{"token":"csrf"}""")
            else respond(
                """{"errors":{"hours":["Horas fuera del intervalo."],"work_date":["The work date is invalid."]}}""",
                HttpStatusCode.fromValue(422)
            )
        }
        withApi(engine) {
            val error = assertFailsWith<ApiError> { addTime(28, 4, 150, "2026-03-16", "") }
            assertEquals(422, error.status)
            assertEquals("Horas fuera del intervalo.", error.fields["hours"])
            assertEquals("Revisa la fecha.", error.fields["work_date"])
            assertFalse(error.uncertain)
        }
    }

    @Test
    fun errorsNeedNoJsonResponse() = runTest {
        for (code in listOf(401, 403, 404, 429, 500, 503)) {
            val engine = MockEngine { respond("", HttpStatusCode.fromValue(code)) }
            withApi(engine) {
                val error = assertFailsWith<ApiError> { projects() }
                assertEquals(code, error.status)
                assertFalse(error.uncertain)
            }
            assertEquals(1, engine.requestHistory.size)
        }
        val invalid = MockEngine { respondOk("HTML") }
        withApi(invalid) { assertEquals(-1, assertFailsWith<ApiError> { me() }.status) }
    }

    @Test
    fun noRedirectAndNoCookieSharedAcrossSessions() = runTest {
        repeat(2) {
            val engine = MockEngine { request ->
                if (request.url.encodedPath == "/api/csrf") {
                    assertNull(request.headers[HttpHeaders.Cookie])
                    respond("""{"token":"csrf"}""", headers = headersOf(HttpHeaders.SetCookie, "session=id; Path=/"))
                } else {
                    assertEquals("meridiano.test", request.url.host)
                    respondRedirect("https://other.example.test/api/login")
                }
            }
            withApi(engine) {
                assertEquals(307, assertFailsWith<ApiError> { login("a@example.test", "fixture") }.status)
            }
            assertEquals(2, engine.requestHistory.size)
        }
    }

    @Test
    fun rejectAccountOrProjectSubstitution() = runTest {
        var first = true
        val engine = MockEngine {
            respondOk(if (first) account.also { first = false } else account.replace("\"id\":8", "\"id\":10"))
        }
        withApi(engine) {
            me()
            assertEquals(401, assertFailsWith<ApiError> { me() }.status)
        }
        withApi(MockEngine { respondOk(workspaceJson) }) {
            assertEquals(-1, assertFailsWith<ApiError> { workspace(29) }.status)
        }
    }

    @Test
    fun validateAndNormalizeOrigins() {
        assertEquals(origin, serverOrigin(" HTTPS://MERIDIANO.TEST:443/ "))
        assertEquals("http://10.0.2.2:8765", serverOrigin("http://10.0.2.2:8765", debug = true))
        assertFailsWith<IllegalArgumentException> { serverOrigin("http://localhost") }
        for (unsafe in listOf(
            "http://localhost.example.com", "http://localhost@evil.example.com", "http://192.168.1.1",
            "https://user:pass@example.com", "$origin/api", "$origin?user=1", "$origin#ref", "$origin:70000"
        )) {
            assertFailsWith<IllegalArgumentException> { serverOrigin(unsafe, debug = true) }
        }
    }
}
