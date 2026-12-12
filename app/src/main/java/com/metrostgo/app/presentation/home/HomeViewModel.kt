package com.metrostgo.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.LineStatus
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LineSummary(
    val id: LineId,
    val name: String,
    val colorArgb: Long,
    val status: LineStatus,
    val stationCount: Int,
    val terminals: String,
    val hasExpressService: Boolean,
    val expectedOpening: String?,
)

data class HomeUiState(
    val isLoading: Boolean = true,
    val lines: List<LineSummary> = emptyList(),
    val operationalStationCount: Int = 0,
)

/** Pantalla provisoria que confirma que datos, dominio y Hilt están conectados. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: MetroNetworkRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val stationsById = repository.getStations().associateBy { it.id }
            val summaries = repository.getLines().map { line ->
                LineSummary(
                    id = line.id,
                    name = line.displayName,
                    colorArgb = line.colorArgb,
                    status = line.status,
                    stationCount = line.stationIds.size,
                    terminals = "${stationsById[line.terminalA]?.name} – ${stationsById[line.terminalB]?.name}",
                    hasExpressService = line.hasExpressService,
                    expectedOpening = line.expectedOpening,
                )
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    lines = summaries,
                    operationalStationCount = stationsById.values.count { s -> s.isOperational },
                )
            }
        }
    }
}
