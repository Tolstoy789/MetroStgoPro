package com.metrostgo.app.presentation.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.model.GeoPoint
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.NearbyStation
import com.metrostgo.app.domain.repository.LocationRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.NearestStationPublisher
import com.metrostgo.app.domain.usecase.FindNearestStationsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NearbyUiState(
    val isLocating: Boolean = false,
    val location: GeoPoint? = null,
    val nearby: List<NearbyStation> = emptyList(),
    val error: String? = null,
    val lines: List<MetroLine> = emptyList(),
) {
    val linesById: Map<LineId, MetroLine> by lazy { lines.associateBy { it.id } }
}

@HiltViewModel
class NearbyViewModel @Inject constructor(
    private val locationRepository: LocationRepository,
    private val findNearest: FindNearestStationsUseCase,
    private val networkRepository: MetroNetworkRepository,
    private val nearestPublisher: NearestStationPublisher,
) : ViewModel() {

    private val _uiState = MutableStateFlow(NearbyUiState())
    val uiState: StateFlow<NearbyUiState> = _uiState.asStateFlow()
    private var updatesJob: Job? = null

    init {
        viewModelScope.launch { _uiState.update { it.copy(lines = networkRepository.getLines()) } }
    }

    /** Llamar cuando hay permiso de ubicación (preciso o aproximado). */
    fun startUpdates() {
        if (updatesJob?.isActive == true) return
        _uiState.update { it.copy(isLocating = true, error = null) }
        updatesJob = viewModelScope.launch {
            locationRepository.currentLocation()?.let { onLocation(it) }
            locationRepository.locationUpdates()
                .catch { e -> _uiState.update { it.copy(isLocating = false, error = e.message ?: "No se pudo obtener la ubicación") } }
                .collect { onLocation(it) }
        }
    }

    fun stopUpdates() {
        updatesJob?.cancel()
        updatesJob = null
    }

    private suspend fun onLocation(point: GeoPoint) {
        val nearby = findNearest(point, limit = 3)
        _uiState.update { it.copy(isLocating = false, location = point, nearby = nearby, error = null) }
        nearby.firstOrNull()?.let { nearest ->
            val line = nearest.station.lines.minByOrNull { it.ordinal }
            nearestPublisher.publish(nearest, line?.let { _uiState.value.linesById[it]?.colorArgb })
        }
    }

    override fun onCleared() {
        stopUpdates()
        super.onCleared()
    }
}
