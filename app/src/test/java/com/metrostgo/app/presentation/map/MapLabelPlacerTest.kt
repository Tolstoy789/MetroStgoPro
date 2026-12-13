package com.metrostgo.app.presentation.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLabelPlacerTest {

    private fun request(key: String, x: Float, y: Float, forced: Boolean = false) =
        LabelRequest(key, x, y, gap = 6f, width = 60f, height = 12f, forced = forced)

    @Test
    fun `un nombre solo va a la derecha`() {
        val sides = MapLabelPlacer.place(listOf(request("a", 0f, 0f)), emptyList())
        assertEquals(LabelSide.RIGHT, sides["a"])
    }

    @Test
    fun `si la derecha esta ocupada busca otro lado`() {
        val sides = MapLabelPlacer.place(
            listOf(request("a", 0f, 0f), request("b", 20f, 0f)),
            emptyList(),
        )
        assertEquals(LabelSide.RIGHT, sides["a"])
        // Derecha e izquierda de "b" chocan con "a": queda arriba.
        assertEquals(LabelSide.ABOVE, sides["b"])
        val a = MapLabelPlacer.boxFor(request("a", 0f, 0f), sides.getValue("a"))
        val b = MapLabelPlacer.boxFor(request("b", 20f, 0f), sides.getValue("b"))
        assertFalse(a.overlaps(b))
    }

    @Test
    fun `no tapa estaciones`() {
        val dot = LabelBox(20f, -4f, 28f, 4f)
        val sides = MapLabelPlacer.place(listOf(request("a", 0f, 0f)), listOf(dot))
        assertEquals(LabelSide.LEFT, sides["a"])
    }

    @Test
    fun `sin lado libre se omite salvo que sea obligatorio`() {
        val wall = LabelBox(-500f, -500f, 500f, 500f)
        assertTrue(MapLabelPlacer.place(listOf(request("a", 0f, 0f)), listOf(wall)).isEmpty())
        val forced = MapLabelPlacer.place(listOf(request("a", 0f, 0f, forced = true)), listOf(wall))
        assertEquals(LabelSide.RIGHT, forced["a"])
    }
}
