// Pruebas del resumen del GTFS con una red de juguete: node --test tools/gtfs/
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { execFileSync } from 'node:child_process';
import { deflateRawSync } from 'node:zlib';
import { buildMetroTimetable, parseCsv, median } from './metro-timetable-core.mjs';

// L1: a-b-c-d; L2: x-c-y (combinación en c).
const pack = {
  lines: [
    { id: 'L1', status: 'OPERATIONAL', stations: ['a', 'b', 'c', 'd'] },
    { id: 'L2', status: 'OPERATIONAL', stations: ['x', 'c', 'y'] },
    { id: 'L7', status: 'UNDER_CONSTRUCTION', stations: ['z'] },
  ],
  stations: [
    { id: 'a', name: 'Alfa', lines: ['L1'], lat: -33.40, lng: -70.60 },
    { id: 'b', name: 'Beta', lines: ['L1'], lat: -33.41, lng: -70.60 },
    { id: 'c', name: 'Ñuñoa Centro', lines: ['L1', 'L2'], lat: -33.42, lng: -70.60 },
    { id: 'd', name: 'Delta', lines: ['L1'], lat: -33.43, lng: -70.60 },
    { id: 'x', name: 'Equis', lines: ['L2'], lat: -33.42, lng: -70.58 },
    { id: 'y', name: 'Ye', lines: ['L2'], lat: -33.42, lng: -70.62 },
    { id: 'z', name: 'Zeta', lines: [], lat: -33.44, lng: -70.60 },
  ],
};

const hms = (s) => `${String(Math.floor(s / 3600)).padStart(2, '0')}:${String(Math.floor(s / 60) % 60).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;

function gtfs() {
  const stops = ['stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station'];
  const station = (id, name, lat, lon) => stops.push(`${id},"${name}",${lat},${lon},1,`);
  station('A', 'Alfa', -33.40, -70.60);
  station('B', 'Beta', -33.41, -70.60);
  station('C', 'Ñuñoa Centro', -33.42, -70.60);
  station('D', 'Delta', -33.43, -70.60);
  station('X', 'Equis', -33.42, -70.58);
  station('Y', 'Ye', -33.42, -70.62);
  for (const [id, parent] of [['A_L1', 'A'], ['B_L1', 'B'], ['C_L1', 'C'], ['D_L1', 'D'], ['X_L2', 'X'], ['C_L2', 'C'], ['Y_L2', 'Y']]) {
    stops.push(`${id},Andén,,,0,${parent}`);
  }
  // Zonas de embarque del andén L1 en C (poniente, centro, oriente) y nodos de la estación.
  stops.push('C:L1_BA1,Poniente,,,4,C_L1', 'C:L1_BA2,Centro,,,4,C_L1', 'C:L1_BA3,Oriente,,,4,C_L1', 'C:L2_BA1,Centro L2,,,4,C_L2');
  stops.push('C:ESC,,,,3,C', 'C:ASC,,,,3,C', 'C:ZNP,,,,3,C');
  const pathways = [
    'pathway_id,from_stop_id,to_stop_id,pathway_mode,is_bidirectional,length,traversal_time',
    'p1,C:L1_BA1,C:L1_BA2,1,1,45,30',
    'p2,C:L1_BA2,C:L1_BA3,1,1,45,30',
    'p3,C:L1_BA2,C:ESC,2,1,,20',
    'p4,C:ESC,C:L2_BA1,1,1,,40',
    'p5,C:L1_BA3,C:ASC,5,1,,5', // ascensor: no se usa
    'p6,C:ASC,C:L2_BA1,1,1,,5',
    'p7,C:L1_BA1,C:ZNP,6,1,,1', // torniquete: no se usa
    'p8,C:ZNP,C:L2_BA1,1,1,,1',
  ];

  const trips = ['route_id,service_id,trip_id,direction_id'];
  const stopTimes = ['trip_id,arrival_time,departure_time,stop_id,stop_sequence,pickup_type,drop_off_type'];
  const L1 = ['A_L1', 'B_L1', 'C_L1', 'D_L1'];
  // Tramos ida: 60, 70, 80 s; vuelta: 65, 75, 85 s. Detención 20 s (30 s en C).
  const addTrip = (id, route, service, platforms, runs, start, { skip = [], lateNoBoarding = false } = {}) => {
    trips.push(`${route},${service},${id},0`);
    let t = start;
    let seq = 1;
    for (let i = 0; i < platforms.length; i++) {
      if (skip.includes(i)) { t += runs[i - 1] ? 0 : 0; continue; }
      const dwell = i === 0 || i === platforms.length - 1 ? 0 : platforms[i].startsWith('C') ? 30 : 20;
      const pickup = lateNoBoarding && t > 23 * 3600 ? 1 : 0;
      stopTimes.push(`${id},${hms(t)},${hms(t + dwell)},${platforms[i]},${seq++},${pickup},0`);
      t += dwell;
      if (i < runs.length) t += runs[i];
    }
  };
  let n = 0;
  for (let start = 6 * 3600; start <= 22 * 3600 + 1800; start += 300) {
    addTrip(`LJ_F_${n}`, 'L1', 'LJ', L1, [60, 70, 80], start, { lateNoBoarding: true });
    addTrip(`LJ_B_${n}`, 'L1', 'LJ', [...L1].reverse(), [85, 75, 65], start + 60, { lateNoBoarding: true });
    n++;
  }
  // Un tren antes de la apertura (sin pasajeros hasta las 06:00) y uno después del cierre.
  addTrip('LJ_F_early', 'L1', 'LJ', L1, [60, 70, 80], 5 * 3600 + 50 * 60);
  addTrip('LJ_F_late', 'L1', 'LJ', L1, [60, 70, 80], 23 * 3600 + 5 * 60, { lateNoBoarding: true });
  // Expreso que se salta B: tarda 60 + 70 - 25 = 105 s de A a C (ahorra 20 de detención + 25... ver abajo).
  trips.push('L1,LJ,LJ_EXP,0');
  stopTimes.push(`LJ_EXP,${hms(8 * 3600 + 30)},${hms(8 * 3600 + 30)},A_L1,1,0,0`);
  stopTimes.push(`LJ_EXP,${hms(8 * 3600 + 150)},${hms(8 * 3600 + 180)},C_L1,2,0,0`);
  stopTimes.push(`LJ_EXP,${hms(8 * 3600 + 260)},${hms(8 * 3600 + 260)},D_L1,3,0,0`);
  // Sábado cada 10 min; domingo sin trenes en A (parten en B).
  for (let start = 6 * 3600 + 1800, k = 0; start <= 22 * 3600; start += 600, k++) {
    addTrip(`S_F_${k}`, 'L1', 'S', L1, [60, 70, 80], start);
    addTrip(`F_F_${k}`, 'L1', 'F', L1.slice(1), [70, 80], start + 3600);
    addTrip(`F_B_${k}`, 'L1', 'F', [...L1].reverse().slice(0, 3), [85, 75], start + 3600);
  }
  // L2 entre semana.
  for (let start = 6 * 3600, k = 0; start <= 22 * 3600; start += 400, k++) {
    addTrip(`L2_F_${k}`, 'L2', 'L', ['X_L2', 'C_L2', 'Y_L2'], [90, 95], start);
    addTrip(`L2_B_${k}`, 'L2', 'L', ['Y_L2', 'C_L2', 'X_L2'], [95, 90], start);
  }
  trips.push('101,L,BUS_1,0');
  stopTimes.push('BUS_1,08:00:00,08:00:00,PB1,1,0,0');

  return {
    'routes.txt': 'route_id,agency_id,route_short_name,route_type\nL1,M,L1,1\nL2,M,L2,1\n101,RM,101,3\n',
    'calendar.txt': [
      'service_id,monday,tuesday,wednesday,thursday,friday,saturday,sunday,start_date,end_date',
      'LJ,1,1,1,1,0,0,0,20261114,20261231',
      'L,1,1,1,1,1,0,0,20261114,20261231',
      'S,0,0,0,0,0,1,0,20261114,20261231',
      'F,0,0,0,0,0,0,1,20261114,20261231',
    ].join('\r\n') + '\r\n',
    'feed_info.txt': 'feed_publisher_name,feed_start_date,feed_end_date,feed_version\nRed,20261114,20261231,V999.20261114\n',
    'trips.txt': trips.join('\n') + '\n',
    'stops.txt': '﻿' + stops.join('\n') + '\n',
    'stop_times.txt': stopTimes.join('\n') + '\n',
    'pathways.txt': pathways.join('\n') + '\n',
  };
}

test('CSV con comillas, BOM y CRLF', () => {
  assert.deepEqual(parseCsv('﻿a,b\r\n"x, y","di ""hola"""\r\n'), [['a', 'b'], ['x, y', 'di "hola"']]);
  assert.equal(median([3, 1, 2]), 2);
  assert.equal(median([4, 1, 2, 3]), 2.5);
  assert.equal(median([]), null);
});

test('resume tramos, detenciones, expreso, frecuencias, horarios y combinaciones', () => {
  const { timetable, report } = buildMetroTimetable(gtfs(), pack);
  assert.equal(timetable.feed, 'GTFS DTPM V999.20261114');
  assert.equal(timetable.validFrom, '2026-11-14');
  assert.equal(timetable.validUntil, '2026-12-31');
  assert.deepEqual(timetable.lines.map((l) => l.line), ['L1', 'L2']);
  const l1 = timetable.lines[0];
  assert.deepEqual(l1.runForward, [60, 70, 80]);
  assert.deepEqual(l1.runBackward, [65, 75, 85]);
  assert.deepEqual(l1.dwellForward, [null, 20, 30, null]);
  assert.deepEqual(l1.dwellBackward, [null, 20, 30, null]);
  // Parando en todas: 60 + 20 + 70 = 150 s de A a C; el expreso tarda 120: ahorra 30 por B.
  assert.equal(l1.passThroughSaving, 30);
  // Un tren cada 5 min entre semana y cada 10 el sábado.
  assert.deepEqual(l1.headways.WEEKDAY, Array(17).fill(5));
  assert.equal(l1.headways.SATURDAY[5], 10);
  // Primer tren desde las 06:00 (el de las 05:50 no lleva pasajeros por la regla de apertura) y
  // último antes de las 23:00 (el de las 23:05 tampoco).
  const weekday = l1.service.WEEKDAY;
  assert.equal(weekday.firstForward[0], 360);
  assert.equal(weekday.lastForward[0], 22 * 60 + 30);
  assert.equal(weekday.firstForward[3], null); // terminal: no sale nada hacia adelante
  assert.equal(weekday.firstBackward[0], null);
  // Domingo: en A no hay trenes con pasajeros.
  assert.equal(l1.service.SUNDAY_HOLIDAY.firstForward[0], null);
  assert.ok(report.some((r) => r.includes('L1 SUNDAY_HOLIDAY') && r.includes('a')));
  // L2 no tiene sábado ni domingo en esta red.
  assert.deepEqual(Object.keys(timetable.lines[1].headways), ['WEEKDAY']);
  // Combinación en C: desde las zonas de embarque de L1 (60+... ), sin ascensor ni torniquete.
  const walk = Object.fromEntries(timetable.transfers.map((t) => [`${t.from}>${t.to}`, t.walkSeconds]));
  // Poniente 30+20+40 = 90, centro 60, oriente 90: mediana 90.
  assert.equal(walk['L1>L2'], 90);
  // Desde L2 (una sola zona) hasta la zona más cercana de L1: 40 + 20 = 60.
  assert.equal(walk['L2>L1'], 60);
});

test('falla si una estación del GTFS no calza con la app', () => {
  const files = gtfs();
  files['stops.txt'] = files['stops.txt'].replace('D,"Delta",-33.43,-70.6', 'D,"Delta",-33.9,-70.9');
  files['stops.txt'] = files['stops.txt'].replace('"Delta"', '"Otra"');
  assert.throws(() => buildMetroTimetable(files, pack), /No sé qué estación/);
});

test('la línea de comandos lee el .zip y escribe el catálogo', () => {
  const dir = mkdtempSync(join(tmpdir(), 'gtfs-'));
  const files = gtfs();
  // .zip mínimo con deflate (el lector no revisa el CRC).
  const locals = [];
  const central = [];
  let offset = 0;
  for (const [name, text] of Object.entries(files)) {
    const data = deflateRawSync(Buffer.from(text, 'utf8'));
    const nameBuf = Buffer.from(name);
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(8, 8);
    local.writeUInt32LE(data.length, 18);
    local.writeUInt32LE(Buffer.byteLength(text), 22);
    local.writeUInt16LE(nameBuf.length, 26);
    locals.push(local, nameBuf, data);
    const entry = Buffer.alloc(46);
    entry.writeUInt32LE(0x02014b50, 0);
    entry.writeUInt16LE(20, 4);
    entry.writeUInt16LE(20, 6);
    entry.writeUInt16LE(8, 10);
    entry.writeUInt32LE(data.length, 20);
    entry.writeUInt32LE(Buffer.byteLength(text), 24);
    entry.writeUInt16LE(nameBuf.length, 28);
    entry.writeUInt32LE(offset, 42);
    central.push(entry, nameBuf);
    offset += 30 + nameBuf.length + data.length;
  }
  const cd = Buffer.concat(central);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(Object.keys(files).length, 8);
  end.writeUInt16LE(Object.keys(files).length, 10);
  end.writeUInt32LE(cd.length, 12);
  end.writeUInt32LE(offset, 16);
  const zip = join(dir, 'GTFS_prueba.zip');
  writeFileSync(zip, Buffer.concat([...locals, cd, end]));
  const packFile = join(dir, 'pack.json');
  writeFileSync(packFile, JSON.stringify(pack));
  const catalog = join(dir, 'Catalog.kt');
  const json = join(dir, 'timetable.json');
  const script = join(dirname(fileURLToPath(import.meta.url)), 'metro-timetable.mjs');
  execFileSync(process.execPath, [script, zip, '--pack', packFile, '--catalog', catalog, '--json', json], { stdio: 'pipe' });
  const source = readFileSync(catalog, 'utf8');
  assert.match(source, /internal object MetroTimetableCatalog/);
  assert.match(source, /GTFS_prueba\.zip/);
  const embedded = JSON.parse(source.slice(source.indexOf('"""') + 3, source.lastIndexOf('"""')));
  assert.deepEqual(embedded, JSON.parse(readFileSync(json, 'utf8')));
  // --check compara sin escribir.
  const check = execFileSync(process.execPath, [script, zip, '--pack', packFile, '--catalog', catalog, '--check'], { encoding: 'utf8', stdio: 'pipe' });
  assert.match(check, /ya tiene este horario/);
});
