package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Tiempos de una búsqueda de ruta a una hora dada: viaje en tren ([travelTimes]), caminata en
 * cada combinación y espera en el andén según la frecuencia de cada línea a esa hora.
 *
 * Sin horario oficial se usan valores típicos ([DEFAULT_WALK_MINUTES], [DEFAULT_HEADWAY_MINUTES]).
 */
class NetworkCosts(
    val travelTimes: TravelTimes,
    private val timetable: Timetable?,
    val dayType: DayType,
    val time: LocalTime,
) {
    fun rideMinutes(line: MetroLine, path: List<Station>): Double = travelTimes.rideMinutes(line, path)

    /**
     * Minutos caminando de un andén a otro. El recorrido del GTFS va desde la puerta del tren a paso
     * rápido y sin gente, así que se alarga un [WALK_SLOWDOWN] y se suman [PLATFORM_ACCESS_SECONDS]
     * por bajar del tren y la fila en escaleras y escaleras mecánicas.
     */
    fun walkMinutes(stationId: String, from: LineId, to: LineId): Double {
        val seconds = timetable?.walkSeconds(stationId, from, to) ?: return DEFAULT_WALK_MINUTES
        return ((seconds * WALK_SLOWDOWN + PLATFORM_ACCESS_SECONDS) / 60.0).coerceIn(MIN_WALK_MINUTES, MAX_WALK_MINUTES)
    }

    /** Minutos entre trenes de [line] a la hora de la búsqueda. */
    fun headwayMinutes(line: LineId): Double =
        timetable?.line(line)?.headwayMinutes(dayType, time) ?: DEFAULT_HEADWAY_MINUTES

    /**
     * Espera media en el andén: medio intervalo entre trenes. Si hay que tomar un tren [ExpressType.ROJA]
     * o [ExpressType.VERDE] en particular solo sirve uno de cada dos, y la espera media es un intervalo entero.
     */
    fun waitMinutes(line: LineId, trainRoute: ExpressType?): Double {
        val headway = headwayMinutes(line)
        return if (trainRoute == ExpressType.ROJA || trainRoute == ExpressType.VERDE) headway else headway / 2
    }

    companion object {
        const val DEFAULT_WALK_MINUTES = 2.0
        const val DEFAULT_HEADWAY_MINUTES = 4.0
        const val WALK_SLOWDOWN = 1.25
        const val PLATFORM_ACCESS_SECONDS = 45.0
        const val MIN_WALK_MINUTES = 1.0
        const val MAX_WALK_MINUTES = 8.0

        /** Costos para salir a la hora [at], con el tipo de día según [holidays]. */
        fun at(timetable: Timetable?, at: LocalDateTime, holidays: Set<LocalDate> = emptySet()): NetworkCosts =
            NetworkCosts(TravelTimes(timetable), timetable, OperatingHours(holidays).dayType(at.toLocalDate()), at.toLocalTime())

        /** Sin horario oficial: modelo por distancia y valores típicos (tests y paquetes antiguos). */
        fun withoutTimetable(): NetworkCosts = NetworkCosts(TravelTimes(null), null, DayType.WEEKDAY, LocalTime.NOON)
    }
}
