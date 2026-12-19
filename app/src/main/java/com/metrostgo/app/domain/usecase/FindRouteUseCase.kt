package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.Direction
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.RouteNotice
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable
import com.metrostgo.app.domain.model.TransferReason
import com.metrostgo.app.domain.repository.HolidayCalendar
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.routing.ExpressSchedule
import com.metrostgo.app.domain.routing.MetroGraph
import com.metrostgo.app.domain.routing.NetworkCosts
import com.metrostgo.app.domain.routing.OperatingHours
import com.metrostgo.app.domain.routing.RouteEngine
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Calcula la ruta más rápida entre dos estaciones.
 *
 * Decide si aplica Ruta Expresa según [RouteOptions.expressMode], la hora [at] y los feriados;
 * arma el grafo con los tiempos del horario oficial a esa hora (tramos, caminatas y frecuencias),
 * corre A*, completa cada viaje con la recomendación de mejor vagón y agrega avisos operativos:
 * Metro cerrado, último tren (por estación y sentido, según el horario oficial) y feriado sin expresa.
 */
class FindRouteUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
    private val getBestCar: GetBestCarUseCase,
    private val holidayCalendar: HolidayCalendar,
) {
    private val engine = RouteEngine()

    /**
     * Con [withAlternatives] también busca hasta [MAX_ALTERNATIVES] rutas distintas: con menos
     * combinaciones y combinando en otras estaciones. Solo se ofrecen las que no tardan mucho más
     * que la recomendada (ver [isReasonableAlternative]).
     */
    suspend operator fun invoke(
        originId: String,
        destinationId: String,
        options: RouteOptions = RouteOptions(),
        at: LocalDateTime = LocalDateTime.now(),
        withAlternatives: Boolean = false,
    ): RouteSearchResult {
        // Feriados y horarios se leen en cada búsqueda: pueden llegar con un paquete de datos nuevo.
        val context = SearchContext(
            holidays = holidayCalendar.holidays,
            timetable = networkRepository.getTimetable(),
            lines = networkRepository.getLines(),
            stations = networkRepository.getStations(),
        )
        val result = search(context, originId, destinationId, options, at, avoidTransferAt = emptySet())
        if (result !is RouteSearchResult.Found || !withAlternatives) return result
        return result.copy(alternatives = alternatives(context, result.route, options, at))
    }

    private data class SearchContext(
        val holidays: Set<LocalDate>,
        val timetable: Timetable?,
        val lines: List<MetroLine>,
        val stations: List<Station>,
    )

    private suspend fun search(
        context: SearchContext,
        originId: String,
        destinationId: String,
        options: RouteOptions,
        at: LocalDateTime,
        avoidTransferAt: Set<String>,
    ): RouteSearchResult {
        val holidays = context.holidays
        val timetable = context.timetable
        val lines = context.lines
        val expressActive = ExpressSchedule(holidays).isExpressActive(options.expressMode, at)
        val graph = MetroGraph.build(
            lines = lines,
            stations = context.stations,
            options = options,
            expressActive = expressActive,
            costs = NetworkCosts.at(timetable, at, holidays),
            avoidTransferAt = avoidTransferAt,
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
        val operatingHours = OperatingHours(holidays)
        val notices = buildList {
            if (timetable != null) {
                addAll(lastTrainNotices(route, at, operatingHours, timetable, lines.associateBy { it.id }))
            } else {
                addAll(networkHoursNotices(route, at, operatingHours))
            }
            holidayNotice(at, options)?.let(::add)
        }
        return RouteSearchResult.Found(route.copy(notices = notices))
    }

    /**
     * Rutas alternativas a [best]: una que pesa más cada combinación (menos cambios) y otras que
     * evitan combinar donde combinan las rutas ya encontradas. Sin repetir recorridos.
     */
    private suspend fun alternatives(
        context: SearchContext,
        best: RouteResult,
        options: RouteOptions,
        at: LocalDateTime,
    ): List<RouteResult> {
        val found = mutableListOf(best)
        val seen = mutableSetOf(best.signature())
        suspend fun tryAdd(searchOptions: RouteOptions, avoid: Set<String>) {
            if (found.size > MAX_ALTERNATIVES) return
            val result = search(context, best.originId, best.destinationId, searchOptions, at, avoid)
            val route = (result as? RouteSearchResult.Found)?.route ?: return
            if (isReasonableAlternative(best, route) && seen.add(route.signature())) found += route
        }

        if (best.lineChanges > 0) {
            tryAdd(options.copy(transferPenaltyMinutes = maxOf(options.transferPenaltyMinutes, FEWER_TRANSFERS_PENALTY)), emptySet())
        }
        // Evita las estaciones de combinación de cada ruta encontrada, una a una y luego las de
        // todas las rutas encontradas a la vez, para pasar por combinaciones que aún no salieron.
        var index = 0
        while (index < found.size && found.size <= MAX_ALTERNATIVES) {
            found[index].lineChangeStations().forEach { tryAdd(options, setOf(it)) }
            val all = found.flatMap { it.lineChangeStations() }.toSet()
            if (all.size > 1) tryAdd(options, all)
            index++
        }
        return found.drop(1)
    }

    /** Recorrido de una ruta: líneas, estaciones de subida y bajada. */
    private fun RouteResult.signature(): List<String> = rides.map { "${it.line}:${it.fromStationId}>${it.toStationId}" }

    private fun RouteResult.lineChangeStations(): List<String> =
        transfers.filter { it.reason == TransferReason.LINE_CHANGE }.map { it.stationId }.distinct()

    /** Una alternativa vale si no tarda más de [MAX_EXTRA_MINUTES] (o la mitad de la recomendada, si es más). */
    private fun isReasonableAlternative(best: RouteResult, candidate: RouteResult): Boolean =
        candidate.totalMinutes - best.totalMinutes <= maxOf(MAX_EXTRA_MINUTES, best.totalMinutes * MAX_EXTRA_RATIO)

    /**
     * Avisos con el horario oficial: se compara la hora en que se llega al andén de cada viaje con
     * el último tren que pasa por ahí en ese sentido.
     */
    private fun lastTrainNotices(
        route: RouteResult,
        at: LocalDateTime,
        operatingHours: OperatingHours,
        timetable: Timetable,
        linesById: Map<LineId, MetroLine>,
    ): List<RouteNotice> {
        val firstRide = route.rides.first()
        if (!operatingHours.isOpen(at)) {
            val opensAt = operatingHours.nextOpening(at)
            val firstTrain = departureMinutes(firstRide, opensAt, operatingHours, timetable, linesById, first = true)
                ?.let { opensAt.toLocalDate().atStartOfDay().plusMinutes(it.toLong()) }
                ?.takeIf { !it.isBefore(opensAt) }
            return listOf(RouteNotice.MetroClosed(opensAt, firstTrain))
        }
        val date = at.toLocalDate()
        val closingMinutes = operatingHours.closingTime(date).toSecondOfDay() / 60
        val offsets = route.platformOffsetsMinutes()
        var tightest: RouteNotice.LastTrainSoon? = null
        var tightestSlack = Double.MAX_VALUE
        route.rides.forEachIndexed { index, ride ->
            val lastMinutes = departureMinutes(ride, at, operatingHours, timetable, linesById, first = false) ?: closingMinutes
            val lastDeparture = date.atStartOfDay().plusMinutes(lastMinutes.toLong())
            val onPlatform = at.plusSeconds((offsets[index] * 60).roundToLong())
            val slack = Duration.between(onPlatform, lastDeparture).seconds / 60.0
            if (slack < 0) return listOf(RouteNotice.MissesLastTrain(ride.fromStationId, ride.line, lastDeparture.toLocalTime()))
            if (slack < tightestSlack) {
                tightestSlack = slack
                tightest = RouteNotice.LastTrainSoon(
                    leaveBy = at.plusMinutes(floor(slack).toLong()).toLocalTime(),
                    stationId = ride.fromStationId,
                    line = ride.line,
                    lastDeparture = lastDeparture.toLocalTime(),
                )
            }
        }
        return listOfNotNull(tightest.takeIf { tightestSlack <= LAST_TRAIN_MARGIN_MINUTES })
    }

    /** Primer (o último) tren con pasajeros desde el inicio de [ride] en su sentido, el día de [at]. */
    private fun departureMinutes(
        ride: RouteSegment.Ride,
        at: LocalDateTime,
        operatingHours: OperatingHours,
        timetable: Timetable,
        linesById: Map<LineId, MetroLine>,
        first: Boolean,
    ): Int? {
        val line = linesById[ride.line] ?: return null
        val schedule = timetable.line(ride.line) ?: return null
        val index = line.indexOf(ride.fromStationId)
        if (index < 0 || schedule.stationCount != line.stationIds.size) return null
        val direction = Direction.of(line, ride.fromStationId, ride.toStationId)
        val dayType = operatingHours.dayType(at.toLocalDate())
        return if (first) schedule.firstDepartureMinutes(dayType, direction, index) else schedule.lastDepartureMinutes(dayType, direction, index)
    }

    /** Avisos con el horario general de la red, cuando los datos no traen horario oficial. */
    private fun networkHoursNotices(
        route: RouteResult,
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
    }

    private fun holidayNotice(at: LocalDateTime, options: RouteOptions): RouteNotice? {
        val holiday = holidayCalendar.holidayName(at.toLocalDate()) ?: return null
        val isWeekday = at.dayOfWeek != DayOfWeek.SATURDAY && at.dayOfWeek != DayOfWeek.SUNDAY
        val inPeakWindow = ExpressSchedule.PEAK_WINDOWS.any { (start, end) ->
            !at.toLocalTime().isBefore(start) && at.toLocalTime().isBefore(end)
        }
        return if (isWeekday && inPeakWindow && options.expressMode == ExpressMode.AUTO) RouteNotice.HolidayNoExpress(holiday) else null
    }

    companion object {
        /** Alternativas que se buscan como máximo, además de la ruta recomendada. */
        const val MAX_ALTERNATIVES = 3

        /** Minutos que una alternativa puede tardar de más, como mínimo. */
        const val MAX_EXTRA_MINUTES = 12.0

        /** Fracción de la ruta recomendada que una alternativa puede tardar de más. */
        const val MAX_EXTRA_RATIO = 0.5

        /** Minutos por combinación al buscar la alternativa con menos cambios. */
        const val FEWER_TRANSFERS_PENALTY = 10.0

        /** Ventana antes del cierre en que se advierte por las combinaciones (sin horario oficial). */
        const val CLOSING_MARGIN_MINUTES = 30L

        /** Con horario oficial: se avisa si sobran estos minutos o menos para alcanzar algún último tren. */
        const val LAST_TRAIN_MARGIN_MINUTES = 15.0
    }
}
