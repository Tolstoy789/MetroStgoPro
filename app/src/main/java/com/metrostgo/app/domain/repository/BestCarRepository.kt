package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.LineId

/** Mejores vagones que el usuario guardó (Metro no publica estos datos). */
interface BestCarRepository {
    suspend fun getUserTip(stationId: String, line: LineId, directionTerminalId: String): CarPosition?

    suspend fun saveUserTip(stationId: String, line: LineId, directionTerminalId: String, position: CarPosition)

    suspend fun deleteUserTip(stationId: String, line: LineId, directionTerminalId: String)
}
