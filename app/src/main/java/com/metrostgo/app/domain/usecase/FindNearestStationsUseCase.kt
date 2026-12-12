package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.GeoPoint
import com.metrostgo.app.domain.model.NearbyStation
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import javax.inject.Inject
import kotlin.math.ceil

/**
 * Estaciones en servicio más cercanas a [GeoPoint] usando Haversine.
 *
 * El tiempo a pie usa 80 m/min (4,8 km/h) y un factor 1,3 por el trazado de las calles.
 */
class FindNearestStationsUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
) {
    suspend operator fun invoke(location: GeoPoint, limit: Int = 3): List<NearbyStation> =
        networkRepository.getStations()
            .asSequence()
            .filter { it.isOperational }
            .map { station ->
                val meters = location.distanceMetersTo(station.geo)
                NearbyStation(station, meters, walkingMinutes(meters))
            }
            .sortedBy { it.distanceMeters }
            .take(limit)
            .toList()

    companion object {
        const val WALKING_METERS_PER_MINUTE = 80.0
        const val STREET_DETOUR_FACTOR = 1.3

        fun walkingMinutes(straightLineMeters: Double): Int =
            ceil(straightLineMeters * STREET_DETOUR_FACTOR / WALKING_METERS_PER_MINUTE).toInt().coerceAtLeast(1)
    }
}
