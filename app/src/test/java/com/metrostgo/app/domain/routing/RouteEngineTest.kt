package com.metrostgo.app.domain.routing

import com.metrostgo.app.data.catalog.MetroLinesCatalog
import com.metrostgo.app.data.catalog.MetroStationsCatalog
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.TransferReason
import java.time.LocalDateTime
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteEngineTest {

    private val lines = MetroLinesCatalog.lines
    private val stations = MetroStationsCatalog.stations
    private val now = LocalDateTime.of(2026, 12, 14, 7, 30)
    private val engine = RouteEngine()

    private fun route(
        from: String,
        to: String,
        express: Boolean = false,
        options: RouteOptions = RouteOptions(),
        engine: RouteEngine = this.engine,
    ): RouteResult {
        val graph = MetroGraph.build(lines, stations, options, express)
        val result = engine.findRoute(graph, from, to, now)
        assertTrue("Sin ruta $from → $to: $result", result is RouteSearchResult.Found)
        return (result as RouteSearchResult.Found).route
    }

    @Test
    fun `viaje directo en L1 sin transbordos`() {
        val r = route("los-heroes", "baquedano")
        assertEquals(1, r.rides.size)
        assertEquals(0, r.lineChanges)
        val ride = r.rides.single()
        assertEquals(LineId.L1, ride.line)
        assertEquals(
            listOf("los-heroes", "la-moneda", "universidad-de-chile", "santa-lucia", "universidad-catolica", "baquedano"),
            ride.stationIds,
        )
        assertEquals(ride.stationIds, ride.stopIds)
        assertEquals("los-dominicos", ride.directionTerminalId)
        // 5 tramos céntricos de L1 (2,6 km): unos 6 minutos con el modelo calibrado.
        assertTrue("Duración ${r.totalMinutes}", r.totalMinutes in 5.0..9.0)
    }

    @Test
    fun `ruta con combinacion entre lineas`() {
        val r = route("pajaritos", "plaza-de-puente-alto")
        assertTrue(r.lineChanges >= 1)
        assertEquals(LineId.L1, r.rides.first().line)
        assertEquals(LineId.L4, r.rides.last().line)
        // Cada combinación ocurre en una estación que tiene ambas líneas.
        r.transfers.forEach { t ->
            val station = stations.first { it.id == t.stationId }
            assertTrue(t.fromLine in station.lines && t.toLine in station.lines)
        }
        // Los tramos encadenan: donde termina un viaje empieza el siguiente.
        r.rides.zipWithNext().forEach { (a, b) -> assertEquals(a.toStationId, b.fromStationId) }
    }

    @Test
    fun `penalizacion alta por transbordo nunca agrega combinaciones`() {
        val random = Random(7)
        val operational = stations.filter { it.isOperational }
        repeat(150) {
            val a = operational.random(random)
            val b = operational.random(random)
            if (a.id == b.id) return@repeat
            val cheap = route(a.id, b.id, options = RouteOptions(transferPenaltyMinutes = 0.0))
            val expensive = route(a.id, b.id, options = RouteOptions(transferPenaltyMinutes = 60.0))
            assertTrue("${a.id}→${b.id}", expensive.lineChanges <= cheap.lineChanges)
        }
    }

    @Test
    fun `A estrella da el mismo costo que Dijkstra`() {
        val dijkstra = RouteEngine(useHeuristic = false)
        val random = Random(42)
        val operational = stations.filter { it.isOperational }
        listOf(false, true).forEach { express ->
            repeat(200) {
                val a = operational.random(random)
                val b = operational.random(random)
                if (a.id == b.id) return@repeat
                val astar = route(a.id, b.id, express).totalMinutes
                val plain = route(a.id, b.id, express, engine = dijkstra).totalMinutes
                assertEquals("${a.id}→${b.id} expresa=$express", plain, astar, 1e-6)
            }
        }
    }

    @Test
    fun `expresa roja a roja salta las estaciones verdes`() {
        val r = route("dorsal", "patronato", express = true)
        val ride = r.rides.single()
        assertEquals(ExpressType.ROJA, ride.trainRoute)
        assertEquals(listOf("dorsal", "einstein", "cementerios", "cerro-blanco", "patronato"), ride.stationIds)
        assertEquals(listOf("dorsal", "cementerios", "patronato"), ride.stopIds)
        assertEquals(listOf("einstein", "cerro-blanco"), ride.skippedStationIds)
    }

    @Test
    fun `sin expresa el tren para en todas`() {
        val ride = route("dorsal", "patronato", express = false).rides.single()
        assertEquals(null, ride.trainRoute)
        assertEquals(ride.stationIds, ride.stopIds)
    }

    @Test
    fun `de roja a verde cambia de tren en una estacion comun`() {
        val r = route("dorsal", "einstein", express = true)
        val change = r.expressTrainChanges.single()
        val station = stations.first { it.id == change.stationId }
        assertEquals(ExpressType.COMUN, station.expressTypeOn(LineId.L2))
        assertEquals(ExpressType.ROJA, change.fromTrainRoute)
        assertEquals(ExpressType.VERDE, change.toTrainRoute)
        assertEquals(TransferReason.EXPRESS_TRAIN_CHANGE, change.reason)
        assertEquals(0, r.lineChanges)
        assertEquals(ExpressType.ROJA, r.rides.first().trainRoute)
        assertEquals(ExpressType.VERDE, r.rides.last().trainRoute)
    }

    @Test
    fun `L5 con cambio del 14 de diciembre pedrero roja a mirador verde`() {
        val r = route("pedrero", "mirador", express = true)
        val change = r.expressTrainChanges.single()
        assertTrue(change.stationId in setOf("san-joaquin", "bellavista-de-la-florida"))
    }

    @Test
    fun `entre estaciones comunes sirve cualquier tren`() {
        val ride = route("los-heroes", "franklin", express = true).rides.single()
        assertEquals(ExpressType.COMUN, ride.trainRoute)
        assertEquals(listOf("los-heroes", "franklin"), ride.stopIds)
    }

    @Test
    fun `extension L2 a Hospital El Pino la atienden todos los trenes`() {
        val ride = route("la-cisterna", "hospital-el-pino", express = true).rides.single()
        assertEquals(ExpressType.COMUN, ride.trainRoute)
        assertEquals(ride.stationIds, ride.stopIds)
    }

    @Test
    fun `la expresa acorta el viaje largo en L4`() {
        val normal = route("tobalaba", "plaza-de-puente-alto", express = false)
        val express = route("tobalaba", "plaza-de-puente-alto", express = true)
        assertTrue("${express.totalMinutes} < ${normal.totalMinutes}", express.totalMinutes < normal.totalMinutes)
    }

    @Test
    fun `estaciones futuras y repetidas no tienen ruta`() {
        val graph = MetroGraph.build(lines, stations, RouteOptions(), false)
        assertEquals(RouteSearchResult.StationNotOperational("mapocho"), engine.findRoute(graph, "mapocho", "baquedano", now))
        assertEquals(RouteSearchResult.SameStation, engine.findRoute(graph, "baquedano", "baquedano", now))
    }

    @Test
    fun `toda la red esta conectada`() {
        val graph = MetroGraph.build(lines, stations, RouteOptions(), true)
        val origin = "los-heroes"
        stations.filter { it.isOperational && it.id != origin }.forEach {
            assertTrue(it.id, engine.findRoute(graph, origin, it.id, now) is RouteSearchResult.Found)
        }
    }

    @Test
    fun `las paradas de cada viaje existen en su linea`() {
        val r = route("plaza-de-maipu", "hospital-el-pino", express = true)
        r.rides.forEach { ride: RouteSegment.Ride ->
            val line = lines.first { it.id == ride.line }
            assertTrue(ride.stationIds.all { line.contains(it) })
            assertTrue(ride.stopIds.all { it in ride.stationIds })
        }
    }
}
