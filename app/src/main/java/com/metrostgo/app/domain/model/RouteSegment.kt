package com.metrostgo.app.domain.model

/** Tramo de una ruta: un viaje en tren o un cambio (de línea o de tren expreso). */
sealed interface RouteSegment {
    val durationMinutes: Double

    /**
     * Viaje en una línea sin bajarse del tren.
     *
     * @property stationIds Estaciones recorridas en orden, origen y destino incluidos.
     * @property stopIds Estaciones donde el tren se detiene (con expresa activa es un
     * subconjunto de [stationIds]; sin expresa son iguales).
     * @property directionTerminalId Terminal que indica el letrero del andén ("Dirección …").
     * @property trainRoute Ruta del tren con expresa activa ([ExpressType.ROJA], [ExpressType.VERDE]),
     * [ExpressType.COMUN] si cualquier tren sirve, o null sin expresa.
     * @property recommendedCar Mejor vagón para la siguiente combinación o salida, si se conoce.
     * @property recommendedCarSource De dónde viene [recommendedCar] (dato del usuario o estimación provisoria).
     */
    data class Ride(
        val line: LineId,
        val fromStationId: String,
        val toStationId: String,
        val stationIds: List<String>,
        val stopIds: List<String>,
        val directionTerminalId: String,
        override val durationMinutes: Double,
        val trainRoute: ExpressType? = null,
        val recommendedCar: CarPosition? = null,
        val recommendedCarSource: BestCarSource? = null,
    ) : RouteSegment {
        init {
            require(stationIds.size >= 2) { "Un viaje necesita al menos dos estaciones" }
            require(stationIds.first() == fromStationId && stationIds.last() == toStationId) {
                "stationIds debe empezar en el origen y terminar en el destino"
            }
            require(stopIds.first() == fromStationId && stopIds.last() == toStationId) {
                "stopIds debe empezar en el origen y terminar en el destino"
            }
        }

        /** Paradas intermedias en que se detiene el tren (sin contar origen ni destino). */
        val intermediateStops: Int get() = (stopIds.size - 2).coerceAtLeast(0)

        /** Estaciones que el tren pasa sin detenerse por la Ruta Expresa. */
        val skippedStationIds: List<String> get() = stationIds - stopIds.toSet()
    }

    /**
     * Cambio dentro de una estación.
     *
     * Con [TransferReason.LINE_CHANGE] se cambia de [fromLine] a [toLine]. Con
     * [TransferReason.EXPRESS_TRAIN_CHANGE] la línea es la misma y se baja en una estación
     * Común para tomar el tren de la otra ruta (Roja ↔ Verde).
     *
     * @property durationMinutes [walkMinutes] más [waitMinutes].
     * @property walkMinutes Caminata de un andén a otro (0 en un cambio de tren expreso).
     * @property waitMinutes Espera media del próximo tren que sirve, según la frecuencia a esa hora.
     */
    data class Transfer(
        val stationId: String,
        val fromLine: LineId,
        val toLine: LineId,
        val reason: TransferReason,
        override val durationMinutes: Double,
        val fromTrainRoute: ExpressType? = null,
        val toTrainRoute: ExpressType? = null,
        val walkMinutes: Double = 0.0,
        val waitMinutes: Double = durationMinutes - walkMinutes,
    ) : RouteSegment
}

enum class TransferReason {
    LINE_CHANGE,
    EXPRESS_TRAIN_CHANGE,
}
