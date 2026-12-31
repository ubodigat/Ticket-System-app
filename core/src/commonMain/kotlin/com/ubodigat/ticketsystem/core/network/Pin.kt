package com.ubodigat.ticketsystem.core.network

/**
 * Normalisiert einen SHA-256-Zertifikats-Fingerabdruck auf `AB:CD:...` (64 Hex-Zeichen), wie ihn Browser und
 * `openssl x509 -fingerprint -sha256` anzeigen. Alles andere ergibt null.
 */
fun normalizePin(pin: String?): String? = pin?.uppercase()?.replace(Regex("[^0-9A-F]"), "")
    ?.takeIf { it.length == 64 }?.chunked(2)?.joinToString(":")

/** Bytes als Fingerabdruck `AB:CD:...` (Grossbuchstaben, Doppelpunkt-getrennt). */
fun ByteArray.toFingerprint(): String = joinToString(":") { byte ->
    val value = byte.toInt() and 0xFF
    HEX[value ushr 4].toString() + HEX[value and 0x0F]
}

private const val HEX = "0123456789ABCDEF"
