package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.ExpressMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Horario de la Ruta Expresa (Líneas 2, 4 y 5): lunes a viernes de 06:00 a 09:00 y de
 * 18:00 a 21:00. No opera fines de semana ni festivos.
 *
 * @property holidays Festivos en que no opera aunque caigan en día hábil. La app no trae un
 * calendario de festivos: en esos días se puede desactivar la expresa a mano.
 */
class ExpressSchedule(private val holidays: Set<LocalDate> = emptySet()) {

    fun isPeak(at: LocalDateTime): Boolean {
        if (at.dayOfWeek == DayOfWeek.SATURDAY || at.dayOfWeek == DayOfWeek.SUNDAY) return false
        if (at.toLocalDate() in holidays) return false
        val time = at.toLocalTime()
        return PEAK_WINDOWS.any { (start, end) -> !time.isBefore(start) && time.isBefore(end) }
    }

    /** true si la ruta debe calcularse con Ruta Expresa según [mode]. */
    fun isExpressActive(mode: ExpressMode, at: LocalDateTime): Boolean = when (mode) {
        ExpressMode.ALWAYS -> true
        ExpressMode.NEVER -> false
        ExpressMode.AUTO -> isPeak(at)
    }

    companion object {
        val PEAK_WINDOWS: List<Pair<LocalTime, LocalTime>> = listOf(
            LocalTime.of(6, 0) to LocalTime.of(9, 0),
            LocalTime.of(18, 0) to LocalTime.of(21, 0),
        )
    }
}
