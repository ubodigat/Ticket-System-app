package com.ubodigat.ticketsystem.core.platform

import com.ubodigat.ticketsystem.core.network.normalizePin
import com.ubodigat.ticketsystem.core.network.toFingerprint
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.credentialForTrust
import platform.Foundation.serverTrust
import platform.Security.SecCertificateCopyData
import platform.Security.SecCertificateCopySubjectSummary
import platform.Security.SecCertificateRef
import platform.Security.SecTrustCopyCertificateChain
import platform.Security.SecTrustEvaluateWithError
import platform.Security.SecTrustRef
import platform.Security.tls_protocol_version_TLSv13

/**
 * iOS: NSURLSession (nur TLS 1.3) mit Systemvertrauen (inkl. per MDM installierter Firmen-CAs) und App Transport Security.
 * Ein gesetzter Zertifikat-Pin ist verbindlich und wird nur nach erfolgreicher System-Trust-Evaluierung akzeptiert.
 * Unternehmenseigene CAs muessen im Betriebssystem/MDM vertraut sein; ein selbst signiertes Blattzertifikat wird
 * nicht allein durch den Fingerabdruck vertrauenswuerdig. Sonst entscheidet ausschliesslich das System.
 *
 * Cookies und HTTP-Cache des Systems sind abgeschaltet: Sitzungs-Cookies verwaltet die App selbst in der Keychain,
 * Antworten mit personenbezogenen Daten landen nie im unverschluesselten URL-Cache.
 */
class DarwinEngineFactory : HttpEngineFactory {
    override fun create(pin: String?, onCertificate: ((ServerCertificate) -> Unit)?): HttpClientEngine = Darwin.create {
        val expected = normalizePin(pin)
        require(pin == null || expected != null) { "invalid certificate pin" }
        configureSession {
            setHTTPCookieStorage(null)
            setHTTPShouldSetCookies(false)
            setHTTPCookieAcceptPolicy(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever)
            setURLCache(null)
            setRequestCachePolicy(NSURLRequestReloadIgnoringLocalCacheData)
            // Wie Android: nur TLS 1.3 (PRD S-10).
            setTLSMinimumSupportedProtocolVersion(tls_protocol_version_TLSv13)
        }
        handleChallenge { _, _, challenge, completionHandler ->
            val space = challenge.protectionSpace
            val trust = space.serverTrust
            if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust || trust == null) {
                completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
                return@handleChallenge
            }
            val leaf = leafCertificate(trust)
            val fingerprint = leaf?.let(::fingerprintOf)
            if (fingerprint != null) onCertificate?.invoke(ServerCertificate(fingerprint, subjectOf(leaf)))
            if (expected == null) {
                // Ohne Pin bleibt die volle Systempruefung (inklusive ATS und Hostname) zustaendig.
                completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
            } else if (fingerprint == expected && SecTrustEvaluateWithError(trust, null)) {
                // URLCredential(trust:) setzt voraus, dass der Aufrufer den Trust zuvor selbst evaluiert hat.
                completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(trust))
            } else {
                // Ein gesetzter Pin darf weder durch einen anderen CA-gueltigen Server noch durch ein ungeprueftes
                // selbst signiertes Zertifikat umgangen werden.
                completionHandler(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
            }
        }
    }

    private fun leafCertificate(trust: SecTrustRef): SecCertificateRef? {
        val chain = SecTrustCopyCertificateChain(trust) ?: return null
        return try {
            if (CFArrayGetCount(chain) < 1) null else CFArrayGetValueAtIndex(chain, 0)?.let { it as SecCertificateRef }
        } finally {
            CFRelease(chain)
        }
    }

    private fun fingerprintOf(certificate: SecCertificateRef): String? {
        val der = CFBridgingRelease(SecCertificateCopyData(certificate)) as? NSData ?: return null
        val bytes = der.toByteArray()
        val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
        bytes.usePinned { input ->
            digest.usePinned { out -> CC_SHA256(input.addressOf(0), bytes.size.toUInt(), out.addressOf(0)) }
        }
        return digest.toByteArray().toFingerprint()
    }

    private fun subjectOf(certificate: SecCertificateRef): String =
        (CFBridgingRelease(SecCertificateCopySubjectSummary(certificate)) as? String).orEmpty()
}
