package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.AlertStop
import com.metrostgo.app.domain.model.AlightingAlertPlan
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.routing.TravelTimeModel
import javax.inject.Inject

/**
 * Convierte una ruta en el plan de la alerta de bajada: cada parada del tren con el minuto
 * estimado en que se llega, sumando también el tiempo de las combinaciones. Usa
 * [TravelTimeModel.ALERT], algo más rápido que el de la ruta, para que el aviso se adelante.
 */
class BuildAlightingAlertPlanUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
) {
    private val timeModel = TravelTimeModel.ALERT

    suspend operator fun invoke(
        route: RouteResult,
        alertStopsBefore: Int,
        vibrate: Boolean,
        detectStops: Boolean = false,
    ): AlightingAlertPlan {
        val stations = networkRepository.getStations().associateBy { it.id }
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
                            minutes += timeModel.minutesBetweenStops(pending.map { stations.getValue(it).geo })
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
