package com.metrostgo.app.data.catalog

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.LineStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.atan2
import kotlin.math.hypot

class MetroNetworkCatalogTest {

    private val lines = MetroLinesCatalog.lines
    private val stations = MetroStationsCatalog.stations.associateBy { it.id }

    @Test
    fun `ids de estaciones son unicos`() {
        assertEquals(MetroStationsCatalog.stations.size, stations.size)
    }

    @Test
    fun `cantidad de estaciones por linea operativa`() {
        val expected = mapOf(
            LineId.L1 to 27, LineId.L2 to 26, LineId.L3 to 21, LineId.L4 to 23,
            LineId.L4A to 6, LineId.L5 to 30, LineId.L6 to 10,
        )
        expected.forEach { (id, count) ->
            assertEquals("Estaciones de ${id.code}", count, lines.first { it.id == id }.stationIds.size)
        }
        assertEquals(126, stations.values.count { it.isOperational })
    }

    @Test
    fun `cada estacion de una linea la declara y viceversa`() {
        lines.forEach { line ->
            line.stationIds.forEach { id ->
                val station = assertNotNull("Falta $id", stations[id]).let { stations.getValue(id) }
                val declared = if (line.isOperational) station.lines else station.plannedLines
                assertTrue("$id no declara ${line.id.code}", line.id in declared)
            }
        }
        stations.values.forEach { station ->
            station.allLines.forEach { lineId ->
                assertTrue("${station.id} no está en ${lineId.code}", lines.first { it.id == lineId }.contains(station.id))
            }
        }
    }

    @Test
    fun `solo L2 L4 y L5 tienen ruta expresa`() {
        val withExpress = stations.values.flatMap { it.expressTypes.keys }.toSet()
        assertEquals(setOf(LineId.L2, LineId.L4, LineId.L5), withExpress)
        assertEquals(setOf(LineId.L2, LineId.L4, LineId.L5), lines.filter { it.hasExpressService }.map { it.id }.toSet())
    }

    @Test
    fun `terminales y combinaciones expresas son comunes`() {
        listOf(LineId.L2, LineId.L4, LineId.L5).forEach { lineId ->
            val line = lines.first { it.id == lineId }
            val classified = line.stationIds.filter { stations.getValue(it).expressTypeOn(lineId) != null }
            assertEquals(ExpressType.COMUN, stations.getValue(classified.first()).expressTypeOn(lineId))
            assertEquals(ExpressType.COMUN, stations.getValue(classified.last()).expressTypeOn(lineId))
            classified.map { stations.getValue(it) }.filter { it.isTransfer }.forEach {
                assertEquals("${it.name} en ${lineId.code}", ExpressType.COMUN, it.expressTypeOn(lineId))
            }
        }
    }

    @Test
    fun `extension L2 a Hospital El Pino tiene expresa segun el GTFS`() {
        assertEquals(ExpressType.COMUN, stations.getValue("la-cisterna").expressTypeOn(LineId.L2))
        assertEquals(ExpressType.ROJA, stations.getValue("el-bosque").expressTypeOn(LineId.L2))
        assertEquals(ExpressType.VERDE, stations.getValue("observatorio").expressTypeOn(LineId.L2))
        assertEquals(ExpressType.ROJA, stations.getValue("copa-lo-martinez").expressTypeOn(LineId.L2))
        assertEquals(ExpressType.COMUN, stations.getValue("hospital-el-pino").expressTypeOn(LineId.L2))
    }

    @Test
    fun `toda estacion de L2 L4 y L5 tiene clasificacion expresa`() {
        listOf(LineId.L2, LineId.L4, LineId.L5).forEach { lineId ->
            lines.first { it.id == lineId }.stationIds.forEach { id ->
                assertNotNull("$id en ${lineId.code}", stations.getValue(id).expressTypeOn(lineId))
            }
        }
    }

    @Test
    fun `cambios L5 desde el 14 de diciembre de 2026`() {
        assertEquals(ExpressType.ROJA, stations.getValue("pedrero").expressTypeOn(LineId.L5))
        assertEquals(ExpressType.VERDE, stations.getValue("mirador").expressTypeOn(LineId.L5))
        assertEquals(ExpressType.COMUN, stations.getValue("camino-agricola").expressTypeOn(LineId.L5))
    }

    @Test
    fun `lineas futuras no operan y sus estaciones nuevas son aproximadas`() {
        listOf(LineId.L7, LineId.L8, LineId.L9).forEach { id ->
            val line = lines.first { it.id == id }
            assertTrue(line.status != LineStatus.OPERATIONAL)
            line.stationIds.map { stations.getValue(it) }.filter { !it.isOperational }.forEach {
                assertTrue("${it.id} debería ser aproximada", it.isLocationApproximate)
            }
        }
    }

    @Test
    fun `estaciones consecutivas estan a menos de 3 km`() {
        lines.forEach { line ->
            line.adjacentPairs().forEach { (a, b) ->
                val d = stations.getValue(a).geo.distanceMetersTo(stations.getValue(b).geo)
                assertTrue("${line.id.code} $a–$b mide ${d.toInt()} m", d in 300.0..3000.0)
            }
        }
    }

    @Test
    fun `busqueda ignora tildes`() = runTest {
        val repo = PackMetroNetworkRepository(BundledDataProvider)
        assertEquals("nuble", repo.searchStations("ÑUBLE").first().id)
        assertTrue(repo.searchStations("heroes").any { it.id == "los-heroes" })
    }

    @Test
    fun `grilla de Los Heroes cae en el centro`() {
        val cell = stations.getValue("los-heroes").grid.cell
        assertTrue("Celda $cell", cell[0] in 'C'..'E' && cell[1] in '2'..'5')
    }

    @Test
    fun `todas las estaciones tienen posicion esquematica`() {
        val missing = MetroStationsCatalog.stations.filter { it.schematic == null }.map { it.id }
        assertTrue("Sin posición esquemática: $missing", missing.isEmpty())
    }

    /** En el mapa esquemático cada tramo de una línea en servicio es horizontal, vertical o diagonal a 45°. */
    @Test
    fun `tramos en servicio del mapa esquematico van a 45 o 90 grados`() {
        // El mapa dibuja x sobre 1000 unidades e y sobre 1350 (ver MetroMap).
        val crooked = lines.filter { it.isOperational }.flatMap { line ->
            line.adjacentPairs().filter { (a, b) ->
                val pa = requireNotNull(stations.getValue(a).schematic)
                val pb = requireNotNull(stations.getValue(b).schematic)
                val degrees = Math.toDegrees(atan2(((pb.y - pa.y) * 1350f).toDouble(), ((pb.x - pa.x) * 1000f).toDouble()))
                val offAxis = ((degrees % 45.0) + 45.0) % 45.0
                minOf(offAxis, 45.0 - offAxis) > 3.0
            }.map { (a, b) -> "${line.id.code} $a–$b" }
        }
        assertTrue("Tramos torcidos: $crooked", crooked.isEmpty())
    }

    @Test
    fun `estaciones no se superponen en el mapa esquematico`() {
        val all = MetroStationsCatalog.stations
        val tooClose = all.indices.flatMap { i ->
            (i + 1 until all.size).mapNotNull { j ->
                val a = requireNotNull(all[i].schematic)
                val b = requireNotNull(all[j].schematic)
                val distance = hypot((a.x - b.x) * 1000f, (a.y - b.y) * 1350f)
                if (distance < 10f) "${all[i].id}–${all[j].id}" else null
            }
        }
        assertTrue("Muy juntas: $tooClose", tooClose.isEmpty())
    }
}
