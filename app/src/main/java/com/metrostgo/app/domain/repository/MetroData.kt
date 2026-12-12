package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.MetroDataSet
import kotlinx.coroutines.flow.StateFlow

/** Datos de la red vigentes: los del paquete descargado si es válido y más nuevo, o los embebidos. */
interface MetroDataProvider {
    val dataSet: StateFlow<MetroDataSet>
}

/** Resultado de buscar datos nuevos. */
sealed interface DataUpdateResult {
    /** Se descargó y validó un paquete más nuevo; ya está en uso. */
    data class Updated(val version: Long) : DataUpdateResult

    /** No hay datos más nuevos que los que ya se usan. */
    data object UpToDate : DataUpdateResult

    /** Se revisó hace poco; no se volvió a consultar. */
    data object NotDue : DataUpdateResult

    /** No se pudo revisar (sin conexión, o el paquete publicado no pasó la validación). */
    data class Failed(val reason: String) : DataUpdateResult
}

data class DataUpdateStatus(
    val lastCheckedAtMillis: Long? = null,
    val lastResult: DataUpdateResult? = null,
    val isChecking: Boolean = false,
)

/** Busca paquetes de datos nuevos publicados en el repositorio. */
interface MetroDataUpdates {
    val status: StateFlow<DataUpdateStatus>

    /** Revisa si hay datos nuevos. Sin [force] consulta a lo más una vez al día. */
    suspend fun checkForUpdate(force: Boolean = false): DataUpdateResult
}
