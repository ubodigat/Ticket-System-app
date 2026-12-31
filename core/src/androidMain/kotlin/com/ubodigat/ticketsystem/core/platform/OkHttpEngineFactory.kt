package com.ubodigat.ticketsystem.core.platform

import com.ubodigat.ticketsystem.core.network.normalizePin
import com.ubodigat.ticketsystem.core.network.toFingerprint
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.ConnectionSpec
import okhttp3.TlsVersion
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Android: OkHttp mit Systemvertrauen (inkl. network_security_config/MDM-CAs), nur TLS 1.3, optionalem Pin. */
class OkHttpEngineFactory : HttpEngineFactory {
    override fun create(pin: String?, onCertificate: ((ServerCertificate) -> Unit)?): HttpClientEngine = OkHttp.create {
        config {
            val trustManager = PinningTrustManager(PinningTrustManager.systemTrustManager(), pin) { chain ->
                chain.firstOrNull()?.let { onCertificate?.invoke(ServerCertificate(it.sha256Fingerprint(), it.subjectX500Principal.name)) }
            }
            sslSocketFactory(PinningTrustManager.socketFactory(trustManager), trustManager)
            // Der Server spricht nur TLS 1.3 (PRD S-10).
            connectionSpecs(listOf(ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS).tlsVersions(TlsVersion.TLS_1_3).build()))
            followRedirects(false)
            followSslRedirects(false)
            // Kein HTTP-Cache auf der Platte: Antworten enthalten personenbezogene Daten.
            cache(null)
        }
    }
}

/** SHA-256 des DER-kodierten Zertifikats, z. B. `AB:CD:...`. */
fun X509Certificate.sha256Fingerprint(): String = MessageDigest.getInstance("SHA-256").digest(encoded).toFingerprint()

/**
 * Prueft Serverzertifikate wie das System (inkl. per MDM installierter Firmen-CAs, network_security_config.xml).
 * Ein optionaler Pin ist eine zusaetzliche Einschraenkung nach erfolgreicher CA-Pruefung.
 * Ein Fingerabdruck allein macht ein nicht vertrauenswuerdiges Zertifikat nicht gueltig.
 */
class PinningTrustManager(
    private val system: X509TrustManager,
    private val pin: String?,
    private val onChain: ((Array<X509Certificate>) -> Unit)? = null,
) : X509TrustManager {

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        onChain?.invoke(chain)
        val leaf = chain.firstOrNull() ?: throw CertificateException("empty chain")
        val expected = pin?.let { normalizePin(it) ?: throw CertificateException("invalid certificate pin") }
        system.checkServerTrusted(chain, authType)
        if (expected != null && leaf.sha256Fingerprint() != expected) {
            throw CertificateException("certificate pin mismatch")
        }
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
