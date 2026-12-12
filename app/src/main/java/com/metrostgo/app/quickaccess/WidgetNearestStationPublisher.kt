package com.metrostgo.app.quickaccess

import android.content.Context
import com.metrostgo.app.domain.model.NearbyStation
import com.metrostgo.app.domain.repository.NearestStationPublisher
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Guarda la estación más cercana para el widget. Cercanas recibe ubicaciones seguido, así que
 * solo escribe y redibuja si cambió la estación o el tiempo a pie, o si pasó un rato.
 */
@Singleton
class WidgetNearestStationPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
) : NearestStationPublisher {

    override fun publish(nearest: NearbyStation, lineColorArgb: Long?) {
        val snapshot = NearestStationSnapshot(
            stationId = nearest.station.id,
            stationName = nearest.station.name,
            lineCodes = nearest.station.lines.sortedBy { it.ordinal }.joinToString(" · ") { it.code },
            lineColorArgb = lineColorArgb,
            walkingMinutes = nearest.walkingMinutes,
            updatedAtMillis = System.currentTimeMillis(),
        )
        val previous = NearestStationSnapshot.load(context)
        val unchanged = previous != null &&
            previous.stationId == snapshot.stationId &&
            previous.walkingMinutes == snapshot.walkingMinutes &&
            snapshot.updatedAtMillis - previous.updatedAtMillis < MIN_REFRESH_MILLIS
        if (unchanged) return
        snapshot.save(context)
        NearestStationWidget.refreshAll(context)
    }

    private companion object {
        const val MIN_REFRESH_MILLIS = 2 * 60_000L
    }
}
