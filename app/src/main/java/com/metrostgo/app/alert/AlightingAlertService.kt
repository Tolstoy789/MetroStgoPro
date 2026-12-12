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
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.edit
import com.metrostgo.app.MainActivity
import com.metrostgo.app.R
import com.metrostgo.app.domain.motion.MotionEvent
import com.metrostgo.app.domain.motion.TripProgress
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Servicio en primer plano de la alerta de bajada.
 *
 * Bajo tierra no hay GPS confiable, así que el avance se estima con el tiempo transcurrido y
 * los minutos de cada parada ([TripProgress]). La acción "Pasé una estación" corrige el desfase
 * y, si el usuario lo activó, también las paradas que detecta el acelerómetro
 * ([MotionStopSource]), que solo pueden adelantar el aviso.
 *
 * Confiabilidad:
 * - Mantiene un wake lock parcial solo durante el viaje: sin él, con la pantalla apagada Android
 *   puede dormir el procesador y el temporizador se atrasa aunque el servicio esté en primer plano.
 * - Guarda el viaje en SharedPreferences y es START_STICKY: si el sistema mata el proceso, al
 *   reiniciarse retoma desde la parada que corresponde según la hora.
 * - Si no puede volver a primer plano tras un reinicio, avisa que la alerta se interrumpió.
 */
class AlightingAlertService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val signals = Channel<TripSignal>(Channel.UNLIMITED)
    private var wakeLock: PowerManager.WakeLock? = null
    private var motion: MotionStopSource? = null
    private var motionLog: MotionTestLog.Session? = null

    /** Lo que puede mover el viaje además del reloj. */
    private sealed interface TripSignal {
        data object ManualAdvance : TripSignal
        data class Motion(val event: MotionEvent) : TripSignal
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlert()
                return START_NOT_STICKY
            }
            ACTION_ADVANCE -> {
                signals.trySend(TripSignal.ManualAdvance)
                return START_STICKY
            }
        }
        // ACTION_START trae el viaje; un reinicio del sistema (intent null) lo lee de lo guardado.
        val trip = if (intent != null && intent.action == ACTION_START) TripState.fromIntent(intent) else TripState.load(this)
        if (trip == null) {
            stopAlert()
            return START_NOT_STICKY
        }

        ensureChannels(this)
        val remaining = ceil(trip.minutes.last() + trip.progress.shiftMinutes - trip.elapsedMinutes()).toInt().coerceAtLeast(0)
        val inForeground = runCatching {
            ServiceCompat.startForeground(
                this,
                ONGOING_ID,
                ongoingNotification(trip.destination, trip.names[1], remaining),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }.isSuccess
        if (!inForeground) {
            // Android 12+ puede impedir volver a primer plano desde segundo plano.
            notify(ALERT_ID, interruptedNotification(trip.destination))
            TripState.clear(this)
            stopSelf()
            return START_NOT_STICKY
        }

        trip.save(this)
        acquireWakeLock(trip)
        _running.value = true
        job?.cancel()
        stopMotion()
        // Señales que quedaron de un viaje anterior no deben mover este.
        while (signals.tryReceive().isSuccess) Unit
        job = scope.launch { runTrip(trip) }
        return START_STICKY
    }

    private suspend fun runTrip(initial: TripState) {
        var trip = initial
        val names = trip.names
        val progress = TripProgress(trip.minutes, trip.alertIndex, trip.progress)
        // Al retomar tras un reinicio, empieza por la primera parada que aún no debería haber pasado.
        progress.resume(trip.elapsedMinutes())
        if (trip.detectStops) startMotion(trip)

        while (!progress.isFinished) {
            val deadline = progress.timerDeadline() ?: break
            val remaining = ceil(trip.minutes.last() + progress.state.shiftMinutes - trip.elapsedMinutes()).toInt().coerceAtLeast(0)
            notify(ONGOING_ID, ongoingNotification(trip.destination, names[progress.state.nextIndex], remaining))
            val waitMillis = ((deadline - trip.elapsedMinutes()) * 60_000).toLong().coerceAtLeast(0)
            val signal = withTimeoutOrNull(waitMillis) { signals.receive() }
            val updates = when (signal) {
                null -> progress.onTimer()
                TripSignal.ManualAdvance -> progress.onManualAdvance(trip.elapsedMinutes())
                is TripSignal.Motion -> {
                    val event = signal.event
                    val at = trip.minutesAt(event.atMillis)
                    val shiftBefore = progress.state.shiftMinutes
                    val outcome = when (event) {
                        is MotionEvent.Arrival -> progress.onArrival(at)
                        is MotionEvent.Departure -> progress.onDeparture(at)
                    }
                    motionLog?.event(event, at, outcome, shiftBefore)
                    outcome.updates
                }
            }
            trip = trip.copy(progress = progress.state)
            trip.save(this)
            for (update in updates) {
                if (update is TripProgress.Update.Alert) {
                    notify(ALERT_ID, alertNotification(trip.destination, names[update.stopIndex], update.stopsLeft))
                    if (trip.vibrate) vibrate()
                }
            }
        }
        if (trip.alertIndex < names.lastIndex) {
            notify(ALERT_ID, alertNotification(trip.destination, trip.destination, 0))
        }
        stopAlert(keepAlert = true)
    }

    private fun startMotion(trip: TripState) {
        stopMotion()
        val log = MotionTestLog.start(this, trip.names, trip.minutes, trip.startedAtMillis)
        val source = MotionStopSource(this)
        val started = source.start(
            onEvent = { event -> signals.trySend(TripSignal.Motion(event)) },
            onSecond = log?.let { session -> session::second },
        )
        if (!started) {
            log?.close()
            return
        }
        motion = source
        motionLog = log
    }

    private fun stopMotion() {
        motion?.stop()
        motion = null
        motionLog?.close()
        motionLog = null
    }

    private fun stopAlert(keepAlert: Boolean = false) {
        job?.cancel()
        stopMotion()
        TripState.clear(this)
        releaseWakeLock()
        _running.value = false
        if (!keepAlert) NotificationManagerCompat.from(this).cancel(ALERT_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        stopMotion()
        releaseWakeLock()
        _running.value = false
        super.onDestroy()
    }

    private fun acquireWakeLock(trip: TripState) {
        if (wakeLock?.isHeld == true) return
        val remainingMillis = ((trip.minutes.last() + trip.progress.shiftMinutes - trip.elapsedMinutes()) * 60_000).toLong()
        val timeout = (remainingMillis + WAKE_LOCK_MARGIN_MILLIS).coerceIn(60_000L, WAKE_LOCK_MAX_MILLIS)
        val powerManager = getSystemService(PowerManager::class.java)
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MetroStgo:alerta-bajada").apply {
            setReferenceCounted(false)
            acquire(timeout)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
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

    private fun interruptedNotification(destination: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle("Alerta de bajada interrumpida")
            .setContentText("Android detuvo la alerta hacia $destination. Ábrela de nuevo desde la ruta.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentIntent())
            .build()

    private fun vibrate() {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, -1))
    }

    /** Viaje en curso, guardado para sobrevivir a que el sistema mate el proceso. */
    private data class TripState(
        val names: List<String>,
        val minutes: List<Double>,
        val destination: String,
        val alertIndex: Int,
        val vibrate: Boolean,
        val startedAtMillis: Long,
        val detectStops: Boolean = false,
        val progress: TripProgress.State = TripProgress.State(),
    ) {
        fun elapsedMinutes(): Double = minutesAt(System.currentTimeMillis())

        fun minutesAt(atMillis: Long): Double = (atMillis - startedAtMillis) / 60_000.0

        fun save(context: Context) {
            prefs(context).edit {
                putString(KEY_NAMES, names.joinToString(SEPARATOR))
                putString(KEY_MINUTES, minutes.joinToString(SEPARATOR))
                putString(KEY_DESTINATION, destination)
                putInt(KEY_ALERT_INDEX, alertIndex)
                putBoolean(KEY_VIBRATE, vibrate)
                putLong(KEY_STARTED_AT, startedAtMillis)
                putBoolean(KEY_DETECT, detectStops)
                putString(KEY_SHIFT, progress.shiftMinutes.toString())
                putInt(KEY_NEXT, progress.nextIndex)
                putInt(KEY_CONFIRMED, progress.lastConfirmedIndex)
                putString(KEY_CONFIRMED_AT, progress.lastConfirmedAtMinutes.toString())
                putBoolean(KEY_ALERTED, progress.alerted)
                putBoolean(KEY_CALIBRATED, progress.originCalibrated)
                putInt(KEY_ARRIVALS, progress.arrivalsDetected)
                putInt(KEY_ADVANCED, progress.advancedByDetection)
            }
        }

        companion object {
            private const val PREFS = "alighting_alert_trip"
            private const val SEPARATOR = "\u001F"
            private const val KEY_NAMES = "names"
            private const val KEY_MINUTES = "minutes"
            private const val KEY_DESTINATION = "destination"
            private const val KEY_ALERT_INDEX = "alert_index"
            private const val KEY_VIBRATE = "vibrate"
            private const val KEY_STARTED_AT = "started_at"
            private const val KEY_DETECT = "detect_stops"
            private const val KEY_SHIFT = "shift"
            private const val KEY_NEXT = "next_index"
            private const val KEY_CONFIRMED = "last_confirmed"
            private const val KEY_CONFIRMED_AT = "last_confirmed_at"
            private const val KEY_ALERTED = "alerted"
            private const val KEY_CALIBRATED = "origin_calibrated"
            private const val KEY_ARRIVALS = "arrivals_detected"
            private const val KEY_ADVANCED = "advanced_by_detection"

            private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            fun fromIntent(intent: Intent): TripState? {
                val names = intent.getStringArrayExtra(EXTRA_NAMES)?.toList() ?: return null
                val minutes = intent.getDoubleArrayExtra(EXTRA_MINUTES)?.toList() ?: return null
                val destination = intent.getStringExtra(EXTRA_DESTINATION) ?: return null
                if (names.size < 2 || names.size != minutes.size) return null
                return TripState(
                    names = names,
                    minutes = minutes,
                    destination = destination,
                    alertIndex = intent.getIntExtra(EXTRA_ALERT_INDEX, names.lastIndex).coerceIn(1, names.lastIndex),
                    vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true),
                    startedAtMillis = intent.getLongExtra(EXTRA_STARTED_AT, System.currentTimeMillis()),
                    detectStops = intent.getBooleanExtra(EXTRA_DETECT_STOPS, false),
                )
            }

            fun load(context: Context): TripState? {
                val p = prefs(context)
                val names = p.getString(KEY_NAMES, null)?.split(SEPARATOR) ?: return null
                val minutes = p.getString(KEY_MINUTES, null)?.split(SEPARATOR)?.mapNotNull { it.toDoubleOrNull() } ?: return null
                val destination = p.getString(KEY_DESTINATION, null) ?: return null
                if (names.size < 2 || names.size != minutes.size) return null
                val progress = TripProgress.State(
                    shiftMinutes = p.getString(KEY_SHIFT, null)?.toDoubleOrNull() ?: 0.0,
                    nextIndex = p.getInt(KEY_NEXT, 1).coerceIn(1, names.lastIndex),
                    lastConfirmedIndex = p.getInt(KEY_CONFIRMED, 0).coerceIn(0, names.lastIndex),
                    lastConfirmedAtMinutes = p.getString(KEY_CONFIRMED_AT, null)?.toDoubleOrNull() ?: 0.0,
                    alerted = p.getBoolean(KEY_ALERTED, false),
                    originCalibrated = p.getBoolean(KEY_CALIBRATED, false),
                    arrivalsDetected = p.getInt(KEY_ARRIVALS, 0),
                    advancedByDetection = p.getInt(KEY_ADVANCED, 0),
                )
                val trip = TripState(
                    names = names,
                    minutes = minutes,
                    destination = destination,
                    alertIndex = p.getInt(KEY_ALERT_INDEX, names.lastIndex).coerceIn(1, names.lastIndex),
                    vibrate = p.getBoolean(KEY_VIBRATE, true),
                    startedAtMillis = p.getLong(KEY_STARTED_AT, 0L),
                    detectStops = p.getBoolean(KEY_DETECT, false),
                    progress = progress,
                )
                // Un viaje que ya debió terminar hace rato no se retoma.
                val overdue = trip.elapsedMinutes() > minutes.last() + progress.shiftMinutes + STALE_TRIP_MINUTES
                return if (trip.startedAtMillis == 0L || overdue) null else trip
            }

            fun clear(context: Context) = prefs(context).edit { clear() }
        }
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
        const val EXTRA_STARTED_AT = "started_at"
        const val EXTRA_DETECT_STOPS = "detect_stops"

        const val CHANNEL_TRIP = "trip_progress"
        const val CHANNEL_ALERT = "alighting_alert"
        private const val ONGOING_ID = 1001
        private const val ALERT_ID = 1002
        private const val WAKE_LOCK_MARGIN_MILLIS = 20 * 60_000L
        private const val WAKE_LOCK_MAX_MILLIS = 3 * 60 * 60_000L
        private const val STALE_TRIP_MINUTES = 30.0
        private val VIBRATION_PATTERN = longArrayOf(0, 400, 200, 400, 200, 700)

        private val _running = MutableStateFlow(false)

        /** true mientras el servicio tiene un viaje en curso (en este proceso). */
        val running: StateFlow<Boolean> = _running.asStateFlow()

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
