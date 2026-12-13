package com.metrostgo.app.data.ai

import com.metrostgo.app.domain.model.ExpressMode
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripPromptTest {

    @Test
    fun `lee un JSON limpio`() {
        val r = TripPrompt.parse("""{"origen":"Pajaritos","destino":"La Moneda","desdeAqui":false,"menosCombinaciones":true,"expresa":null,"hora":"18:30"}""")!!
        assertEquals("Pajaritos", r.originText)
        assertEquals("La Moneda", r.destinationText)
        assertTrue(r.fewerTransfers)
        assertFalse(r.fromCurrentLocation)
        assertNull(r.expressMode)
        assertEquals(LocalTime.of(18, 30), r.departureTime)
    }

    @Test
    fun `tolera texto alrededor, bloque de codigo y claves extra`() {
        val r = TripPrompt.parse("Claro:\n```json\n{\"origen\": null, \"destino\": \"Tobalaba\", \"expresa\": \"no\", \"otra\": 1}\n```")!!
        assertNull(r.originText)
        assertEquals("Tobalaba", r.destinationText)
        assertEquals(ExpressMode.NEVER, r.expressMode)
    }

    @Test
    fun `texto null y hora invalida se ignoran`() {
        val r = TripPrompt.parse("""{"origen":"null","destino":"","hora":"25:99","expresa":"si"}""")!!
        assertNull(r.originText)
        assertNull(r.destinationText)
        assertNull(r.departureTime)
        assertEquals(ExpressMode.ALWAYS, r.expressMode)
    }

    @Test
    fun `respuesta sin JSON`() {
        assertNull(TripPrompt.parse("No sé"))
        assertNull(TripPrompt.parse(null))
        assertNull(TripPrompt.parse("{roto"))
    }

    @Test
    fun `la instruccion incluye estaciones y pregunta`() {
        val prompt = TripPrompt.build("de pajaritos a la moneda", listOf("La Moneda", "Pajaritos"))
        assertTrue("La Moneda, Pajaritos" in prompt)
        assertTrue(prompt.trimEnd().endsWith("JSON:"))
        assertTrue("de pajaritos a la moneda" in prompt)
    }
}
