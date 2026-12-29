package es.meridiano.data

import es.meridiano.domain.Project
import es.meridiano.domain.User
import es.meridiano.domain.Workspace
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.accept
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
private class Session(val user: User, @SerialName("csrf_token") val csrfToken: String)

@Serializable
private class Csrf(val token: String)

@Serializable
private class Validation(val errors: Map<String, List<String>>)

private val codec = Json { ignoreUnknownKeys = true }

private inline fun <reified T> decode(body: String): T = try {
    codec.decodeFromString<T>(body)
} catch (_: IllegalArgumentException) {
    // Serialization errors can include the response, which may contain a token.
    throw ApiError(-1)
}

private fun validationError(body: String): ApiError {
    val errors = try {
        decode<Validation>(body).errors
    } catch (_: ApiError) {
        return ApiError(422)
    }
    val fields = errors.mapValues { (field, problems) ->
        val label = when (field) {
            "email" -> "el correo electrónico"
            "password" -> "la contraseña"
            "work_date" -> "la fecha"
            "hours" -> "las horas"
            "note" -> "la nota"
            "status" -> "el estado"
            else -> "los datos introducidos"
        }
        problems.firstOrNull()?.takeUnless { it.isBlank() || it.startsWith("The ") } ?: "Revisa $label."
    }
    return ApiError(422, fields.values.firstOrNull() ?: "Revisa los datos introducidos.", fields)
}

class LaravelApi(
    server: String,
    private val engine: HttpClientEngine,
    debug: Boolean = false,
) : Remote {
    override val origin = serverOrigin(server, debug)
    private val client = HttpClient(engine) {
        followRedirects = false
        expectSuccess = false
        install(HttpCookies) // In-memory storage private to this client and origin.
        install(HttpTimeout) { requestTimeoutMillis = 20_000 }
    }

    // Laravel rotates cookies and CSRF tokens. Serialize the entire exchange, including renewal.
    private val session = Mutex()
    private var csrf: String? = null
    private var userId: Long? = null

    override suspend fun login(email: String, password: String): User = session.withLock {
        check(userId == null)
        acceptSession(request("/login", HttpMethod.Post, buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }))
    }

    override suspend fun me(): User = session.withLock {
        acceptSession(request("/me"))
    }

    private fun acceptSession(body: String): User {
        val result = decode<Session>(body)
        if (userId != null && userId != result.user.id) {
            close()
            throw ApiError(401)
        }
        userId = result.user.id
        csrf = result.csrfToken
        return result.user
    }

    override suspend fun projects(): List<Project> = session.withLock {
        decode(request("/projects"))
    }

    override suspend fun workspace(projectId: Long): Workspace = session.withLock {
        val result = decode<Workspace>(request("/projects/$projectId/workspace"))
        if (result.project.id != projectId) throw ApiError(-1)
        result
    }

    override suspend fun changeStatus(projectId: Long, issueId: Long, status: String) {
        require(status in setOf("todo", "in_progress", "review", "done"))
        session.withLock {
            request("/projects/$projectId/issues/$issueId", HttpMethod.Patch, buildJsonObject {
                put("status", status)
            })
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    override suspend fun addTime(projectId: Long, issueId: Long, hours: Long, date: String, note: String) {
        require(hours in 1L..2400L)
        val fraction = (hours % 100).toString().padStart(2, '0')
        session.withLock {
            request("/projects/$projectId/issues/$issueId/time-entries", HttpMethod.Post, buildJsonObject {
                put("hours", JsonUnquotedLiteral("${hours / 100}.$fraction"))
                put("work_date", date)
                if (note.isNotBlank()) put("note", note)
            })
        }
    }

    override suspend fun deleteTime(projectId: Long, entryId: Long) {
        session.withLock {
            request("/projects/$projectId/time-entries/$entryId", HttpMethod.Delete)
        }
    }

    override suspend fun logout() {
        session.withLock {
            try {
                request("/logout", HttpMethod.Post)
            } finally {
                close()
            }
        }
    }

    override fun close() {
        csrf = null
        userId = null
        client.close()
        engine.close()
    }

    private suspend fun renewToken() {
        csrf = decode<Csrf>(request("/csrf", retry = false)).token
    }

    private suspend fun request(
        path: String,
        verb: HttpMethod = HttpMethod.Get,
        payload: JsonObject? = null,
        retry: Boolean = true,
    ): String {
        val mutate = verb != HttpMethod.Get
        val write = mutate && path.startsWith("/projects/")
        if (mutate && csrf == null) renewToken()
        val (status, body) = try {
            val response = client.request("$origin/api$path") {
                this.method = verb
                accept(ContentType.Application.Json)
                if (mutate) header("X-CSRF-TOKEN", csrf)
                if (payload != null) {
                    contentType(ContentType.Application.Json)
                    setBody(payload.toString())
                }
            }
            response.status.value to response.bodyAsText()
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            throw ApiError(0, uncertain = write)
        }
        return when {
            status in 200..299 -> body
            status == 419 && retry -> {
                // A 419 explicitly rejects the operation. Never retry an ambiguous write.
                csrf = null
                renewToken()
                request(path, verb, payload, retry = false)
            }
            status == 401 || status == 419 -> {
                close()
                throw ApiError(status)
            }
            status == 422 -> throw validationError(body)
            else -> throw ApiError(status, uncertain = write && status >= 500)
        }
    }
}
