package com.metrostgo.app.domain.repository

import kotlinx.coroutines.flow.StateFlow

/** Modelo de lenguaje propio (archivo .litertlm de Gemma) que el usuario carga desde Ajustes. */
sealed interface LocalModelState {
    data object None : LocalModelState

    /** Copiando el archivo al almacenamiento de la app. [totalBytes] es -1 si no se conoce. */
    data class Importing(val copiedBytes: Long, val totalBytes: Long) : LocalModelState

    /** Archivo listo; [loaded] indica si el modelo ya está en memoria. */
    data class Ready(val fileName: String, val sizeBytes: Long, val loaded: Boolean = false) : LocalModelState

    data class Failed(val message: String, val fileName: String? = null) : LocalModelState
}

interface LocalModelStore {
    val state: StateFlow<LocalModelState>

    /** false si el teléfono no puede correr el modelo (Android anterior a 12). */
    val isSupported: Boolean

    /**
     * Copia en segundo plano el archivo elegido por el usuario ([uri] de un selector de
     * documentos); el avance se ve en [state] aunque se cierre la pantalla.
     */
    fun import(uri: String)

    /** Borra el modelo y libera la memoria. */
    suspend fun delete()
}
