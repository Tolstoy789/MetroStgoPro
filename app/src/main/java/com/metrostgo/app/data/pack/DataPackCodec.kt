package com.metrostgo.app.data.pack

import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.Direction
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareTable
import com.metrostgo.app.domain.model.GeoPoint
import com.metrostgo.app.domain.model.GridPosition
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.LineStatus
import com.metrostgo.app.domain.model.LineTimetable
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.ServiceTimes
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable
import com.metrostgo.app.domain.model.TransferKey
import java.time.LocalDate
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** El paquete no sirve: se descarta y se siguen usando los datos actuales. */
class InvalidDataPackException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Formato JSON del paquete de datos (`data/metro-pack.json` en el repositorio).
 *
 * Un paquete trae la red completa (no parches), así se valida entero antes de usarlo: líneas que
 * apuntan a estaciones que existen, estaciones con líneas conocidas, Ruta Expresa solo en líneas
 * que la atienden, feriados con fecha válida, tarifas para los tres tramos y, si viene, un horario
 * oficial que calce con las estaciones de cada línea.
 */
object DataPackCodec {
    /** Versión del formato que entiende esta versión de la app. */
    const val SCHEMA_VERSION = 1

    /** Tope de tamaño: el paquete actual pesa unos 160 KB (la mitad es el horario oficial). */
    const val MAX_CHARS = 2_000_000

    private val reader = Json { ignoreUnknownKeys = true }
    private val writer = Json { prettyPrint = true; explicitNulls = false; encodeDefaults = false }

    fun decode(text: String, source: MetroDataSet.Source = MetroDataSet.Source.DOWNLOADED): MetroDataSet {
        if (text.length > MAX_CHARS) throw InvalidDataPackException("El paquete es demasiado grande")
        val pack = try {
            reader.decodeFromString(DataPackJson.serializer(), text)
        } catch (e: SerializationException) {
            throw InvalidDataPackException("JSON inválido: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw InvalidDataPackException("JSON inválido: ${e.message}", e)
        }
        if (pack.schemaVersion > SCHEMA_VERSION) {
            throw InvalidDataPackException("El paquete usa el formato ${pack.schemaVersion}; esta versión de la app entiende hasta el $SCHEMA_VERSION")
        }
        return try {
            pack.toDataSet(source)
        } catch (e: InvalidDataPackException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw InvalidDataPackException(e.message ?: "Datos inconsistentes", e)
        } catch (e: java.time.DateTimeException) {
            throw InvalidDataPackException("Fecha inválida: ${e.message}", e)
        }
    }

    fun encode(dataSet: MetroDataSet, note: String? = null): String =
        writer.encodeToString(DataPackJson.serializer(), DataPackJson.from(dataSet, note)) + "\n"

    /** Lee solo un horario (el que va embebido en el APK) y lo valida contra [lines] y [stations]. */
    fun decodeTimetable(text: String, lines: List<MetroLine>, stations: List<Station>): Timetable {
        val json = try {
            reader.decodeFromString(TimetableJson.serializer(), text)
        } catch (e: SerializationException) {
            throw InvalidDataPackException("Horario inválido: ${e.message}", e)
        } catch (e: IllegalArgumentException) {
            throw InvalidDataPackException("Horario inválido: ${e.message}", e)
        }
        return try {
            json.toTimetable(lines, stations.associateBy { it.id })
        } catch (e: InvalidDataPackException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw InvalidDataPackException(e.message ?: "Horario inconsistente", e)
        } catch (e: java.time.DateTimeException) {
            throw InvalidDataPackException("Fecha inválida en el horario: ${e.message}", e)
        }
    }
}

@Serializable
internal data class DataPackJson(
    val schemaVersion: Int,
    val dataVersion: Long,
    val note: String? = null,
    val lines: List<LineJson>,
    val stations: List<StationJson>,
    val holidays: List<HolidayJson>,
    val holidaysCoveredUntil: String,
    val fares: FaresJson,
    /** Horario oficial (GTFS de DTPM). Opcional: sin él la app usa el modelo por distancia. */
    val timetable: TimetableJson? = null,
) {
    fun toDataSet(source: MetroDataSet.Source): MetroDataSet {
        val stationList = stations.map { it.toStation() }
        val stationIds = stationList.map { it.id }
        require(stationIds.size == stationIds.toSet().size) { "Hay estaciones con el mismo id" }
        val byId = stationList.associateBy { it.id }

        val lineList = lines.map { it.toLine() }
        require(dataVersion > 0) { "La versión de datos debe ser positiva" }
        require(lineList.map { it.id }.toSet().size == lineList.size) { "Hay líneas repetidas" }
        require(lineList.any { it.isOperational }) { "El paquete no trae líneas en servicio" }
        for (line in lineList) {
            for (id in line.stationIds) {
                val station = byId[id] ?: throw InvalidDataPackException("${line.id.code} incluye la estación desconocida \"$id\"")
                val listed = if (line.isOperational) station.lines else station.plannedLines
                if (line.id !in listed) throw InvalidDataPackException("${station.name} está en ${line.id.code} pero no la declara")
            }
            if (!line.hasExpressService) {
                val withExpress = line.stationIds.mapNotNull(byId::get).filter { it.expressTypeOn(line.id) != null }
                if (withExpress.isNotEmpty()) throw InvalidDataPackException("${line.id.code} no tiene Ruta Expresa pero ${withExpress.first().name} tiene clasificación")
            }
        }
        val linesById = lineList.associateBy { it.id }
        for (station in stationList) {
            for (lineId in station.allLines) {
                val line = linesById[lineId] ?: throw InvalidDataPackException("${station.name} declara ${lineId.code}, que no está en el paquete")
                if (!line.contains(station.id)) throw InvalidDataPackException("${station.name} declara ${lineId.code} pero la línea no la incluye")
            }
        }

        val holidayMap = holidays.associate { LocalDate.parse(it.date) to it.name }
        require(holidayMap.size == holidays.size) { "Hay feriados repetidos" }
        return MetroDataSet(
            version = dataVersion,
            source = source,
            lines = lineList,
            stations = stationList,
            holidays = holidayMap.toSortedMap(),
            holidaysCoveredUntil = LocalDate.parse(holidaysCoveredUntil),
            fares = fares.toTable(),
            timetable = timetable?.toTimetable(lineList, byId),
        )
    }

    companion object {
        fun from(data: MetroDataSet, note: String?) = DataPackJson(
            schemaVersion = DataPackCodec.SCHEMA_VERSION,
            dataVersion = data.version,
            note = note,
            lines = data.lines.map(LineJson::from),
            stations = data.stations.map(StationJson::from),
            holidays = data.holidays.toSortedMap().map { (date, name) -> HolidayJson(date.toString(), name) },
            holidaysCoveredUntil = data.holidaysCoveredUntil.toString(),
            fares = FaresJson.from(data.fares),
            timetable = data.timetable?.let { TimetableJson.from(it) },
        )
    }
}

@Serializable
internal data class LineJson(
    val id: String,
    val name: String,
    /** Color #AARRGGBB. */
    val color: String,
    val status: String,
    val express: Boolean = false,
    val opening: String? = null,
    val stations: List<String>,
) {
    fun toLine() = MetroLine(
        id = lineId(id),
        displayName = name,
        colorArgb = parseColor(color),
        status = enumValue<LineStatus>(status, "estado de línea"),
        stationIds = stations,
        hasExpressService = express,
        expectedOpening = opening,
    )

    companion object {
        fun from(line: MetroLine) = LineJson(
            id = line.id.code,
            name = line.displayName,
            color = "#%08X".format(Locale.ROOT, line.colorArgb),
            status = line.status.name,
            express = line.hasExpressService,
            opening = line.expectedOpening,
            stations = line.stationIds,
        )
    }
}

@Serializable
internal data class StationJson(
    val id: String,
    val name: String,
    val lines: List<String> = emptyList(),
    val planned: List<String> = emptyList(),
    val lat: Double,
    val lng: Double,
    val gx: Float,
    val gy: Float,
    /** Posición en el diagrama esquemático (opcional; sin ella el mapa usa gx/gy). */
    val sx: Float? = null,
    val sy: Float? = null,
    /** Clasificación de Ruta Expresa por línea: ROJA, VERDE o COMUN. */
    val express: Map<String, String> = emptyMap(),
    val commune: String? = null,
    val approx: Boolean = false,
) {
    fun toStation() = Station(
        id = id,
        name = name,
        lines = lines.map(::lineId).toSet(),
        geo = GeoPoint(lat, lng),
        grid = GridPosition(gx, gy),
        schematic = if (sx != null && sy != null) GridPosition(sx, sy) else null,
        plannedLines = planned.map(::lineId).toSet(),
        expressTypes = express.entries.associate { (line, type) -> lineId(line) to enumValue<ExpressType>(type, "tipo de Ruta Expresa") },
        commune = commune,
        isLocationApproximate = approx,
    )

    companion object {
        fun from(station: Station) = StationJson(
            id = station.id,
            name = station.name,
            lines = station.lines.sortedBy { it.ordinal }.map { it.code },
            planned = station.plannedLines.sortedBy { it.ordinal }.map { it.code },
            lat = station.geo.latitude,
            lng = station.geo.longitude,
            gx = station.grid.x,
            gy = station.grid.y,
            sx = station.schematic?.x,
            sy = station.schematic?.y,
            express = station.expressTypes.entries.sortedBy { it.key.ordinal }.associate { (line, type) -> line.code to type.name },
            commune = station.commune,
            approx = station.isLocationApproximate,
        )
    }
}

@Serializable
internal data class HolidayJson(val date: String, val name: String)

@Serializable
internal data class FaresJson(
    /** Tarifa adulto por tramo: PUNTA, VALLE y BAJO. */
    val adult: Map<String, Int>,
    /** Tarifa única por perfil (ESTUDIANTE_TNE, ESCOLAR_BASICA, ADULTO_MAYOR_TAM, ADULTO_MAYOR_BIP). */
    val flat: Map<String, Int> = emptyMap(),
) {
    fun toTable() = FareTable(
        adult = adult.entries.associate { (block, amount) -> enumValue<FareBlock>(block, "tramo tarifario") to amount },
        // Un perfil que esta versión no conoce se ignora: puede venir de una versión más nueva.
        flat = flat.entries.mapNotNull { (profile, amount) ->
            FareProfile.entries.firstOrNull { it.name == profile }?.let { it to amount }
        }.toMap(),
    )

    companion object {
        fun from(table: FareTable) = FaresJson(
            adult = FareBlock.entries.associate { it.name to table.adult.getValue(it) },
            flat = table.flat.entries.sortedBy { it.key.ordinal }.associate { (profile, amount) -> profile.name to amount },
        )
    }
}

/**
 * Horario oficial resumido desde el GTFS de DTPM (ver README, "Horarios oficiales"). Las listas
 * siguen el orden de las estaciones de cada línea; "Forward" es hacia la última estación de la lista.
 */
@Serializable
internal data class TimetableJson(
    val feed: String,
    val validFrom: String,
    val validUntil: String,
    val lines: List<LineTimetableJson>,
    /** Caminata de andén a andén en las combinaciones, en segundos (pathways del GTFS). */
    val transfers: List<TransferWalkJson> = emptyList(),
) {
    fun toTimetable(lineList: List<MetroLine>, stationsById: Map<String, Station>): Timetable {
        if (feed.isBlank()) throw InvalidDataPackException("El horario no dice de qué GTFS viene")
        val linesById = lineList.associateBy { it.id }
        val schedules = LinkedHashMap<LineId, LineTimetable>()
        for (json in lines) {
            val id = lineId(json.line)
            val line = linesById[id] ?: throw InvalidDataPackException("El horario trae ${id.code}, que no está en el paquete")
            if (!line.isOperational) throw InvalidDataPackException("El horario trae ${id.code}, que no está en servicio")
            if (id in schedules) throw InvalidDataPackException("El horario repite ${id.code}")
            schedules[id] = json.toLineTimetable(line)
        }
        val walks = LinkedHashMap<TransferKey, Int>()
        for (walk in transfers) {
            val station = stationsById[walk.station]
                ?: throw InvalidDataPackException("El horario trae una combinación en la estación desconocida \"${walk.station}\"")
            val from = lineId(walk.from)
            val to = lineId(walk.to)
            if (from == to || from !in station.lines || to !in station.lines) {
                throw InvalidDataPackException("${station.name} no combina ${from.code} con ${to.code}")
            }
            if (walk.walkSeconds !in 0..MAX_WALK_SECONDS) throw InvalidDataPackException("Caminata fuera de rango en ${station.name}")
            if (walks.put(TransferKey(station.id, from, to), walk.walkSeconds) != null) {
                throw InvalidDataPackException("El horario repite la combinación ${from.code}→${to.code} en ${station.name}")
            }
        }
        return Timetable(
            feed = feed,
            validFrom = LocalDate.parse(validFrom),
            validUntil = LocalDate.parse(validUntil),
            lines = schedules,
            transferWalkSeconds = walks,
        )
    }

    companion object {
        const val MAX_WALK_SECONDS = 1800

        fun from(timetable: Timetable) = TimetableJson(
            feed = timetable.feed,
            validFrom = timetable.validFrom.toString(),
            validUntil = timetable.validUntil.toString(),
            lines = timetable.lines.map { (id, schedule) -> LineTimetableJson.from(id, schedule) },
            transfers = timetable.transferWalkSeconds.map { (key, seconds) ->
                TransferWalkJson(key.stationId, key.from.code, key.to.code, seconds)
            },
        )
    }
}

@Serializable
internal data class LineTimetableJson(
    val line: String,
    /** Segundos en movimiento por tramo hacia la última estación de la línea. */
    val runForward: List<Int>,
    /** Segundos en movimiento por tramo hacia la primera estación. */
    val runBackward: List<Int>,
    /** Segundos detenido en cada estación (null = sin dato, se usa la detención típica). */
    val dwellForward: List<Int?>,
    val dwellBackward: List<Int?>,
    /** Segundos que ahorra un tren expreso por cada estación que pasa sin detenerse. */
    val passThroughSaving: Int? = null,
    /** Minutos entre trenes por tipo de día (WEEKDAY, SATURDAY, SUNDAY_HOLIDAY), de 06 a 22 h. */
    val headways: Map<String, List<Double>> = emptyMap(),
    /** Primer y último tren con pasajeros por tipo de día, en minutos desde la medianoche. */
    val service: Map<String, ServiceJson> = emptyMap(),
) {
    fun toLineTimetable(line: MetroLine): LineTimetable {
        val code = line.id.code
        val count = line.stationIds.size
        if (runForward.size != count - 1 || runBackward.size != count - 1) {
            throw InvalidDataPackException("El horario de $code no trae un tiempo por cada tramo")
        }
        if (dwellForward.size != count || dwellBackward.size != count) {
            throw InvalidDataPackException("El horario de $code no trae una detención por cada estación")
        }
        if ((runForward + runBackward).any { it !in RUN_SECONDS }) throw InvalidDataPackException("Tiempo por tramo fuera de rango en $code")
        if ((dwellForward + dwellBackward).filterNotNull().any { it !in DWELL_SECONDS }) {
            throw InvalidDataPackException("Detención fuera de rango en $code")
        }
        if (passThroughSaving != null && passThroughSaving !in SAVING_SECONDS) throw InvalidDataPackException("Ahorro expreso fuera de rango en $code")
        // Un tipo de día que esta versión no conoce se ignora: puede venir de una versión más nueva.
        val headwayMap = headways.entries.mapNotNull { (name, values) ->
            val dayType = DayType.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            if (values.size != LineTimetable.HEADWAY_HOURS || values.any { it !in HEADWAY_MINUTES }) {
                throw InvalidDataPackException("Frecuencias inválidas en $code (${dayType.label})")
            }
            dayType to values
        }.toMap()
        val serviceMap = service.entries.mapNotNull { (name, json) ->
            val dayType = DayType.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            dayType to json.toDirections(code, count)
        }.toMap()
        return LineTimetable(
            runForward = runForward,
            runBackward = runBackward,
            dwellForward = dwellForward,
            dwellBackward = dwellBackward,
            passThroughSavingSeconds = passThroughSaving,
            headways = headwayMap,
            service = serviceMap,
        )
    }

    companion object {
        val RUN_SECONDS = 10..1200
        val DWELL_SECONDS = 0..600
        val SAVING_SECONDS = 0..120
        val HEADWAY_MINUTES = 0.5..60.0

        fun from(id: LineId, schedule: LineTimetable) = LineTimetableJson(
            line = id.code,
            runForward = schedule.runForward,
            runBackward = schedule.runBackward,
            dwellForward = schedule.dwellForward,
            dwellBackward = schedule.dwellBackward,
            passThroughSaving = schedule.passThroughSavingSeconds,
            headways = DayType.entries.mapNotNull { day -> schedule.headways[day]?.let { day.name to it } }.toMap(),
            service = DayType.entries.mapNotNull { day -> schedule.service[day]?.let { day.name to ServiceJson.from(it) } }.toMap(),
        )
    }
}

@Serializable
internal data class ServiceJson(
    val firstForward: List<Int?>,
    val lastForward: List<Int?>,
    val firstBackward: List<Int?>,
    val lastBackward: List<Int?>,
) {
    fun toDirections(code: String, count: Int): Map<Direction, ServiceTimes> {
        val all = listOf(firstForward, lastForward, firstBackward, lastBackward)
        if (all.any { it.size != count }) throw InvalidDataPackException("El primer/último tren de $code no cubre todas las estaciones")
        if (all.flatten().filterNotNull().any { it !in SERVICE_MINUTES }) throw InvalidDataPackException("Hora fuera de rango en $code")
        for (i in 0 until count) {
            if (isAfter(firstForward[i], lastForward[i]) || isAfter(firstBackward[i], lastBackward[i])) {
                throw InvalidDataPackException("En $code hay un primer tren después del último")
            }
        }
        return mapOf(
            Direction.FORWARD to ServiceTimes(firstForward, lastForward),
            Direction.BACKWARD to ServiceTimes(firstBackward, lastBackward),
        )
    }

    private fun isAfter(first: Int?, last: Int?) = first != null && last != null && first > last

    companion object {
        /** Minutos desde la medianoche; hasta las 05:59 del día siguiente. */
        val SERVICE_MINUTES = 0..1799

        fun from(service: Map<Direction, ServiceTimes>): ServiceJson {
            val forward = service[Direction.FORWARD]
            val backward = service[Direction.BACKWARD]
            val size = (forward ?: backward)?.first?.size ?: 0
            val empty = List<Int?>(size) { null }
            return ServiceJson(
                firstForward = forward?.first ?: empty,
                lastForward = forward?.last ?: empty,
                firstBackward = backward?.first ?: empty,
                lastBackward = backward?.last ?: empty,
            )
        }
    }
}

@Serializable
internal data class TransferWalkJson(val station: String, val from: String, val to: String, val walkSeconds: Int)

private fun lineId(code: String): LineId =
    LineId.fromCode(code) ?: throw InvalidDataPackException("Línea desconocida \"$code\"")

private inline fun <reified E : Enum<E>> enumValue(name: String, what: String): E =
    enumValues<E>().firstOrNull { it.name == name } ?: throw InvalidDataPackException("Valor de $what desconocido: \"$name\"")

private fun parseColor(text: String): Long {
    val hex = text.removePrefix("#")
    val value = hex.toLongOrNull(16)
    if (value == null || (hex.length != 6 && hex.length != 8)) throw InvalidDataPackException("Color inválido \"$text\"")
    return if (hex.length == 6) 0xFF000000L or value else value
}
