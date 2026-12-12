package com.metrostgo.app.presentation.map

import androidx.compose.runtime.Immutable
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RouteResult

/** Tramo resaltado en el mapa: estaciones recorridas y aquellas donde el tren se detiene. */
@Immutable
data class HighlightedRide(
    val line: LineId,
    val stationIds: List<String>,
    val stopIds: Set<String>,
)

/** Ruta a resaltar sobre el mapa esquemático. */
@Immutable
data class MapRouteHighlight(
    val originId: String,
    val destinationId: String,
    val rides: List<HighlightedRide>,
    val transferStationIds: Set<String>,
) {
    val allStationIds: Set<String> get() = rides.flatMap { it.stationIds }.toSet()

    companion object {
        fun from(route: RouteResult): MapRouteHighlight = MapRouteHighlight(
            originId = route.originId,
            destinationId = route.destinationId,
            rides = route.rides.map { ride ->
                // Con "cualquier tren" (COMÚN) las paradas informadas son las garantizadas; en el
                // mapa se marcan todas las estaciones del tramo para no confundir.
                HighlightedRide(ride.line, ride.stationIds, ride.stopIds.toSet())
            },
            transferStationIds = route.transfers.map { it.stationId }.toSet(),
        )
    }
}
