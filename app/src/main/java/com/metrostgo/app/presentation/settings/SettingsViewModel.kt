package com.metrostgo.app.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.domain.model.UserPreferences
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: UserPreferencesRepository,
    private val favoritesRepository: FavoritesRepository,
    private val routeShortcuts: RouteShortcuts,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> =
        repository.preferences.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun setTheme(mode: ThemeMode) = launch { repository.setThemeMode(mode) }
    fun setExpressMode(mode: ExpressMode) = launch { repository.setExpressMode(mode) }
    fun setTransferPenalty(minutes: Double) = launch { repository.setTransferPenaltyMinutes(minutes) }
    fun setAlertStopsBefore(stops: Int) = launch { repository.setAlertStopsBefore(stops) }
    fun setAlertVibrate(enabled: Boolean) = launch { repository.setAlertVibrate(enabled) }
    fun setShowFutureLines(show: Boolean) = launch { repository.setShowFutureLines(show) }
    fun clearRecent() = launch {
        favoritesRepository.clearRecentRoutes()
        routeShortcuts.clear()
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
