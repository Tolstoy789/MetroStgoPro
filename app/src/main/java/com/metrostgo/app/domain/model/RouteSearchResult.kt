package com.metrostgo.app.domain.model

/** Resultado de pedir una ruta: la ruta encontrada o el motivo por el que no hay ruta. */
sealed interface RouteSearchResult {
    data class Found(val route: RouteResult) : RouteSearchResult

    /** Origen y destino son la misma estación. */
    data object SameStation : RouteSearchResult

    /** Alguna estación no existe o no está en servicio (por ejemplo, una estación futura). */
    data class StationNotOperational(val stationId: String) : RouteSearchResult

    /** No hay camino en la red en servicio (no debería ocurrir con la red actual). */
    data object NoPath : RouteSearchResult
}
