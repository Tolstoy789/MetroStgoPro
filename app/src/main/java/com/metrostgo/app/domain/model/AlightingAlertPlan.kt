package com.metrostgo.app.domain.model

/**
 * Plan de alerta de bajada. Bajo tierra no hay GPS, así que el avance se estima con los
 * tiempos del modelo de viaje y, si [detectStops], se corrige con las paradas que detecta el
 * acelerómetro.
 *
 * @property stops Paradas del tren en orden, con minutos estimados desde la salida.
 * @property alertStopsBefore Cuántas paradas antes del destino avisar (0 = al llegar).
 */
data class AlightingAlertPlan(
    val destinationId: String,
    val destinationName: String,
    val stops: List<AlertStop>,
    val alertStopsBefore: Int,
    val vibrate: Boolean,
    val detectStops: Boolean = false,
) {
    init {
        require(stops.size >= 2) { "La alerta necesita al menos origen y destino" }
        require(alertStopsBefore >= 0) { "alertStopsBefore no puede ser negativo" }
    }

    /** Parada en la que se dispara el aviso. */
    val alertStop: AlertStop get() = stops[(stops.lastIndex - alertStopsBefore).coerceAtLeast(1)]

    val totalMinutes: Double get() = stops.last().minutesFromStart
}

data class AlertStop(val stationId: String, val name: String, val minutesFromStart: Double, val isTransfer: Boolean = false)

/** Si la alerta puede avisar: notificaciones activas y canal de alerta no silenciado. */
enum class AlertReadiness {
    READY,
    NOTIFICATIONS_DISABLED,
    ALERT_CHANNEL_DISABLED,
}
