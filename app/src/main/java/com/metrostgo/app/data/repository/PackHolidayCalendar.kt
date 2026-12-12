package com.metrostgo.app.data.repository

import com.metrostgo.app.domain.repository.HolidayCalendar
import com.metrostgo.app.domain.repository.MetroDataProvider
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Feriados del paquete de datos vigente (embebido o descargado). */
@Singleton
class PackHolidayCalendar @Inject constructor(
    private val provider: MetroDataProvider,
) : HolidayCalendar {
    override val holidays: Set<LocalDate> get() = provider.dataSet.value.holidays.keys
    override val coveredUntil: LocalDate get() = provider.dataSet.value.holidaysCoveredUntil
    override fun holidayName(date: LocalDate): String? = provider.dataSet.value.holidays[date]
}
