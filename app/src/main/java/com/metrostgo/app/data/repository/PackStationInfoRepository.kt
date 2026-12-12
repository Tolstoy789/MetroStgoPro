package com.metrostgo.app.data.repository

import com.metrostgo.app.data.catalog.StationServicesCatalog
import com.metrostgo.app.domain.model.StationInfo
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.StationInfoRepository
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ficha de estación con los datos vigentes: primer y último tren por línea y sentido del horario
 * oficial (GTFS de DTPM) cuando el paquete lo trae; si no, el horario general de la red.
 */
@Singleton
class PackStationInfoRepository @Inject constructor(
    private val provider: MetroDataProvider,
) : StationInfoRepository {
    override suspend fun getStationInfo(stationId: String): StationInfo {
        val data = provider.dataSet.value
        val timetable = data.timetable
        val official = timetable?.serviceHours(stationId, data.lines.filter { it.isOperational }).orEmpty()
        return StationInfo(
            stationId = stationId,
            services = StationServicesCatalog.services[stationId].orEmpty(),
            servicesAreProvisional = true,
            hours = official.ifEmpty { StationServicesCatalog.networkHours },
            hoursAreProvisional = official.isEmpty(),
            notes = StationServicesCatalog.notes[stationId].orEmpty(),
            hoursSource = timetable?.takeIf { official.isNotEmpty() }?.let { "${it.feed}, vigente desde el ${it.validFrom.format(DATE)}" },
        )
    }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CL"))
    }
}
