package com.ubodigat.ticketsystem.core.network

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

internal actual fun platformApiError(error: Throwable): ApiError? = when (error) {
    is SSLException -> ApiError.Certificate(error)
    is UnknownHostException, is SocketTimeoutException -> ApiError.Offline(error)
    is IOException -> if (error.cause is CertificateException) ApiError.Certificate(error) else ApiError.Offline(error)
    else -> null
}
