package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.model.BestCarSource
import com.metrostgo.app.domain.model.BestCarTip
import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.repository.BestCarRepository
import javax.inject.Inject

/**
 * Guía de "mejor vagón".
 *
 * Metro no publica la ubicación de escaleras y combinaciones por andén, así que la app usa
 * primero el dato que guardó el usuario y, si no hay, una estimación provisoria: los vagones
 * centrales, que en la mayoría de las estaciones quedan cerca de las escaleras principales.
 */
class GetBestCarUseCase @Inject constructor(
    private val bestCarRepository: BestCarRepository,
) {
    suspend operator fun invoke(stationId: String, line: LineId, directionTerminalId: String): BestCarTip {
        val user = bestCarRepository.getUserTip(stationId, line, directionTerminalId)
        return BestCarTip(
            stationId = stationId,
            line = line,
            directionTerminalId = directionTerminalId,
            position = user ?: DEFAULT_ESTIMATE,
            source = if (user != null) BestCarSource.USER else BestCarSource.ESTIMATED,
        )
    }

    companion object {
        val DEFAULT_ESTIMATE = CarPosition.MIDDLE
    }
}
