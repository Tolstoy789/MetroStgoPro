package com.metrostgo.app.domain.model

import java.time.LocalDateTime

/**
 * Resultado de un cálculo de ruta.
 *
 * @property expressActive true si la ruta se calculó con Ruta Expresa (horario punta o activación manual).
 * @property notices Avisos operativos (cierre, feriado) para mostrar junto a la ruta.
 */
data class RouteResult(
    val originId: String,
    val destinationId: String,
    val segments: List<RouteSegment>,
    val expressActive: Boolean,
    val calculatedAt: LocalDateTime,
    val notices: List<RouteNotice> = emptyList(),
) {
    init {
        require(segments.isNotEmpty()) { "Una ruta necesita al menos un tramo" }
        require(rides.isNotEmpty()) { "Una ruta necesita al menos un viaje en tren" }
        require(rides.first().fromStationId == originId) { "El primer viaje debe salir del origen" }
        require(rides.last().toStationId == destinationId) { "El último viaje debe llegar al destino" }
    }

    val rides: List<RouteSegment.Ride> get() = segments.filterIsInstance<RouteSegment.Ride>()
    val transfers: List<RouteSegment.Transfer> get() = segments.filterIsInstance<RouteSegment.Transfer>()

    val totalMinutes: Double get() = segments.sumOf { it.durationMinutes }

    /** Combinaciones entre líneas (no cuenta cambios de tren expreso). */
    val lineChanges: Int get() = transfers.count { it.reason == TransferReason.LINE_CHANGE }

    /** Cambios de tren Roja ↔ Verde en una estación Común. */
    val expressTrainChanges: List<RouteSegment.Transfer>
        get() = transfers.filter { it.reason == TransferReason.EXPRESS_TRAIN_CHANGE }

    /** Paradas totales en que se detiene el tren, sin contar el origen. */
    val totalStops: Int get() = rides.sumOf { it.stopIds.size - 1 }

    val linesUsed: List<LineId> get() = rides.map { it.line }.distinct()
}
