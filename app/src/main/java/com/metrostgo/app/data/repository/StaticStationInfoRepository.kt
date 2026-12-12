package com.metrostgo.app.data.repository

import com.metrostgo.app.data.catalog.StationServicesCatalog
import com.metrostgo.app.domain.model.StationInfo
import com.metrostgo.app.domain.repository.StationInfoRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaticStationInfoRepository @Inject constructor() : StationInfoRepository {
    override suspend fun getStationInfo(stationId: String): StationInfo = StationInfo(
        stationId = stationId,
        services = StationServicesCatalog.services[stationId].orEmpty(),
        servicesAreProvisional = true,
        hours = StationServicesCatalog.networkHours,
        hoursAreProvisional = true,
        notes = StationServicesCatalog.notes[stationId].orEmpty(),
    )
}
