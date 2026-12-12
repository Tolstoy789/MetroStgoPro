package com.metrostgo.app.data.repository

import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.Timetable
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Red de Metro según los datos vigentes ([MetroDataProvider]): funciona sin conexión y toma un
 * paquete nuevo apenas se descarga.
 */
@Singleton
class PackMetroNetworkRepository @Inject constructor(
    private val provider: MetroDataProvider,
) : MetroNetworkRepository {

    /** Índices de un conjunto de datos; se rehacen solo cuando cambian los datos. */
    private class Index(val data: MetroDataSet) {
        val linesById: Map<LineId, MetroLine> = data.lines.associateBy { it.id }
        val stationsById: Map<String, Station> = data.stations.associateBy { it.id }
        val searchIndex: List<Pair<String, Station>> = data.stations.map { normalize(it.name) to it }
    }

    @Volatile
    private var cached: Index? = null

    private fun index(): Index {
        val data = provider.dataSet.value
        cached?.let { if (it.data === data) return it }
        return Index(data).also { cached = it }
    }

    override suspend fun getLines(): List<MetroLine> = index().data.lines

    override suspend fun getLine(id: LineId): MetroLine? = index().linesById[id]

    override suspend fun getStations(): List<Station> = index().data.stations

    override suspend fun getStation(id: String): Station? = index().stationsById[id]

    override suspend fun getTimetable(): Timetable? = index().data.timetable

    override suspend fun searchStations(query: String): List<Station> {
        val needle = normalize(query)
        if (needle.isBlank()) return emptyList()
        return index().searchIndex
            .filter { (name, _) -> name.contains(needle) }
            .sortedWith(compareBy({ !it.first.startsWith(needle) }, { !it.second.isOperational }, { it.first }))
            .map { it.second }
    }

    private companion object {
        val DIACRITICS = Regex("\\p{Mn}+")

        fun normalize(text: String): String =
            Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD)
                .replace(DIACRITICS, "")
    }
}
