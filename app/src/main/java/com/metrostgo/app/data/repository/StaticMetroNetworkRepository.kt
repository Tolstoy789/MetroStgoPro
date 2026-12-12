package com.metrostgo.app.data.repository

import com.metrostgo.app.data.catalog.MetroLinesCatalog
import com.metrostgo.app.data.catalog.MetroStationsCatalog
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/** Repositorio respaldado por el catálogo embebido en la app: no requiere red ni base de datos. */
@Singleton
class StaticMetroNetworkRepository @Inject constructor() : MetroNetworkRepository {

    private val lines: List<MetroLine> = MetroLinesCatalog.lines
    private val linesById: Map<LineId, MetroLine> = lines.associateBy { it.id }
    private val stations: List<Station> = MetroStationsCatalog.stations
    private val stationsById: Map<String, Station> = stations.associateBy { it.id }
    private val searchIndex: List<Pair<String, Station>> = stations.map { normalize(it.name) to it }

    override suspend fun getLines(): List<MetroLine> = lines

    override suspend fun getLine(id: LineId): MetroLine? = linesById[id]

    override suspend fun getStations(): List<Station> = stations

    override suspend fun getStation(id: String): Station? = stationsById[id]

    override suspend fun searchStations(query: String): List<Station> {
        val needle = normalize(query)
        if (needle.isBlank()) return emptyList()
        return searchIndex
            .filter { (name, _) -> name.contains(needle) }
            .sortedWith(compareBy({ !it.first.startsWith(needle) }, { !it.second.isOperational }, { it.first }))
            .map { it.second }
    }

    private fun normalize(text: String): String =
        Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD)
            .replace(DIACRITICS, "")

    private companion object {
        val DIACRITICS = Regex("\\p{Mn}+")
    }
}
