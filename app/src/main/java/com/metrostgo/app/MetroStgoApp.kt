package com.metrostgo.app

import android.app.Application
import com.metrostgo.app.alert.AlightingAlertService
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MetroStgoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Crear los canales al inicio permite revisar si el usuario silenció la alerta antes del primer viaje.
        AlightingAlertService.ensureChannels(this)
    }
}
