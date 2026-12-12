package com.metrostgo.app.domain.model

/**
 * Parámetros del cálculo de rutas.
 *
 * El tiempo de cada combinación (caminata de andén a andén y espera del próximo tren) sale del
 * horario oficial; estas penalizaciones son minutos extra que solo pesan al elegir la ruta, para
 * preferir menos cambios aunque la ruta tarde un poco más. No se suman al tiempo estimado.
 *
 * @property transferPenaltyMinutes Minutos extra por cada combinación entre líneas.
 * @property expressTrainChangePenaltyMinutes Minutos extra por bajarse en una estación Común
 * para tomar el tren de la otra ruta (Roja ↔ Verde) en la misma línea.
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
        const val DEFAULT_TRANSFER_PENALTY = 2.0
        const val DEFAULT_EXPRESS_CHANGE_PENALTY = 1.0
    }
}
