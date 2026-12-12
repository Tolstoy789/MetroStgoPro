package com.metrostgo.app.domain.repository

import java.time.LocalDate

/** Feriados nacionales: sin Ruta Expresa, con tarifa valle y horario de domingo. */
interface HolidayCalendar {
    val holidays: Set<LocalDate>

    /** Última fecha con feriados cargados; después de ella la app no conoce feriados. */
    val coveredUntil: LocalDate

    fun holidayName(date: LocalDate): String?

    fun isHoliday(date: LocalDate): Boolean = holidayName(date) != null
}
