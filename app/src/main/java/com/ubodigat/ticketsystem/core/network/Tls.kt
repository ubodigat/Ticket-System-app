package com.ubodigat.ticketsystem.core.network

import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** SHA-256 des DER-kodierten Zertifikats, z. B. `AB:CD:...` – so zeigen ihn Browser und `openssl x509 -fingerprint -sha256`. */
fun X509Certificate.sha256Fingerprint(): String =
    MessageDigest.getInstance("SHA-256").digest(encoded).joinToString(":") { "%02X".format(it) }

fun normalizePin(pin: String?): String? = pin?.uppercase()?.replace(Regex("[^0-9A-F]"), "")
    ?.takeIf { it.length == 64 }?.chunked(2)?.joinToString(":")

/**
 * Prueft Serverzertifikate wie das System (inkl. per MDM installierter Firmen-CAs, network_security_config.xml).
 * Nur wenn ein Pin fuer dieses Serverprofil bestaetigt wurde, wird ZUSAETZLICH genau dieses eine Zertifikat akzeptiert –
 * fuer Installationen mit selbst signiertem Zertifikat (PRD F-41). Es gibt keinen Weg, die Pruefung abzuschalten.
 */
class PinningTrustManager(
    private val system: X509TrustManager,
    private val pin: String?,
    private val onChain: ((Array<X509Certificate>) -> Unit)? = null,
) : X509TrustManager {

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        onChain?.invoke(chain)
        val leaf = chain.firstOrNull() ?: throw CertificateException("empty chain")
        val expected = normalizePin(pin)
        if (expected != null && leaf.sha256Fingerprint() == expected) {
            leaf.checkValidity()
            return
        }
        system.checkServerTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        throw CertificateException("client certificates not supported")

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    companion object {
        fun systemTrustManager(): X509TrustManager {
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as KeyStore?)
            return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        fun socketFactory(trustManager: X509TrustManager): SSLSocketFactory =
            SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }.socketFactory
    }
}
