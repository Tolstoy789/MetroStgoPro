package com.metrostgo.app.presentation.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.StationService
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.StationInfoRepository
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MapUiState(
    val isLoading: Boolean = true,
    val lines: List<MetroLine> = emptyList(),
    val stations: List<Station> = emptyList(),
    val selectedStation: Station? = null,
    val showFutureLines: Boolean = true,
    val schematicMap: Boolean = true,
    val favoriteIds: Set<String> = emptySet(),
    /** Estaciones con conexión intermodal (buses o trenes), para la vista lineal. */
    val intermodalIds: Set<String> = emptySet(),
) {
    val linesById: Map<LineId, MetroLine> by lazy { lines.associateBy { it.id } }
}

@HiltViewModel
class MapViewModel @Inject constructor(
    networkRepository: MetroNetworkRepository,
    dataProvider: MetroDataProvider,
    favoritesRepository: FavoritesRepository,
    stationInfoRepository: StationInfoRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    // Se recarga si llega un paquete de datos nuevo mientras el mapa está abierto.
    private val network = dataProvider.dataSet.map { networkRepository.getLines() to networkRepository.getStations() }
    private val selectedId = MutableStateFlow<String?>(null)

    private val networkWithServices = network.map { (lines, stations) ->
        val intermodal = stations.filter { StationService.INTERMODAL in stationInfoRepository.getStationInfo(it.id).services }
        Triple(lines, stations, intermodal.map { it.id }.toSet())
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<MapUiState> = combine(
        networkWithServices,
        selectedId,
        preferencesRepository.preferences,
        favoritesRepository.favoriteStationIds,
    ) { (lines, stations, intermodal), selected, prefs, favorites ->
        MapUiState(
            isLoading = false,
            lines = lines,
            stations = stations,
            selectedStation = stations.firstOrNull { it.id == selected },
            showFutureLines = prefs.showFutureLines,
            schematicMap = prefs.schematicMap,
            favoriteIds = favorites,
            intermodalIds = intermodal,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapUiState())

    fun selectStation(id: String?) {
        selectedId.value = id
    }

    fun toggleFutureLines() {
        viewModelScope.launch {
            preferencesRepository.setShowFutureLines(!uiState.value.showFutureLines)
        }
    }
}
