package com.metrostgo.app.presentation.route

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.metrostgo.app.domain.model.AlertReadiness
import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.FareQuote
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.RecentRoute
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.UserPreferences
import com.metrostgo.app.domain.repository.AlightingAlertScheduler
import com.metrostgo.app.domain.repository.BestCarRepository
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import com.metrostgo.app.domain.usecase.BuildAlightingAlertPlanUseCase
import com.metrostgo.app.domain.usecase.CalculateFareUseCase
import com.metrostgo.app.domain.usecase.FindRouteUseCase
import com.metrostgo.app.presentation.navigation.RouteDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RouteUiState(
    val stations: List<Station> = emptyList(),
    val lines: List<MetroLine> = emptyList(),
    val origin: Station? = null,
    val destination: Station? = null,
    /** Modo de expresa para esta consulta; arranca con el de Ajustes. */
    val expressMode: ExpressMode = ExpressMode.AUTO,
    val isCalculating: Boolean = false,
    val route: RouteResult? = null,
    val message: String? = null,
    val fare: FareQuote? = null,
    val favoriteIds: Set<String> = emptySet(),
    val recentRoutes: List<RecentRoute> = emptyList(),
    val alertActive: Boolean = false,
    /** Motivo por el que la alerta no puede sonar; la pantalla ofrece abrir los ajustes. */
    val alertBlocked: AlertReadiness? = null,
    /** Hora de salida elegida; null significa "ahora". */
    val departure: LocalDateTime? = null,
    val preferences: UserPreferences = UserPreferences(),
    /** Versión del horario oficial con que se calculan los tiempos; null si se usa el modelo por distancia. */
    val timetableFeed: String? = null,
) {
    // Perezosos: el estado se copia en cada cambio (favoritas, alerta, preferencias…) y no hace
    // falta reconstruir estos índices en una copia que nadie lee.
    val linesById: Map<LineId, MetroLine> by lazy { lines.associateBy { it.id } }
    val stationsById: Map<String, Station> by lazy { stations.associateBy { it.id } }
    fun name(id: String): String = stationsById[id]?.name ?: id
}

@HiltViewModel
class RouteViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val networkRepository: MetroNetworkRepository,
    private val findRoute: FindRouteUseCase,
    private val calculateFare: CalculateFareUseCase,
    private val favoritesRepository: FavoritesRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val bestCarRepository: BestCarRepository,
    private val buildAlertPlan: BuildAlightingAlertPlanUseCase,
    private val alertScheduler: AlightingAlertScheduler,
    private val routeShortcuts: RouteShortcuts,
) : ViewModel() {

    private val args = savedStateHandle.toRoute<RouteDestination>()
    private val _uiState = MutableStateFlow(RouteUiState())

    /** Cálculo en curso: uno nuevo lo cancela, así un resultado viejo no pisa al último. */
    private var calculation: Job? = null
    val uiState: StateFlow<RouteUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val stations = networkRepository.getStations()
            val prefs = preferencesRepository.preferences.first()
            _uiState.update {
                it.copy(
                    stations = stations,
                    lines = networkRepository.getLines(),
                    origin = args.originId?.let { id -> stations.firstOrNull { s -> s.id == id } },
                    destination = args.destinationId?.let { id -> stations.firstOrNull { s -> s.id == id } },
                    expressMode = prefs.expressMode,
                    preferences = prefs,
                )
            }
            recalculate()
        }
        viewModelScope.launch {
            favoritesRepository.favoriteStationIds.collect { ids -> _uiState.update { it.copy(favoriteIds = ids) } }
        }
        viewModelScope.launch {
            favoritesRepository.recentRoutes.collect { recent -> _uiState.update { it.copy(recentRoutes = recent) } }
        }
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs -> _uiState.update { it.copy(preferences = prefs) } }
        }
        viewModelScope.launch {
            alertScheduler.isActive.collect { active -> _uiState.update { it.copy(alertActive = active) } }
        }
    }

    fun setOrigin(id: String) {
        _uiState.update { it.copy(origin = it.stationsById[id]) }
        recalculate()
    }

    fun setDestination(id: String) {
        _uiState.update { it.copy(destination = it.stationsById[id]) }
        recalculate()
    }

    fun swap() {
        _uiState.update { it.copy(origin = it.destination, destination = it.origin) }
        recalculate()
    }

    fun useRecent(recent: RecentRoute) {
        _uiState.update {
            it.copy(origin = it.stationsById[recent.originId], destination = it.stationsById[recent.destinationId])
        }
        recalculate()
    }

    /** Planifica para otra hora (null vuelve a "salir ahora"); cambia expresa, tarifa y avisos. */
    fun setDeparture(departure: LocalDateTime?) {
        _uiState.update { it.copy(departure = departure) }
        recalculate()
    }

    fun setExpressMode(mode: ExpressMode) {
        _uiState.update { it.copy(expressMode = mode) }
        recalculate()
    }

    fun saveBestCar(ride: RouteSegment.Ride, position: CarPosition) {
        viewModelScope.launch {
            bestCarRepository.saveUserTip(ride.toStationId, ride.line, ride.directionTerminalId, position)
            recalculate()
        }
    }

    fun startAlert() {
        val route = _uiState.value.route ?: return
        val readiness = alertScheduler.readiness()
        if (readiness != AlertReadiness.READY) {
            _uiState.update { it.copy(alertBlocked = readiness) }
            return
        }
        viewModelScope.launch {
            val prefs = _uiState.value.preferences
            val plan = buildAlertPlan(route, prefs.alertStopsBefore, prefs.alertVibrate, prefs.detectStops)
            alertScheduler.start(plan)
        }
    }

    /** El usuario negó el permiso de notificaciones (Android 13+). */
    fun onNotificationPermissionDenied() {
        _uiState.update { it.copy(alertBlocked = AlertReadiness.NOTIFICATIONS_DISABLED) }
    }

    fun dismissAlertBlocked() {
        _uiState.update { it.copy(alertBlocked = null) }
    }

    fun stopAlert() {
        alertScheduler.stop()
    }

    private fun recalculate() {
        val state = _uiState.value
        val origin = state.origin ?: return
        val destination = state.destination ?: return
        calculation?.cancel()
        calculation = viewModelScope.launch {
            _uiState.update { it.copy(isCalculating = true, message = null) }
            val at = state.departure ?: LocalDateTime.now()
            val options = state.preferences.routeOptions.copy(expressMode = state.expressMode)
            // Grafo + A* fuera del hilo principal, para no trabar la UI al cambiar origen o destino.
            val result = withContext(Dispatchers.Default) { findRoute(origin.id, destination.id, options, at) }
            val fare = calculateFare(state.preferences.fareProfile, at)
            val feed = networkRepository.getTimetable()?.feed
            _uiState.update {
                when (result) {
                    is RouteSearchResult.Found -> it.copy(isCalculating = false, route = result.route, fare = fare, timetableFeed = feed)
                    RouteSearchResult.SameStation -> it.copy(isCalculating = false, route = null, message = "Origen y destino son la misma estación.")
                    RouteSearchResult.NoPath -> it.copy(isCalculating = false, route = null, message = "No encontramos una ruta.")
                    is RouteSearchResult.StationNotOperational ->
                        it.copy(isCalculating = false, route = null, message = "${it.name(result.stationId)} aún no está en servicio.")
                }
            }
            if (result is RouteSearchResult.Found) {
                favoritesRepository.addRecentRoute(origin.id, destination.id)
                routeShortcuts.publish(origin, destination)
            }
        }
    }
}
