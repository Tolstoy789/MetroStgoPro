package com.metrostgo.app.alert

import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.metrostgo.app.domain.model.AlertReadiness
import com.metrostgo.app.domain.model.AlightingAlertPlan
import com.metrostgo.app.domain.repository.AlightingAlertScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow

@Singleton
class AlightingAlertController @Inject constructor(
    @ApplicationContext private val context: Context,
) : AlightingAlertScheduler {

    override val isActive: StateFlow<Boolean> = AlightingAlertService.running

    override fun readiness(): AlertReadiness {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return AlertReadiness.NOTIFICATIONS_DISABLED
        AlightingAlertService.ensureChannels(context)
        val channel = manager.getNotificationChannelCompat(AlightingAlertService.CHANNEL_ALERT)
        if (channel != null && channel.importance == NotificationManagerCompat.IMPORTANCE_NONE) {
            return AlertReadiness.ALERT_CHANNEL_DISABLED
        }
        return AlertReadiness.READY
    }

    override fun start(plan: AlightingAlertPlan) {
        val alertIndex = plan.stops.indexOf(plan.alertStop)
        val intent = Intent(context, AlightingAlertService::class.java)
            .setAction(AlightingAlertService.ACTION_START)
            .putExtra(AlightingAlertService.EXTRA_NAMES, plan.stops.map { it.name }.toTypedArray())
            .putExtra(AlightingAlertService.EXTRA_MINUTES, plan.stops.map { it.minutesFromStart }.toDoubleArray())
            .putExtra(AlightingAlertService.EXTRA_DESTINATION, plan.destinationName)
            .putExtra(AlightingAlertService.EXTRA_ALERT_INDEX, alertIndex)
            .putExtra(AlightingAlertService.EXTRA_VIBRATE, plan.vibrate)
            .putExtra(AlightingAlertService.EXTRA_STARTED_AT, System.currentTimeMillis())
            .putExtra(AlightingAlertService.EXTRA_DETECT_STOPS, plan.detectStops && MotionStopSource.isAvailable(context))
        ContextCompat.startForegroundService(context, intent)
    }

    override fun stop() {
        context.startService(
            Intent(context, AlightingAlertService::class.java).setAction(AlightingAlertService.ACTION_STOP),
        )
    }
}
