package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.routing.ExpressSchedule
import com.metrostgo.app.domain.routing.MetroGraph
import com.metrostgo.app.domain.routing.RouteEngine
import java.time.LocalDateTime
import javax.inject.Inject

/**
 * Calcula la ruta más rápida entre dos estaciones.
 *
 * Decide si aplica Ruta Expresa según [RouteOptions.expressMode] y la hora [at], arma el grafo,
 * corre A* y completa cada viaje con la recomendación de mejor vagón para bajarse.
 */
class FindRouteUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
    private val getBestCar: GetBestCarUseCase,
) {
    private val engine = RouteEngine()
    private val expressSchedule = ExpressSchedule()

    suspend operator fun invoke(
        originId: String,
        destinationId: String,
        options: RouteOptions = RouteOptions(),
        at: LocalDateTime = LocalDateTime.now(),
    ): RouteSearchResult {
        val expressActive = expressSchedule.isExpressActive(options.expressMode, at)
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
        return RouteSearchResult.Found(result.route.copy(segments = withCars))
    }
}
