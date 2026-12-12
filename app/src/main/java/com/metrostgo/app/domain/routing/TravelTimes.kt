package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.Direction
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable
import kotlin.math.abs
import kotlin.math.min

/**
 * Tiempos de viaje en tren. Con horario oficial ([Timetable]) usa el tiempo en movimiento por
 * tramo y la detención en cada estación del GTFS; en líneas sin horario (o con un paquete de datos
 * que no lo trae) usa [fallback], el modelo por distancia.
 *
 * Un tren expreso que pasa sin detenerse por una estación ahorra su detención y además el frenado
 * y la aceleración: [com.metrostgo.app.domain.model.LineTimetable.passThroughSavingSeconds].
 *
 * @property scale Factor sobre los tiempos del horario. La alerta de bajada usa
 * [TravelTimeModel.ALERT_FACTOR] para que, si hay diferencia, el aviso llegue antes y no después.
 */
class TravelTimes(
    private val timetable: Timetable?,
    private val fallback: TravelTimeModel = TravelTimeModel.DEFAULT,
    private val scale: Double = 1.0,
) {
    val usesTimetable: Boolean get() = timetable != null

    /**
     * Minutos entre dos paradas consecutivas del tren: [path] va de la parada de salida a la de
     * llegada, y las intermedias son estaciones que el tren pasa sin detenerse.
     *
     * Cuenta la detención en la parada de salida si [includeDepartureDwell] (subir al tren y
     * esperar que cierre las puertas) y termina cuando el tren llega a la última parada.
     */
    fun rideMinutes(line: MetroLine, path: List<Station>, includeDepartureDwell: Boolean = true): Double {
        require(path.size >= 2) { "Un tramo necesita al menos dos estaciones" }
        val schedule = timetable?.line(line.id)
        if (schedule == null || schedule.stationCount != line.stationIds.size) {
            return fallback.minutesBetweenStops(path.map { it.geo })
        }
        val from = line.indexOf(path.first().id)
        val to = line.indexOf(path.last().id)
        require(from >= 0 && to >= 0 && abs(to - from) == path.size - 1) { "El tramo no sigue la línea ${line.id.code}" }
        val direction = if (to > from) Direction.FORWARD else Direction.BACKWARD
        val step = if (to > from) 1 else -1
        val saving = (schedule.passThroughSavingSeconds ?: DEFAULT_PASS_THROUGH_SAVING_SECONDS).toDouble()

        var seconds = if (includeDepartureDwell) schedule.dwellSeconds(from, direction) else 0.0
        var index = from
        while (index != to) {
            val next = index + step
            seconds += schedule.runSeconds(min(index, next), direction)
            // Estación intermedia: el tren expreso pasa sin detenerse.
            if (next != to) seconds += schedule.dwellSeconds(next, direction) - saving
            index = next
        }
        return seconds.coerceAtLeast(MIN_SEGMENT_SECONDS) * scale / 60.0
    }

    companion object {
        /** Ahorro típico por estación saltada cuando el horario no trae el dato (mediana L2, L4 y L5). */
        const val DEFAULT_PASS_THROUGH_SAVING_SECONDS = 28

        private const val MIN_SEGMENT_SECONDS = 20.0

        /** Para la alerta de bajada: algo más rápido que el horario, así el aviso se adelanta. */
        fun forAlert(timetable: Timetable?): TravelTimes =
            TravelTimes(timetable, TravelTimeModel.ALERT, TravelTimeModel.ALERT_FACTOR)
    }
}
