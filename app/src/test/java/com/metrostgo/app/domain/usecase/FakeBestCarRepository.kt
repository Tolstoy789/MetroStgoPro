package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.repository.BestCarRepository

class FakeBestCarRepository : BestCarRepository {
    private val tips = mutableMapOf<Triple<String, LineId, String>, CarPosition>()

    override suspend fun getUserTip(stationId: String, line: LineId, directionTerminalId: String): CarPosition? =
        tips[Triple(stationId, line, directionTerminalId)]

    override suspend fun saveUserTip(stationId: String, line: LineId, directionTerminalId: String, position: CarPosition) {
        tips[Triple(stationId, line, directionTerminalId)] = position
    }

    override suspend fun deleteUserTip(stationId: String, line: LineId, directionTerminalId: String) {
        tips.remove(Triple(stationId, line, directionTerminalId))
    }
}
