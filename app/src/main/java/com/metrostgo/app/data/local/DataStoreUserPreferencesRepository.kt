package com.metrostgo.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.domain.model.UserPreferences
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Singleton
class DataStoreUserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : UserPreferencesRepository {

    override val preferences: Flow<UserPreferences> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            val defaults = UserPreferences()
            UserPreferences(
                themeMode = prefs[Keys.THEME].toEnum(defaults.themeMode),
                expressMode = prefs[Keys.EXPRESS].toEnum(defaults.expressMode),
                transferPenaltyMinutes = prefs[Keys.TRANSFER_PENALTY] ?: defaults.transferPenaltyMinutes,
                fareProfile = prefs[Keys.FARE_PROFILE].toEnum(defaults.fareProfile),
                alertStopsBefore = prefs[Keys.ALERT_STOPS] ?: defaults.alertStopsBefore,
                alertVibrate = prefs[Keys.ALERT_VIBRATE] ?: defaults.alertVibrate,
                showFutureLines = prefs[Keys.SHOW_FUTURE] ?: defaults.showFutureLines,
                schematicMap = prefs[Keys.SCHEMATIC_MAP] ?: defaults.schematicMap,
                autoUpdateData = prefs[Keys.AUTO_UPDATE_DATA] ?: defaults.autoUpdateData,
                detectStops = prefs[Keys.DETECT_STOPS] ?: defaults.detectStops,
            )
        }

    override suspend fun setThemeMode(mode: ThemeMode) = set(Keys.THEME, mode.name)
    override suspend fun setExpressMode(mode: ExpressMode) = set(Keys.EXPRESS, mode.name)
    override suspend fun setTransferPenaltyMinutes(minutes: Double) = set(Keys.TRANSFER_PENALTY, minutes.coerceIn(0.0, 30.0))
    override suspend fun setFareProfile(profile: FareProfile) = set(Keys.FARE_PROFILE, profile.name)
    override suspend fun setAlertStopsBefore(stops: Int) = set(Keys.ALERT_STOPS, stops.coerceIn(0, 5))
    override suspend fun setAlertVibrate(enabled: Boolean) = set(Keys.ALERT_VIBRATE, enabled)
    override suspend fun setShowFutureLines(show: Boolean) = set(Keys.SHOW_FUTURE, show)
    override suspend fun setSchematicMap(enabled: Boolean) = set(Keys.SCHEMATIC_MAP, enabled)
    override suspend fun setAutoUpdateData(enabled: Boolean) = set(Keys.AUTO_UPDATE_DATA, enabled)
    override suspend fun setDetectStops(enabled: Boolean) = set(Keys.DETECT_STOPS, enabled)

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val EXPRESS = stringPreferencesKey("express_mode")
        val TRANSFER_PENALTY = doublePreferencesKey("transfer_penalty_minutes")
        val FARE_PROFILE = stringPreferencesKey("fare_profile")
        val ALERT_STOPS = intPreferencesKey("alert_stops_before")
        val ALERT_VIBRATE = booleanPreferencesKey("alert_vibrate")
        val SHOW_FUTURE = booleanPreferencesKey("show_future_lines")
        val SCHEMATIC_MAP = booleanPreferencesKey("schematic_map")
        val AUTO_UPDATE_DATA = booleanPreferencesKey("auto_update_data")
        val DETECT_STOPS = booleanPreferencesKey("detect_stops")
    }
}
