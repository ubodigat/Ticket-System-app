# Umsetzungsstand (zu Plan v2)

Stand: 21.12.2026 · App-Version 0.1.0

## Getroffene Entscheidungen

- **minSdk 30** (Android 11), targetSdk 37, compileSdk 37.1 (Compose 1.13 verlangt 37.1).
- **Ein Gradle-Modul `:app`**: Die in §8 geplanten Module sind vorerst Pakete (`core/*`, `data`, `feature/*`, `navigation`).
  Sie lassen sich später 1:1 in eigene Module verschieben.
- **Sitzung**: Die App nutzt die vorhandene Cookie-Sitzung des Servers. Die Cookies werden pro Serverprofil mit
  Android-Keystore-AES-GCM verschlüsselt gespeichert; der CSRF-Header wird automatisch gesetzt. Server-Erweiterung S2
  (Gerätesitzung) ist damit für den Start nicht nötig.
- **Push**: Ist noch nicht umgesetzt. Benachrichtigungen werden beim Öffnen geladen.

## Fertig (Phasen 0–2, App-Seite)

- Server hinzufügen: Prüfung über `/api/v1/public-settings`, nur HTTPS, Zertifikat-Pinning (SHA-256) für selbst signierte Zertifikate
  nach ausdrücklicher Bestätigung. Mehrere Server sind möglich; MDM-Vorgaben (`app_restrictions.xml`) werden übernommen.
- Anmeldung: Passwort, TOTP (einfacher und erweiterter MFA-Ablauf). Für Passkey-Pflicht und noch nicht eingerichtete MFA
  gibt es einen Hinweis.
- Start, Tickets (Liste, Suche, Filter, Paging, Detail mit Verlauf, internen Notizen, Dateien, Antworten, Status,
  Übernehmen, Fotos hochladen), Ticket erstellen (Kategorie, Zusatzfelder, Standortpflicht, Gerät, Duplikatwarnung, Fotos).
- Geräte (Liste, Detail, Ticketverlauf, „Störung melden“) und Scanner (CameraX + ML Kit, Taschenlampe, manuelle Eingabe).
  Beides gibt es nur für Admins mit aktivem Modul `devices`.
- Aufgaben, Zeiterfassung (Leiste mit Stopp und Buchung), Benachrichtigungen, Profil (Serverwechsel, Design,
  dynamische Farben, App-Sperre, Abmelden mit Löschen aller Profildaten).
- Adaptive Navigation (Leiste/Rail), eigener Back-Stack je Tab, Liste/Detail nebeneinander auf breiten Fenstern.
- Englisch als Standardsprache, Deutsch in `values-de`.
- Unit-Tests: URL-Normalisierung, Pin-Format, API-Parsing (0/1-Booleans, MFA-Antworten), Fehlerabbildung.

## Erweiterte Anforderungen (Stand 21.12.2026)

- Material 3 Expressive bleibt die UI-Basis; Material You ist für neue Installationen standardmäßig aktiv. Bei ausgeschalteten dynamischen Farben lädt die App `accentColor` aus `/api/v2/users/me/preferences`; eine Änderung im Profil wird dorthin zurückgeschrieben. Ein separates Unternehmensfarbschema fehlt.
- Die Startseite zeigt Schnellaktionen und kompakte Arbeitsübersichten statt Ticketzeilen. Ticketzahlen werden nur angezeigt, wenn die erste Cursor-Seite bereits vollständig ist; andernfalls führt die Übersicht ohne ungenaue Zahl zur Ticketliste. Für exakte, skalierbare Zahlen wird ein serverseitiger Übersichts-Endpunkt benötigt.
- Hauptnavigation: Start, Tickets, Geräte, Aufgaben, Zeiten. Geräte werden nur bei aktiviertem Modul und passender Rolle angezeigt; Aufgaben und Zeiterfassung nur bei passender Rolle. Profil und Benachrichtigungen liegen oben.
- Die Ticketliste priorisiert Betreff, Nummer und Status; nur hohe/kritische Priorität und zeitnahe Fristen fallen auf. Statusfilter erscheinen in einem Dialog. Suche und Cursor-Paging bleiben serverseitig.
- Anhänge werden in vom Server vorgegebenen Teilen gelesen und hochgeladen, ohne die gesamte Datei in den Arbeitsspeicher zu laden.
- Admins können Tickets über `on_behalf_of_user_id` für eine Person aus dem Serververzeichnis erstellen. Der Server prüft dieses Recht.
- Der Bereich Zeiten kann einen Timer für ein Ticket oder eine Aufgabe starten; der Timer nutzt Serverzeitpunkte. Eine Suche im Startdialog fragt Tickets serverseitig ab. Auf der Startseite gibt es einen direkten Schnellzugriff.
- Das Ticketdetail zeigt Teilaufgaben über `/api/v2/tickets/:id/todos`. Das Ticketformular bietet eine Personensuche und zeigt Admins auch Kategorien außerhalb des Portals.
- Der Timerabschluss unterstützt optionale Minutenkorrektur, Tätigkeit, Lösungsdokumentation, Lösungstyp und Abschlusskennzeichnung gemäß `/api/v2/work-timer/:id/complete`.
- Eine laufende Zeiterfassung erzeugt nach Benachrichtigungsfreigabe eine Systembenachrichtigung mit Chronometer; Android kann diese als Live Update in der Statusleiste hervorheben.
- Die letzten 20 eigenen Zeitbuchungen werden über den neu ergänzten Server-Endpunkt `/api/v2/work-time-entries` geladen. Dieser Backend-Code liegt im separaten Web-Repository und muss dort bereitgestellt werden; bis dahin erscheint in der App ein Updatehinweis.
- Die gezeigten Referenzansichten wurden für Startseite, Ticketformular, Zeiten, Profil und Einstellungen als Layoutvorlage übernommen. Farben stammen aus Material You oder der synchronisierten Web-Akzentfarbe.
- Profilbilder werden bei aktiviertem `avatarConfig` aus dem Serverprofil geladen (eigene Bilder und Vorlagen), sonst erscheint das Profilsymbol. Ohne gewähltes Bild erscheinen Initialen.
- Ticket-Schnellfilter verwenden den neu ergänzten serverseitigen `scope`-Parameter. Auf noch nicht aktualisierten Servern erklärt die App die fehlende Filterunterstützung, statt unpassende Tickets unter „Meine“ anzuzeigen.
- Tages-, Wochen- und Monatsminuten einschließlich Tagesgrafik stammen aus dem neuen Endpunkt `/api/v2/work-time-summary`; diese Route muss ebenfalls auf der Webinstanz bereitgestellt werden.
- Profil und Einstellungen wurden getrennt; die Wissensdatenbank liest serverseitig freigegebene Artikel. Die Synchronisierungsseite aktualisiert Sitzungseinstellungen und Timerstatus.
- Bei fehlender Verbindung erscheint eine appweite Warnung. Offline-Schreibvorgänge werden nicht vorgetäuscht oder unkontrolliert zwischengespeichert.
- Das Original-Logo wird lokal auf Anmeldung und Serverauswahl angezeigt.

## Noch nicht umgesetzt / Backend-Abhängigkeiten

- **Verbindliche mobile API-Verträge:** Endpunkte für Serverfähigkeiten, dynamische Ticketformulare und zulässige Aktionen je Benutzer/Ticket/Gerät. Aktuell müssen einzelne Optionen in der App angenommen werden. Die App darf keine serverseitigen Regeln ersetzen.
- **Skalierbare Listen und Startübersicht:** Serverseitige Meine-/Nicht-zugewiesen-Filter, Sortierung, exakte Zusammenfassungen und eine Suche ohne feste Scan-Grenze. Das derzeitige Backend kann nur nach Status, Autor, Zeitraum und Suchtext filtern und scannt bei Suche höchstens eine feste Zahl von Tickets.
- **Zeiterfassung:** Die letzten 20 eigenen Zeitbuchungen und die Tages-, Wochen- und Monatssummen samt Tagesverteilung sind im Backend ergänzt. Frei wählbare Zeiträume und die vollständige, paginierte Buchungshistorie fehlen weiterhin. Die neuen Routen müssen auf dem Server bereitgestellt werden.
- **Geräte:** Anlegen/Bearbeiten, Inventur, Wartung, Prüfungen und Geräteverlauf als mobile API-Verträge und Oberflächen vervollständigen. Externe Handscanner mit Tastatureingabe gezielt testen.
- **Aufgaben:** Ticket-Teilaufgaben werden im Ticketdetail angezeigt. Erstellen, Zuweisen und Bearbeiten von Teilaufgaben sowie geteilte Aufgaben, Fälligkeit und Wiederholungen in App und API-Vertrag abgleichen.
- **Authentifizierung:** Sichere, widerrufbare mobile Gerätesitzungen und Android-Passkeys erfordern Servererweiterungen S2/S3. Die aktuelle Cookie-Sitzung und TOTP sind keine vollständige Umsetzung dieser Anforderungen.
- **Unternehmensrichtlinien:** Per MDM steuerbarer verschlüsselter Offline-Modus, Konfliktauflösung und Idempotency-Key-Unterstützung erfordern verbindliche Serverrichtlinien und API-Erweiterungen. Ohne diese wird kein Offline-Schreibmodus aktiviert.
- **Nachweis:** Automatisierte Integrations- und UI-Tests, Sicherheitsprüfungen, Barrierefreiheitsmessungen und gegebenenfalls unabhängiger Penetrationstest fehlen. OWASP-, DSGVO-, ISO- und WCAG-Konformität ist damit nicht nachgewiesen.
- Push (UnifiedPush/FCM), Widgets und Wear OS bleiben offen.
- Release-Signatur und R8-Konfiguration vor Produktion prüfen.
