package com.metrostgo.app.alert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.metrostgo.app.MainActivity
import com.metrostgo.app.R
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Servicio en primer plano de la alerta de bajada.
 *
 * Bajo tierra no hay GPS confiable, así que el avance se estima con el tiempo transcurrido y
 * los minutos de cada parada. La acción "Pasé una estación" corrige el desfase si el tren va
 * adelantado o atrasado. Al llegar a la parada de aviso lanza una notificación de alta prioridad
 * y, si está activado, vibra.
 */
class AlightingAlertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val advanceSignals = Channel<Unit>(Channel.CONFLATED)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlert()
                return START_NOT_STICKY
            }
            ACTION_ADVANCE -> {
                advanceSignals.trySend(Unit)
                return START_NOT_STICKY
            }
        }
        val names = intent?.getStringArrayExtra(EXTRA_NAMES)
        val minutes = intent?.getDoubleArrayExtra(EXTRA_MINUTES)
        val destination = intent?.getStringExtra(EXTRA_DESTINATION)
        if (names == null || minutes == null || destination == null || names.size < 2 || names.size != minutes.size) {
            stopSelf()
            return START_NOT_STICKY
        }
        val alertIndex = intent.getIntExtra(EXTRA_ALERT_INDEX, names.lastIndex).coerceIn(1, names.lastIndex)
        val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)

        ensureChannels(this)
        ServiceCompat.startForeground(
            this,
            ONGOING_ID,
            ongoingNotification(destination, names[1], ceil(minutes.last()).toInt()),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        job?.cancel()
        job = scope.launch { runTrip(names, minutes, destination, alertIndex, vibrate) }
        return START_NOT_STICKY
    }

    private suspend fun runTrip(names: Array<String>, minutes: DoubleArray, destination: String, alertIndex: Int, vibrate: Boolean) {
        val startedAt = SystemClock.elapsedRealtime()
        fun elapsedMinutes() = (SystemClock.elapsedRealtime() - startedAt) / 60_000.0
        var shift = 0.0
        var alerted = false
        for (index in 1..names.lastIndex) {
            val remaining = ceil(minutes.last() + shift - elapsedMinutes()).toInt().coerceAtLeast(0)
            notify(ONGOING_ID, ongoingNotification(destination, names[index], remaining))
            val waitMillis = ((minutes[index] + shift - elapsedMinutes()) * 60_000).toLong().coerceAtLeast(0)
            val advanced = withTimeoutOrNull(waitMillis) { advanceSignals.receive() } != null
            if (advanced) shift = elapsedMinutes() - minutes[index]
            if (!alerted && index >= alertIndex) {
                alerted = true
                val stopsLeft = names.lastIndex - index
                notify(ALERT_ID, alertNotification(destination, names[index], stopsLeft))
                if (vibrate) vibrate()
            }
        }
        notify(ALERT_ID, alertNotification(destination, destination, 0))
        stopAlert(keepAlert = true)
    }

    private fun stopAlert(keepAlert: Boolean = false) {
        job?.cancel()
        if (!keepAlert) NotificationManagerCompat.from(this).cancel(ALERT_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notify(id: Int, notification: Notification) {
        val manager = NotificationManagerCompat.from(this)
        if (manager.areNotificationsEnabled()) {
            @Suppress("MissingPermission")
            manager.notify(id, notification)
        }
    }

    private fun contentIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, AlightingAlertService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ongoingNotification(destination: String, nextStop: String, remainingMinutes: Int): Notification =
        NotificationCompat.Builder(this, CHANNEL_TRIP)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle("Hacia $destination · ~$remainingMinutes min")
            .setContentText("Próxima parada estimada: $nextStop")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setContentIntent(contentIntent())
            .addAction(0, "Pasé una estación", serviceIntent(ACTION_ADVANCE, 1))
            .addAction(0, "Detener", serviceIntent(ACTION_STOP, 2))
            .build()

    private fun alertNotification(destination: String, currentStop: String, stopsLeft: Int): Notification {
        val text = when (stopsLeft) {
            0 -> "Llegaste a $destination. ¡Bájate aquí!"
            1 -> "Estás en $currentStop. Bájate en la próxima: $destination."
            else -> "Estás en $currentStop. Faltan $stopsLeft paradas para $destination."
        }
        return NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(if (stopsLeft == 0) "Llegaste" else "Prepárate para bajar")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()
    }

    private fun vibrate() {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, -1))
    }

    companion object {
        const val ACTION_START = "com.metrostgo.app.alert.START"
        const val ACTION_STOP = "com.metrostgo.app.alert.STOP"
        const val ACTION_ADVANCE = "com.metrostgo.app.alert.ADVANCE"
        const val EXTRA_NAMES = "names"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_DESTINATION = "destination"
        const val EXTRA_ALERT_INDEX = "alert_index"
        const val EXTRA_VIBRATE = "vibrate"

        private const val CHANNEL_TRIP = "trip_progress"
        private const val CHANNEL_ALERT = "alighting_alert"
        private const val ONGOING_ID = 1001
        private const val ALERT_ID = 1002
        private val VIBRATION_PATTERN = longArrayOf(0, 400, 200, 400, 200, 700)

        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_TRIP, "Viaje en curso", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progreso estimado del viaje"
                },
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ALERT, "Alerta de bajada", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Aviso antes de llegar a tu estación de destino"
                    enableVibration(true)
                    vibrationPattern = VIBRATION_PATTERN
                },
            )
        }
    }
}
