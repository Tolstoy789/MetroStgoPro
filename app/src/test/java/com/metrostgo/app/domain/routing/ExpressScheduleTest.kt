package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.ExpressMode
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressScheduleTest {

    private val schedule = ExpressSchedule()

    // 14-dic-2026 es lunes.
    private fun monday(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, 14, hour, minute)

    @Test
    fun `punta de manana y tarde en dia habil`() {
        assertTrue(schedule.isPeak(monday(6, 0)))
        assertTrue(schedule.isPeak(monday(8, 59)))
        assertFalse(schedule.isPeak(monday(9, 0)))
        assertFalse(schedule.isPeak(monday(5, 59)))
        assertTrue(schedule.isPeak(monday(18, 0)))
        assertTrue(schedule.isPeak(monday(20, 59)))
        assertFalse(schedule.isPeak(monday(21, 0)))
        assertFalse(schedule.isPeak(monday(13, 0)))
    }

    @Test
    fun `fin de semana y festivos no hay expresa`() {
        assertFalse(schedule.isPeak(LocalDateTime.of(2026, 12, 12, 7, 30))) // sábado
        assertFalse(schedule.isPeak(LocalDateTime.of(2026, 12, 13, 19, 0))) // domingo
        val withHoliday = ExpressSchedule(setOf(LocalDate.of(2026, 12, 25)))
        assertFalse(withHoliday.isPeak(LocalDateTime.of(2026, 12, 25, 7, 30))) // viernes festivo
    }

    @Test
    fun `modo manual ignora el horario`() {
        val saturday = LocalDateTime.of(2026, 12, 12, 12, 0)
        assertTrue(schedule.isExpressActive(ExpressMode.ALWAYS, saturday))
        assertFalse(schedule.isExpressActive(ExpressMode.NEVER, monday(7, 30)))
        assertTrue(schedule.isExpressActive(ExpressMode.AUTO, monday(7, 30)))
    }
}
