package com.metrostgo.app.presentation.station

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.metrostgo.app.domain.model.StationDetail
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.usecase.GetStationDetailUseCase
import com.metrostgo.app.presentation.navigation.StationDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface StationDetailUiState {
    data object Loading : StationDetailUiState
    data object NotFound : StationDetailUiState
    data class Ready(val detail: StationDetail) : StationDetailUiState
}

@HiltViewModel
class StationDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getStationDetail: GetStationDetailUseCase,
    private val favoritesRepository: FavoritesRepository,
) : ViewModel() {

    val stationId: String = savedStateHandle.toRoute<StationDestination>().stationId

    val uiState: StateFlow<StationDetailUiState> = getStationDetail(stationId)
        .map { detail -> if (detail == null) StationDetailUiState.NotFound else StationDetailUiState.Ready(detail) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StationDetailUiState.Loading)

    fun toggleFavorite() {
        val current = (uiState.value as? StationDetailUiState.Ready)?.detail ?: return
        viewModelScope.launch { favoritesRepository.setFavorite(stationId, !current.isFavorite) }
    }
}
