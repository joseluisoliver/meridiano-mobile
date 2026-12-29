package es.meridiano.data

import es.meridiano.domain.Project
import es.meridiano.domain.User
import es.meridiano.domain.Workspace

/** One instance per login. The owner must close it even if authentication fails. */
interface Remote {
    val origin: String
    suspend fun login(email: String, password: String): User
    suspend fun me(): User
    suspend fun projects(): List<Project>
    suspend fun workspace(projectId: Long): Workspace
    suspend fun changeStatus(projectId: Long, issueId: Long, status: String)
    suspend fun addTime(projectId: Long, issueId: Long, hours: Long, date: String, note: String)
    suspend fun deleteTime(projectId: Long, entryId: Long)
    suspend fun logout()
    fun close()
}

class ApiError(
    val status: Int,
    override val message: String = when (status) {
        0 -> "Sin conexión con el servidor. Comprueba la red y la dirección."
        401, 419 -> "La sesión ha caducado. Vuelve a iniciar sesión."
        403 -> "Ya no tienes permiso para esta acción."
        404 -> "El recurso solicitado ya no está disponible."
        422 -> "Revisa los datos introducidos."
        429 -> "Demasiados intentos. Espera un momento antes de volver a intentarlo."
        in 500..599 -> "El servidor no pudo completar la operación."
        else -> "Respuesta inesperada. Comprueba la dirección del servidor."
    },
    val fields: Map<String, String> = emptyMap(),
    /** The server might have committed this write. Reload before asking the user to verify. */
    val uncertain: Boolean = false,
) : Exception(message)

private val originPattern = Regex("""(https?)://([a-z0-9.-]+)(?::([0-9]{1,5}))?/?""")
private val hostLabel = Regex("""[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?""")
private val developmentHosts = setOf("localhost", "127.0.0.1", "10.0.2.2")

/** Only origins are accepted. Paths, embedded credentials and query strings are rejected. */
fun serverOrigin(server: String, debug: Boolean = false): String {
    val message = "Indica el origen HTTPS sin rutas ni credenciales, por ejemplo https://proyectos.ejemplo.es"
    val (scheme, host, portText) = requireNotNull(originPattern.matchEntire(server.trim().lowercase())) {
        message
    }.destructured
    require(host.length <= 253 && host.split('.').all { hostLabel.matches(it) }) { message }
    require(scheme == "https" || (debug && host in developmentHosts)) {
        "Se requiere HTTPS. HTTP solo está permitido para desarrollo local en la versión debug."
    }
    val defaultPort = if (scheme == "https") 443 else 80
    val port = portText.toIntOrNull() ?: defaultPort
    require(port in 1..65535) { "El puerto debe estar entre 1 y 65535." }
    return "$scheme://$host" + if (port == defaultPort) "" else ":$port"
}
