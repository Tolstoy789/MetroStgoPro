package com.metrostgo.app.data.repository

import com.metrostgo.app.data.catalog.ChileanHolidaysCatalog
import com.metrostgo.app.domain.repository.HolidayCalendar
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaticHolidayCalendar @Inject constructor() : HolidayCalendar {
    override val holidays: Set<LocalDate> = ChileanHolidaysCatalog.holidays.keys
    override val coveredUntil: LocalDate = ChileanHolidaysCatalog.coveredUntil
    override fun holidayName(date: LocalDate): String? = ChileanHolidaysCatalog.holidays[date]
}
