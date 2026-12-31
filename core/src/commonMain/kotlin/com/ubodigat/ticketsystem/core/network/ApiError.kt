package com.ubodigat.ticketsystem.core.network

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.serialization.ContentConvertException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Alle Fehler, die die Oberflaeche unterscheiden muss. Der Server meldet Fehler als Code (`{ "error": "csrf_failed" }`)
 * oder bei der Anmeldung als Problem-JSON (`{ title, detail, status }`). Uebersetzt wird nur der Code, nie Freitext.
 */
sealed class ApiError(message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
    /** Kein Netz, DNS-Fehler, Zeitueberschreitung. */
    class Offline(cause: Throwable? = null) : ApiError("offline", cause)

    /** Zertifikat ist nicht vertrauenswuerdig oder passt nicht zum Pin. */
    class Certificate(cause: Throwable? = null) : ApiError("certificate", cause)

    /** Sitzung abgelaufen, widerrufen oder Konto gesperrt -> zurueck zur Anmeldung. */
    class Unauthorized(val detail: String? = null) : ApiError("unauthorized")

    /** Server lehnt ab; [code] ist der Fehlercode des Servers (z. B. `forbidden`, `module_disabled`). */
    class Server(val status: Int, val code: String?, val detail: String? = null, val retryAfterSeconds: Int? = null) :
        ApiError("http $status ${code.orEmpty()}")

    class Unexpected(cause: Throwable) : ApiError(cause.message, cause)
}

/** Fuehrt einen API-Aufruf aus und wandelt jede Ausnahme in einen [ApiError] um. Abbrueche werden weitergereicht. */
suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e.toApiError())
}

fun Throwable.toApiError(): ApiError = when (this) {
    is ApiError -> this
    is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException -> ApiError.Offline(this)
    // HTML statt JSON (anderer Webserver) oder unerwartetes Format: kein Absturz, sondern "unerwartet".
    is ContentConvertException, is SerializationException -> ApiError.Unexpected(this)
    else -> platformApiError(this) ?: ApiError.Unexpected(this)
}

/** Ordnet plattformspezifische Netzwerkfehler zu (OkHttp/JSSE auf Android, NSURLError auf iOS). */
internal expect fun platformApiError(error: Throwable): ApiError?

/** Wandelt eine Fehlerantwort des Servers in einen [ApiError] um (wird vom Ktor-Antwortpruefer aufgerufen). */
internal fun httpError(status: Int, body: String?, retryAfter: String?): ApiError {
    val json = body?.let { runCatching { AppJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    val code = json?.get("error")?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    val detail = (json?.get("detail") ?: json?.get("title"))?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    return if (status == 401) ApiError.Unauthorized(detail) else ApiError.Server(status, code, detail, retryAfter?.toIntOrNull())
}
