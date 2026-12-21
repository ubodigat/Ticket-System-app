package com.ubodigat.ticketsystem.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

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
    is HttpException -> fromHttp(this)
    is SSLHandshakeException -> ApiError.Certificate(this)
    is SSLException -> ApiError.Certificate(this)
    is UnknownHostException, is SocketTimeoutException -> ApiError.Offline(this)
    is IOException -> if (cause is java.security.cert.CertificateException) ApiError.Certificate(this) else ApiError.Offline(this)
    else -> ApiError.Unexpected(this)
}

private fun fromHttp(e: HttpException): ApiError {
    val status = e.code()
    val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
    val json = body?.let { runCatching { AppJson.parseToJsonElement(it) as? JsonObject }.getOrNull() }
    val code = json?.get("error")?.jsonPrimitive?.contentOrNull
    val detail = json?.get("detail")?.jsonPrimitive?.contentOrNull ?: json?.get("title")?.jsonPrimitive?.contentOrNull
    val retryAfter = e.response()?.headers()?.get("retry-after")?.toIntOrNull()
    return if (status == 401) ApiError.Unauthorized(detail) else ApiError.Server(status, code, detail, retryAfter)
}
