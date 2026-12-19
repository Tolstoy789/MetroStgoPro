package com.metrostgo.app.presentation.route

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.metrostgo.app.domain.assistant.InterpretationSource
import com.metrostgo.app.domain.assistant.TripInterpretation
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
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.LocationRepository
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import com.metrostgo.app.domain.repository.BestCarRepository
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import com.metrostgo.app.domain.routing.RouteSort
import com.metrostgo.app.domain.usecase.BuildAlightingAlertPlanUseCase
import com.metrostgo.app.domain.usecase.CalculateFareUseCase
import com.metrostgo.app.domain.usecase.FindNearestStationsUseCase
import com.metrostgo.app.domain.usecase.FindRouteUseCase
import com.metrostgo.app.domain.usecase.InterpretTripQuestionUseCase
import com.metrostgo.app.presentation.navigation.RouteDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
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
    /** Ruta recomendada por el motor y sus alternativas, en el orden en que se encontraron. */
    val routes: List<RouteResult> = emptyList(),
    /** Orden de las rutas: decide cuál se recomienda. */
    val sort: RouteSort = RouteSort.FASTEST,
    /** Índice en [routes] de la ruta que el usuario tocó; null sigue el orden. */
    val chosenIndex: Int? = null,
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
    /** La última pregunta pidió menos combinaciones: sube la penalización solo para esta consulta. */
    val fewerTransfers: Boolean = false,
    val isInterpreting: Boolean = false,
    /** Qué entendió la app de la última pregunta. */
    val assistantAnswer: String? = null,
    val assistantStatus: AssistantStatus = AssistantStatus.CHECKING,
) {
    // Perezosos: el estado se copia en cada cambio (favoritas, alerta, preferencias…) y no hace
    // falta reconstruir estos índices en una copia que nadie lee.
    val linesById: Map<LineId, MetroLine> by lazy { lines.associateBy { it.id } }
    val stationsById: Map<String, Station> by lazy { stations.associateBy { it.id } }
    fun name(id: String): String = stationsById[id]?.name ?: id

    val sortedRoutes: List<RouteResult> by lazy { sort.sort(routes) }

    /** La ruta que se muestra arriba (y con la que se activa la alerta). */
    val route: RouteResult? by lazy { chosenIndex?.let(routes::getOrNull) ?: sortedRoutes.firstOrNull() }

    /** Las demás rutas, en el orden elegido. */
    val alternatives: List<RouteResult> by lazy { sortedRoutes.filter { it !== route } }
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
    private val interpretQuestion: InterpretTripQuestionUseCase,
    private val assistant: OnDeviceAssistant,
    private val locationRepository: LocationRepository,
    private val findNearest: FindNearestStationsUseCase,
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
            assistant.status.collect { status -> _uiState.update { it.copy(assistantStatus = status) } }
        }
        viewModelScope.launch { assistant.refreshStatus() }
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

    /** Cambia el orden: la primera pasa a ser la recomendada. */
    fun setSort(sort: RouteSort) {
        _uiState.update { it.copy(sort = sort, chosenIndex = null) }
    }

    /** El usuario tocó una alternativa: pasa a la tarjeta principal. */
    fun choose(route: RouteResult) {
        _uiState.update { state ->
            val index = state.routes.indexOfFirst { it === route }
            if (index < 0) state else state.copy(chosenIndex = index)
        }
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

    /**
     * Pregunta libre ("¿cómo llego a La Moneda desde Pajaritos sin tanto transbordo?"): la IA local
     * (o las reglas de la app) la traduce a estaciones y preferencias, y el motor de rutas calcula.
     */
    fun ask(question: String) {
        if (question.isBlank() || _uiState.value.isInterpreting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isInterpreting = true, assistantAnswer = null) }
            val result = interpretQuestion(question)
            val nearest = if (result.origin == null && result.fromCurrentLocation) nearestStation() else null
            val departure = result.departureTime?.let { time ->
                val now = LocalDateTime.now()
                val today = now.toLocalDate().atTime(time)
                if (today.isBefore(now.minusMinutes(PAST_TIME_GRACE_MINUTES))) today.plusDays(1) else today
            }
            _uiState.update { state ->
                state.copy(
                    isInterpreting = false,
                    origin = result.origin ?: nearest ?: state.origin,
                    destination = result.destination ?: state.destination,
                    expressMode = result.expressMode ?: state.expressMode,
                    departure = departure ?: state.departure,
                    fewerTransfers = result.fewerTransfers,
                    sort = if (result.fewerTransfers) RouteSort.FEWER_TRANSFERS else state.sort,
                    assistantAnswer = describe(result, nearest),
                )
            }
            recalculate()
        }
    }

    /** Vuelve a la preferencia de combinaciones de Ajustes. */
    fun clearFewerTransfers() {
        _uiState.update { it.copy(fewerTransfers = false, sort = RouteSort.FASTEST) }
        recalculate()
    }

    private suspend fun nearestStation(): Station? =
        runCatching { locationRepository.currentLocation() }.getOrNull()
            ?.let { findNearest(it, limit = 1).firstOrNull()?.station }

    private fun describe(result: TripInterpretation, nearest: Station?): String {
        if (!result.understoodSomething) {
            return "No reconocí estaciones en la pregunta. Prueba con algo como \"de Pajaritos a La Moneda\"."
        }
        val parts = buildList {
            val from = result.origin?.name ?: nearest?.let { "${it.name} (la más cercana)" }
            val to = result.destination?.name
            when {
                from != null && to != null -> add("$from → $to")
                to != null -> add("hacia $to")
                from != null -> add("desde $from")
            }
            if (result.fromCurrentLocation && nearest == null) add("no pude ver tu ubicación: elige el origen")
            if (result.fewerTransfers) add("con menos combinaciones")
            when (result.expressMode) {
                ExpressMode.ALWAYS -> add("con Ruta Expresa")
                ExpressMode.NEVER -> add("sin Ruta Expresa")
                else -> Unit
            }
            result.departureTime?.let { add("salida ${it.format(TIME_FORMAT)}") }
        }
        val by = if (result.source == InterpretationSource.ON_DEVICE_AI) " (${result.engineName ?: "IA"})" else ""
        return "Entendí: ${parts.joinToString(" · ")}$by"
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
            val base = state.preferences.routeOptions
            val options = base.copy(
                expressMode = state.expressMode,
                transferPenaltyMinutes = if (state.fewerTransfers) maxOf(base.transferPenaltyMinutes, FEWER_TRANSFERS_PENALTY) else base.transferPenaltyMinutes,
            )
            // Grafo + A* fuera del hilo principal, para no trabar la UI al cambiar origen o destino.
            val result = withContext(Dispatchers.Default) { findRoute(origin.id, destination.id, options, at, withAlternatives = true) }
            val fare = calculateFare(state.preferences.fareProfile, at)
            val feed = networkRepository.getTimetable()?.feed
            _uiState.update {
                when (result) {
                    is RouteSearchResult.Found -> it.copy(
                        isCalculating = false,
                        routes = listOf(result.route) + result.alternatives,
                        chosenIndex = null,
                        fare = fare,
                        timetableFeed = feed,
                    )
                    RouteSearchResult.SameStation -> it.noRoute("Origen y destino son la misma estación.")
                    RouteSearchResult.NoPath -> it.noRoute("No encontramos una ruta.")
                    is RouteSearchResult.StationNotOperational -> it.noRoute("${it.name(result.stationId)} aún no está en servicio.")
                }
            }
            if (result is RouteSearchResult.Found) {
                favoritesRepository.addRecentRoute(origin.id, destination.id)
                routeShortcuts.publish(origin, destination)
            }
        }
    }

    private fun RouteUiState.noRoute(message: String) =
        copy(isCalculating = false, routes = emptyList(), chosenIndex = null, message = message)

    private companion object {
        /** Minutos por combinación cuando la pregunta pide combinar menos (el máximo de Ajustes es 15). */
        const val FEWER_TRANSFERS_PENALTY = 10.0

        /** Una hora pedida que ya pasó hace más de esto se entiende como mañana. */
        const val PAST_TIME_GRACE_MINUTES = 5L

        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
