# Noch erforderliche Verträge in Ticket-System-web

> **Aktualisierung 31.12.2026 (Backend-Durchlauf):** Mehrere P0-Verträge sind jetzt im Web-Repository umgesetzt.
> Sie liegen **lokal und nicht eingecheckt** vor; weder committet noch bereitgestellt. Lokal gemessen: 95 Testdateien,
> 1338 Tests bestanden, 4 übersprungen. Der verbindliche Vertrag für die App steht in
> [MOBILE_API_CONTRACT.md](MOBILE_API_CONTRACT.md).
>
> | Vertrag | Server-Stand | Abweichung von der Anforderung unten |
> | --- | --- | --- |
> | Version und Fähigkeiten | Erweitert um `timer_revision`, `mobile_sessions`, `push_webpush`, `sync_policy` und `ticket_preconditions`. `passkeys_android` und `passkeys_ios` erscheinen nur, wenn konfiguriert. | – |
> | Mobile Gerätesitzung | Registrierung (P-256, nur bis 10 Minuten nach der Anmeldung mit MFA), Einmal-Challenge, Signaturprüfung, Rotation, Liste, Widerruf (eigen und Admin), Logout, Leerlauf und Höchstdauer, Widerruf bei Passwortwechsel, MFA-Reset, Sperre und Ablauf | Keine Hardware-Attestierung (Play Integrity und App Attest wären an Google- bzw. kostenpflichtige Apple-Dienste gebunden) |
> | Passkeys | Android-Herkunft `android:apk-key-hash` und `assetlinks.json` per Konfiguration; iOS-Datei vorbereitet | Pro Domain zu konfigurieren; iOS setzt eine kostenpflichtige Apple-Mitgliedschaft voraus |
> | Push | **Web Push (RFC 8291/8292) über UnifiedPush statt FCM/APNs**, inhaltsleeres Wecksignal je gebundenem Gerät | Kein FCM (Google-Abhängigkeit), kein APNs (kostenpflichtig) |
> | Offline-Schreiben | Richtlinie (standardmäßig aus, nur Superadmin), Idempotenz inklusive Timer, Ticket-ETag und Timer-Revision mit **412** bei Konflikt | Konflikt mit 412 (HTTP-Vorbedingung) statt 409; **kein Delta-Feed mit Tombstones** |
> | Zeiterfassung | Revision, `server_time`, ETag/304, `If-Match`/412, eindeutiger Abschlusscode, Push an andere Geräte; Fehler 500 der Monatshistorie behoben | Echter MariaDB-Test des Cursorfilters weiterhin offen |

Stand: 31.12.2026. Dieses Dokument beschreibt **Backend-Arbeit**, keine bereits bereitgestellten Funktionen. Änderungen am Web-Repository und ein Deployment auf ticket.ubodigat.com wurden in diesem Durchlauf nicht durchgeführt. Vor Backend-Codearbeit muss das Web-Repository als beschreibbares Arbeitsverzeichnis in Android Studio geöffnet werden.

## P0: Freigabesperren

| Vertrag | Mindestanforderung an den Server | Nachweis vor Aktivierung in der App |
| --- | --- | --- |
| Version und Fähigkeiten | `GET /api/app-info` liefert API-Level, Mindest-App-Version und präzise Feature-Kennungen. Nicht implementierte Funktionen werden nicht beworben. | Vertrags- und Altserver-Test; 404 nur für Legacy-Fallback, 401/403/TLS/Netzausfall nie als Feature-Erfolg behandeln. |
| Mobile Gerätesitzung | Authentifizierte Registrierung eines pro Installation erzeugten, nicht exportierbaren öffentlichen Schlüssels; Challenge mit Ablauf/Nonce und serverseitiger Signaturprüfung; Bindung der Sitzung an Nutzer, Serverinstanz und Gerät. Rotation, Liste, Widerruf, Logout und Ablauf müssen serverseitig durchgesetzt werden. | Replay-, fremdes Gerät-, verloren/gesperrt-, parallele Sitzung-, Widerruf- und MFA-Tests auf der getrennten Instanz. Erst danach `mobile_sessions` bewerben. |
| Passkeys | WebAuthn-Challenge für Registrierung und Anmeldung, RP-ID/Origin-Allowlist für Web und beide Apps, eindeutige Challenge, Credential-Zähler bzw. Backup-State-Regeln, MFA-Policy, Nutzerbestätigung und Widerruf. Bei frei konfigurierbaren, selbst gehosteten Serveradressen sind Android Digital Asset Links und iOS Associated Domains pro Host nicht automatisch verfügbar; hierfür muss zuerst eine sichere, realisierbare RP-/Login-Architektur festgelegt werden. | Ungültiger Origin/RP, wiederholte Challenge, fremdes Credential, Nutzerabbruch, Konto-/Gerätewechsel, MFA und Widerruf auf Android und iOS. |
| Push | Authentifizierte Registrierung und Löschung von FCM-/APNs-Token pro Gerätesitzung und Serverprofil; Berechtigung und Benachrichtigungseinstellungen serverseitig. Payload enthält keine Ticket- oder Personendaten; ein Wakeup löst autorisiertes Nachladen aus. | Tokenwechsel, Logout/Widerruf, fremdes Konto, deaktivierter Kanal, Hintergrund, ungültiges Token und Zustellung beider Plattformen. Erst danach `push` bewerben. |
| Offline-Schreiben | Serverseitig abrufbare, pro Nutzer/Server wirksame Offline-Richtlinie mit erlaubten Entitätstypen, Aufbewahrung und Widerruf. Jede Mutation braucht stabilen Idempotency-Key mit serverseitig dauerhaftem Ergebnis, erwarteter Revision/ETag, 409-Konfliktantwort und Transaktionsgrenze. Delta-Abruf benötigt Cursor und Tombstones. | Neustart/Netzabbruch vor und nach Commit, doppelte Zustellung, Rollenwechsel, Widerruf, 409, Serverwechsel und abgelaufene Offline-Richtlinie. Bis dahin bleibt Offline-Schreiben deaktiviert. |

## P1: Fachverträge

- **Ticketformulare:** versionierte, pro Nutzer und Kategorie dynamische Felddefinitionen mit Typ, Optionen, Pflichtstatus und serverseitigen Validierungsregeln; erlaubte Aktionen im Ticketdetail statt fest codierter Rollenannahmen. Fehlerantworten müssen Feldpfade enthalten.
- **Große Ticketmengen:** Kombination aus Suche, Scope, Status, Priorität, Kategorie, Standort und Sortierung serverseitig auf stabilem Cursor; exakte oder ausdrücklich als Schätzung markierte Summen. Kein clientseitiges Nachladen aller Tickets für Filter.
- **Inventur/Wartung/Prüfung:** serverseitig paginierte Bestände, stabile Revisionen und Aktionen je Gerät/Plan/Durchführung. Scan und Abschluss müssen idempotent sein; kein Bestandswechsel durch bloßen Inventurabschluss. Dateianhänge brauchen Upload- und Downloadrechte.
- **Wiederkehrende Aufgaben:** idempotente Regelanlage und Ausführung, explizite Zeitzone, DST-/Monatsgrenzen, Rechte für Bearbeitung/Pausierung/Löschung, Ergebnis- und Konfliktantworten.
- **Zeiterfassung:** paginierte, ausschließlich serverseitig gefilterte Historie (Monat und freier Zeitraum), stabiler Cursor, eindeutige Buchungs-ID und serverseitige Summen. Timer-Start/Pause/Fortsetzung/Abschluss und manuelle Buchung brauchen Idempotenz und Revisionen; der Server entscheidet über Zeitpunkte, Korrekturen und Konflikte. Der im lokalen Web-Code zuvor gemeldete mehrdeutige Cursorfilter mit `created_at`/`id` im Ticket-Join benötigt einen echten Datenbanktest.
- **Berechtigungen:** Für alle Lese- und Schreibwege Tests mit Admin, Mitarbeiter, regulärem Nutzer und Modul aus; 401/403 darf keine Teilinformationen liefern. App-Oberflächen sind nur Komfort, die Serverprüfung bleibt maßgeblich.

## Bereitstellung und Test

1. Web-Repository als **beschreibbares Arbeitsverzeichnis** öffnen. Danach sind die konkreten Routen, Datenbankschemata und vorhandenen Tests gegen diese Liste zu prüfen und nur dort zu ändern.
2. Backend-Tests lokal ausführen; danach für Änderungen auf der bestätigten getrennten Testinstanz eine gesonderte Freigabe zur Bereitstellung einholen.
3. Auf der Testinstanz mit eigenen Testkonten und Testdaten jeden Lese-/Schreib-/Rechte-/Synchronisationspfad gegen die Webansicht prüfen. Ergebnisse samt Serverversion, Commit, Konto-Rolle und Cleanup protokollieren.
4. App-Features erst aktivieren, wenn die betreffende Fähigkeit vom bereitgestellten Server gemeldet und der Plattformtest bestanden ist.

Keine Zugangsdaten, Signaturschlüssel oder Push-Secrets im Repository oder im Chat ablegen.
