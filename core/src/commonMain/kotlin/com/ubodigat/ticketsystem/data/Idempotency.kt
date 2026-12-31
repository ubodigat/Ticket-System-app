package com.ubodigat.ticketsystem.data

import com.ubodigat.ticketsystem.core.network.ApiError
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Idempotency-Schluessel je Aktion (Server: `Idempotency-Key`). Dieselbe Aktion mit demselben Inhalt behaelt ihren
 * Schluessel, bis ihr Ausgang feststeht -- auch wenn die Person nach einem Netzfehler erneut auf „Senden“ tippt. Der
 * Server liefert dann die erste Antwort erneut, statt ein zweites Ticket oder eine zweite Zeitbuchung anzulegen.
 * Gehalten wird nur im Arbeitsspeicher (keine Inhalte auf dem Geraet), begrenzt in Anzahl und Alter.
 */
@OptIn(ExperimentalUuidApi::class)
class IdempotencyKeys(private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    private class Entry(val key: String, val createdAt: Long)

    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()

    suspend fun keyFor(scope: String): String = mutex.withLock {
        val time = now()
        entries.entries.removeAll { time - it.value.createdAt > MAX_AGE_MS }
        entries[scope]?.key ?: Uuid.random().toString().also { key ->
            entries[scope] = Entry(key, time)
            while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
        }
    }

    suspend fun forget(scope: String) {
        mutex.withLock { entries.remove(scope) }
    }

    companion object {
        // Deutlich unter der Aufbewahrung auf dem Server (24 h), damit eine Wiederholung nie ins Leere laeuft.
        const val MAX_AGE_MS = 12 * 60 * 60 * 1000L
        const val MAX_ENTRIES = 64
    }
}

/** Gemeinsamer Speicher der App (eine Instanz je Prozess). */
val appIdempotencyKeys = IdempotencyKeys()

const val IDEMPOTENCY_IN_PROGRESS = "idempotency_in_progress"
const val IDEMPOTENCY_OUTCOME_UNKNOWN = "idempotency_outcome_unknown"

/**
 * Fuehrt eine anlegende Anfrage mit stabilem Idempotency-Key aus und wiederholt sie nur dort, wo es sicher ist:
 * - Netzfehler/Zeitueberschreitung: bis zu [MAX_NETWORK_RETRIES]-mal mit demselben Schluessel (der Server bucht
 *   hoechstens einmal und liefert sonst die erste Antwort).
 * - `idempotency_in_progress`: die erste Anfrage laeuft noch (auch laenger als zwei Minuten) -> warten, erneut fragen.
 * - `idempotency_outcome_unknown` (Absturz/Serverfehler): NICHT wiederholen; Schluessel verwerfen, die Oberflaeche
 *   bittet, die Liste zu pruefen. Ein bewusstes erneutes Senden bekommt einen neuen Schluessel.
 * - Abgelehnt (4xx): nichts gebucht, Schluessel verwerfen.
 * Ist das Wiederholungsbudget aufgebraucht, bleibt der Schluessel erhalten: Der naechste Versuch derselben Aktion
 * fragt den Server mit demselben Schluessel und bucht nicht doppelt.
 */
suspend fun <T> runIdempotent(
    scope: String,
    keys: IdempotencyKeys = appIdempotencyKeys,
    pause: suspend (Long) -> Unit = { delay(it) },
    attempt: suspend (key: String) -> Result<T>,
): Result<T> {
    val key = keys.keyFor(scope)
    var networkRetries = 0
    var waits = 0
    while (true) {
        val result = attempt(key)
        val error = result.exceptionOrNull()
        if (error == null) {
            keys.forget(scope)
            return result
        }
        when {
            error is ApiError.Offline && networkRetries < MAX_NETWORK_RETRIES -> {
                pause(1_000L shl networkRetries)
                networkRetries++
            }
            error is ApiError.Server && error.code == IDEMPOTENCY_IN_PROGRESS && waits < MAX_IN_PROGRESS_WAITS -> {
                pause(((error.retryAfterSeconds ?: 2).coerceIn(1, 30)) * 1_000L)
                waits++
            }
            error is ApiError.Server && error.code == IDEMPOTENCY_OUTCOME_UNKNOWN -> {
                keys.forget(scope)
                return result
            }
            error is ApiError.Server && error.status in 400..499 && error.code != IDEMPOTENCY_IN_PROGRESS -> {
                keys.forget(scope)
                return result
            }
            else -> return result // Schluessel bleibt fuer den naechsten Versuch derselben Aktion
        }
    }
}

const val MAX_NETWORK_RETRIES = 3
const val MAX_IN_PROGRESS_WAITS = 15
