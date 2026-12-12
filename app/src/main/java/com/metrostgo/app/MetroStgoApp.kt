package com.metrostgo.app

import android.app.Application
import android.util.Log
import com.metrostgo.app.alert.AlightingAlertService
import com.metrostgo.app.domain.repository.MetroDataUpdates
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class MetroStgoApp : Application() {

    // Lazy: los datos guardados se leen en segundo plano y no atrasan el inicio.
    @Inject
    lateinit var dataUpdates: dagger.Lazy<MetroDataUpdates>

    @Inject
    lateinit var preferences: UserPreferencesRepository

    private val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, error ->
            Log.w(TAG, "No se pudo revisar si hay datos nuevos", error)
        },
    )

    override fun onCreate() {
        super.onCreate()
        // Crear los canales al inicio permite revisar si el usuario silenció la alerta antes del primer viaje.
        AlightingAlertService.ensureChannels(this)
        appScope.launch {
            if (preferences.preferences.first().autoUpdateData) dataUpdates.get().checkForUpdate()
        }
    }

    private companion object {
        const val TAG = "MetroStgoApp"
    }
}
