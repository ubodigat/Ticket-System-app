package com.ubodigat.ticketsystem.core.platform

import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager
import kotlin.test.Test
import kotlin.test.assertFailsWith

class PinningTrustManagerTest {
    private val certificate: X509Certificate
        get() = PinningTrustManager.systemTrustManager().acceptedIssuers.first()

    private fun systemTrust(accept: Boolean): X509TrustManager = object : X509TrustManager {
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            if (!accept) throw CertificateException("unknown CA")
        }

        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    @Test
    fun matchingPinDoesNotOverrideRejectedCa() {
        val cert = certificate
        assertFailsWith<CertificateException> {
            PinningTrustManager(systemTrust(false), cert.sha256Fingerprint())
                .checkServerTrusted(arrayOf(cert), "RSA")
        }
    }

    @Test
    fun mismatchedAndMalformedPinsFailClosed() {
        val cert = certificate
        assertFailsWith<CertificateException> {
            PinningTrustManager(systemTrust(true), "00:".repeat(31) + "00")
                .checkServerTrusted(arrayOf(cert), "RSA")
        }
        assertFailsWith<CertificateException> {
            PinningTrustManager(systemTrust(true), "not-a-fingerprint")
                .checkServerTrusted(arrayOf(cert), "RSA")
        }
    }

    @Test
    fun matchingPinRequiresAndPassesTrustedCa() {
        val cert = certificate
        PinningTrustManager(systemTrust(true), cert.sha256Fingerprint())
            .checkServerTrusted(arrayOf(cert), "RSA")
    }
}
