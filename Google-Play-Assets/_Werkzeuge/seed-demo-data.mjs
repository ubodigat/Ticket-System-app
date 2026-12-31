#!/usr/bin/env node
// Synthetische Demo-Daten fuer die Google-Play-Screenshots -- AUSSCHLIESSLICH fuer eine getrennte Testinstanz.
//
// Sicherungen:
//  * Ohne --ausfuehren / --aufraeumen / --pruefen passiert nichts (nur Plan-Ausgabe).
//  * Zugangsdaten (Serveradresse, Benutzername, Passwort, MFA-Code) werden AUSSCHLIESSLICH interaktiv im Terminal
//    abgefragt. Es gibt bewusst keine Zugangsdatei und keine Umgebungsvariablen dafuer; nichts davon wird gespeichert
//    oder ausgegeben. Stehen TS_BASE_URL/TS_USERNAME/TS_PASSWORD/TS_TOTP_SECRET in der Umgebung, bricht das Skript ab.
//  * Die Serveradresse muss zur Bestaetigung als Hostname ein zweites Mal eingegeben werden (Schutz vor Produktivsystem).
//  * Nur HTTPS; die normale Zertifikatspruefung von Node bleibt aktiv.
//  * Das Manifest (seed-manifest.json) enthaelt nur IDs der hier angelegten Datensaetze, keine Zugangsdaten.
//  * --aufraeumen entfernt/archiviert genau diese Datensaetze wieder. Am Ende wird die Sitzung abgemeldet.
//
// Optional: --meldende=<name1,name2> (Benutzernamen synthetischer Meldender im Serververzeichnis).
//
// Beispiele (PowerShell, in einem eigenen Terminalfenster):
//   node seed-demo-data.mjs --pruefen      (nur Anzahlen anzeigen)
//   node seed-demo-data.mjs --ausfuehren   (Anzahlen anzeigen, dann Demo-Daten anlegen)
//   node seed-demo-data.mjs --aufraeumen
import { readFileSync, writeFileSync, existsSync, renameSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const MANIFEST = join(here, 'seed-manifest.json');
const args = process.argv.slice(2);
const flag = name => args.includes(name);
const option = name => { const hit = args.find(a => a.startsWith(name + '=')); return hit ? hit.slice(name.length + 1) : undefined; };
const log = (...parts) => console.log(...parts);

// ---------------------------------------------------------------------------------------------------------------
// Zugang: nur interaktiv
const CREDENTIAL_ENV = ['TS_BASE_URL', 'TS_USERNAME', 'TS_PASSWORD', 'TS_TOTP_SECRET'];
function rejectStoredCredentials() {
  if (option('--zugang')) throw new Error('Zugangsdateien werden nicht unterstuetzt. Bitte alle Angaben im Terminal eingeben.');
  const found = CREDENTIAL_ENV.filter(k => process.env[k]);
  if (found.length) throw new Error(`Bitte ${found.join(', ')} aus der Umgebung entfernen -- Zugangsdaten werden nur interaktiv abgefragt.`);
}

function parseServer(input) {
  let value = input.trim();
  if (!value) throw new Error('leer');
  if (!/^[a-z][a-z0-9+.-]*:\/\//i.test(value)) value = `https://${value}`;
  const url = new URL(value);
  if (url.protocol !== 'https:') throw new Error('nur HTTPS ist erlaubt');
  if (url.username || url.password) throw new Error('keine Zugangsdaten in der Adresse');
  return url;
}

async function askServer() {
  for (let attempt = 0; attempt < 3; attempt++) {
    let url;
    try { url = parseServer(await ask('Serveradresse der getrennten Testinstanz (z. B. tickets.beispiel.de): ')); }
    catch (err) { if (err.message === 'Abgebrochen.') throw err; log(`Ungueltige Adresse (${err.message}).`); continue; }
    const confirm = await ask(`Sicherheitsabfrage: Ist ${url.host} die getrennte Testinstanz? Hostnamen zur Bestaetigung erneut eingeben: `);
    if (confirm.trim().toLowerCase() === url.host.toLowerCase()) return url;
    log('Die Eingaben stimmen nicht ueberein.');
  }
  throw new Error('Keine Serveradresse bestaetigt.');
}

// Eingabe im Terminal; hidden = ohne Echo (Passwort). Nichts davon wird gespeichert oder ausgegeben.
function ask(question, hidden = false) {
  const stdin = process.stdin;
  if (!stdin.isTTY) return Promise.reject(new Error('Interaktive Eingabe noetig: Skript bitte in einem Terminalfenster starten.'));
  process.stdout.write(question);
  return new Promise((resolve, reject) => {
    let value = '';
    const finish = () => { stdin.off('data', onData); stdin.setRawMode(false); stdin.pause(); process.stdout.write('\n'); };
    const onData = chunk => {
      for (const ch of chunk) {
        if (ch === '\r' || ch === '\n') { finish(); resolve(value.trim()); return; }
        if (ch === '\u0003') { finish(); reject(new Error('Abgebrochen.')); return; }
        if (ch === '\u007f' || ch === '\b') {
          if (value) { value = value.slice(0, -1); if (!hidden) process.stdout.write('\b \b'); }
          continue;
        }
        value += ch;
        if (!hidden) process.stdout.write(ch);
      }
    };
    stdin.setRawMode(true); stdin.setEncoding('utf8'); stdin.resume(); stdin.on('data', onData);
  });
}

async function askOtp() {
  for (let attempt = 0; attempt < 3; attempt++) {
    const code = (await ask('Einmalcode aus der Authenticator-App (6 Ziffern): ')).replace(/\s/g, '');
    if (/^\d{6}$/.test(code)) return code;
    log('Bitte genau 6 Ziffern eingeben.');
  }
  throw new Error('Kein gueltiger Einmalcode eingegeben.');
}

// ---------------------------------------------------------------------------------------------------------------
// HTTP mit Cookie-Sitzung und CSRF-Token wie die App
class Client {
  constructor(base) { this.base = base.replace(/\/+$/, ''); this.jar = new Map(); }
  store(res) {
    for (const cookie of res.headers.getSetCookie?.() ?? []) {
      const pair = cookie.split(';')[0];
      const i = pair.indexOf('=');
      const key = pair.slice(0, i).trim();
      const value = pair.slice(i + 1).trim();
      if (!value || /max-age=0/i.test(cookie) || /expires=thu, 01 jan 1970/i.test(cookie)) this.jar.delete(key);
      else this.jar.set(key, value);
    }
  }
  csrf() { for (const [k, v] of this.jar) if (k.endsWith('csrf_token')) return v; return undefined; }
  async req(method, path, body) {
    const headers = { accept: 'application/json' };
    if (this.jar.size) headers.cookie = [...this.jar].map(([k, v]) => `${k}=${v}`).join('; ');
    if (method !== 'GET') { const t = this.csrf(); if (t) headers['x-csrf-token'] = t; }
    if (body !== undefined) headers['content-type'] = 'application/json';
    const res = await fetch(`${this.base}/${path.replace(/^\//, '')}`, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body), redirect: 'manual'
    });
    this.store(res);
    const text = await res.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch { /* kein JSON */ }
    if (!res.ok) {
      const err = new Error(`${method} /${path.replace(/^\//, '').split('?')[0]} -> HTTP ${res.status}${json?.error ? ' ' + json.error : ''}`);
      err.status = res.status; err.code = json?.error;
      throw err;
    }
    return json;
  }
}

async function login(c) {
  let username = '';
  while (!username) username = await ask('Benutzername: ');
  let password = '';
  while (!password) password = await ask(`Passwort fuer ${username} (Eingabe unsichtbar): `, true);
  let r = await c.req('POST', 'api/v1/auth/login', { username, password });
  password = '';
  if (r?.mfaRequired) {
    if (r.advancedMfa) {
      const token = r.mfaToken;
      const status = await c.req('POST', 'api/v2/mfa/login/status', { token });
      if (status?.enrollmentRequired) throw new Error('MFA ist fuer das Demo-Konto noch nicht eingerichtet (bitte einmal im Web anmelden).');
      if (!status?.satisfied) await c.req('POST', 'api/v2/mfa/login/totp', { token, code: await askOtp() });
      r = await c.req('POST', 'api/v2/mfa/login/finish', { token });
    } else {
      r = await c.req('POST', 'api/v1/auth/mfa-verify', { mfaToken: r.mfaToken, code: await askOtp() });
    }
  }
  const me = await c.req('GET', 'api/v1/auth/me'); // setzt das CSRF-Cookie
  if (!['admin', 'superadmin'].includes(me.user.role)) throw new Error('Das Demo-Konto braucht die Rolle Admin (Geraete, Aufgaben, Zeiterfassung).');
  return me.user;
}

// ---------------------------------------------------------------------------------------------------------------
// Zeitpunkte relativ zu heute (lokale Zeit)
const at = (dayOffset, hour, minute = 0) => {
  const d = new Date(); d.setDate(d.getDate() + dayOffset); d.setHours(hour, minute, 0, 0); return d.toISOString();
};
// Zeitbuchungen duerfen nicht in der Zukunft beginnen: rueckwaerts ab jetzt, auf 5 Minuten gerundet.
const ago = minutes => {
  const d = new Date(Date.now() - minutes * 60_000); d.setSeconds(0, 0); d.setMinutes(d.getMinutes() - (d.getMinutes() % 5)); return d.toISOString();
};

// Synthetische Inhalte (keine echten Personen, Adressen oder Firmen)
const DEVICES = [
  { key: 'printer', name: 'Multifunktionsdrucker 2. OG', category: 'Drucker', manufacturer: 'HP', model: 'Color LaserJet Pro MFP 4301', serial: 'CNB3K7H2QX', status: 'in_use', condition: 'fair' },
  { key: 'laptop', name: 'Notebook Vertrieb 07', category: 'Notebook', manufacturer: 'Lenovo', model: 'ThinkPad T14 Gen 5', serial: 'PF4X2K7Q', status: 'in_use', condition: 'good' },
  { key: 'monitor', name: 'Monitor Arbeitsplatz 14', category: 'Monitor', manufacturer: 'Dell', model: 'P2723D', serial: 'CN0F7KX2', status: 'in_use', condition: 'poor' },
  { key: 'ap', name: 'Access Point Besprechungsraum Nord', category: 'Netzwerk', manufacturer: 'Ubiquiti', model: 'U6 Pro', serial: 'U6P-74ACB9', status: 'in_use', condition: 'good' },
  { key: 'onboarding', name: 'Notebook Onboarding 12', category: 'Notebook', manufacturer: 'Dell', model: 'Latitude 5450', serial: 'DL5450-8QZ3', status: 'in_stock', condition: 'new' },
  { key: 'dock', name: 'Dockingstation Ersatz 03', category: 'Zubehör', manufacturer: 'Lenovo', model: 'ThinkPad Universal USB-C Dock', serial: 'LNV-DK-30417', status: 'in_stock', condition: 'good' }
];

const TICKETS = [
  { key: 'printer', title: 'Drucker im 2. OG druckt nur leere Seiten', priority: 'Hoch', categories: ['Hardware', 'Drucker', 'Geräte'], device: 'printer', status: 'In Bearbeitung', assign: true,
    description: 'Seit heute Morgen kommen am Multifunktionsdrucker im 2. OG nur leere Seiten heraus. Das Display zeigt kurz den Fehlercode 50.2. Betroffen sind alle Druckaufträge der Abteilung.' },
  { key: 'vpn', title: 'VPN-Verbindung bricht nach etwa 10 Minuten ab', priority: 'Kritisch', categories: ['Netzwerk', 'VPN', 'Infrastruktur'], status: 'In Bearbeitung', assign: true,
    description: 'Im Homeoffice trennt sich die VPN-Verbindung regelmäßig nach rund 10 Minuten. Danach ist eine erneute Anmeldung nötig. Mehrere Kolleginnen und Kollegen aus dem Vertrieb sind betroffen.' },
  { key: 'outlook', title: 'Outlook synchronisiert den Teamkalender nicht', priority: 'Normal', categories: ['Software', 'Anwendungen', 'Office'], status: 'Warten auf Benutzer', assign: true,
    waiting: 'Bitte starten Sie Outlook neu und prüfen Sie, ob die Termine danach erscheinen.',
    description: 'Neue Termine im gemeinsamen Teamkalender erscheinen in Outlook erst nach mehreren Stunden. In der Webansicht sind sie sofort sichtbar.' },
  { key: 'wifi', title: 'WLAN im Besprechungsraum Nord instabil', priority: 'Hoch', categories: ['Netzwerk', 'WLAN', 'Infrastruktur'], device: 'ap', status: 'Neu', assign: false,
    description: 'Während Videokonferenzen bricht das WLAN im Besprechungsraum Nord mehrmals ab. Am Platz direkt neben dem Access Point ist der Empfang stabil.' },
  { key: 'onboarding', title: 'Arbeitsplatz für neue Mitarbeiterin vorbereiten', priority: 'Normal', categories: ['Hardware', 'Arbeitsplatz', 'Geräte'], device: 'onboarding', status: 'In Bearbeitung', assign: true,
    description: 'Für den Start am Montag werden Notebook, Dockingstation, Monitor und Zugänge für den Vertrieb benötigt.' },
  { key: 'cad', title: 'Lizenz der CAD-Software läuft Ende des Monats ab', priority: 'Normal', categories: ['Software', 'Lizenzen', 'Anwendungen'], status: 'Neu', assign: false,
    description: 'Die Netzwerklizenz für die Konstruktionsabteilung läuft zum Monatsende aus. Bitte Verlängerung für 12 Arbeitsplätze anstoßen.' },
  { key: 'monitor', title: 'Monitor an Arbeitsplatz 14 flackert', priority: 'Niedrig', categories: ['Hardware', 'Geräte'], device: 'monitor', status: 'Neu', assign: false,
    description: 'Der Monitor flackert nach dem Einschalten etwa eine Minute lang, danach ist das Bild normal.' },
  { key: 'share', title: 'Zugriff auf Projektlaufwerk „Marketing 2027“', priority: 'Niedrig', categories: ['Berechtigungen', 'Software', 'Anwendungen'], status: 'Neu', assign: false,
    description: 'Für die Kampagnenplanung wird Lesezugriff auf das Projektlaufwerk „Marketing 2027“ benötigt.' }
];

const PRINTER_CONVERSATION = [
  { type: 'message', content: 'Guten Morgen, vielen Dank für die Meldung. Wir haben die Störung aufgenommen und schauen uns den Drucker heute bis 11 Uhr vor Ort an.' },
  { type: 'note', content: 'Fehlercode 50.2 deutet auf die Fixiereinheit hin. Ersatzteil beim Lieferanten angefragt, Lieferung voraussichtlich morgen.' },
  { type: 'message', content: 'Kurzes Update: Das Ersatzteil wird morgen geliefert. Bis dahin können Sie den Drucker im 3. OG verwenden.' }
];
const TICKET_TODOS = {
  printer: ['Ersatz-Fixiereinheit einbauen', 'Testdruck nach der Reparatur durchführen'],
  onboarding: ['Benutzerkonto und E-Mail-Postfach anlegen', 'Notebook einrichten und verschlüsseln', 'Arbeitsplatz verkabeln']
};
const PERSONAL_TODOS = [
  { content: 'Backup-Protokolle der Woche prüfen', due: at(1, 9) },
  { content: 'Angebot für neue Dockingstations einholen', due: at(3, 12) },
  { content: 'Passwortrichtlinie im Team-Meeting vorstellen', due: at(6, 10) },
  { content: 'Toner für das 2. OG bestellen', due: at(-1, 16), done: true }
];
// Nacheinander, ohne Überschneidung, die letzte endet ca. 15 Minuten vor dem Anlegen.
const TIME_ENTRIES = [
  { ticket: 'onboarding', minutes: 60, note: 'Notebook vorbereitet und Updates installiert', start: ago(195) },
  { ticket: 'printer', minutes: 45, note: 'Fehleranalyse am Drucker, Fehlercode ausgelesen', start: ago(130) },
  { ticket: 'outlook', minutes: 20, note: 'Kalenderberechtigungen geprüft', start: ago(80) },
  { ticket: 'vpn', minutes: 35, note: 'VPN-Protokolle ausgewertet', start: ago(55) }
];

// ---------------------------------------------------------------------------------------------------------------
let manifest = existsSync(MANIFEST) ? JSON.parse(readFileSync(MANIFEST, 'utf8')) : null;
// Bereits aufgeraeumtes Manifest als Nachweis aufbewahren und einen neuen Lauf erlauben.
function archiveCleanedManifest() {
  if (!manifest?.cleaned) return;
  let n = 1;
  while (existsSync(join(here, `seed-manifest.aufgeraeumt-${n}.json`))) n++;
  renameSync(MANIFEST, join(here, `seed-manifest.aufgeraeumt-${n}.json`));
  log(`Aufgeraeumtes Manifest aufbewahrt als seed-manifest.aufgeraeumt-${n}.json`);
  manifest = null;
}
const save = m => writeFileSync(MANIFEST, JSON.stringify(m, null, 2) + '\n');
const pick = (names, wanted) => wanted.map(w => names.find(n => n.toLowerCase() === w.toLowerCase())).find(Boolean);

async function step(label, fn) {
  try { const result = await fn(); log(`  ✓ ${label}`); return result; }
  catch (err) { log(`  ! ${label}: ${err.message}`); return undefined; }
}

async function seed(c, me, requesterNames) {
  if (manifest && !flag('--erneut')) throw new Error('seed-manifest.json existiert bereits. Erst --aufraeumen ausfuehren oder --erneut angeben.');
  const m = { base: c.base, created: new Date().toISOString(), assetCategories: [], devices: {}, tickets: {}, ticketTodos: [], todos: [], timeEntries: [], timer: null };
  save(m);

  // Ticketkategorien und Standort nur verwenden, wenn vorhanden (nichts in den Systemeinstellungen anlegen).
  const categories = (await step('Ticketkategorien gelesen', () => c.req('GET', 'api/v2/categories')))?.categories?.filter(x => !x.archived).map(x => x.name) ?? [];
  const location = me.location_ids?.[0];

  // Meldende (optional): synthetische Konten aus dem Serververzeichnis
  let requesters = [];
  if (requesterNames.length) {
    const users = (await step('Serververzeichnis gelesen', () => c.req('GET', 'api/v2/users/directory')))?.users ?? [];
    requesters = requesterNames.map(name => users.find(u => u.username === name)).filter(Boolean);
    log(`    ${requesters.length} von ${requesterNames.length} Meldenden gefunden`);
  }

  // Geraete
  const assetCats = (await step('Gerätekategorien gelesen', () => c.req('GET', 'api/v2/asset-categories')))?.categories;
  if (assetCats) {
    const catIds = new Map(assetCats.filter(x => !x.archived).map(x => [x.name.toLowerCase(), x.id]));
    for (const name of [...new Set(DEVICES.map(d => d.category))]) {
      if (catIds.has(name.toLowerCase())) continue;
      const created = await step(`Gerätekategorie „${name}“ angelegt`, () => c.req('POST', 'api/v2/asset-categories', { name }));
      if (created?.id) { catIds.set(name.toLowerCase(), created.id); m.assetCategories.push(created.id); save(m); }
    }
    for (const d of DEVICES) {
      const category_id = catIds.get(d.category.toLowerCase()) ?? [...catIds.values()][0];
      if (!category_id) break;
      const body = { name: d.name, category_id, manufacturer: d.manufacturer, model: d.model, serial_number: d.serial, status: d.status, asset_condition: d.condition };
      let saved = await step(`Gerät „${d.name}“`, () => c.req('POST', 'api/v2/devices', body));
      if (!saved) { delete body.status; saved = await step(`Gerät „${d.name}“ (Standardstatus)`, () => c.req('POST', 'api/v2/devices', body)); }
      const id = saved?.id ?? saved?.device?.id;
      if (id) { m.devices[d.key] = id; save(m); }
    }
  } else log('    Geräte übersprungen (Modul aus oder keine Rechte).');

  // Tickets
  for (const [index, t] of TICKETS.entries()) {
    const body = { title: t.title, description: t.description, priority: t.priority };
    const category = pick(categories, t.categories);
    if (category) body.category = category;
    if (location) body.location_id = location;
    if (t.device && m.devices[t.device]) body.device_id = m.devices[t.device];
    const requester = requesters.length ? requesters[index % requesters.length] : null;
    if (requester) body.on_behalf_of_user_id = requester.id;
    let created = await step(`Ticket „${t.title}“`, () => c.req('POST', 'api/v2/tickets', body));
    if (!created && body.category) { delete body.category; created = await step('  erneut ohne Kategorie', () => c.req('POST', 'api/v2/tickets', body)); }
    const id = created?.ticket?.id ?? created?.id;
    if (!id) continue;
    m.tickets[t.key] = id; save(m);
    const patch = {};
    if (t.assign) patch.assigned_to_user_id = me.id;
    if (t.status && t.status !== 'Neu') patch.status = t.status;
    if (t.waiting) patch.waiting_message = t.waiting;
    if (Object.keys(patch).length) await step('  Status/Zuweisung', () => c.req('PATCH', `api/v2/tickets/${id}`, patch));
  }

  // Verlauf am Druckerticket
  if (m.tickets.printer) {
    for (const entry of PRINTER_CONVERSATION) {
      if (entry.type === 'message') await step('  Antwort im Druckerticket', () => c.req('POST', `api/v2/tickets/${m.tickets.printer}/messages`, { content: entry.content }));
      else await step('  Interne Notiz im Druckerticket', () => c.req('POST', `api/v2/tickets/${m.tickets.printer}/notes`, { content: entry.content, stream: 'admin-chat', note_type: 'Notiz' }));
    }
  }

  // Ticket-Teilaufgaben
  for (const [key, items] of Object.entries(TICKET_TODOS)) {
    if (!m.tickets[key]) continue;
    for (const content of items) {
      const r = await step(`Teilaufgabe „${content}“`, () => c.req('POST', `api/v2/tickets/${m.tickets[key]}/todos`, { content, assignee_user_id: me.id }));
      if (r?.id) { m.ticketTodos.push({ ticket: m.tickets[key], id: r.id }); save(m); }
    }
  }

  // Persoenliche Aufgaben
  for (const todo of PERSONAL_TODOS) {
    const r = await step(`Aufgabe „${todo.content}“`, () => c.req('POST', 'api/v2/todos', { content: todo.content, due_at: todo.due, recipient_ids: [] }));
    if (r?.id) {
      m.todos.push(r.id); save(m);
      if (todo.done) await step('  als erledigt markiert', () => c.req('PATCH', `api/v2/todos/${r.id}`, { done: true }));
    }
  }

  // Zeitbuchungen
  for (const e of TIME_ENTRIES) {
    if (!m.tickets[e.ticket]) continue;
    const r = await step(`Zeitbuchung ${e.minutes} min`, () => c.req('POST', `api/v2/tickets/${m.tickets[e.ticket]}/time-entries`, { minutes: e.minutes, note: e.note, started_at: e.start }));
    if (r?.id) { m.timeEntries.push({ ticket: m.tickets[e.ticket], id: r.id }); save(m); }
  }

  if (!flag('--ohne-timer')) await startTimer(c, m);
  log(`\nFertig. Manifest: ${MANIFEST}`);
}

async function startTimer(c, m) {
  const current = (await c.req('GET', 'api/v2/work-timer'))?.timer;
  if (current) { log('  ! Es läuft bereits ein Timer dieses Kontos – nicht ersetzt.'); return; }
  if (!m.tickets.vpn) return;
  const r = await step('Timer für das VPN-Ticket gestartet', () => c.req('POST', 'api/v2/work-timer', { ticketId: m.tickets.vpn }));
  if (r?.timer?.id) { m.timer = r.timer.id; save(m); }
}

async function cleanup(c) {
  if (!manifest) throw new Error('Kein seed-manifest.json gefunden – nichts aufzuräumen.');
  if (manifest.base !== c.base) throw new Error(`Manifest gehört zu ${manifest.base}, nicht zu ${c.base}.`);
  if (manifest.timer) {
    await step('Demo-Timer gestoppt', () => c.req('POST', `api/v2/work-timer/${manifest.timer}/stop`));
    // Es gibt keinen Verwerfen-Endpunkt: kurz abschliessen, die Buchung wird mit dem Demo-Ticket archiviert.
    await step('Demo-Timer abgeschlossen', () => c.req('POST', `api/v2/work-timer/${manifest.timer}/complete`, { activity: 'Demo-Daten entfernt', minutes: 1 }));
  }
  for (const e of manifest.timeEntries) await step('Zeitbuchung gelöscht', () => c.req('DELETE', `api/v2/tickets/${e.ticket}/time-entries/${e.id}`));
  for (const t of manifest.ticketTodos) await step('Teilaufgabe gelöscht', () => c.req('DELETE', `api/v2/tickets/${t.ticket}/todos/${t.id}`));
  for (const id of manifest.todos) await step('Aufgabe gelöscht', () => c.req('DELETE', `api/v2/todos/${id}`));
  for (const id of Object.values(manifest.tickets)) await step('Ticket archiviert', () => c.req('PATCH', `api/v2/tickets/${id}`, { archived: true }));
  for (const id of Object.values(manifest.devices)) await step('Gerät archiviert', () => c.req('PATCH', `api/v2/devices/${id}`, { archived: true }));
  for (const id of manifest.assetCategories) await step('Gerätekategorie archiviert', () => c.req('PATCH', `api/v2/asset-categories/${id}`, { archived: true }));
  save({ ...manifest, cleaned: new Date().toISOString() });
  log('\nAufgeräumt. Das Manifest bleibt als Nachweis erhalten (Feld "cleaned").');
}

// Nur Anzahlen ausgeben, keine Inhalte: hilft zu beurteilen, ob die Instanz ausschliesslich synthetische Daten enthaelt.
async function inspect(c, me) {
  const info = await c.req('GET', 'api/app-info').catch(err => (err.status === 404 ? null : Promise.reject(err)));
  log(`  Serverfähigkeiten: ${info ? info.features.join(', ') : 'keine (älterer Serverstand, /api/app-info fehlt)'}`);
  log(`  Angemeldet als Rolle: ${me.role}`);
  const tickets = await c.req('GET', 'api/v2/tickets?limit=500');
  log(`  Sichtbare offene/aktive Tickets (bis 500): ${tickets.tickets.length}${tickets.next_cursor ? '+' : ''}`);
  const devices = await c.req('GET', 'api/v2/devices?limit=200').catch(() => null);
  if (devices) log(`  Geräte: ${devices.total ?? devices.devices?.length ?? '?'}`);
  const todos = await c.req('GET', 'api/v2/todos').catch(() => null);
  if (todos) log(`  Aufgaben: ${todos.todos?.length ?? '?'}`);
  const users = await c.req('GET', 'api/v2/users/directory').catch(() => null);
  if (users) log(`  Konten im Verzeichnis: ${users.users?.length ?? '?'}`);
}

// ---------------------------------------------------------------------------------------------------------------
async function main() {
  const mode = flag('--ausfuehren') ? 'seed' : flag('--aufraeumen') ? 'cleanup' : flag('--pruefen') ? 'inspect' : 'plan';
  if (mode === 'plan') {
    log('Plan (nichts wird ausgeführt):');
    log(`  ${DEVICES.length} Geräte, ${TICKETS.length} Tickets, ${PRINTER_CONVERSATION.length} Verlaufseinträge,`);
    log(`  ${Object.values(TICKET_TODOS).flat().length} Teilaufgaben, ${PERSONAL_TODOS.length} Aufgaben, ${TIME_ENTRIES.length} Zeitbuchungen, 1 laufender Timer.`);
    log('Ausführen mit --pruefen | --ausfuehren | --aufraeumen.');
    return;
  }
  rejectStoredCredentials();
  if (mode === 'seed') archiveCleanedManifest();
  if (mode === 'cleanup' && manifest?.cleaned) throw new Error('Diese Demo-Daten wurden bereits aufgeraeumt.');
  if (mode === 'seed' && manifest && !flag('--erneut')) throw new Error('seed-manifest.json existiert bereits. Erst --aufraeumen ausfuehren oder --erneut angeben.');
  const requesterNames = (option('--meldende') || '').split(',').map(s => s.trim()).filter(Boolean);
  const url = await askServer();
  const c = new Client(url.origin + url.pathname);
  log(`Testinstanz: ${url.host}`);
  let loggedIn = false;
  try {
    const me = await login(c);
    loggedIn = true;
    log('Anmeldung erfolgreich.');
    if (mode === 'inspect' || mode === 'seed') await inspect(c, me);
    if (mode === 'seed') { log('\nLege synthetische Demo-Daten an:'); await seed(c, me, requesterNames); }
    if (mode === 'cleanup') await cleanup(c);
  } finally {
    if (loggedIn) { await c.req('POST', 'api/v1/auth/logout').catch(() => {}); log('Sitzung des Skripts abgemeldet.'); }
  }
}

main().catch(err => { console.error(`Abbruch: ${err.message}`); process.exitCode = 1; });
