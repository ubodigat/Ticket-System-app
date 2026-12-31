# Google-Play-Screenshots – Ablauf

Dieser Ordner enthält nur Werkzeuge. Er gehört **nicht** in das ZIP für Google Play.

## Emulatoren (bereits angelegt)

| AVD | Auflösung | Zweck |
| --- | --- | --- |
| `PlayShot_Phone` | 1080 × 1920, 420 dpi, Hochformat | 8 Smartphone-Screenshots |
| `PlayShot_Tablet7` | 1920 × 1080, 280 dpi (≈ 1097 × 617 dp), Querformat | 6 Screenshots 7-Zoll-Tablet |
| `PlayShot_Tablet10` | 2560 × 1440, 320 dpi (1280 × 720 dp), Querformat | 6 Screenshots 10-Zoll-Tablet |
| `foldable_1_1` | innen 2106 × 2106 (1:1), Scharnier-Sensor | Foldable 1:1 |
| `foldable_4_3` | innen 2688 × 2016 (4:3), zugeklappt 1260 × 2016 (10:16) | Foldable 4:3 und Außendisplay |

`create-avds.ps1` dokumentiert die Telefon-/Tablet-Konfiguration (System-Image android-37.2, bereits installiert).
Die Foldable-AVDs stammen aus den Profilen des Android-CLI (System-Image android-36).

## Voraussetzungen auf der Testinstanz

1. **Aktueller Serverstand**: Die Testinstanz muss den aktuellen Stand des Web-Repositorys (Branch
   `feature/mobile-app-api`) ausführen. Prüfung: `https://<testinstanz>/api/app-info` muss HTTP 200 liefern.
   Andernfalls zeigt die App in der Zeiterfassung und bei den Ticket-Schnellfiltern Update-Hinweise.
2. **Demo-Konto** mit Rolle *Admin* und synthetischem Namen (z. B. „Lena Fischer“, Benutzername `l.fischer`),
   Modul *Geräteverwaltung* aktiv und Geräte-Rechte „Bearbeiten“ und „Geräteverwaltung einrichten“.
3. **Nur synthetische Daten**: Administratoren sehen alle Tickets. Mit `--pruefen` werden nur Anzahlen gezeigt.
4. Optional: 2–3 synthetische Meldende (z. B. „Jonas Keller“, „Mara Schneider“) für `--meldende=<namen>`.

## Zugangsdaten: nur interaktiv

Es gibt **keine Zugangsdatei** und keine Umgebungsvariablen für Zugangsdaten. Serveradresse, Benutzername, Passwort
(unsichtbar) und MFA-Einmalcode gibt die zuständige Person selbst im Terminal ein; die Serveradresse wird zur
Bestätigung ein zweites Mal als Hostname abgefragt. Nichts davon wird gespeichert oder ausgegeben; am Ende meldet
das Skript seine Sitzung ab. Stehen `TS_BASE_URL`, `TS_USERNAME`, `TS_PASSWORD` oder `TS_TOTP_SECRET` in der
Umgebung, bricht es ab. In den Emulatoren meldet sich die Person ebenfalls selbst an (reguläre, verschlüsselte
Sitzungsverwaltung der App). Das Skript deshalb in einem eigenen Terminalfenster starten.

## Testdaten

```powershell
$n = "C:\Program Files\nodejs\node.exe"
& $n seed-demo-data.mjs                                             # nur Plan
& $n seed-demo-data.mjs --pruefen      # nur Anzahlen
& $n seed-demo-data.mjs --ausfuehren   # Anzahlen zeigen, dann Demo-Daten anlegen
& $n seed-demo-data.mjs --aufraeumen
```

Angelegt werden 6 Geräte, 8 Tickets (Drucker, VPN, Outlook, WLAN, Onboarding, CAD-Lizenz, Monitor, Laufwerk),
Verlauf mit Antworten und interner Notiz, 5 Teilaufgaben, 4 persönliche Aufgaben, 4 Zeitbuchungen und ein laufender
Timer. Die IDs stehen in `seed-manifest.json`; `--aufraeumen` entfernt bzw. archiviert genau diese Datensätze.

## Aufnahme und Prüfung

- Statusleiste: System-UI-Demo-Modus (Uhr 10:00, volles WLAN/Akku, keine Benachrichtigungssymbole).
- App-Sprache: `adb shell cmd locale set-app-locales com.ubodigat.ticketsystem.debug --locales de-DE`.
- Aufnahme: `adb shell screencap -p /sdcard/x.png` + `adb pull` (keine PowerShell-Umleitung, die beschädigt Binärdaten).
- Nachbearbeitung: `node png-werkzeug.mjs rgb <roh.png> <ziel.png>` entfernt den Alphakanal verlustfrei.
- Prüfung: `node png-werkzeug.mjs pruefen <ordner> <breite> <höhe>` (Auflösung, kein Alpha, ≤ 8 MB).
