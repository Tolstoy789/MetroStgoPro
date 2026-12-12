package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.RouteNotice
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.repository.HolidayCalendar
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.routing.ExpressSchedule
import com.metrostgo.app.domain.routing.MetroGraph
import com.metrostgo.app.domain.routing.OperatingHours
import com.metrostgo.app.domain.routing.RouteEngine
import java.time.DayOfWeek
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * Calcula la ruta más rápida entre dos estaciones.
 *
 * Decide si aplica Ruta Expresa según [RouteOptions.expressMode], la hora [at] y los feriados;
 * arma el grafo, corre A*, completa cada viaje con la recomendación de mejor vagón y agrega
 * avisos operativos (Metro cerrado, cierre cercano, feriado sin expresa).
 */
class FindRouteUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
    private val getBestCar: GetBestCarUseCase,
    private val holidayCalendar: HolidayCalendar,
) {
    private val engine = RouteEngine()

    suspend operator fun invoke(
        originId: String,
        destinationId: String,
        options: RouteOptions = RouteOptions(),
        at: LocalDateTime = LocalDateTime.now(),
    ): RouteSearchResult {
        // Los feriados se leen en cada búsqueda: pueden llegar con un paquete de datos nuevo.
        val holidays = holidayCalendar.holidays
        val expressActive = ExpressSchedule(holidays).isExpressActive(options.expressMode, at)
        val graph = MetroGraph.build(
            lines = networkRepository.getLines(),
            stations = networkRepository.getStations(),
            options = options,
            expressActive = expressActive,
        )
        val result = engine.findRoute(graph, originId, destinationId, at)
        if (result !is RouteSearchResult.Found) return result

        val withCars = result.route.segments.map { segment ->
            if (segment is RouteSegment.Ride) {
                val tip = getBestCar(segment.toStationId, segment.line, segment.directionTerminalId)
                segment.copy(recommendedCar = tip.position, recommendedCarSource = tip.source)
            } else {
                segment
            }
        }
        val route = result.route.copy(segments = withCars)
        return RouteSearchResult.Found(route.copy(notices = noticesFor(route, options, at, OperatingHours(holidays))))
    }

    private fun noticesFor(
        route: RouteResult,
        options: RouteOptions,
        at: LocalDateTime,
        operatingHours: OperatingHours,
    ): List<RouteNotice> = buildList {
        val date = at.toLocalDate()
        if (!operatingHours.isOpen(at)) {
            add(RouteNotice.MetroClosed(operatingHours.nextOpening(at)))
        } else {
            val closing = date.atTime(operatingHours.closingTime(date))
            val arrival = at.plusSeconds((route.totalMinutes * 60).toLong())
            val changes = route.lineChanges + route.expressTrainChanges.size
            when {
                arrival.isAfter(closing) -> add(RouteNotice.ArrivesAfterClosing(closing.toLocalTime()))
                changes > 0 && arrival.isAfter(closing.minusMinutes(CLOSING_MARGIN_MINUTES)) ->
                    add(RouteNotice.ClosingSoon(closing.toLocalTime()))
            }
        }
        val holiday = holidayCalendar.holidayName(date)
        val isWeekday = at.dayOfWeek != DayOfWeek.SATURDAY && at.dayOfWeek != DayOfWeek.SUNDAY
        val inPeakWindow = ExpressSchedule.PEAK_WINDOWS.any { (start, end) ->
            !at.toLocalTime().isBefore(start) && at.toLocalTime().isBefore(end)
        }
        if (holiday != null && isWeekday && inPeakWindow && options.expressMode == ExpressMode.AUTO) {
            add(RouteNotice.HolidayNoExpress(holiday))
        }
    }

    companion object {
        /** Ventana antes del cierre en que se advierte por las combinaciones. */
        const val CLOSING_MARGIN_MINUTES = 30L
    }
}
