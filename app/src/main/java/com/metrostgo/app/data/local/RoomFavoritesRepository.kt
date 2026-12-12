package com.metrostgo.app.data.local

import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RecentRoute
import com.metrostgo.app.domain.repository.BestCarRepository
import com.metrostgo.app.domain.repository.FavoritesRepository
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomFavoritesRepository @Inject constructor(
    private val favoritesDao: FavoritesDao,
    private val recentRoutesDao: RecentRoutesDao,
) : FavoritesRepository {

    override val favoriteStationIds: Flow<Set<String>> =
        favoritesDao.observeFavoriteIds().map { it.toSet() }

    override val recentRoutes: Flow<List<RecentRoute>> =
        recentRoutesDao.observeRecent(MAX_RECENT).map { list ->
            list.map { RecentRoute(it.originId, it.destinationId, Instant.ofEpochMilli(it.searchedAtMillis)) }
        }

    override suspend fun setFavorite(stationId: String, favorite: Boolean) {
        if (favorite) {
            favoritesDao.insert(FavoriteStationEntity(stationId, System.currentTimeMillis()))
        } else {
            favoritesDao.delete(stationId)
        }
    }

    override suspend fun addRecentRoute(originId: String, destinationId: String) {
        recentRoutesDao.upsert(RecentRouteEntity(originId, destinationId, System.currentTimeMillis()))
        recentRoutesDao.trim(MAX_RECENT)
    }

    override suspend fun clearRecentRoutes() = recentRoutesDao.clear()

    private companion object {
        const val MAX_RECENT = 8
    }
}

@Singleton
class RoomBestCarRepository @Inject constructor(
    private val dao: BestCarTipsDao,
) : BestCarRepository {

    override suspend fun getUserTip(stationId: String, line: LineId, directionTerminalId: String): CarPosition? =
        dao.find(stationId, line.code, directionTerminalId)?.let { entity ->
            CarPosition.entries.firstOrNull { it.name == entity.position }
        }

    override suspend fun saveUserTip(stationId: String, line: LineId, directionTerminalId: String, position: CarPosition) =
        dao.upsert(BestCarTipEntity(stationId, line.code, directionTerminalId, position.name))

    override suspend fun deleteUserTip(stationId: String, line: LineId, directionTerminalId: String) =
        dao.delete(stationId, line.code, directionTerminalId)
}
