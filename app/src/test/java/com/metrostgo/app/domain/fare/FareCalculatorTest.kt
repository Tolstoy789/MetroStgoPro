package com.metrostgo.app.domain.fare

import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FareCalculatorTest {

    private val calc = FareCalculator()
    private fun monday(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 14, h, m)

    @Test
    fun `tramos horarios de lunes a viernes`() {
        assertEquals(FareBlock.BAJO, calc.blockAt(monday(6, 0)))
        assertEquals(FareBlock.BAJO, calc.blockAt(monday(6, 59)))
        assertEquals(FareBlock.PUNTA, calc.blockAt(monday(7, 0)))
        assertEquals(FareBlock.PUNTA, calc.blockAt(monday(8, 59)))
        assertEquals(FareBlock.VALLE, calc.blockAt(monday(9, 0)))
        assertEquals(FareBlock.VALLE, calc.blockAt(monday(17, 59)))
        assertEquals(FareBlock.PUNTA, calc.blockAt(monday(18, 0)))
        assertEquals(FareBlock.VALLE, calc.blockAt(monday(20, 0)))
        assertEquals(FareBlock.BAJO, calc.blockAt(monday(20, 45)))
        assertEquals(FareBlock.BAJO, calc.blockAt(monday(23, 0)))
        assertNull(calc.blockAt(monday(5, 59)))
        assertNull(calc.blockAt(monday(23, 1)))
    }

    @Test
    fun `tarifas adulto 2026`() {
        assertEquals(895, calc.quote(FareProfile.ADULTO, monday(8)).amountClp)
        assertEquals(815, calc.quote(FareProfile.ADULTO, monday(12)).amountClp)
        assertEquals(735, calc.quote(FareProfile.ADULTO, monday(21)).amountClp)
    }

    @Test
    fun `perfiles con tarifa rebajada no dependen del horario`() {
        assertEquals(260, calc.quote(FareProfile.ESTUDIANTE_TNE, monday(8)).amountClp)
        assertEquals(260, calc.quote(FareProfile.ADULTO_MAYOR_TAM, monday(8)).amountClp)
        assertEquals(390, calc.quote(FareProfile.ADULTO_MAYOR_BIP, monday(21)).amountClp)
        assertEquals(0, calc.quote(FareProfile.ESCOLAR_BASICA, monday(12)).amountClp)
    }

    @Test
    fun `fin de semana es valle y abre mas tarde`() {
        val saturday = LocalDateTime.of(2026, 12, 12, 8, 0)
        assertEquals(815, calc.quote(FareProfile.ADULTO, saturday).amountClp)
        assertNull(calc.blockAt(LocalDateTime.of(2026, 12, 12, 6, 15)))
        assertNull(calc.blockAt(LocalDateTime.of(2026, 12, 13, 7, 0)))
        assertEquals(FareBlock.VALLE, calc.blockAt(LocalDateTime.of(2026, 12, 13, 7, 30)))
        assertTrue(calc.quote(FareProfile.ADULTO, LocalDateTime.of(2026, 12, 13, 3, 0)).isOutsideOperatingHours)
    }
}
