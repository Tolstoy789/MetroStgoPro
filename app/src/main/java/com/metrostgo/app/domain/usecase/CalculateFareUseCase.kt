package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.fare.FareCalculator
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareQuote
import com.metrostgo.app.domain.repository.HolidayCalendar
import java.time.LocalDateTime
import javax.inject.Inject

class CalculateFareUseCase @Inject constructor(holidayCalendar: HolidayCalendar) {
    private val calculator = FareCalculator(holidayCalendar.holidays)

    operator fun invoke(profile: FareProfile, at: LocalDateTime = LocalDateTime.now()): FareQuote =
        calculator.quote(profile, at)

    /** Tarifa de cada perfil a la hora [at], para mostrar una tabla comparativa. */
    fun allProfiles(at: LocalDateTime = LocalDateTime.now()): List<FareQuote> =
        FareProfile.entries.map { calculator.quote(it, at) }
}
