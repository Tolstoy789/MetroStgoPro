package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.DayType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Horario de la red (metro.cl, 12-dic-2026): lunes a viernes 06:00–23:00, sábado 06:30–23:00,
 * domingo y festivos 07:30–23:00.
 */
class OperatingHours(private val holidays: Set<LocalDate> = emptySet()) {

    fun dayType(date: LocalDate): DayType = when {
        date in holidays || date.dayOfWeek == DayOfWeek.SUNDAY -> DayType.SUNDAY_HOLIDAY
        date.dayOfWeek == DayOfWeek.SATURDAY -> DayType.SATURDAY
        else -> DayType.WEEKDAY
    }

    fun openingTime(date: LocalDate): LocalTime = when (dayType(date)) {
        DayType.WEEKDAY -> WEEKDAY_OPENING
        DayType.SATURDAY -> SATURDAY_OPENING
        DayType.SUNDAY_HOLIDAY -> SUNDAY_OPENING
    }

    fun closingTime(@Suppress("UNUSED_PARAMETER") date: LocalDate): LocalTime = CLOSING

    fun isOpen(at: LocalDateTime): Boolean {
        val time = at.toLocalTime()
        val date = at.toLocalDate()
        return !time.isBefore(openingTime(date)) && !time.isAfter(closingTime(date))
    }

    /** Próxima apertura a partir de [at] (hoy si aún no abre, si no mañana). */
    fun nextOpening(at: LocalDateTime): LocalDateTime {
        val today = at.toLocalDate()
        val openToday = today.atTime(openingTime(today))
        if (at.isBefore(openToday)) return openToday
        val tomorrow = today.plusDays(1)
        return tomorrow.atTime(openingTime(tomorrow))
    }

    companion object {
        val WEEKDAY_OPENING: LocalTime = LocalTime.of(6, 0)
        val SATURDAY_OPENING: LocalTime = LocalTime.of(6, 30)
        val SUNDAY_OPENING: LocalTime = LocalTime.of(7, 30)
        val CLOSING: LocalTime = LocalTime.of(23, 0)
    }
}
