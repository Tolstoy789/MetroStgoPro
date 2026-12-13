package com.metrostgo.app.presentation.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.alert.MotionTestInfo
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.domain.model.UserPreferences
import com.metrostgo.app.domain.repository.DataUpdateStatus
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.MetroDataUpdates
import com.metrostgo.app.di.AssistantModule
import com.metrostgo.app.domain.repository.LocalModelStore
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import javax.inject.Named
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Versión y estado de los datos de la red, para la sección "Datos de la red". */
data class NetworkDataInfo(
    val version: Long,
    val source: MetroDataSet.Source,
    val holidaysCoveredUntil: LocalDate,
    val status: DataUpdateStatus,
    /** Versión del GTFS de los horarios oficiales y desde cuándo rige; null si el paquete no trae horario. */
    val timetableFeed: String? = null,
    val timetableValidFrom: LocalDate? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    private val favoritesRepository: FavoritesRepository,
    private val routeShortcuts: RouteShortcuts,
    dataProvider: MetroDataProvider,
    private val dataUpdates: MetroDataUpdates,
    private val motionInfo: MotionTestInfo,
    @Named(AssistantModule.GEMINI_NANO) private val assistant: OnDeviceAssistant,
    private val localModel: LocalModelStore,
) : ViewModel() {

    /** Estado de Gemini Nano en el teléfono (sección "Asistente con IA"). */
    val assistantStatus = assistant.status
    val assistantDownloadedBytes = assistant.downloadedBytes

    /** Modelo Gemma (.litertlm) cargado por el usuario. */
    val localModelState = localModel.state
    val localModelSupported: Boolean = localModel.isSupported

    init {
        launch { assistant.refreshStatus() }
    }

    fun downloadAssistantModel() = launch { assistant.download() }
    fun importLocalModel(uri: String) = localModel.import(uri)
    fun deleteLocalModel() = launch { localModel.delete() }

    /** false si el teléfono no tiene acelerómetro lineal: la alerta usa solo el reloj. */
    val motionSensorAvailable: Boolean = motionInfo.isSensorAvailable

    /** Resumen del último viaje con detección de paradas (se lee al abrir Ajustes). */
    val motionSummary: String? = motionInfo.lastSummary()

    val preferences: StateFlow<UserPreferences> =
        repository.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val dataInfo: StateFlow<NetworkDataInfo> = combine(dataProvider.dataSet, dataUpdates.status) { data, status ->
        NetworkDataInfo(data.version, data.source, data.holidaysCoveredUntil, status, data.timetable?.feed, data.timetable?.validFrom)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        dataProvider.dataSet.value.let {
            NetworkDataInfo(it.version, it.source, it.holidaysCoveredUntil, dataUpdates.status.value, it.timetable?.feed, it.timetable?.validFrom)
        },
    )

    fun setTheme(mode: ThemeMode) = launch { repository.setThemeMode(mode) }
    fun setExpressMode(mode: ExpressMode) = launch { repository.setExpressMode(mode) }
    fun setTransferPenalty(minutes: Double) = launch { repository.setTransferPenaltyMinutes(minutes) }
    fun setAlertStopsBefore(stops: Int) = launch { repository.setAlertStopsBefore(stops) }
    fun setAlertVibrate(enabled: Boolean) = launch { repository.setAlertVibrate(enabled) }
    fun setShowFutureLines(show: Boolean) = launch { repository.setShowFutureLines(show) }
    fun setSchematicMap(enabled: Boolean) = launch { repository.setSchematicMap(enabled) }
    fun setAutoUpdateData(enabled: Boolean) = launch { repository.setAutoUpdateData(enabled) }
    fun checkDataNow() = launch { dataUpdates.checkForUpdate(force = true) }
    fun setDetectStops(enabled: Boolean) = launch { repository.setDetectStops(enabled) }
    fun motionShareIntent(): Intent? = motionInfo.shareIntent()
    fun clearRecent() = launch {
        favoritesRepository.clearRecentRoutes()
        routeShortcuts.clear()
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
