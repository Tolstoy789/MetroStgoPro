package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station

/** Acceso de solo lectura a la red de Metro. Funciona sin conexión. */
interface MetroNetworkRepository {
    suspend fun getLines(): List<MetroLine>

    suspend fun getLine(id: LineId): MetroLine?

    suspend fun getStations(): List<Station>

    suspend fun getStation(id: String): Station?

    /** Busca por nombre ignorando mayúsculas y tildes. */
    suspend fun searchStations(query: String): List<Station>
}
