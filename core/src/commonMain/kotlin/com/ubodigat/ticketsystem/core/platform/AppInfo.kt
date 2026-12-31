package com.ubodigat.ticketsystem.core.platform

/** Angaben zur laufenden App, die je Plattform anders ermittelt werden. */
data class AppInfo(
    /** Fachliche Version, z. B. "1.2.0" (Android und iOS identisch). */
    val version: String,
    /** "Android" oder "iOS" – fuer den User-Agent und Fehlerberichte. */
    val platform: String,
    val isDebug: Boolean,
)
