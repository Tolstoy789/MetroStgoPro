package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.fare.FareCalculator
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareQuote
import com.metrostgo.app.domain.repository.HolidayCalendar
import com.metrostgo.app.domain.repository.MetroDataProvider
import java.time.LocalDateTime
import javax.inject.Inject

/** Tarifa según el tramo horario, los feriados y los montos del paquete de datos vigente. */
class CalculateFareUseCase @Inject constructor(
    private val holidayCalendar: HolidayCalendar,
    private val dataProvider: MetroDataProvider,
) {
    private fun calculator() = FareCalculator(holidayCalendar.holidays, dataProvider.dataSet.value.fares)

    operator fun invoke(profile: FareProfile, at: LocalDateTime = LocalDateTime.now()): FareQuote =
        calculator().quote(profile, at)

    /** Tarifa adulto vigente de cada tramo horario. */
    fun adultFares(): Map<FareBlock, Int> = dataProvider.dataSet.value.fares.adult

    /** Tarifa de cada perfil a la hora [at], para mostrar una tabla comparativa. */
    fun allProfiles(at: LocalDateTime = LocalDateTime.now()): List<FareQuote> {
        val calculator = calculator()
        return FareProfile.entries.map { calculator.quote(it, at) }
    }
}
