package com.metrostgo.app.data.pack

import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareTable
import com.metrostgo.app.domain.model.GeoPoint
import com.metrostgo.app.domain.model.GridPosition
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.LineStatus
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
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
 * que la atienden, feriados con fecha válida y tarifas para los tres tramos.
 */
object DataPackCodec {
    /** Versión del formato que entiende esta versión de la app. */
    const val SCHEMA_VERSION = 1

    /** Tope de tamaño: el paquete actual pesa unos 40 KB. */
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
