package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.StationInfo

interface StationInfoRepository {
    suspend fun getStationInfo(stationId: String): StationInfo
}
