package com.metrostgo.app.domain.model

/**
 * Parámetros del cálculo de rutas.
 *
 * @property transferPenaltyMinutes Costo de una combinación entre líneas (caminata + espera).
 * @property expressTrainChangePenaltyMinutes Costo de bajarse en una estación Común para
 * tomar el tren de la otra ruta (Roja ↔ Verde) en la misma línea.
 */
data class RouteOptions(
    val expressMode: ExpressMode = ExpressMode.AUTO,
    val transferPenaltyMinutes: Double = DEFAULT_TRANSFER_PENALTY,
    val expressTrainChangePenaltyMinutes: Double = DEFAULT_EXPRESS_CHANGE_PENALTY,
) {
    init {
        require(transferPenaltyMinutes >= 0) { "La penalización por transbordo no puede ser negativa" }
        require(expressTrainChangePenaltyMinutes >= 0) { "La penalización por cambio de tren no puede ser negativa" }
    }

    companion object {
        const val DEFAULT_TRANSFER_PENALTY = 5.0
        const val DEFAULT_EXPRESS_CHANGE_PENALTY = 3.0
    }
}
