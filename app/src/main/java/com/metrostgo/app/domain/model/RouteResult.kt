package com.metrostgo.app.domain.model

import java.time.LocalDateTime

/**
 * Resultado de un cálculo de ruta.
 *
 * @property expressActive true si la ruta se calculó con Ruta Expresa (horario punta o activación manual).
 * @property notices Avisos operativos (cierre, feriado) para mostrar junto a la ruta.
 * @property initialWaitMinutes Espera media del primer tren en el andén de origen.
 * @property originHeadwayMinutes Cada cuántos minutos pasa un tren que sirve en el origen, si se conoce.
 */
data class RouteResult(
    val originId: String,
    val destinationId: String,
    val segments: List<RouteSegment>,
    val expressActive: Boolean,
    val calculatedAt: LocalDateTime,
    val notices: List<RouteNotice> = emptyList(),
    val initialWaitMinutes: Double = 0.0,
    val originHeadwayMinutes: Double? = null,
) {
    init {
        require(segments.isNotEmpty()) { "Una ruta necesita al menos un tramo" }
        require(rides.isNotEmpty()) { "Una ruta necesita al menos un viaje en tren" }
        require(rides.first().fromStationId == originId) { "El primer viaje debe salir del origen" }
        require(rides.last().toStationId == destinationId) { "El último viaje debe llegar al destino" }
    }

    val rides: List<RouteSegment.Ride> get() = segments.filterIsInstance<RouteSegment.Ride>()
    val transfers: List<RouteSegment.Transfer> get() = segments.filterIsInstance<RouteSegment.Transfer>()

    /** Desde que se llega al andén de origen hasta que el tren llega al destino. */
    val totalMinutes: Double get() = initialWaitMinutes + segments.sumOf { it.durationMinutes }

    /**
     * Para cada viaje, minutos desde la llegada al andén de origen hasta estar en el andén donde
     * empieza (antes de esperar su tren). El primero es 0.
     */
    fun platformOffsetsMinutes(): List<Double> = buildList {
        var clock = 0.0
        var pendingWait = initialWaitMinutes
        for (segment in segments) {
            when (segment) {
                is RouteSegment.Ride -> {
                    add(clock)
                    clock += pendingWait + segment.durationMinutes
                    pendingWait = 0.0
                }
                is RouteSegment.Transfer -> {
                    clock += pendingWait + segment.walkMinutes
                    pendingWait = segment.waitMinutes
                }
            }
        }
    }

    /** Combinaciones entre líneas (no cuenta cambios de tren expreso). */
    val lineChanges: Int get() = transfers.count { it.reason == TransferReason.LINE_CHANGE }

    /** Cambios de tren Roja ↔ Verde en una estación Común. */
    val expressTrainChanges: List<RouteSegment.Transfer>
        get() = transfers.filter { it.reason == TransferReason.EXPRESS_TRAIN_CHANGE }

    /** Paradas totales en que se detiene el tren, sin contar el origen. */
    val totalStops: Int get() = rides.sumOf { it.stopIds.size - 1 }

    val linesUsed: List<LineId> get() = rides.map { it.line }.distinct()

    /** Minutos caminando de un andén a otro en las combinaciones. */
    val walkMinutes: Double get() = transfers.sumOf { it.walkMinutes }
}
