# Android-App für das ubodigat Ticket-System – Implementierungsplan v2

Stand: 21.12.2026 · ersetzt `.artifacts/…/implementation_plan.artifact.md`

Grundlage: Quellcode von `Ticket-System-web` (`../Ticket System`, Commit `079b4e4`) und der aktuelle Stand dieses
Repositorys. Endpunkte und Abläufe unten sind **im Server-Quellcode nachgesehen**, nicht vorgeschlagen – außer sie sind
ausdrücklich als *Server-Erweiterung* markiert.

## 1. Produktabgrenzung

Die App ist der offizielle mobile Client **genau dieses** Servers – kein generischer REST-Client (kein GLPI, kein Snipe-IT).
Der Server entscheidet weiterhin alles (PRD S-01): Rechte, Pflichtfelder, Status, Kategorien, Fristen, aktive Module.
Die Webseite bleibt die Verwaltungszentrale; die App ist das Arbeitswerkzeug vor Ort.

**In der App:** Tickets, Geräte (inkl. Scan, Inventur, Wartung), Aufgaben, Zeiterfassung, Benachrichtigungen, Profil/Sicherheit.
**Nicht in der App:** Systemeinstellungen, Benutzer-/Gruppenverwaltung, Sicherung, Updates, Webhooks, Auswertungen,
Etikettendesigner, Grundrisse bearbeiten, Wissensdatenbank pflegen (nur lesen/verknüpfen).

**Nicht übernommen aus dem Review:** Mandantenfähigkeit in einer Installation – laut PRD §2 bewusst ausgeschlossen. Mehrere
Organisationen = mehrere Server = mehrere Serverprofile in der App.

## 2. Was der Server heute schon kann – und was fehlt

### 2.1 Vorhandene API (Auszug, alle unter `/api/v2`, außer Login)

| Bereich | Endpunkte |
| --- | --- |
| Anmeldung | `POST /api/v1/auth/login`, `GET /api/v1/auth/session`, `GET /api/v1/auth/me`, `POST /api/v1/auth/logout` |
| Zweiter Faktor | `POST /mfa/login/status`, `/mfa/login/totp`, `/mfa/login/recovery`, `/mfa/login/finish`, `/mfa/login/enroll-*`, `/mfa/passkeys/options`, `/mfa/passkeys/verify` |
| Konfiguration | `GET /settings` (enthält `modules`, `companyBrandingConfig`, `appearanceConfig`, `timeTrackingConfig`), `GET /categories`, `GET /locations` |
| Tickets | `GET/POST /tickets`, `GET/PATCH /tickets/:id`, `…/messages`, `…/notes`, `…/attachments`, `…/time-entries`, `…/todos`, `…/devices`, `…/audit-log`, `…/approvals`, `…/approval-decision` |
| Uploads | `POST /uploads` → Teilstücke → `POST /uploads/:id/complete` (Inhaltsprüfung + optional ClamAV serverseitig) |
| Geräte | `GET /devices`, `/devices/mine`, `/devices/lookup` (Scan), `/devices/:id`, `/:id/summary`, `/:id/tickets`, `/:id/history`, `/:id/files`, `/:id/maintenance`, `PUT /:id/placement` |
| Inventur | `GET/POST /inventory-audits`, `POST /inventory-audits/:id/scan`, `PATCH …/items/:itemId`, `POST …/close` |
| Wartung | `GET /maintenance/due`, `POST /devices/:id/maintenance-records` |
| Aufgaben | `GET/POST /todos`, `PATCH/DELETE /todos/:id` |
| Zeiterfassung | `GET/POST /work-timer`, `POST /work-timer/:id/stop`, `/complete` |
| Benachrichtigungen | `GET /notifications`, `POST /notifications/:id/read`, `/read-all` |
| Profil | `GET /users/me`, `GET/PATCH /users/me/preferences`, `/users/me/absence(s)` |

Fehler kommen als Code (`{ error: "csrf_failed" }`, `module_disabled`, …) – die App übersetzt Codes, nie Freitext.
Listen blättern per Cursor, max. 500 je Seite (`domain/ticketQuery.ts`) → passt zu Paging 3.

### 2.2 Sitzungsmodell des Servers (entscheidend für die App)

- Sitzung = signiertes Cookie `__Host-ticket_session` (HttpOnly, SameSite=Strict), Laufzeit + Idle-Timeout serverseitig.
- Jede verändernde Anfrage braucht `x-csrf-token` **und** das Cookie `__Host-csrf_token`, beide = HMAC der Sitzungs-ID.
- Herkunftsprüfung greift nur bei `Sec-Fetch-Site`/`Origin` – ein nativer Client ohne diese Header gilt nicht als fremd.
- Rolle, Sperre, Ablaufdatum werden bei **jeder** Anfrage gegen die DB geprüft → Widerruf wirkt sofort.

**Folge:** Ein MVP funktioniert ohne Serveränderung mit einem OkHttp-`CookieJar` + CSRF-Interceptor. Für den Alltag
reicht das aber nicht (max. Sitzungsdauer ≈ Arbeitstag, Passkeys gehen nicht, kein Push).

### 2.3 Notwendige Server-Erweiterungen (im Web-Repo umzusetzen)

| # | Erweiterung | Grund | Phase |
| --- | --- | --- | --- |
| S1 | `GET /api/v2/server/info` ohne Anmeldung: Version, API-Level, min. App-Version, Name/Logo, Anmeldearten (lokal/LDAP/Passkey) | Verbindungstest, Kompatibilitätsprüfung, Branding vor Login | 1 |
| S2 | **Mobile Gerätesitzungen**: `POST /api/v2/mobile/devices` registriert ein Gerät mit öffentlichem Keystore-Schlüssel; kurzlebige Sitzung + an den Schlüssel gebundene Erneuerung (Signatur einer Server-Challenge). Liste und Widerruf unter „Profil → Sitzungen" im Web und Admin-Widerruf je Benutzer | Kein täglicher Neu-Login, kein stehlbares Langzeit-Token, Widerruf bei Geräteverlust | 2 |
| S3 | `/.well-known/assetlinks.json` automatisch ausliefern (Fingerabdruck des offiziellen App-Signaturzertifikats) + in `passkeys.ts` zusätzlich `android:apk-key-hash:<hash>` als `expectedOrigin` akzeptieren | Passkeys über Credential Manager; heute prüft der Server nur `https://<host>` | 2 |
| S4 | `Idempotency-Key`-Header für `POST /tickets`, `/messages`, `/notes`, `/time-entries`, `/inventory-audits/:id/scan` | Keine Doppel-Tickets bei Verbindungsabbruch / Offline-Warteschlange | 3 |
| S5 | Delta-Abfrage `?updatedSince=` für Tickets, Geräte, Aufgaben + Löschmarker | Offline-Cache aktualisieren ohne Vollabzug | 3 |
| S6 | Push als **Wecksignal ohne Inhalt** (UnifiedPush/ntfy selbst gehostet, optional FCM); App holt Inhalte danach über `/notifications` | PRD Z3: Daten bleiben im Haus; kein Ticketinhalt bei Google | 4 |
| S7 | OpenAPI-Datei aus den vorhandenen zod-Schemas erzeugen und in der CI gegen die App-DTOs prüfen | Vertrag statt Annahmen; ergänzt `web-structure.test.ts` | 1 |
| S8 | (später) OpenID Connect als Anmeldeart | Heute gibt es nur lokal + LDAP; OIDC ist erst Server-Feature, dann App (Systembrowser, Auth-Code + PKCE) | 5 |

## 3. Navigation und Oberfläche

Fünf Ziele unten (Tablet/Foldable: Navigation Rail + Liste/Detail über Navigation 3 Scenes):

| Ziel | Inhalt |
| --- | --- |
| **Start** | „Mein Arbeitstag": zugewiesene Tickets, fällige Fristen, fällige Wartungen, heutige Aufgaben; große Aktion **Scannen** |
| **Tickets** | Listen (meine/zugewiesen/Gruppe), Suche, Filter, gespeicherte Ansichten, Detail, Antworten, Notizen |
| **Geräte** | Inventar, eigene Geräte, Detail, Inventurmodus, Wartung; Scan-Einstieg |
| **Aufgaben** | eigene, geteilte, Ticket-Teilaufgaben |
| **Profil** | Serverprofile, Sitzungen, Sicherheit, Sprache, Design, Benachrichtigungen |

Zeiterfassung ist **kein eigener Tab**, sondern eine dauerhafte Leiste/Chip „Timer läuft – Ticket #1047 – 00:42" über
allen Ansichten (+ laufende Benachrichtigung). Module, die der Server meldet als deaktiviert (`devices` ist opt-in!),
verschwinden aus der Navigation.

**Design:** Farben, Radien und Hell/Dunkel aus `web/css/01-tokens.css` übernehmen (Primär `#6366f1`, Verlauf
`#8b5cf6 → #4f46e5`, Radien 6/8/10/14 dp) als Material-3-ColorScheme; Firmenfarbe/Logo aus `companyBrandingConfig`
überschreiben zur Laufzeit. Dynamische Systemfarben nur als Option. Status- und Prioritätswerte bleiben serverseitig
deutsch und werden – wie im Web (`Lang.status()`) – erst bei der Anzeige übersetzt. Sprachen: Deutsch, Englisch.

Barrierefreiheit: TalkBack-Labels, Schriftgröße bis 200 %, Mindest-Trefferfläche 48 dp, Kontrast WCAG 2.2 AA.

## 4. Kernabläufe

**Störung über Gerät melden**
1. Etikett scannen → `GET /devices/lookup?code=…`
2. Gerätekarte: Status, Standort, Zuständigkeit, **offene Tickets** (`/devices/:id/tickets`) – Hinweis „Für dieses Gerät gibt es
   bereits 2 offene Störungen" mit Option „Dort antworten"
3. Neues Ticket: Kategorie wählen → Pflicht-/Zusatzfelder laut Server (`/categories`, Kategorie-Tipps) → Fotos → Senden
4. Verknüpfung per `PUT /tickets/:id/devices`

**Techniker-Einsatz:** Scan → Ticket/Aufgabe öffnen → Timer starten → Notiz + Fotos → Timer stoppen/abschließen → Status setzen.

**Inventur:** Inventur aus Liste wählen → Dauer-Scanmodus (Vibration + Ton je Treffer, Zähler „37 / 120") →
`POST /inventory-audits/:id/scan` → Abweichungen (unbekannt, falscher Raum) direkt korrigieren.

## 5. Sicherheit

| Thema | Umsetzung |
| --- | --- |
| Transport | Nur HTTPS. Server spricht nur TLS 1.3 → OkHttp `ConnectionSpec` auf TLS 1.3 begrenzen. Kein Cleartext (`network_security_config`) |
| Unternehmenszertifikate (F-41) | Vertrauenswürdige CA im Systemspeicher oder per MDM verteilen. Ein optionaler SHA-256-Pin ist nur eine zusätzliche Einschränkung nach gültiger CA- und Hostnamenprüfung. Ein bloßer Fingerabdruck legitimiert kein selbst signiertes Blattzertifikat. **Nie** „Zertifikat ignorieren" |
| Geheimnisse | Keystore-Schlüssel (AES-GCM, vorhanden in `SecureStorage`) – **je Serverprofil eigener Alias**; Gerätesitzungs-Schlüssel (S2) als nicht exportierbarer EC-Schlüssel, wenn verfügbar StrongBox |
| Kein EncryptedSharedPreferences | Veraltet; wird nicht verwendet (bereits so umgesetzt) |
| App-Sperre | Optional per Biometrie/Gerätesperre (`BiometricPrompt`, `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`), vom Admin erzwingbar (Managed Config) |
| MFA | TOTP, Wiederherstellungscode, Passkey (nach S3) – gleiche Pflichtregeln wie im Web (`mfaPolicy`) |
| Step-up | Folgenreiche Aktionen (PRD S-13) verlangen erneut Passwort/2FA → gleicher Dialog wie Login |
| Backups | `allowBackup="false"`; Datenbank, Tokens und Anhänge nie in Cloud-/Gerätesicherung |
| Logs | Kein `printStackTrace`, kein `HttpLoggingInterceptor` mit BODY in Release; Header `Cookie`, `x-csrf-token`, `Authorization` immer schwärzen |
| Bildschirm | `FLAG_SECURE` optional per Managed Config (Screenshots/Recents verbergen) |
| Abmeldung | Server-Logout, Cookies, Keystore-Alias des Profils, Room-Datenbank des Profils, Datei-Cache löschen |
| Leitlinie | OWASP MASVS L2 als Ziel; Bedrohungsmodell als Ergänzung zu `THREAT_MODEL.md` |

## 6. Mehrere Server und Unternehmensbetrieb

- Serverprofile: Name, URL, Pin, Logo, eigener Cookie-Speicher, eigene Datenbankdatei, eigener Keystore-Alias – strikt getrennt.
- Beim Hinzufügen: Erreichbarkeit → TLS → `server/info` (S1) → API-Level prüfen → Anmeldearten anzeigen.
- Zu alter Server: lesbarer Hinweis + nur unterstützte Funktionen; zu alte App: Sperrbildschirm mit Update-Hinweis.
- **Managed Configurations** (`app_restrictions.xml`): `server_url`, `server_name`, `cert_pin`, `require_app_lock`,
  `allow_offline_cache`, `offline_retention_days`, `block_screenshots`, `allow_additional_servers`.
- Verteilung: Managed Google Play + signiertes APK auf GitHub Releases für Organisationen ohne Google.
- Interne Server über VPN: keine Sonderbehandlung nötig, aber klare Fehlermeldung „Server nicht erreichbar – VPN aktiv?".

## 7. Offline-Fähigkeit

Ziel: **lesen und erfassen** ohne Netz, nicht vollständige Offline-Bearbeitung.

- Room als Cache je Serverprofil, verschlüsselt mit SQLCipher (`net.zetetic:sqlcipher-android`), Schlüssel aus dem Keystore.
  Grund: Ticketinhalte liegen serverseitig verschlüsselt (S-12) – unverschlüsselt auf dem Handy wäre ein Rückschritt.
- Zwischengespeichert: eigene/zugewiesene Tickets (ohne alte Anhänge), eigene Geräte + zuletzt gescannte, Aufgaben, Stammdaten
  (Kategorien, Felder, Standorte).
- Ausgangswarteschlange (Room-Tabelle `pending_operation` + WorkManager mit Netzwerk-Constraint): neue Tickets, Nachrichten,
  Notizen, Fotos, Zeitbuchungen, Inventur-Scans. Jede Operation hat einen clientseitig erzeugten `Idempotency-Key` (S4).
- Zustand sichtbar: „Wartet auf Übertragung" / „Fehlgeschlagen – erneut versuchen" / „Synchronisiert". Erst die
  Serverantwort macht ein Ticket „angelegt" (mit echter Ticketnummer).
- Konflikte: Server gewinnt; abgelehnte Operationen (403, Validierung, Modul aus) bleiben als Entwurf mit Fehlertext erhalten.
- Aufbewahrung: Cache-Einträge älter als `offline_retention_days` und alles, was der Server nicht mehr liefert, löschen.
- Bis S4/S5 existieren: nur Entwürfe lokal speichern, Senden erst online (keine automatische Warteschlange).

## 8. Architektur

Feature-Module statt einer `TicketRepository.kt` für alles:

```
:app                     Application, MainActivity, Nav3-Host, DI-Wurzel
:core:model              Domänenmodelle (rein Kotlin)
:core:network            Retrofit/OkHttp, CookieJar je Profil, CSRF-/Fehler-Interceptor, DTOs (kotlinx.serialization)
:core:database           Room + SQLCipher, DAOs, Migrationen
:core:datastore          Einstellungen (Proto/Preferences DataStore)
:core:security           Keystore, SecureStorage, Biometrie, Zertifikats-Pins
:core:session            Serverprofile, Anmeldung, MFA, Gerätesitzung
:core:sync               Ausgangswarteschlange, WorkManager-Worker
:core:designsystem       Theme aus Web-Tokens, gemeinsame Komponenten (Status-/Prioritätschips, leere Zustände, Skeletons)
:core:testing            Fakes, MockWebServer-Fixtures aus echten Serverantworten
:feature:onboarding      Server hinzufügen, Verbindungstest
:feature:auth            Login, TOTP, Passkey, Step-up
:feature:home            Mein Arbeitstag
:feature:tickets         Liste, Detail, Erstellen, Antworten, Notizen, Anhänge
:feature:devices         Liste, Detail, Inventur, Wartung
:feature:scanner         CameraX + ML Kit (gebündeltes Modell, ohne Play-Dienste)
:feature:todos
:feature:worktimer
:feature:notifications
:feature:profile         Serverprofile, Sitzungen, Sicherheit, Darstellung
```

Schichten je Feature: `ui` (Compose + ViewModel, `StateFlow<UiState>`) → `domain` (Use Cases nur wo Logik existiert) →
`data` (Repository, Offline-first: UI liest aus Room, Netz schreibt in Room).

**Technik:** Kotlin, Compose + Material 3 Expressive, Navigation 3, Hilt, Retrofit + OkHttp + kotlinx.serialization
(kein Moshi), Room + SQLCipher, DataStore, WorkManager, Paging 3, CameraX + ML Kit Barcode (bundled), Coil,
Credential Manager (Passkeys), Biometric.

## 9. Korrekturen am bestehenden Projekt

| Fundstelle | Problem | Maßnahme |
| --- | --- | --- |
| `app/build.gradle.kts` `applicationId = "com.example.ticket_system"` | Nach erster Veröffentlichung nicht mehr änderbar; Play lehnt `com.example` ab | Jetzt auf `com.ubodigat.ticketsystem` umstellen (Namespace + Paket) |
| `minSdk = 34` | Schließt viele Firmen- und Scannergeräte (Android 11–13) aus | Entscheidung nötig, Empfehlung `minSdk = 30` |
| `navigation-compose 2.8.5` | Plan sieht Navigation 3 vor | durch `androidx.navigation3` ersetzen |
| `play-services-location`, `accompanist-permissions` | Standort wird nicht gebraucht; Play-Dienste-Abhängigkeit widerspricht Self-Hosting | entfernen; Berechtigungen über `ActivityResultContracts` |
| Room im Version Catalog, aber nicht in `dependencies` + kein `ksp(room-compiler)` | unvollständig | mit Phase 3 ergänzen |
| `AndroidManifest.xml` `allowBackup="true"` | sensible Daten in Sicherungen | `false`, Regeln in `data_extraction_rules.xml` anpassen |
| `SecureStorage.kt` | ein Alias für alle Server; `printStackTrace()`; `clear()` löscht den Keystore-Schlüssel nicht | Alias je Profil, Logging entfernen, Schlüssel bei Abmeldung löschen |
| `MainActivity.kt` | Vorlagen-Code (`Greeting`) | durch Nav3-Host ersetzen |
| Alter Plan | erwähnt Moshi + `@Serializable` und EncryptedSharedPreferences | nur kotlinx.serialization, nur Keystore |

## 10. Phasen

Jede Phase endet mit einer installierbaren, getesteten Version.

| Phase | Inhalt | Server |
| --- | --- | --- |
| **0 Fundament** | Paketname, minSdk, Abhängigkeiten bereinigen, Modulstruktur, Designsystem aus Web-Tokens, CI (Build, Lint, Unit-Tests, Abhängigkeitsprüfung, signierter Release-Build) | – |
| **1 Verbinden & Lesen** | Serverprofil, TLS/Pin, Login lokal/LDAP + TOTP, Cookie-/CSRF-Handling, Ticketliste + Detail (lesen), Geräteliste + Detail, Scan → Gerät | S1, S7 |
| **2 Arbeiten** | Ticket erstellen (dynamische Felder), Antworten, interne Notizen, Status/Zuweisung, Foto-Upload (Teilstücke), Störung aus Gerät, Gerätesitzung, App-Sperre, Passkeys | S2, S3 |
| **3 Unterwegs** | Room/SQLCipher-Cache, Entwürfe, Ausgangswarteschlange, Aufgaben, Zeiterfassung mit Dauer-Timer | S4, S5 |
| **4 Vor Ort** | Inventurmodus, Wartungen erfassen, Benachrichtigungen + Push-Wecksignal, Deep Links zu Ticket/Gerät | S6 |
| **5 Unternehmen** | Managed Configurations, mehrere Server parallel, Tablet-Zweispalter verfeinern, OIDC | S8 |

## 11. Prüfung

**Automatisiert**
- Unit: ViewModels, Repositories, Sync-Logik (Fakes), CSRF-/Cookie-Interceptor, Fehlercode-Zuordnung.
- Vertrag: DTOs gegen OpenAPI (S7); MockWebServer mit Antworten, die aus dem echten Server mitgeschnitten wurden.
- Room-Migrationstests für jede Schemaversion.
- Compose-UI-Tests für Login, Ticket erstellen, Scan-Ablauf; Screenshot-Tests hell/dunkel/200 % Schrift.
- Integration: Docker-Stack aus `app/docker/` in der CI starten, App-Tests gegen echten Server (Emulator).

**Fehlerfälle (Pflicht vor jedem Release)**
Server nicht erreichbar · kein Netz · falsches/abgelaufenes/gewechseltes Zertifikat · Sitzung abgelaufen (Idle und absolut) ·
Konto gesperrt/Rolle entzogen während der Nutzung · Modul serverseitig abgeschaltet · `csrf_failed` · Rate-Limit (429) ·
Verbindungsabbruch nach `POST /tickets` (keine Dubletten) · App-Abbruch mitten in der Ticketerstellung (Entwurf bleibt) ·
abgebrochener Teilstück-Upload · vom Virenscanner abgelehnte Datei · Kamera/Benachrichtigung verweigert ·
Wechsel zwischen zwei Servern (keine Daten vermischt) · Abmeldung löscht alles · 50 000 Tickets/Geräte (Paging, Speicher) ·
ältere Serverversion · Android 11 bis 17, Telefon/Tablet/Foldable.

**Sicherheit:** MASVS-L2-Checkliste, `adb backup`/Gerätesicherung enthält keine Daten, Logcat ohne Geheimnisse,
APK-Analyse auf Klartext-Geheimnisse, Penetrationstest zusammen mit dem für den Server offenen Punkt (PRD §10).

## 12. Offene Entscheidungen

1. **minSdk**: 34 beibehalten oder auf 30 senken (Empfehlung: 30, wegen Scanner- und Firmengeräten).
2. **Gerätesitzung (S2)** wie beschrieben mit Schlüsselbindung, oder einfacher mit widerrufbarem Refresh-Token.
3. **Push**: UnifiedPush/ntfy als Standard und FCM optional – oder zunächst nur Abfrage per WorkManager (≥ 15 min).
4. **Verteilung**: Managed Google Play, GitHub-Releases oder beides; davon hängt der Signaturschlüssel für `assetlinks.json` ab.
