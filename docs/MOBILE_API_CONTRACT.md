# Mobile API: Vertrag für die App

Stand: 31.12.2026.

- **Quelle:** Ticket-System-web, `app/docs/MOBILE_API.md`. Dort ist der vollständige Vertrag mit Begründungen; dies hier
  ist die Übergabe für die App.
- **Bereitstellung:** Die Serveränderungen liegen **lokal und nicht eingecheckt** im Web-Repository. Sie sind weder
  committet noch auf einer Instanz bereitgestellt. Die App darf eine Funktion erst nutzen, wenn der verbundene Server
  sie in `GET /api/app-info` meldet.

## 1. Fähigkeiten

`GET /api/app-info` (ohne Anmeldung):

```json
{ "apiLevel": 2, "minAppVersion": "1.2.0",
  "features": ["ticket_scope","ticket_filters","ticket_overview","timer_pause","timer_revision","idempotency",
               "device_rights","mobile_notification_feed","mobile_sessions","push_webpush","sync_policy",
               "ticket_preconditions"] }
```

Je nach Serverkonfiguration kommen `passkeys_android` und `passkeys_ios` hinzu.

| Kennung | Bedeutung für die App |
| --- | --- |
| `timer_revision` | Timer-Antworten mit `revision`, `server_time` und `ETag`; `If-Match` und `If-None-Match` werden ausgewertet |
| `mobile_sessions` | Gerätebindung und signierte Sitzungsverlängerung (Abschnitt 2) |
| `push_webpush` | Web-Push-Wecksignal über UnifiedPush (Abschnitt 3) |
| `sync_policy` | `GET /api/v2/mobile/sync-policy` (Abschnitt 4) |
| `ticket_preconditions` | Ticket-ETag und `If-Match` → 412 `ticket_changed` |
| `passkeys_android` / `passkeys_ios` | Passkeys über Credential Manager bzw. AuthenticationServices zulässig |

Umgang mit Antworten:

- **404:** älterer Server, Fallback auf den bisherigen Funktionsumfang.
- **401, 403, TLS- oder Netzfehler:** niemals als Fähigkeit werten.

## 2. Gerätegebundene Sitzung (`mobile_sessions`)

### Gerät binden

Direkt nach erfolgreicher Anmeldung mit MFA, spätestens 10 Minuten danach:

1. Schlüsselpaar erzeugen:
   - **Android:** EC `secp256r1` im AndroidKeyStore, `PURPOSE_SIGN`, `DIGEST_SHA256`. StrongBox bevorzugen, bei
     `StrongBoxUnavailableException` auf TEE ausweichen.
   - **iOS:** `kSecAttrTokenIDSecureEnclave`, P-256, `.privateKeyUsage`,
     `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`.
2. Den öffentlichen Schlüssel als **SPKI-DER** in base64url (ohne Padding) senden:
   - Android: `publicKey.encoded`
   - iOS: X9.63 aus `SecKeyCopyExternalRepresentation` in SPKI einpacken, mit festem 26-Byte-Header für P-256.
3. Registrierung senden:
   ```http
   POST /api/v2/mobile/devices        (Cookie + X-CSRF-Token, App-User-Agent)
   { "public_key": "<base64url SPKI>", "platform": "android" | "ios", "label": "<Gerätename, ≤100 Zeichen>" }
   → 201 { "device": { "id", "platform", "label", "created_at", "last_renewed_at", "expires_at", "revoked_at", "current" },
           "idle_days": 30, "max_days": 180, "signing_context": "<32 hex>",
           "signature": { "algorithm": "ES256", "encoding": "der", "prefix": "ubodigat-ticket-mobile-session-v1" } }
   ```
4. **Speichern je Serverprofil:** `device.id` und `signing_context` in `SecretStore` (Keystore- bzw. Keychain-geschützt),
   den Schlüssel unter einem Alias je Profil.

Fehler bei der Registrierung:

| Status | Code | Reaktion der App |
| --- | --- | --- |
| 400 | `invalid_public_key` | Programmfehler; Schlüssel neu erzeugen |
| 400 | `unsupported_key_type` | Programmfehler; nur P-256 verwenden |
| 403 | `mobile_client_required` | User-Agent prüfen |
| 403 | `fresh_login_required` | Erneut anmelden, dann binden |
| 409 | `session_already_bound` | Nichts tun, bereits gebunden |
| 409 | `key_already_registered` | Schlüssel löschen, neu erzeugen |
| 409 | `device_limit_reached` | Hinweis: altes Gerät im Profil oder Web entfernen |

### Sitzung verlängern

Bei 401 auf eine API-Anfrage, nur wenn ein gebundenes Gerät existiert:

1. Challenge holen:
   ```http
   POST /api/mobile/session/challenge   { "device_id": "<id>" }   → { "challenge": "<43 Zeichen>", "expires_in": 120 }
   ```
2. Diese UTF-8-Nachricht signieren (`\n` als Trenner, ohne Zeilenumbruch am Ende):
   ```
   ubodigat-ticket-mobile-session-v1\n<signing_context>\n<device_id>\n<challenge>
   ```
   - Android: `Signature.getInstance("SHA256withECDSA")`, Ergebnis ist bereits DER.
   - iOS: `SecKeyCreateSignature(key, .ecdsaSignatureMessageX962SHA256, …)`, Ergebnis ist bereits DER.
3. Signatur senden:
   ```http
   POST /api/mobile/session/renew   { "device_id", "challenge", "signature": "<base64url DER>" }
   → 200 { "success": true, "session_expires_at", "device" }  + Set-Cookie ticket_session, csrf_token
   → 401 { "error": "device_session_invalid" }
   ```
4. Bei 401: Geräteschlüssel, `device.id` und `signing_context` löschen und eine vollständige Anmeldung mit MFA
   verlangen. **Nicht** automatisch wiederholen.

Weitere Regeln:

- **Verlängerungen nacheinander:** Pro Profil nur eine Verlängerung gleichzeitig (Mutex). Jede Challenge ist einmalig,
  und mit jeder Verlängerung enden die alten Sitzungen des Geräts.
- **Automatischer Widerruf durch den Server:**
  - Abmelden
  - eigener oder Admin-Widerruf
  - Passwortwechsel
  - MFA-Reset
  - Entfernen eines Passkeys oder MFA-Wiederherstellung
  - Kontorettung
  - Sperre, Archivierung oder Kontoablauf
  - 30 Tage Leerlauf oder 180 Tage Gesamtdauer
- **Weitere Routen:**
  - `GET /api/v2/mobile/devices` (eigene Geräte, `current`)
  - `DELETE /api/v2/mobile/devices/:id` → `{ success, signed_out }`
  - Admin-Routen `GET` und `DELETE /api/v2/users/:id/mobile-devices[/:deviceId]` (Superadmin oder `canManage2FA` für
    Nicht-Admins)

## 3. Push (`push_webpush`)

1. `GET /api/v2/mobile/push/config` liefert:
   ```json
   { "protocol": "webpush", "encoding": "aes128gcm", "vapid_public_key": "<base64url>", "payload": "wake-only",
     "reasons": ["notifications", "timer", "sync"] }
   ```
2. **Android:** UnifiedPush-Connector (z. B. ntfy) mit dem VAPID-Schlüssel registrieren. Die App erhält Endpunkt,
   `p256dh` und `auth`.
3. Abonnement senden. Das geht nur mit einer **gebundenen** App-Sitzung:
   ```http
   PUT /api/v2/mobile/devices/current/push   { "endpoint": "https://…", "p256dh": "<base64url 65 Byte>", "auth": "<base64url 16 Byte>" }
   ```
   Abmelden: `DELETE /api/v2/mobile/devices/current/push`.
4. Fehlercodes:
   - `409 device_binding_required`
   - `400 invalid_keys`
   - `400 invalid_endpoint`
   - `400 internal_target` (Ziel im internen Netz)
   - `403 mobile_client_required`
5. **Empfang:** Der Klartext ist `{"v":1,"reason":"notifications"|"timer"|"sync"}`, ohne jeden Inhalt.
   - `notifications`: `GET /api/v2/notifications` abrufen.
   - `timer`: `GET /api/v2/work-timer` abrufen.
   - `sync`: sichtbare Listen neu laden.
6. **iOS:** kein APNs (kostenpflichtige Apple-Mitgliedschaft). Stattdessen Abfrage im Vordergrund und per
   BGAppRefresh, jeweils mit `If-None-Match`.

## 4. Offline-Abgleich (`sync_policy`, `idempotency`, Vorbedingungen)

`GET /api/v2/mobile/sync-policy` liefert:

```json
{ "policy": { "offline_writes": false, "max_queue_age_hours": 12, "offline_read_cache_hours": 24,
  "idempotency_ttl_hours": 24, "idempotent_routes": ["…"], "conditional_routes": ["…"], "conflict_status": 412 } }
```

- **Offline-Schreiben:** nur bei `offline_writes == true`, und nur für Routen aus `idempotent_routes`.
  - Jeder Eintrag der Warteschlange bekommt beim Anlegen einen festen `Idempotency-Key` (8–64 Zeichen
    `[A-Za-z0-9_-]`, z. B. UUID). Er bleibt über Neustarts erhalten.
  - Einträge älter als `max_queue_age_hours` nicht senden, sondern der Person zur Entscheidung zeigen.
- **Antworten beim Senden:**

  | Antwort | Bedeutung | Reaktion der App |
  | --- | --- | --- |
  | 2xx mit `Idempotent-Replayed: true` | Die Anfrage war schon erfolgreich | Ergebnis übernehmen |
  | `409 idempotency_in_progress` | Die erste Anfrage läuft noch | Nach `Retry-After` erneut senden |
  | `422 idempotency_key_reused` | Schlüssel mit anderem Inhalt verwendet | Programmfehler |
  | 401, 403 | Endgültig abgelehnt | Eintrag verwerfen und anzeigen |

- **Idempotente Routen:**
  - Tickets: `POST /api/v2/tickets`, `/tickets/:id/messages`, `/tickets/:id/notes`, `/tickets/:id/time-entries`,
    `/tickets/:id/todos`
  - `POST /api/v2/todos`, `POST /api/v2/devices`
  - Timer: `POST /api/v2/work-timer` sowie `/work-timer/:id/stop`, `/pause`, `/resume` und `/complete`
- **Ticket:**
  - `GET /api/v2/tickets/:id` liefert einen `ETag`. Ihn mit dem lokalen Stand speichern.
  - `PATCH /api/v2/tickets/:id` mit `If-Match: <ETag>` senden.
  - Bei `412 { "error": "ticket_changed" }` ist nichts geschrieben. Neu laden und die Person entscheiden lassen.

## 5. Zeiterfassung über mehrere Geräte (`timer_revision`)

Jede Timer-Antwort hat diese Form:

```json
{ "timer": { "id", "ticket_id", "todo_id", "started_at", "stopped_at", "paused_at", "paused_ms", "revision" } | null,
  "server_time": "<ISO>" }
```

Dazu den Header `ETag: "timer-<id>-<revision>"` bzw. `"timer-none"`.

| Anfrage | Ergebnis |
| --- | --- |
| `GET /api/v2/work-timer` mit `If-None-Match: <ETag>` | `304` ohne Body, solange unverändert |
| `POST /api/v2/work-timer` (Start) | `201`, oder `409 { conflict: true, timer }`, wenn auf einem anderen Gerät schon einer läuft |
| `POST …/:id/stop`, `/pause`, `/resume` mit `If-Match: <ETag>` oder `"<revision>"` | `200`; `412 { error: "timer_changed", timer, server_time }`; `409 { error: "timer_stopped", timer }` |
| `POST …/:id/complete` mit `If-Match` | `201 { entryId, minutes, measured, server_time }`; `412 timer_changed`; `409 timer_not_found` (anderswo abgeschlossen); `409 timer_not_stopped` |

App-Regeln, ergänzend zum vorhandenen `timerMutex` in `WorkRepository`:

1. Den Timerstand nur vom Server übernehmen. Anzeigedauer = `server_time` − `started_at` − `paused_ms` (bzw. bis
   `paused_at` oder `stopped_at`), korrigiert um die Abweichung zwischen Gerät und Server.
2. Jede Aktion mit `If-Match` (aktueller ETag) **und** `Idempotency-Key` senden. Bei Netzabbruch denselben Schlüssel
   wiederverwenden; der Server liefert dann die erste Antwort statt 412.
3. Bei `412` oder `409` den mitgelieferten `timer` übernehmen, die laufende Benachrichtigung aktualisieren und nicht
   automatisch erneut senden.
4. Abfragen beim Wechsel in den Vordergrund, nach Push `reason=timer` und periodisch, jeweils mit `If-None-Match`.

**Umsetzungsstand App (31.12.2026):** Regeln 1, 2 und 4 (Vordergrund und minütlich; Push folgt mit dem
UnifiedPush-Empfänger) sind in `WorkRepository` und `WorkScreens.kt` umgesetzt. Zu Regel 3 lädt die App nach `409`/`412`
den Stand per `GET /api/v2/work-timer` neu, statt den Body des Fehlers auszuwerten (eine Anfrage mehr, gleiches
Ergebnis). Ein abgelehnter Start (`409`) gilt als Erfolg, wenn der laufende Timer zur selben Arbeit gehört; sonst meldet
die App `timer_already_running`. Tests: `TimerSyncContractTest`, `WorkTimerSyncTest`.

## 6. Passkeys

- Die Relying-Party-ID ist die Web-Domain des Servers.
- **Android:**
  - Credential Manager `GetPublicKeyCredentialOption` nur bei `passkeys_android`.
  - Server-seitig nötig: `MOBILE_ANDROID_PACKAGE=com.ubodigat.ticketsystem` und
    `MOBILE_ANDROID_CERT_SHA256=<Fingerabdruck des Release-Zertifikats>`.
  - Dann liefert `/.well-known/assetlinks.json` die Relation `get_login_creds`.
  - Debug-Builds haben ein anderes Zertifikat und funktionieren nur, wenn auch dieser Fingerabdruck eingetragen ist.
- **iOS:** braucht Associated Domains und damit eine kostenpflichtige Apple-Mitgliedschaft. Bis dahin
  Passwort und TOTP.

## 7. Serverseitiger Prüfstand (lokal, 31.12.2026)

Gemessen im Web-Repository, `app/server`:

- `vitest run`: **95 Testdateien, 1338 Tests bestanden, 4 übersprungen.**
- TypeScript `tsc --noEmit`: ohne Fehler.

Neue Tests:

- `test/mobile-devices.test.ts` (19 Tests)
- `test/mobile-sync.test.ts` (9 Tests)
- angepasst: `test/mobile-contract.test.ts` und `test/account-validity.test.ts`

**Nicht geprüft:**

- echter MariaDB-Lauf
- echte Push-Zustellung über einen UnifiedPush-Verteiler
- Bereitstellung auf einer Testinstanz
- App-Implementierung der Abschnitte 2 bis 6
- Passkeys mit echter Release-Signatur
- iOS
