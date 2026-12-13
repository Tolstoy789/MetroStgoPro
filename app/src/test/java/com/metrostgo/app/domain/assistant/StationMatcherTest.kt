package com.metrostgo.app.domain.assistant

import com.metrostgo.app.data.pack.BundledDataProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationMatcherTest {

    private val stations = BundledDataProvider.dataSet.value.stations.filter { it.isOperational }
    private val matcher = StationMatcher(stations)

    private fun best(query: String) = matcher.best(query)?.id

    @Test
    fun `sin tildes ni articulos`() {
        assertEquals("plaza-de-maipu", best("plaza maipu"))
        assertEquals("los-heroes", best("los heroes"))
        assertEquals("los-heroes", best("Los Héroes"))
        assertEquals("la-moneda", best("moneda"))
        assertEquals("nunoa", best("nunoa"))
        assertEquals("parque-o-higgins", best("parque o'higgins"))
    }

    @Test
    fun `con errores de tipeo`() {
        assertEquals("pajaritos", best("pajaritoz"))
        assertEquals("la-cisterna", best("la sisterna"))
        assertEquals("baquedano", best("baqedano"))
        assertEquals("tobalaba", best("tobalba"))
        assertEquals("vicente-valdes", best("vicente valdez"))
    }

    @Test
    fun `apodos y lugares conocidos`() {
        assertEquals("universidad-de-santiago", best("usach"))
        assertEquals("universidad-de-chile", best("u de chile"))
        assertEquals("presidente-pedro-aguirre-cerda", best("pac"))
        assertEquals("plaza-de-puente-alto", best("puente alto"))
        assertEquals("baquedano", best("plaza italia"))
    }

    @Test
    fun `con estacion o metro adelante`() {
        assertEquals("los-leones", best("estación los leones"))
        assertEquals("estacion-central", best("estacion central"))
    }

    @Test
    fun `no adivina con texto ambiguo o ajeno`() {
        assertNull(best("santa"))
        assertNull(best("hola"))
        assertNull(best("xyz"))
    }

    @Test
    fun `la busqueda del selector ordena por parecido`() {
        val results = matcher.search("san")
        assertTrue(results.isNotEmpty())
        assertTrue(results.all { it.station.name.lowercase().contains("san") || it.score < 0.9 })
        assertEquals("pajaritos", matcher.search("pajartos").first().station.id)
    }
}
