package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.AlightingAlertPlan

/** Inicia o detiene la alerta de bajada (implementada con un servicio en primer plano). */
interface AlightingAlertScheduler {
    fun start(plan: AlightingAlertPlan)
    fun stop()
}
