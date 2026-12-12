package com.metrostgo.app.domain.fare

import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareQuote
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Tarifas del Metro de Santiago vigentes desde febrero de 2026 (fuente: metro.cl, "Horarios y
 * tarifas", consultado el 12-dic-2026).
 *
 * Lunes a viernes:
 * - Punta $895: 07:00–08:59 y 18:00–19:59
 * - Valle $815: 09:00–17:59 y 20:00–20:44
 * - Bajo  $735: 06:00–06:59 y 20:45–23:00
 *
 * Sábado (06:30–23:00) y domingo/festivo (07:30–23:00): tarifa valle todo el día.
 * Estudiante TNE $260, escolar básica $0, Adulto Mayor TAM $260 y bip! Adulto Mayor $390 en
 * todos los horarios.
 */
class FareCalculator(private val holidays: Set<LocalDate> = emptySet()) {

    fun blockAt(at: LocalDateTime): FareBlock? {
        val time = at.toLocalTime()
        if (!isOpen(at)) return null
        if (isWeekendOrHoliday(at)) return FareBlock.VALLE
        return when {
            time.inRange(7, 0, 9, 0) || time.inRange(18, 0, 20, 0) -> FareBlock.PUNTA
            time.inRange(9, 0, 18, 0) || time.inRange(20, 0, 20, 45) -> FareBlock.VALLE
            else -> FareBlock.BAJO
        }
    }

    fun isOpen(at: LocalDateTime): Boolean {
        val time = at.toLocalTime()
        val opening = when {
            at.toLocalDate() in holidays || at.dayOfWeek == DayOfWeek.SUNDAY -> SUNDAY_OPENING
            at.dayOfWeek == DayOfWeek.SATURDAY -> SATURDAY_OPENING
            else -> WEEKDAY_OPENING
        }
        return !time.isBefore(opening) && !time.isAfter(CLOSING)
    }

    fun quote(profile: FareProfile, at: LocalDateTime): FareQuote {
        val block = blockAt(at)
        val amount = when {
            block == null -> null
            profile.flatFareClp != null -> profile.flatFareClp
            else -> ADULT_FARES.getValue(block)
        }
        val notes = buildList {
            if (block == null) add("El Metro está cerrado a esta hora.")
            if (isWeekendOrHoliday(at) && block != null) add("Fines de semana y festivos rige tarifa valle todo el día.")
            if (profile == FareProfile.ADULTO_MAYOR_TAM) add("La TAM es válida solo para viajes en Metro.")
            if (profile == FareProfile.ADULTO_MAYOR_BIP) add("Permite viajes integrados con buses Red.")
            add("Combinar entre líneas de Metro no tiene costo adicional.")
        }
        return FareQuote(profile, block, amount, at, block == null, notes)
    }

    private fun isWeekendOrHoliday(at: LocalDateTime): Boolean =
        at.dayOfWeek == DayOfWeek.SATURDAY || at.dayOfWeek == DayOfWeek.SUNDAY || at.toLocalDate() in holidays

    private fun LocalTime.inRange(h1: Int, m1: Int, h2: Int, m2: Int): Boolean =
        !isBefore(LocalTime.of(h1, m1)) && isBefore(LocalTime.of(h2, m2))

    companion object {
        val ADULT_FARES: Map<FareBlock, Int> = mapOf(
            FareBlock.PUNTA to 895,
            FareBlock.VALLE to 815,
            FareBlock.BAJO to 735,
        )
        val WEEKDAY_OPENING: LocalTime = LocalTime.of(6, 0)
        val SATURDAY_OPENING: LocalTime = LocalTime.of(6, 30)
        val SUNDAY_OPENING: LocalTime = LocalTime.of(7, 30)
        val CLOSING: LocalTime = LocalTime.of(23, 0)
    }
}
