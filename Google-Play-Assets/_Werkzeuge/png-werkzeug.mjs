#!/usr/bin/env node
// PNG-Werkzeug ohne Zusatzpakete (nur node:zlib) fuer die Play-Store-Screenshots.
//   info    <datei...>                         Breite, Hoehe, Farbtyp, Alpha, Dateigroesse
//   rgb     <ein> <aus> [x y breite hoehe]     Alphakanal entfernen (auf Weiss), optional zuschneiden
//   pruefen <ordner> <breite> <hoehe>          alle PNGs im Ordner gegen Zielaufloesung, Alpha und 8 MB pruefen
//   pruefe-hell <datei>                        Anteil sehr dunkler Pixel (findet schwarze Raender/Leerflaechen)
import { readFileSync, writeFileSync, readdirSync, statSync } from 'node:fs';
import { inflateSync, deflateSync, crc32 } from 'node:zlib';
import { join } from 'node:path';

const SIGNATURE = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const MAX_BYTES = 8 * 1024 * 1024;

function readChunks(buf) {
  if (!buf.subarray(0, 8).equals(SIGNATURE)) throw new Error('keine PNG-Datei');
  const chunks = [];
  for (let p = 8; p < buf.length;) {
    const len = buf.readUInt32BE(p);
    chunks.push({ type: buf.toString('latin1', p + 4, p + 8), data: buf.subarray(p + 8, p + 8 + len) });
    p += 12 + len;
  }
  return chunks;
}

function header(buf) {
  const ihdr = readChunks(buf).find(c => c.type === 'IHDR').data;
  return { width: ihdr.readUInt32BE(0), height: ihdr.readUInt32BE(4), bitDepth: ihdr[8], colorType: ihdr[9], interlace: ihdr[12] };
}

const CHANNELS = { 0: 1, 2: 3, 4: 2, 6: 4 };
const COLOR_NAMES = { 0: 'Graustufen', 2: 'RGB', 3: 'Palette', 4: 'Graustufen+Alpha', 6: 'RGBA' };
const hasAlphaChannel = (h, chunks) => h.colorType === 4 || h.colorType === 6 || chunks.some(c => c.type === 'tRNS');

function decode(buf) {
  const chunks = readChunks(buf);
  const h = header(buf);
  if (h.bitDepth !== 8 || h.interlace !== 0 || !CHANNELS[h.colorType]) throw new Error(`nicht unterstuetzt: Farbtyp ${h.colorType}, Tiefe ${h.bitDepth}, Interlace ${h.interlace}`);
  const bpp = CHANNELS[h.colorType];
  const raw = inflateSync(Buffer.concat(chunks.filter(c => c.type === 'IDAT').map(c => c.data)));
  const stride = h.width * bpp;
  const out = Buffer.alloc(stride * h.height);
  for (let y = 0; y < h.height; y++) {
    const filter = raw[y * (stride + 1)];
    const line = raw.subarray(y * (stride + 1) + 1, (y + 1) * (stride + 1));
    const row = out.subarray(y * stride, (y + 1) * stride);
    const prev = y > 0 ? out.subarray((y - 1) * stride, y * stride) : null;
    for (let x = 0; x < stride; x++) {
      const a = x >= bpp ? row[x - bpp] : 0;
      const b = prev ? prev[x] : 0;
      const c = prev && x >= bpp ? prev[x - bpp] : 0;
      let v = line[x];
      if (filter === 1) v += a;
      else if (filter === 2) v += b;
      else if (filter === 3) v += (a + b) >> 1;
      else if (filter === 4) { const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); v += pa <= pb && pa <= pc ? a : pb <= pc ? b : c; }
      row[x] = v & 255;
    }
  }
  return { ...h, bpp, pixels: out };
}

// RGB-Ausgabe; transparente Pixel werden auf Weiss gelegt (Screenshots sind ohnehin deckend).
function toRgb(img, crop) {
  const [cx, cy, cw, ch] = crop ?? [0, 0, img.width, img.height];
  if (cx < 0 || cy < 0 || cx + cw > img.width || cy + ch > img.height) throw new Error('Zuschnitt ausserhalb des Bildes');
  const rgb = Buffer.alloc(cw * ch * 3);
  for (let y = 0; y < ch; y++) for (let x = 0; x < cw; x++) {
    const s = ((cy + y) * img.width + (cx + x)) * img.bpp;
    const d = (y * cw + x) * 3;
    const gray = img.bpp <= 2;
    const r = img.pixels[s], g = gray ? r : img.pixels[s + 1], b = gray ? r : img.pixels[s + 2];
    const alpha = img.bpp === 4 ? img.pixels[s + 3] : img.bpp === 2 ? img.pixels[s + 1] : 255;
    rgb[d] = Math.round((r * alpha + 255 * (255 - alpha)) / 255);
    rgb[d + 1] = Math.round((g * alpha + 255 * (255 - alpha)) / 255);
    rgb[d + 2] = Math.round((b * alpha + 255 * (255 - alpha)) / 255);
  }
  return { width: cw, height: ch, rgb };
}

function chunk(type, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'latin1'), data]);
  const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(body) >>> 0);
  return Buffer.concat([len, body, crc]);
}

// Je Zeile der Filter mit der kleinsten Summe (Standard-Heuristik) -> kompakte Dateien.
function encodeRgb({ width, height, rgb }) {
  const stride = width * 3, bpp = 3;
  const out = Buffer.alloc((stride + 1) * height);
  const cand = [0, 1, 2, 3, 4].map(() => Buffer.alloc(stride));
  for (let y = 0; y < height; y++) {
    const row = rgb.subarray(y * stride, (y + 1) * stride);
    const prev = y > 0 ? rgb.subarray((y - 1) * stride, y * stride) : null;
    let best = 0, bestSum = Infinity;
    for (let f = 0; f < 5; f++) {
      const c = cand[f]; let sum = 0;
      for (let x = 0; x < stride; x++) {
        const a = x >= bpp ? row[x - bpp] : 0, b = prev ? prev[x] : 0, cc = prev && x >= bpp ? prev[x - bpp] : 0;
        let pred = 0;
        if (f === 1) pred = a; else if (f === 2) pred = b; else if (f === 3) pred = (a + b) >> 1;
        else if (f === 4) { const p = a + b - cc, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - cc); pred = pa <= pb && pa <= pc ? a : pb <= pc ? b : cc; }
        const v = (row[x] - pred) & 255; c[x] = v; sum += v < 128 ? v : 256 - v;
      }
      if (sum < bestSum) { bestSum = sum; best = f; }
    }
    out[y * (stride + 1)] = best;
    cand[best].copy(out, y * (stride + 1) + 1);
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4); ihdr[8] = 8; ihdr[9] = 2; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
  return Buffer.concat([SIGNATURE, chunk('IHDR', ihdr), chunk('IDAT', deflateSync(out, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

function describe(file) {
  const buf = readFileSync(file);
  const h = header(buf);
  return { file, width: h.width, height: h.height, color: COLOR_NAMES[h.colorType] ?? h.colorType, alpha: hasAlphaChannel(h, readChunks(buf)), bytes: statSync(file).size };
}

const [cmd, ...rest] = process.argv.slice(2);
if (cmd === 'info') {
  for (const f of rest) { const d = describe(f); console.log(`${d.file}\t${d.width}x${d.height}\t${d.color}\talpha=${d.alpha}\t${(d.bytes / 1024).toFixed(0)} KB`); }
} else if (cmd === 'rgb') {
  const [input, output, ...crop] = rest;
  const img = decode(readFileSync(input));
  writeFileSync(output, encodeRgb(toRgb(img, crop.length === 4 ? crop.map(Number) : null)));
  const d = describe(output);
  console.log(`${output}\t${d.width}x${d.height}\t${d.color}\talpha=${d.alpha}\t${(d.bytes / 1024).toFixed(0)} KB`);
} else if (cmd === 'pruefen') {
  const [dir, w, h] = rest;
  let ok = true;
  for (const name of readdirSync(dir).filter(n => n.toLowerCase().endsWith('.png')).sort()) {
    const d = describe(join(dir, name));
    const problems = [];
    if (d.width !== Number(w) || d.height !== Number(h)) problems.push(`Aufloesung ${d.width}x${d.height} statt ${w}x${h}`);
    if (d.alpha) problems.push('enthaelt Alphakanal');
    if (d.bytes > MAX_BYTES) problems.push('groesser als 8 MB');
    if (problems.length) ok = false;
    console.log(`${problems.length ? 'FEHLER' : 'OK    '}\t${name}\t${d.width}x${d.height}\t${d.color}\t${(d.bytes / 1024).toFixed(0)} KB${problems.length ? '\t' + problems.join('; ') : ''}`);
  }
  process.exitCode = ok ? 0 : 1;
} else if (cmd === 'pruefe-hell') {
  const img = decode(readFileSync(rest[0]));
  let dark = 0; const n = img.width * img.height;
  for (let i = 0; i < n; i++) { const s = i * img.bpp; if (img.pixels[s] < 16 && img.pixels[s + 1] < 16 && img.pixels[s + 2] < 16) dark++; }
  console.log(`${rest[0]}\tdunkle Pixel: ${(100 * dark / n).toFixed(1)} %`);
} else {
  console.log('Befehle: info | rgb | pruefen | pruefe-hell');
}
