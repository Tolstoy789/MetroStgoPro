package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.AlertReadiness
import com.metrostgo.app.domain.model.AlightingAlertPlan
import kotlinx.coroutines.flow.StateFlow

/** Inicia o detiene la alerta de bajada (implementada con un servicio en primer plano). */
interface AlightingAlertScheduler {
    /** true mientras hay un viaje con alerta en curso. */
    val isActive: StateFlow<Boolean>

    /** Revisa antes de empezar que la alerta realmente pueda sonar. */
    fun readiness(): AlertReadiness

    fun start(plan: AlightingAlertPlan)
    fun stop()
}
