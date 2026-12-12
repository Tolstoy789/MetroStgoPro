package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.StationDetail
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.StationInfoRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class GetStationDetailUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
    private val stationInfoRepository: StationInfoRepository,
    private val favoritesRepository: FavoritesRepository,
) {
    /** Emite la ficha y la vuelve a emitir cuando cambia el estado de favorito. */
    operator fun invoke(stationId: String): Flow<StationDetail?> = flow {
        val station = networkRepository.getStation(stationId)
        if (station == null) {
            emit(null)
            return@flow
        }
        val lines = networkRepository.getLines().filter { it.contains(stationId) }
        val info = stationInfoRepository.getStationInfo(stationId)
        val terminalIds = lines.flatMap { listOf(it.terminalA, it.terminalB) }.toSet()
        val terminalNames = networkRepository.getStations()
            .filter { it.id in terminalIds }
            .associate { it.id to it.name }
        favoritesRepository.favoriteStationIds
            .map { favorites -> StationDetail(station, lines, info, stationId in favorites, terminalNames) }
            .collect { emit(it) }
    }
}
