package com.metrostgo.app.domain.model

/**
 * Estación cercana a la ubicación del usuario.
 *
 * @property distanceMeters Distancia en línea recta (Haversine).
 * @property walkingMinutes Estimación caminando, con un factor de desvío por calles.
 */
data class NearbyStation(
    val station: Station,
    val distanceMeters: Double,
    val walkingMinutes: Int,
)
