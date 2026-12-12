#!/usr/bin/env node
/**
 * Regenera el horario oficial de MetroStgo Pro desde un GTFS de DTPM.
 *
 *   node tools/gtfs/metro-timetable.mjs GTFS_20261114_v2.zip
 *
 * Acepta el .zip tal como se baja de dtpm.cl ("GTFS vigente") o la carpeta ya descomprimida.
 * Reescribe app/src/main/java/com/metrostgo/app/data/catalog/MetroTimetableCatalog.kt y muestra
 * notas para revisar (estaciones asociadas por cercanía, estaciones sin trenes, etc.).
 *
 * Opciones:
 *   --pack <archivo>     paquete de datos con las líneas de la app (por defecto data/metro-pack.json)
 *   --catalog <archivo>  catálogo Kotlin a escribir (por defecto el de la app)
 *   --json <archivo>     además guarda el horario como JSON
 *   --check              no escribe nada: solo compara con el catálogo actual
 *
 * Después: sube BundledData.VERSION y regenera data/metro-pack.json con
 * ./gradlew :app:testDebugUnitTest -PwritePack (ver README, "Horarios oficiales").
 */
import { readFileSync, writeFileSync, statSync, readdirSync, openSync, readSync, closeSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { inflateRawSync } from 'node:zlib';
import { buildMetroTimetable } from './metro-timetable-core.mjs';

const FILES = ['routes.txt', 'trips.txt', 'stops.txt', 'stop_times.txt', 'calendar.txt', 'pathways.txt', 'feed_info.txt', 'frequencies.txt'];
const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..', '..');
const DEFAULT_CATALOG = join(ROOT, 'app/src/main/java/com/metrostgo/app/data/catalog/MetroTimetableCatalog.kt');

function parseArgs(argv) {
  const args = { input: null, pack: join(ROOT, 'data/metro-pack.json'), catalog: DEFAULT_CATALOG, json: null, check: false };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--pack') args.pack = argv[++i];
    else if (a === '--catalog') args.catalog = argv[++i];
    else if (a === '--json') args.json = argv[++i];
    else if (a === '--check') args.check = true;
    else if (a.startsWith('--')) throw new Error(`Opción desconocida ${a}`);
    else args.input = a;
  }
  if (!args.input) throw new Error('Uso: node tools/gtfs/metro-timetable.mjs <GTFS.zip o carpeta> [--json salida.json] [--check]');
  return args;
}

/** Lee los archivos pedidos de un .zip (método store o deflate), sin dependencias. */
function readZip(path, wanted) {
  const fd = openSync(path, 'r');
  try {
    const size = statSync(path).size;
    const tailSize = Math.min(size, 65557);
    const tail = Buffer.alloc(tailSize);
    readSync(fd, tail, 0, tailSize, size - tailSize);
    let eocd = -1;
    for (let i = tailSize - 22; i >= 0; i--) if (tail.readUInt32LE(i) === 0x06054b50) { eocd = i; break; }
    if (eocd < 0) throw new Error(`${path} no parece un .zip`);
    const entries = tail.readUInt16LE(eocd + 10);
    const cdSize = tail.readUInt32LE(eocd + 12);
    const cdOffset = tail.readUInt32LE(eocd + 16);
    const cd = Buffer.alloc(cdSize);
    readSync(fd, cd, 0, cdSize, cdOffset);
    const files = {};
    let p = 0;
    for (let n = 0; n < entries; n++) {
      if (cd.readUInt32LE(p) !== 0x02014b50) throw new Error('Directorio del .zip dañado');
      const method = cd.readUInt16LE(p + 10);
      const compressed = cd.readUInt32LE(p + 20);
      const nameLength = cd.readUInt16LE(p + 28);
      const extraLength = cd.readUInt16LE(p + 30);
      const commentLength = cd.readUInt16LE(p + 32);
      const localOffset = cd.readUInt32LE(p + 42);
      const name = cd.toString('utf8', p + 46, p + 46 + nameLength).split('/').pop();
      p += 46 + nameLength + extraLength + commentLength;
      if (!wanted.includes(name)) continue;
      const local = Buffer.alloc(30);
      readSync(fd, local, 0, 30, localOffset);
      const start = localOffset + 30 + local.readUInt16LE(26) + local.readUInt16LE(28);
      const data = Buffer.alloc(compressed);
      readSync(fd, data, 0, compressed, start);
      if (method === 0) files[name] = data.toString('utf8');
      else if (method === 8) files[name] = inflateRawSync(data).toString('utf8');
      else throw new Error(`${name} usa una compresión no soportada (${method})`);
    }
    return files;
  } finally {
    closeSync(fd);
  }
}

function readFolder(path, wanted) {
  const files = {};
  for (const name of readdirSync(path)) if (wanted.includes(name)) files[name] = readFileSync(join(path, name), 'utf8');
  return files;
}

/** JSON con listas en una línea, como el catálogo actual. */
export function formatJson(value, indent = 0) {
  const pad = '  '.repeat(indent);
  const scalar = (v) => v === null || typeof v !== 'object';
  if (Array.isArray(value)) {
    if (value.every(scalar)) return '[' + value.map((v) => JSON.stringify(v)).join(', ') + ']';
    return '[\n' + value.map((v) => `${pad}  ${formatJson(v, indent + 1)}`).join(',\n') + '\n' + pad + ']';
  }
  if (value !== null && typeof value === 'object') {
    const entries = Object.entries(value);
    if (entries.length <= 4 && entries.every(([, v]) => scalar(v))) {
      return '{' + entries.map(([k, v]) => `${JSON.stringify(k)}: ${JSON.stringify(v)}`).join(', ') + '}';
    }
    return '{\n' + entries.map(([k, v]) => `${pad}  ${JSON.stringify(k)}: ${formatJson(v, indent + 1)}`).join(',\n') + '\n' + pad + '}';
  }
  return JSON.stringify(value);
}

export function catalogSource(timetable, generatedFrom, generatedOn) {
  const json = formatJson(timetable);
  if (json.includes('"""') || json.includes('$')) throw new Error('El JSON no cabe en un string crudo de Kotlin');
  return `package com.metrostgo.app.data.catalog

/**
 * Horario oficial de Metro resumido desde el GTFS de DTPM (${timetable.feed}, vigente desde el ${timetable.validFrom}).
 *
 * Generado el ${generatedOn} desde ${generatedFrom} con tools/gtfs/metro-timetable.mjs (ver README,
 * "Horarios oficiales"), solo con los viajes de Metro de Santiago (route_type 1):
 * - runForward/runBackward: mediana del tiempo entre la salida de una estación y la llegada a la
 *   siguiente, en los viajes que no se saltan estaciones. "Forward" es hacia la última estación de
 *   la lista de cada línea en [MetroLinesCatalog].
 * - dwellForward/dwellBackward: mediana del tiempo detenido en cada estación intermedia.
 * - passThroughSaving: segundos que ahorra un tren de Ruta Expresa por estación saltada.
 * - headways: minutos entre trenes por hora (06 a 22 h): mediana de los intervalos en la estación
 *   con más trenes, promedio de los dos sentidos. Lunes a viernes usa el servicio de los lunes.
 * - service: primer y último tren con pasajeros dentro del horario de la red (L-V 06:00, sábado
 *   06:30, domingo y festivos 07:30; cierre 23:00). null = sin trenes con pasajeros en el GTFS.
 * - transfers: recorrido más corto de andén a andén según pathways.txt (sin ascensores ni
 *   torniquetes), mediana entre las zonas de embarque del andén de llegada.
 *
 * Se valida al cargar ([com.metrostgo.app.data.pack.DataPackCodec.decodeTimetable]) y va en el
 * paquete de datos, así un GTFS nuevo llega sin instalar otra versión.
 */
internal object MetroTimetableCatalog {
    const val JSON: String = """
${json}
"""
}
`;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const isZip = statSync(args.input).isFile();
  const files = isZip ? readZip(args.input, FILES) : readFolder(args.input, FILES);
  const pack = JSON.parse(readFileSync(args.pack, 'utf8'));
  const { timetable, report } = buildMetroTimetable(files, pack);
  for (const line of report) console.error(`· ${line}`);
  const name = args.input.split(/[\\/]/).filter(Boolean).pop();
  const months = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
  const today = new Date();
  const generatedOn = `${today.getDate()}-${months[today.getMonth()]}-${today.getFullYear()}`;
  const source = catalogSource(timetable, name, generatedOn);
  if (args.check) {
    const current = readFileSync(args.catalog, 'utf8');
    const json = (text) => JSON.parse(text.slice(text.indexOf('"""') + 3, text.lastIndexOf('"""')));
    const same = JSON.stringify(json(current)) === JSON.stringify(timetable);
    console.log(same ? 'El catálogo ya tiene este horario.' : 'El catálogo es distinto de este GTFS.');
    process.exitCode = same ? 0 : 1;
    return;
  }
  if (args.json) writeFileSync(args.json, JSON.stringify(timetable, null, 2) + '\n');
  writeFileSync(args.catalog, source);
  console.log(`${timetable.feed}: ${timetable.lines.length} líneas, ${timetable.transfers.length} combinaciones → ${args.catalog}`);
  console.log('Ahora sube BundledData.VERSION y corre ./gradlew :app:testDebugUnitTest -PwritePack');
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    main();
  } catch (e) {
    console.error(`Error: ${e.message}`);
    process.exitCode = 2;
  }
}
