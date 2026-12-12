package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.RecentRoute
import kotlinx.coroutines.flow.Flow

/** Estaciones favoritas y búsquedas recientes (Room). */
interface FavoritesRepository {
    val favoriteStationIds: Flow<Set<String>>
    val recentRoutes: Flow<List<RecentRoute>>

    suspend fun setFavorite(stationId: String, favorite: Boolean)
    suspend fun addRecentRoute(originId: String, destinationId: String)
    suspend fun clearRecentRoutes()
}
