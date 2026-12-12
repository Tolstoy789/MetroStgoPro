package com.metrostgo.app.domain.routing

import com.metrostgo.app.data.catalog.MetroTimetableCatalog
import com.metrostgo.app.data.pack.BundledData
import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.pack.DataPackCodec
import com.metrostgo.app.data.pack.InvalidDataPackException
import com.metrostgo.app.data.repository.PackStationInfoRepository
import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.Direction
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.repository.MetroDataProvider
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TimetableTest {

    private val data = BundledData.dataSet
    private val timetable = requireNotNull(data.timetable) { "BundledData debe traer el horario oficial" }
    private val lines = data.lines.associateBy { it.id }
    private val stations = data.stations.associateBy { it.id }
    private val travelTimes = TravelTimes(timetable)

    private fun line(id: LineId): MetroLine = lines.getValue(id)

    /** Minutos de terminal a terminal (o entre dos estaciones) parando en todas, como un tren Común. */
    private fun allStopsMinutes(line: MetroLine, fromId: String, toId: String): Double =
        line.stationsBetween(fromId, toId).zipWithNext().sumOf { (a, b) ->
            travelTimes.rideMinutes(line, listOf(stations.getValue(a), stations.getValue(b)))
        }

    @Test
    fun `el horario embebido cubre las 7 lineas en servicio y sus combinaciones`() {
        val operational = data.lines.filter { it.isOperational }
        assertEquals(operational.map { it.id }.toSet(), timetable.lines.keys)
        for (line in operational) {
            val schedule = timetable.line(line.id)!!
            assertEquals(line.id.code, line.stationIds.size, schedule.stationCount)
            for (day in DayType.entries) {
                assertNotNull("${line.id.code} $day", schedule.headways[day])
                assertNotNull("${line.id.code} $day", schedule.service[day])
            }
        }
        assertEquals(34, timetable.transferWalkSeconds.size)
        // Cada combinación de la red tiene su caminata en los dos sentidos.
        for (station in data.stations.filter { it.isOperational && it.lines.size > 1 }) {
            for (from in station.lines) for (to in station.lines) {
                if (from != to) assertNotNull("${station.id} ${from.code}→${to.code}", timetable.walkSeconds(station.id, from, to))
            }
        }
        assertTrue(timetable.validUntil.isAfter(timetable.validFrom))
    }

    @Test
    fun `tiempos de punta a punta calzan con lo que informa Metro`() {
        // L6 Cerrillos–Los Leones: "poco más de 20 minutos" (La Tercera, 2017).
        val l6 = allStopsMinutes(line(LineId.L6), "cerrillos", "los-leones")
        assertTrue("L6 $l6", l6 in 20.0..25.0)
        // Ida y vuelta difieren poco.
        val l6Back = allStopsMinutes(line(LineId.L6), "los-leones", "cerrillos")
        assertTrue("L6 vuelta $l6Back", kotlin.math.abs(l6Back - l6) < 2.0)
    }

    @Test
    fun `velocidad comercial de cada linea es razonable`() {
        // Distancia entre estaciones en línea recta: subestima un poco el trazado real.
        val speeds = data.lines.filter { it.isOperational }.associate { line ->
            val km = line.stationIds.zipWithNext().sumOf { (a, b) -> stations.getValue(a).geo.distanceMetersTo(stations.getValue(b).geo) } / 1000.0
            val minutes = allStopsMinutes(line, line.terminalA, line.terminalB)
            line.id.code to km / (minutes / 60.0)
        }
        assertTrue("$speeds", speeds.values.all { it in 25.0..50.0 })
    }

    @Test
    fun `el expreso ahorra tiempo al saltarse estaciones`() {
        val l4 = line(LineId.L4)
        val path = l4.stationsBetween(l4.terminalA, l4.terminalB).map(stations::getValue)
        val allStops = allStopsMinutes(l4, l4.terminalA, l4.terminalB)
        val nonStop = travelTimes.rideMinutes(l4, path)
        val skipped = path.size - 2
        val saving = timetable.line(LineId.L4)!!.passThroughSavingSeconds!!
        // Saltarse una estación ahorra la detención y el frenado: unos 29 s por estación en L4.
        assertEquals(skipped * saving / 60.0, allStops - nonStop, 0.05)
    }

    @Test
    fun `la heuristica de A estrella nunca sobreestima`() {
        // A* da la ruta óptima solo si la cota (línea recta a 120 km/h) nunca supera el tiempo real
        // de ningún tramo, ni siquiera de un expreso que se salta todas las estaciones intermedias.
        for (line in data.lines.filter { it.isOperational }) {
            for (i in line.stationIds.indices) for (j in line.stationIds.indices) {
                if (i == j) continue
                val path = line.stationsBetween(line.stationIds[i], line.stationIds[j]).map(stations::getValue)
                val minutes = travelTimes.rideMinutes(line, path, includeDepartureDwell = false)
                val bound = TravelTimeModel.lowerBoundMinutes(path.first().geo, path.last().geo)
                assertTrue("${line.id.code} ${path.first().id}→${path.last().id}: $minutes < $bound", bound <= minutes)
            }
        }
    }

    @Test
    fun `primer y ultimo tren por linea y sentido en Los Heroes`() = runTest {
        val info = PackStationInfoRepository(BundledDataProvider).getStationInfo("los-heroes")
        assertFalse(info.hoursAreProvisional)
        assertTrue(info.hoursSource.orEmpty().contains("GTFS"))
        // L1 y L2, dos sentidos cada una, tres tipos de día.
        assertEquals(12, info.hours.size)
        val toLosDominicos = info.hours.single {
            it.line == LineId.L1 && it.towardsStationId == "los-dominicos" && it.dayType == DayType.WEEKDAY
        }
        assertEquals(LocalTime.of(6, 1), toLosDominicos.firstTrain)
        assertTrue(toLosDominicos.lastTrain in LocalTime.of(22, 50)..LocalTime.of(23, 0))
        val sunday = info.hours.single {
            it.line == LineId.L1 && it.towardsStationId == "los-dominicos" && it.dayType == DayType.SUNDAY_HOLIDAY
        }
        assertEquals(LocalTime.of(7, 32), sunday.firstTrain)
    }

    @Test
    fun `una terminal solo muestra el sentido que sale de ella`() {
        val l4 = line(LineId.L4)
        val hours = timetable.serviceHours(l4.terminalA, listOf(l4))
        assertTrue(hours.isNotEmpty())
        assertTrue(hours.all { it.towardsStationId == l4.terminalB })
    }

    @Test
    fun `sin horario oficial la ficha usa el horario general`() = runTest {
        val provider = object : MetroDataProvider {
            override val dataSet: StateFlow<MetroDataSet> = MutableStateFlow(data.copy(timetable = null))
        }
        val info = PackStationInfoRepository(provider).getStationInfo("los-heroes")
        assertTrue(info.hoursAreProvisional)
        assertNull(info.hoursSource)
        assertTrue(info.hours.all { it.line == null })
    }

    @Test
    fun `espera media segun la frecuencia y el tipo de tren`() {
        val peak = NetworkCosts.at(timetable, LocalDateTime.of(2026, 12, 14, 8, 0))
        val sunday = NetworkCosts.at(timetable, LocalDateTime.of(2026, 12, 13, 12, 0))
        val l1Peak = peak.headwayMinutes(LineId.L1)
        assertTrue("L1 punta $l1Peak", l1Peak in 1.0..3.0)
        assertTrue(sunday.headwayMinutes(LineId.L1) > l1Peak)
        assertEquals(l1Peak / 2, peak.waitMinutes(LineId.L1, null), 1e-9)
        // Si hay que tomar un tren rojo o verde, sirve uno de cada dos.
        assertEquals(peak.headwayMinutes(LineId.L4), peak.waitMinutes(LineId.L4, ExpressType.ROJA), 1e-9)
        assertEquals(peak.headwayMinutes(LineId.L4) / 2, peak.waitMinutes(LineId.L4, ExpressType.COMUN), 1e-9)
        // Navidad usa el horario de domingo.
        val christmas = NetworkCosts.at(timetable, LocalDateTime.of(2026, 12, 25, 12, 0), data.holidays.keys)
        assertEquals(DayType.SUNDAY_HOLIDAY, christmas.dayType)
    }

    @Test
    fun `caminata en combinaciones con margen sobre el GTFS`() {
        val costs = NetworkCosts.at(timetable, LocalDateTime.of(2026, 12, 14, 12, 0))
        val gtfs = timetable.walkSeconds("los-leones", LineId.L1, LineId.L6)!!
        val expected = (gtfs * NetworkCosts.WALK_SLOWDOWN + NetworkCosts.PLATFORM_ACCESS_SECONDS) / 60.0
        assertEquals(expected, costs.walkMinutes("los-leones", LineId.L1, LineId.L6), 1e-9)
        for ((key, _) in timetable.transferWalkSeconds) {
            val minutes = costs.walkMinutes(key.stationId, key.from, key.to)
            assertTrue("$key $minutes", minutes in NetworkCosts.MIN_WALK_MINUTES..NetworkCosts.MAX_WALK_MINUTES)
        }
        assertEquals(NetworkCosts.DEFAULT_WALK_MINUTES, NetworkCosts.withoutTimetable().walkMinutes("los-leones", LineId.L1, LineId.L6), 1e-9)
    }

    @Test
    fun `sentido de viaje segun el orden de la linea`() {
        val l1 = line(LineId.L1)
        assertEquals(Direction.FORWARD, Direction.of(l1, "los-heroes", "baquedano"))
        assertEquals(Direction.BACKWARD, Direction.of(l1, "baquedano", "los-heroes"))
    }

    @Test
    fun `un paquete sin horario se lee sin horario`() {
        val root = Json.parseToJsonElement(DataPackCodec.encode(data)).jsonObject.toMutableMap()
        assertNotNull(root["timetable"])
        root.remove("timetable")
        assertNull(DataPackCodec.decode(JsonObject(root).toString()).timetable)
    }

    @Test
    fun `rechaza horarios inconsistentes`() {
        assertRejected { lineAt(it, 0) { l -> l["runForward"] = JsonArray(l.getValue("runForward").jsonArray.drop(1)) } }
        assertRejected { lineAt(it, 0) { l -> l["dwellForward"] = JsonArray(l.getValue("dwellForward").jsonArray.drop(1)) } }
        assertRejected { lineAt(it, 0) { l -> l["line"] = JsonPrimitive("L7") } } // en construcción
        assertRejected { lineAt(it, 1) { l -> l["line"] = JsonPrimitive("L1") } } // repetida
        assertRejected { lineAt(it, 0) { l -> l["runForward"] = replaceFirst(l.getValue("runForward"), JsonPrimitive(5)) } }
        assertRejected { lineAt(it, 1) { l -> l["passThroughSaving"] = JsonPrimitive(500) } }
        assertRejected { lineAt(it, 0) { l -> l["headways"] = JsonObject(mapOf("WEEKDAY" to JsonArray(listOf(JsonPrimitive(2.0))))) } }
        assertRejected { it["feed"] = JsonPrimitive(" ") }
        assertRejected { it["validUntil"] = JsonPrimitive("2026-01-01") }
        assertRejected {
            it["transfers"] = JsonArray(
                listOf(JsonObject(mapOf("station" to JsonPrimitive("baquedano"), "from" to JsonPrimitive("L1"), "to" to JsonPrimitive("L4"), "walkSeconds" to JsonPrimitive(60)))),
            )
        }
        assertRejected { it["transfers"] = JsonArray(it.getValue("transfers").jsonArray + it.getValue("transfers").jsonArray.first()) }
        // Primer tren después del último.
        assertRejected { root ->
            lineAt(root, 0) { l ->
                val service = l.getValue("service").jsonObject.toMutableMap()
                val weekday = service.getValue("WEEKDAY").jsonObject.toMutableMap()
                weekday["firstBackward"] = replaceFirst(weekday.getValue("firstBackward"), JsonPrimitive(1379), skipNulls = true)
                weekday["lastBackward"] = replaceFirst(weekday.getValue("lastBackward"), JsonPrimitive(360), skipNulls = true)
                service["WEEKDAY"] = JsonObject(weekday)
                l["service"] = JsonObject(service)
            }
        }
    }

    @Test
    fun `ignora tipos de dia que esta version no conoce`() {
        val text = editTimetable { root ->
            lineAt(root, 0) { l ->
                l["headways"] = JsonObject(l.getValue("headways").jsonObject + ("FERIADO_IRRENUNCIABLE" to JsonArray(listOf(JsonPrimitive(1.0)))))
            }
        }
        val decoded = DataPackCodec.decodeTimetable(text, data.lines, data.stations)
        assertEquals(timetable, decoded)
    }

    private fun assertRejected(change: (MutableMap<String, JsonElement>) -> Unit) {
        val text = editTimetable(change)
        try {
            DataPackCodec.decodeTimetable(text, data.lines, data.stations)
            fail("El horario debió rechazarse")
        } catch (e: InvalidDataPackException) {
            assertTrue(e.message.orEmpty().isNotBlank())
        }
    }

    private fun editTimetable(change: (MutableMap<String, JsonElement>) -> Unit): String {
        val root = Json.parseToJsonElement(MetroTimetableCatalog.JSON).jsonObject.toMutableMap()
        change(root)
        return JsonObject(root).toString()
    }

    private fun lineAt(root: MutableMap<String, JsonElement>, index: Int, change: (MutableMap<String, JsonElement>) -> Unit) {
        val list = root.getValue("lines").jsonArray.toMutableList()
        list[index] = JsonObject(list[index].jsonObject.toMutableMap().also(change))
        root["lines"] = JsonArray(list)
    }

    private fun replaceFirst(array: JsonElement, value: JsonElement, skipNulls: Boolean = false): JsonArray {
        val items = array.jsonArray.toMutableList()
        val index = if (skipNulls) items.indexOfFirst { it !is kotlinx.serialization.json.JsonNull } else 0
        items[index] = value
        return JsonArray(items)
    }
}
