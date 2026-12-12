package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable

/** Acceso de solo lectura a la red de Metro. Funciona sin conexión. */
interface MetroNetworkRepository {
    suspend fun getLines(): List<MetroLine>

    suspend fun getLine(id: LineId): MetroLine?

    suspend fun getStations(): List<Station>

    suspend fun getStation(id: String): Station?

    /** Busca por nombre ignorando mayúsculas y tildes. */
    suspend fun searchStations(query: String): List<Station>

    /** Horarios oficiales de los datos vigentes, o null si el paquete no los trae. */
    suspend fun getTimetable(): Timetable? = null
}
