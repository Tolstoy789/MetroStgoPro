/**
 * Resume el GTFS de DTPM en el horario oficial que usa MetroStgo Pro (MetroTimetableCatalog.kt).
 *
 * Sin dependencias: corre en Node 18+ (metro-timetable.mjs) y también en un navegador. Recibe los
 * archivos del GTFS como texto y el paquete de datos de la app (data/metro-pack.json), que da el
 * orden de las estaciones de cada línea.
 *
 * Método (el mismo que describe el KDoc del catálogo generado):
 * - Solo viajes de Metro: route_type 1 con route_id (o route_short_name) igual a una línea en
 *   servicio de la app. "Forward" es hacia la última estación de la lista de la línea.
 * - Tramos: mediana del tiempo entre la salida de una estación y la llegada a la siguiente, en los
 *   pares de paradas consecutivas que no se saltan estaciones (todos los días de servicio).
 * - Detenciones: mediana de salida menos llegada en cada estación intermedia del viaje.
 * - Ahorro expreso: en los tramos donde un tren se salta estaciones, lo que tarda menos que un tren
 *   que para en todas (tramos + detenciones medianas), dividido por las estaciones saltadas.
 *   Mediana por sentido y luego el promedio de los dos sentidos.
 * - Frecuencia por hora (06 a 22 h): en cada sentido, mediana de los intervalos entre salidas en la
 *   estación con más trenes; luego el promedio de los dos sentidos.
 * - Primer y último tren con pasajeros (pickup_type distinto de 1) por estación y sentido, dentro
 *   del horario de la red: desde la apertura del día hasta las 23:00.
 * - Tipos de día: lunes a viernes usa el servicio activo los lunes (calendar.txt), sábado el de los
 *   sábados y domingo y festivos el de los domingos.
 * - Combinaciones: recorrido más corto por pathways.txt entre las zonas de embarque de los andenes
 *   de una línea y los de la otra, sin ascensores ni torniquetes; mediana entre las zonas de origen.
 */

export const DAY_TYPES = ['WEEKDAY', 'SATURDAY', 'SUNDAY_HOLIDAY'];
const DAY_COLUMN = { WEEKDAY: 'monday', SATURDAY: 'saturday', SUNDAY_HOLIDAY: 'sunday' };

/** Horario de la red (metro.cl), en segundos desde la medianoche. Igual que OperatingHours en la app. */
export const NETWORK_OPENING = { WEEKDAY: 6 * 3600, SATURDAY: 6 * 3600 + 1800, SUNDAY_HOLIDAY: 7 * 3600 + 1800 };
export const NETWORK_CLOSING = 23 * 3600;

export const FIRST_HEADWAY_HOUR = 6;
export const HEADWAY_HOURS = 17;

/** pathway_mode que no sirven para combinar a pie dentro de la zona pagada: ascensor, torniquete y salida. */
const ELEVATOR = '5';
const GATES = new Set(['6', '7']);
const WALK_SPEED_M_S = 1.2;

// ---------------------------------------------------------------------------------------------
// Utilidades

/** Filas de un CSV de GTFS como arreglos de texto. Acepta BOM, CRLF y campos entre comillas. */
export function parseCsv(text) {
  const rows = [];
  forEachCsvRow(text, (row) => rows.push(row));
  return rows;
}

export function forEachCsvRow(text, callback) {
  let start = text.charCodeAt(0) === 0xfeff ? 1 : 0;
  const length = text.length;
  while (start < length) {
    let end = text.indexOf('\n', start);
    if (end < 0) end = length;
    let line = text.slice(start, end);
    // Un campo entre comillas puede traer saltos de línea: se junta hasta cerrar las comillas.
    while (countQuotes(line) % 2 === 1 && end < length) {
      const next = text.indexOf('\n', end + 1);
      const stop = next < 0 ? length : next;
      line += '\n' + text.slice(end + 1, stop);
      end = stop;
    }
    if (line.endsWith('\r')) line = line.slice(0, -1);
    if (line.length > 0) callback(line.indexOf('"') < 0 ? line.split(',') : splitQuoted(line));
    start = end + 1;
  }
}

function countQuotes(line) {
  let count = 0;
  for (let i = line.indexOf('"'); i >= 0; i = line.indexOf('"', i + 1)) count++;
  return count;
}

function splitQuoted(line) {
  const fields = [];
  let field = '';
  let quoted = false;
  for (let i = 0; i < line.length; i++) {
    const c = line[i];
    if (quoted) {
      if (c === '"' && line[i + 1] === '"') { field += '"'; i++; }
      else if (c === '"') quoted = false;
      else field += c;
    } else if (c === '"') quoted = true;
    else if (c === ',') { fields.push(field); field = ''; }
    else field += c;
  }
  fields.push(field);
  return fields;
}

/** Tabla con encabezado: get(fila, 'columna'). */
function table(text, name) {
  const rows = parseCsv(text);
  if (rows.length === 0) throw new Error(`${name} está vacío`);
  const header = rows[0].map((h) => h.trim());
  const columns = new Map(header.map((h, i) => [h, i]));
  const get = (row, column) => {
    const i = columns.get(column);
    return i === undefined ? '' : (row[i] ?? '').trim();
  };
  const require = (...names) => {
    for (const n of names) if (!columns.has(n)) throw new Error(`${name} no tiene la columna ${n}`);
  };
  return { rows: rows.slice(1), get, require, columns };
}

export function normalizeName(text) {
  return text.normalize('NFKD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]/g, '');
}

function toSeconds(time) {
  const parts = time.split(':');
  if (parts.length !== 3) throw new Error(`Hora inválida "${time}"`);
  return Number(parts[0]) * 3600 + Number(parts[1]) * 60 + Number(parts[2]);
}

export function median(values) {
  if (!values || values.length === 0) return null;
  const sorted = Float64Array.from(values).sort();
  const mid = sorted.length >> 1;
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

const round1 = (x) => Math.round(x * 10) / 10;
const isoDate = (yyyymmdd) => `${yyyymmdd.slice(0, 4)}-${yyyymmdd.slice(4, 6)}-${yyyymmdd.slice(6, 8)}`;

function distanceMeters(lat1, lon1, lat2, lon2) {
  const rad = Math.PI / 180;
  const dLat = (lat2 - lat1) * rad;
  const dLon = (lon2 - lon1) * rad;
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(dLon / 2) ** 2;
  return 2 * 6371000 * Math.asin(Math.sqrt(a));
}

// ---------------------------------------------------------------------------------------------
// Resumen

/**
 * @param files objeto con el texto de cada archivo del GTFS: routes.txt, trips.txt, stops.txt,
 *   stop_times.txt, calendar.txt, pathways.txt y, si vienen, feed_info.txt y frequencies.txt.
 * @param pack el JSON de data/metro-pack.json ya parseado.
 * @returns { timetable, report }: timetable es el JSON de MetroTimetableCatalog; report, notas para revisar.
 */
export function buildMetroTimetable(files, pack) {
  const report = [];
  const need = (name) => {
    const text = files[name];
    if (typeof text !== 'string') throw new Error(`Falta ${name} en el GTFS`);
    return text;
  };

  // Líneas en servicio de la app y sus estaciones.
  const appLines = pack.lines.filter((l) => l.status === 'OPERATIONAL');
  const appStations = new Map(pack.stations.map((s) => [s.id, s]));
  const lineById = new Map(appLines.map((l) => [l.id, l]));

  // Rutas de Metro.
  const routes = table(need('routes.txt'), 'routes.txt');
  routes.require('route_id', 'route_type');
  const routeLine = new Map();
  for (const row of routes.rows) {
    if (routes.get(row, 'route_type') !== '1') continue;
    const id = routes.get(row, 'route_id');
    const code = lineById.has(id) ? id : routes.get(row, 'route_short_name');
    if (lineById.has(code)) routeLine.set(id, code);
  }
  for (const line of appLines) {
    if (![...routeLine.values()].includes(line.id)) report.push(`Sin viajes en el GTFS para ${line.id}: queda sin horario oficial.`);
  }

  // Servicios por tipo de día.
  const calendar = table(need('calendar.txt'), 'calendar.txt');
  calendar.require('service_id', 'monday', 'saturday', 'sunday', 'start_date', 'end_date');
  const serviceDays = new Map();
  let calendarEnd = '';
  for (const row of calendar.rows) {
    const days = new Set(DAY_TYPES.filter((d) => calendar.get(row, DAY_COLUMN[d]) === '1'));
    serviceDays.set(calendar.get(row, 'service_id'), days);
    const end = calendar.get(row, 'end_date');
    if (end > calendarEnd) calendarEnd = end;
  }

  // Viajes de Metro.
  const trips = table(need('trips.txt'), 'trips.txt');
  trips.require('route_id', 'service_id', 'trip_id');
  const tripInfo = new Map();
  for (const row of trips.rows) {
    const line = routeLine.get(trips.get(row, 'route_id'));
    if (!line) continue;
    tripInfo.set(trips.get(row, 'trip_id'), { line, service: trips.get(row, 'service_id'), stops: [] });
  }
  if (tripInfo.size === 0) throw new Error('El GTFS no trae viajes de Metro');
  if (files['frequencies.txt']) {
    const frequencies = table(files['frequencies.txt'], 'frequencies.txt');
    for (const row of frequencies.rows) {
      if (tripInfo.has(frequencies.get(row, 'trip_id'))) {
        throw new Error('Hay viajes de Metro definidos por frecuencia (frequencies.txt): este script espera horarios explícitos');
      }
    }
  }

  // Paradas: andén → estación padre → estación de la app.
  const stops = table(need('stops.txt'), 'stops.txt');
  stops.require('stop_id', 'stop_name', 'location_type', 'parent_station');
  const stopById = new Map();
  for (const row of stops.rows) {
    stopById.set(stops.get(row, 'stop_id'), {
      id: stops.get(row, 'stop_id'),
      name: stops.get(row, 'stop_name'),
      type: stops.get(row, 'location_type') || '0',
      parent: stops.get(row, 'parent_station'),
      lat: Number(stops.get(row, 'stop_lat')),
      lon: Number(stops.get(row, 'stop_lon')),
    });
  }

  // Horarios de los viajes de Metro.
  const stopTimes = table(need('stop_times.txt'), 'stop_times.txt');
  stopTimes.require('trip_id', 'arrival_time', 'departure_time', 'stop_id', 'stop_sequence');
  const usedPlatforms = new Map(); // andén → líneas que paran ahí
  for (const row of stopTimes.rows) {
    const trip = tripInfo.get(stopTimes.get(row, 'trip_id'));
    if (!trip) continue;
    const stopId = stopTimes.get(row, 'stop_id');
    trip.stops.push({
      stopId,
      seq: Number(stopTimes.get(row, 'stop_sequence')),
      arr: toSeconds(stopTimes.get(row, 'arrival_time')),
      dep: toSeconds(stopTimes.get(row, 'departure_time')),
      boarding: stopTimes.get(row, 'pickup_type') !== '1',
    });
    if (!usedPlatforms.has(stopId)) usedPlatforms.set(stopId, new Set());
    usedPlatforms.get(stopId).add(trip.line);
  }

  // Estaciones padre del GTFS → estaciones de la app, por nombre y, si no calza, por cercanía.
  const parentToApp = new Map();
  const byName = new Map();
  for (const station of appStations.values()) {
    if (!station.lines || station.lines.length === 0) continue;
    const key = normalizeName(station.name);
    if (!byName.has(key)) byName.set(key, []);
    byName.get(key).push(station);
  }
  const parentOf = (stopId) => {
    const stop = stopById.get(stopId);
    if (!stop) throw new Error(`stop_times usa la parada desconocida ${stopId}`);
    return stop.type === '1' || !stop.parent ? stop : stopById.get(stop.parent) ?? stop;
  };
  for (const [stopId, lines] of usedPlatforms) {
    const parent = parentOf(stopId);
    if (parentToApp.has(parent.id)) continue;
    const candidates = (byName.get(normalizeName(parent.name)) ?? []).filter((s) => [...lines].every((l) => s.lines.includes(l)));
    if (candidates.length === 1) {
      parentToApp.set(parent.id, candidates[0].id);
      continue;
    }
    let best = null;
    for (const station of appStations.values()) {
      if (!station.lines || ![...lines].every((l) => station.lines.includes(l))) continue;
      const d = distanceMeters(parent.lat, parent.lon, station.lat, station.lng);
      if (!best || d < best.d) best = { station, d };
    }
    if (!best || best.d > 400) throw new Error(`No sé qué estación de la app es "${parent.name}" (${parent.id})`);
    parentToApp.set(parent.id, best.station.id);
    report.push(`"${parent.name}" (${parent.id}) se asoció por cercanía a ${best.station.id} (${Math.round(best.d)} m).`);
  }
  const appTargets = [...parentToApp.values()];
  const repeated = appTargets.filter((id, i) => appTargets.indexOf(id) !== i);
  if (repeated.length) report.push(`Varias estaciones del GTFS van a la misma de la app: ${[...new Set(repeated)].join(', ')}`);

  // Viajes ordenados con índice en la línea de la app.
  const perLine = new Map(appLines.map((l) => [l.id, []]));
  for (const [tripId, trip] of tripInfo) {
    const line = lineById.get(trip.line);
    trip.stops.sort((a, b) => a.seq - b.seq);
    for (const stop of trip.stops) {
      const appId = parentToApp.get(parentOf(stop.stopId).id);
      stop.index = line.stations.indexOf(appId);
      if (stop.index < 0) throw new Error(`El viaje ${tripId} para en ${appId}, que no está en ${line.id}`);
    }
    if (trip.stops.length < 2) continue;
    const forward = trip.stops[trip.stops.length - 1].index > trip.stops[0].index;
    for (let k = 1; k < trip.stops.length; k++) {
      const step = trip.stops[k].index - trip.stops[k - 1].index;
      if (forward ? step <= 0 : step >= 0) throw new Error(`El viaje ${tripId} no avanza siempre en el mismo sentido`);
    }
    trip.forward = forward;
    perLine.get(line.id).push(trip);
  }

  const lines = [];
  for (const line of appLines) {
    const lineTrips = perLine.get(line.id);
    if (lineTrips.length === 0) continue;
    lines.push(summarizeLine(line, lineTrips, serviceDays, report));
  }

  const transfers = summarizeTransfers(appLines, appStations, stopById, usedPlatforms, parentToApp, need('pathways.txt'), report);

  let feed = 'GTFS DTPM';
  let validFrom = null;
  let validUntil = calendarEnd ? isoDate(calendarEnd) : null;
  if (files['feed_info.txt']) {
    const info = table(files['feed_info.txt'], 'feed_info.txt');
    const row = info.rows[0];
    if (row) {
      const version = info.get(row, 'feed_version');
      if (version) feed = `GTFS DTPM ${version}`;
      if (info.get(row, 'feed_start_date')) validFrom = isoDate(info.get(row, 'feed_start_date'));
      if (info.get(row, 'feed_end_date')) validUntil = isoDate(info.get(row, 'feed_end_date'));
    }
  }
  if (!validFrom) {
    const starts = calendar.rows.map((r) => calendar.get(r, 'start_date')).sort();
    validFrom = isoDate(starts[0]);
  }
  return { timetable: { feed, validFrom, validUntil, lines, transfers }, report };
}

function summarizeLine(line, trips, serviceDays, report) {
  const count = line.stations.length;
  const sides = { forward: true, backward: false };
  const runs = { forward: Array.from({ length: count - 1 }, () => []), backward: Array.from({ length: count - 1 }, () => []) };
  const dwells = { forward: Array.from({ length: count }, () => []), backward: Array.from({ length: count }, () => []) };
  const legs = { forward: [], backward: [] };

  for (const trip of trips) {
    const side = trip.forward ? 'forward' : 'backward';
    const s = trip.stops;
    for (let k = 0; k + 1 < s.length; k++) {
      const a = s[k];
      const b = s[k + 1];
      const span = Math.abs(b.index - a.index);
      if (span === 1) runs[side][Math.min(a.index, b.index)].push(b.arr - a.dep);
      else legs[side].push({ from: a.index, to: b.index, seconds: b.arr - a.dep });
    }
    for (let k = 1; k + 1 < s.length; k++) dwells[side][s[k].index].push(s[k].dep - s[k].arr);
  }

  const runMedian = {};
  const dwellMedian = {};
  for (const side of Object.keys(sides)) {
    runMedian[side] = runs[side].map((values, i) => {
      const m = median(values);
      if (m === null) throw new Error(`${line.id}: no hay viajes que paren en ${line.stations[i]} y ${line.stations[i + 1]} seguidas (${side})`);
      return Math.round(m);
    });
    dwellMedian[side] = dwells[side].map((values) => (values.length ? Math.round(median(values)) : null));
  }

  // Ahorro de un tren expreso por estación saltada.
  const savings = [];
  for (const side of Object.keys(sides)) {
    const values = legs[side].map((leg) => {
      const lo = Math.min(leg.from, leg.to);
      const hi = Math.max(leg.from, leg.to);
      let allStops = 0;
      for (let i = lo; i < hi; i++) allStops += runMedian[side][i];
      for (let i = lo + 1; i < hi; i++) allStops += dwellMedian[side][i] ?? 0;
      return (allStops - leg.seconds) / (hi - lo - 1);
    });
    const m = median(values);
    if (m !== null) {
      savings.push(m);
      report.push(`${line.id} ${side}: ahorro expreso mediano ${m.toFixed(1)} s por estación (${values.length} tramos).`);
    }
  }
  const passThroughSaving = savings.length ? Math.round(savings.reduce((a, b) => a + b, 0) / savings.length) : null;

  // Servicios de cada tipo de día para esta línea.
  const lineServices = new Set(trips.map((t) => t.service));
  const servicesFor = (dayType) => new Set([...lineServices].filter((s) => serviceDays.get(s)?.has(dayType)));

  const headways = {};
  const service = {};
  for (const dayType of DAY_TYPES) {
    const services = servicesFor(dayType);
    const dayTrips = trips.filter((t) => services.has(t.service));
    if (dayTrips.length === 0) {
      report.push(`${line.id}: sin viajes para ${dayType}.`);
      continue;
    }
    // Frecuencia: intervalos entre salidas en la estación con más trenes, por sentido.
    const perSide = [];
    for (const side of Object.keys(sides)) {
      const departures = Array.from({ length: count }, () => []);
      for (const trip of dayTrips) {
        if (trip.forward !== sides[side]) continue;
        for (let k = 0; k + 1 < trip.stops.length; k++) departures[trip.stops[k].index].push(trip.stops[k].dep);
      }
      let reference = 0;
      for (let i = 1; i < count; i++) if (departures[i].length > departures[reference].length) reference = i;
      const times = departures[reference].sort((a, b) => a - b);
      if (times.length < 2) continue;
      const byHour = [];
      for (let h = 0; h < HEADWAY_HOURS; h++) {
        const start = (FIRST_HEADWAY_HOUR + h) * 3600;
        const gaps = [];
        for (let k = 0; k + 1 < times.length; k++) {
          if (times[k] >= start && times[k] < start + 3600) gaps.push((times[k + 1] - times[k]) / 60);
        }
        const m = median(gaps);
        byHour.push(m === null ? null : round1(m));
      }
      perSide.push(byHour);
      report.push(`${line.id} ${dayType} ${side}: frecuencia medida en ${line.stations[reference]} (${times.length} salidas).`);
    }
    if (perSide.length > 0) {
      const combined = [];
      for (let h = 0; h < HEADWAY_HOURS; h++) {
        const values = perSide.map((side) => side[h]).filter((v) => v !== null);
        combined.push(values.length ? round1(values.reduce((a, b) => a + b, 0) / values.length) : null);
      }
      // Horas sin trenes en el GTFS: se usa la hora más cercana con dato.
      for (let h = 0; h < HEADWAY_HOURS; h++) {
        if (combined[h] !== null) continue;
        for (let d = 1; d < HEADWAY_HOURS; d++) {
          const near = [combined[h - d], combined[h + d]].find((v) => v !== null && v !== undefined);
          if (near !== undefined) { combined[h] = near; break; }
        }
      }
      if (combined.every((v) => v !== null)) headways[dayType] = combined;
    }

    // Primer y último tren con pasajeros dentro del horario de la red.
    const first = { forward: Array(count).fill(null), backward: Array(count).fill(null) };
    const last = { forward: Array(count).fill(null), backward: Array(count).fill(null) };
    for (const trip of dayTrips) {
      const side = trip.forward ? 'forward' : 'backward';
      for (let k = 0; k + 1 < trip.stops.length; k++) {
        const stop = trip.stops[k];
        if (!stop.boarding || stop.dep < NETWORK_OPENING[dayType] || stop.dep > NETWORK_CLOSING) continue;
        const i = stop.index;
        if (first[side][i] === null || stop.dep < first[side][i]) first[side][i] = stop.dep;
        if (last[side][i] === null || stop.dep > last[side][i]) last[side][i] = stop.dep;
      }
    }
    const minutes = (values) => values.map((v) => (v === null ? null : Math.floor(v / 60)));
    service[dayType] = {
      firstForward: minutes(first.forward),
      lastForward: minutes(last.forward),
      firstBackward: minutes(first.backward),
      lastBackward: minutes(last.backward),
    };
    const missing = line.stations.filter((id, i) => {
      const hasForward = i < count - 1 ? first.forward[i] !== null : true;
      const hasBackward = i > 0 ? first.backward[i] !== null : true;
      return !hasForward || !hasBackward;
    });
    if (missing.length) report.push(`${line.id} ${dayType}: sin trenes con pasajeros en algún sentido en ${missing.join(', ')}.`);
  }

  const result = {
    line: line.id,
    runForward: runMedian.forward,
    runBackward: runMedian.backward,
    dwellForward: dwellMedian.forward,
    dwellBackward: dwellMedian.backward,
  };
  if (passThroughSaving !== null) result.passThroughSaving = passThroughSaving;
  result.headways = headways;
  result.service = service;
  return result;
}

function summarizeTransfers(appLines, appStations, stopById, usedPlatforms, parentToApp, pathwaysText, report) {
  const pathways = table(pathwaysText, 'pathways.txt');
  pathways.require('from_stop_id', 'to_stop_id', 'pathway_mode', 'is_bidirectional');
  const edges = (allowElevator) => {
    const graph = new Map();
    const add = (a, b, seconds) => {
      if (!graph.has(a)) graph.set(a, []);
      graph.get(a).push([b, seconds]);
    };
    for (const row of pathways.rows) {
      const mode = pathways.get(row, 'pathway_mode');
      if (GATES.has(mode) || (mode === ELEVATOR && !allowElevator)) continue;
      const time = pathways.get(row, 'traversal_time');
      const length = pathways.get(row, 'length');
      const seconds = time ? Number(time) : length ? Number(length) / WALK_SPEED_M_S : null;
      if (seconds === null || !Number.isFinite(seconds)) continue;
      const from = pathways.get(row, 'from_stop_id');
      const to = pathways.get(row, 'to_stop_id');
      add(from, to, seconds);
      if (pathways.get(row, 'is_bidirectional') === '1') add(to, from, seconds);
    }
    return graph;
  };
  const graphs = { walk: edges(false), elevator: edges(true) };

  // Zonas de embarque (location_type 4) de cada andén; si un andén no tiene, el andén mismo.
  const boardingAreas = new Map();
  for (const stop of stopById.values()) {
    if (stop.type !== '4' || !stop.parent) continue;
    if (!boardingAreas.has(stop.parent)) boardingAreas.set(stop.parent, []);
    boardingAreas.get(stop.parent).push(stop.id);
  }
  const nodesFor = new Map(); // "estación|línea" → nodos
  for (const [platformId, lines] of usedPlatforms) {
    const platform = stopById.get(platformId);
    const appId = parentToApp.get(platform.type === '1' || !platform.parent ? platform.id : platform.parent);
    for (const line of lines) {
      const key = `${appId}|${line}`;
      if (!nodesFor.has(key)) nodesFor.set(key, []);
      nodesFor.get(key).push(...(boardingAreas.get(platformId) ?? [platformId]));
    }
  }

  const shortest = (graph, source, targets) => {
    const dist = new Map([[source, 0]]);
    const queue = [[0, source]];
    while (queue.length) {
      let best = 0;
      for (let i = 1; i < queue.length; i++) if (queue[i][0] < queue[best][0]) best = i;
      const [d, node] = queue.splice(best, 1)[0];
      if (d > dist.get(node)) continue;
      if (targets.has(node)) return d;
      for (const [next, seconds] of graph.get(node) ?? []) {
        const nd = d + seconds;
        if (!dist.has(next) || nd < dist.get(next)) {
          dist.set(next, nd);
          queue.push([nd, next]);
        }
      }
    }
    return null;
  };

  const result = [];
  const done = new Set();
  for (const line of appLines) {
    for (const stationId of line.stations) {
      const station = appStations.get(stationId);
      for (const other of station.lines ?? []) {
        if (other === line.id) continue;
        for (const [from, to] of [[line.id, other], [other, line.id]]) {
          const key = `${stationId}|${from}|${to}`;
          if (done.has(key)) continue;
          done.add(key);
          const sources = nodesFor.get(`${stationId}|${from}`);
          const targets = nodesFor.get(`${stationId}|${to}`);
          if (!sources || !targets) {
            report.push(`${stationId}: sin andenes de ${!sources ? from : to} en el GTFS; la combinación queda con el valor típico.`);
            continue;
          }
          const targetSet = new Set(targets);
          let times = sources.map((s) => shortest(graphs.walk, s, targetSet)).filter((t) => t !== null);
          if (times.length === 0) {
            times = sources.map((s) => shortest(graphs.elevator, s, targetSet)).filter((t) => t !== null);
            if (times.length) report.push(`${stationId} ${from}→${to}: solo hay camino usando ascensor.`);
          }
          if (times.length === 0) {
            report.push(`${stationId} ${from}→${to}: pathways.txt no conecta los andenes; queda con el valor típico.`);
            continue;
          }
          result.push({ station: stationId, from, to, walkSeconds: Math.round(median(times)) });
        }
      }
    }
  }
  return result;
}
