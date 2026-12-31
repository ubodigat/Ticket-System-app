package com.ubodigat.ticketsystem.core.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorDomain

/**
 * NSURLError-Codes (Foundation): Zertifikatsfehler liegen zwischen -1206 und -1200, Netzfehler u. a. bei
 * -1001 (Zeitueberschreitung), -1003/-1004 (Host nicht gefunden/nicht erreichbar), -1005/-1009 (keine Verbindung).
 */
internal actual fun platformApiError(error: Throwable): ApiError? {
    val nsError = (error as? DarwinHttpRequestException)?.origin ?: return null
    if (nsError.domain != NSURLErrorDomain) return ApiError.Offline(error)
    return when (nsError.code) {
        in -1206L..-1200L -> ApiError.Certificate(error)
        -999L -> null // abgebrochen (z. B. Pin-Pruefung abgelehnt) -> Aufrufer entscheidet
        else -> ApiError.Offline(error)
    }
}
