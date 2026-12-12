package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.AlertStop
import com.metrostgo.app.domain.model.AlightingAlertPlan
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.routing.TravelTimeModel
import com.metrostgo.app.domain.routing.TravelTimes
import javax.inject.Inject

/**
 * Convierte una ruta en el plan de la alerta de bajada: cada parada del tren con el minuto
 * estimado en que se llega, desde que el tren sale del origen, sumando también las combinaciones.
 * Usa los tiempos del horario oficial un 10 % más rápidos ([TravelTimes.forAlert]) para que, si
 * hay diferencia, el aviso se adelante.
 */
class BuildAlightingAlertPlanUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
) {
    suspend operator fun invoke(
        route: RouteResult,
        alertStopsBefore: Int,
        vibrate: Boolean,
        detectStops: Boolean = false,
    ): AlightingAlertPlan {
        val stations = networkRepository.getStations().associateBy { it.id }
        val lines = networkRepository.getLines().associateBy { it.id }
        val travelTimes = TravelTimes.forAlert(networkRepository.getTimetable())
        val stops = mutableListOf<AlertStop>()
        var minutes = 0.0
        val transferIds = route.transfers.map { it.stationId }.toSet()

        for (segment in route.segments) {
            when (segment) {
                is RouteSegment.Transfer -> minutes += segment.durationMinutes * TravelTimeModel.ALERT_TRANSFER_FACTOR
                is RouteSegment.Ride -> {
                    if (stops.isEmpty()) {
                        stops += AlertStop(segment.fromStationId, stations.getValue(segment.fromStationId).name, 0.0)
                    }
                    val stopSet = segment.stopIds.toSet()
                    var pending = mutableListOf(segment.fromStationId)
                    segment.stationIds.drop(1).forEach { id ->
                        pending += id
                        // Con "cualquier tren" stopIds trae solo las garantizadas: se avisa en todas.
                        if (id in stopSet || segment.trainRoute == ExpressType.COMUN) {
                            // El plan cuenta desde que el tren sale del origen: sin su detención ahí.
                            val leavingOrigin = stops.size == 1
                            minutes += travelTimes.rideMinutes(
                                line = lines.getValue(segment.line),
                                path = pending.map(stations::getValue),
                                includeDepartureDwell = !leavingOrigin,
                            )
                            stops += AlertStop(id, stations.getValue(id).name, minutes, id in transferIds)
                            pending = mutableListOf(id)
                        }
                    }
                }
            }
        }
        val destination = stations.getValue(route.destinationId)
        return AlightingAlertPlan(
            destinationId = destination.id,
            destinationName = destination.name,
            stops = stops,
            alertStopsBefore = alertStopsBefore,
            vibrate = vibrate,
            detectStops = detectStops,
        )
    }
}
