package com.metrostgo.app.presentation.fare

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.FareQuote
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import com.metrostgo.app.domain.usecase.CalculateFareUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FareUiState(
    val profile: FareProfile = FareProfile.ADULTO,
    /** null = ahora mismo. */
    val dayType: DayType? = null,
    val time: LocalTime? = null,
    val quote: FareQuote? = null,
    val allProfiles: List<FareQuote> = emptyList(),
    /** Tarifa adulto por tramo según los datos vigentes. */
    val adultFares: Map<FareBlock, Int> = emptyMap(),
) {
    val usesNow: Boolean get() = dayType == null && time == null
}

@HiltViewModel
class FareViewModel @Inject constructor(
    private val calculateFare: CalculateFareUseCase,
    private val preferencesRepository: UserPreferencesRepository,
    dataProvider: MetroDataProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FareUiState())
    val uiState: StateFlow<FareUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            // También recalcula si llegan tarifas nuevas con un paquete de datos.
            combine(preferencesRepository.preferences, dataProvider.dataSet) { prefs, _ -> prefs }.collect { prefs ->
                _uiState.update { it.copy(profile = prefs.fareProfile) }
                recalculate()
            }
        }
    }

    fun setProfile(profile: FareProfile) {
        viewModelScope.launch { preferencesRepository.setFareProfile(profile) }
    }

    fun setDayType(dayType: DayType?) {
        _uiState.update { it.copy(dayType = dayType) }
        recalculate()
    }

    fun setTime(time: LocalTime?) {
        _uiState.update { it.copy(time = time) }
        recalculate()
    }

    fun useNow() {
        _uiState.update { it.copy(dayType = null, time = null) }
        recalculate()
    }

    private fun recalculate() {
        val state = _uiState.value
        val at = resolveDateTime(state.dayType, state.time)
        _uiState.update {
            it.copy(
                quote = calculateFare(state.profile, at),
                allProfiles = calculateFare.allProfiles(at),
                adultFares = calculateFare.adultFares(),
            )
        }
    }

    private fun resolveDateTime(dayType: DayType?, time: LocalTime?): LocalDateTime {
        val now = LocalDateTime.now()
        val today = LocalDate.now()
        val date = when (dayType) {
            null -> today
            DayType.WEEKDAY ->
                if (today.dayOfWeek <= DayOfWeek.FRIDAY) today else today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
            DayType.SATURDAY -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            DayType.SUNDAY_HOLIDAY -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        }
        return LocalDateTime.of(date, time ?: now.toLocalTime())
    }
}
