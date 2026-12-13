package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setExpressMode(mode: ExpressMode)
    suspend fun setTransferPenaltyMinutes(minutes: Double)
    suspend fun setFareProfile(profile: FareProfile)
    suspend fun setAlertStopsBefore(stops: Int)
    suspend fun setAlertVibrate(enabled: Boolean)
    suspend fun setShowFutureLines(show: Boolean)
    suspend fun setSchematicMap(enabled: Boolean)
    suspend fun setAutoUpdateData(enabled: Boolean)
    suspend fun setDetectStops(enabled: Boolean)
}
