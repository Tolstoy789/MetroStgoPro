package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.GeoPoint

/**
 * Estimación de tiempos de viaje a partir de la distancia entre estaciones.
 *
 * Metro no publica tiempos por tramo, así que se usa un modelo simple:
 * - [cruiseSpeedKmh]: velocidad media en movimiento entre estaciones.
 * - [stopPenaltyMinutes]: frenado, detención con puertas abiertas y aceleración en cada parada.
 * - [passThroughPenaltyMinutes]: pequeño costo al pasar sin detenerse por una estación (Ruta Expresa).
 *
 * Calibración (12-dic-2026) con tiempos publicados de extremo a extremo: L6 Cerrillos–Los Leones
 * "poco más de 20 minutos" (La Tercera) y L3 Los Libertadores–Fernando Castillo Velasco "30
 * minutos" (anuncio de Metro, 2019). Con 50 km/h y 0,6 min por parada el modelo da 21,4 y 33,8
 * minutos; el anterior (42 km/h y 0,8 min) daba 26,3 y 41,7. Un tramo típico de 1 km toma 1,8 min.
 */
data class TravelTimeModel(
    val cruiseSpeedKmh: Double = 50.0,
    val stopPenaltyMinutes: Double = 0.6,
    val passThroughPenaltyMinutes: Double = 0.1,
) {
    val metersPerMinute: Double get() = cruiseSpeedKmh * 1000.0 / 60.0

    /**
     * Minutos entre dos paradas consecutivas de un tren pasando por [path] (incluye ambas
     * paradas; las intermedias son estaciones que el tren pasa sin detenerse).
     */
    fun minutesBetweenStops(path: List<GeoPoint>): Double {
        require(path.size >= 2) { "Un tramo necesita al menos dos puntos" }
        val meters = path.zipWithNext().sumOf { (a, b) -> a.distanceMetersTo(b) }
        val skipped = path.size - 2
        return meters / metersPerMinute + stopPenaltyMinutes + skipped * passThroughPenaltyMinutes
    }

    /** Cota inferior del tiempo entre dos puntos; sirve como heurística admisible para A*. */
    fun lowerBoundMinutes(from: GeoPoint, to: GeoPoint): Double = from.distanceMetersTo(to) / metersPerMinute

    companion object {
        val DEFAULT = TravelTimeModel()

        /**
         * Para la alerta de bajada: un 10 % más rápido que [DEFAULT] a propósito. Si el modelo se
         * equivoca, el aviso llega antes y no después de pasar la estación.
         */
        val ALERT = TravelTimeModel(cruiseSpeedKmh = 55.0, stopPenaltyMinutes = 0.54, passThroughPenaltyMinutes = 0.09)

        /** Combinaciones en la alerta: el mismo margen del 10 %. */
        const val ALERT_TRANSFER_FACTOR = 0.9
    }
}
