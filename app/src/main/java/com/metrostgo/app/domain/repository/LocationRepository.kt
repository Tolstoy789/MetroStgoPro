package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.GeoPoint
import kotlinx.coroutines.flow.Flow

/** Ubicación del dispositivo. Quien llama debe haber obtenido el permiso antes. */
interface LocationRepository {
    /** Actualizaciones periódicas mientras haya suscriptores. */
    fun locationUpdates(intervalMillis: Long = 5_000L): Flow<GeoPoint>

    /** Última ubicación conocida o una lectura nueva; null si no hay. */
    suspend fun currentLocation(): GeoPoint?
}
