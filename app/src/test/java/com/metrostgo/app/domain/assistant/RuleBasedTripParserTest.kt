package com.metrostgo.app.domain.assistant

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.domain.model.ExpressMode
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleBasedTripParserTest {

    private val parser = RuleBasedTripParser(StationMatcher(BundledDataProvider.dataSet.value.stations.filter { it.isOperational }))

    @Test
    fun `de A a B con menos combinaciones`() {
        val r = parser.parse("¿Cómo llego a La Moneda desde Pajaritos sin tanto transbordo?")
        assertEquals("pajaritos", r.origin?.id)
        assertEquals("la-moneda", r.destination?.id)
        assertTrue(r.fewerTransfers)
        assertNull(r.expressMode)
    }

    @Test
    fun `desde nombre compuesto con de`() {
        val r = parser.parse("desde plaza de maipu hasta universidad de chile")
        assertEquals("plaza-de-maipu", r.origin?.id)
        assertEquals("universidad-de-chile", r.destination?.id)
        assertFalse(r.fewerTransfers)
    }

    @Test
    fun `solo destino`() {
        val r = parser.parse("quiero ir a tobalaba")
        assertNull(r.origin)
        assertEquals("tobalaba", r.destination?.id)
    }

    @Test
    fun `dos estaciones sin preposiciones van en orden`() {
        val r = parser.parse("los heroes baquedano")
        assertEquals("los-heroes", r.origin?.id)
        assertEquals("baquedano", r.destination?.id)
    }

    @Test
    fun `desde aqui con hora y sin expresa`() {
        val r = parser.parse("de aquí a la cisterna a las 6 de la tarde sin expresa")
        assertTrue(r.fromCurrentLocation)
        assertNull(r.origin)
        assertEquals("la-cisterna", r.destination?.id)
        assertEquals(LocalTime.of(18, 0), r.departureTime)
        assertEquals(ExpressMode.NEVER, r.expressMode)
    }

    @Test
    fun `hora con minutos y ruta expresa`() {
        val r = parser.parse("de vicente valdes a bellas artes a las 7:45 con ruta expresa")
        assertEquals("vicente-valdes", r.origin?.id)
        assertEquals("bellas-artes", r.destination?.id)
        assertEquals(LocalTime.of(7, 45), r.departureTime)
        assertEquals(ExpressMode.ALWAYS, r.expressMode)
    }

    @Test
    fun `con errores de tipeo`() {
        val r = parser.parse("de pajaritoz a baqedano")
        assertEquals("pajaritos", r.origin?.id)
        assertEquals("baquedano", r.destination?.id)
    }

    @Test
    fun `pregunta sin estaciones`() {
        val r = parser.parse("hola, cómo estás")
        assertNull(r.origin)
        assertNull(r.destination)
        assertFalse(r.understoodSomething)
    }
}
