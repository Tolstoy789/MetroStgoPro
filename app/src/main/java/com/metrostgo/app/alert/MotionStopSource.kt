package com.metrostgo.app.alert

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import com.metrostgo.app.domain.motion.MotionEvent
import com.metrostgo.app.domain.motion.MotionSecond
import com.metrostgo.app.domain.motion.StopDetector

/**
 * Lee el acelerómetro lineal (sin gravedad) en un hilo propio y entrega las llegadas y partidas
 * que encuentra [StopDetector]. Funciona con la pantalla apagada mientras la alerta está en
 * primer plano; a 25 Hz consume poco.
 */
class MotionStopSource(context: Context) {

    private val sensorManager: SensorManager? = context.getSystemService(SensorManager::class.java)
    private var thread: HandlerThread? = null
    private var listener: SensorEventListener? = null

    /** Empieza a leer; false si el teléfono no tiene el sensor o no se pudo registrar. */
    fun start(onEvent: (MotionEvent) -> Unit, onSecond: ((MotionSecond) -> Unit)? = null): Boolean {
        stop()
        val manager = sensorManager ?: return false
        val sensor = manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: return false
        val detector = StopDetector().apply { this.onSecond = onSecond }
        // event.timestamp cuenta desde el encendido; se pasa a la hora del sistema que usa el viaje.
        val clockOffsetMillis = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val sensorListener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val atMillis = event.timestamp / 1_000_000 + clockOffsetMillis
                detector.process(atMillis, event.values[0], event.values[1], event.values[2])?.let(onEvent)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val handlerThread = HandlerThread("metro-movimiento").apply { start() }
        val registered = manager.registerListener(
            sensorListener,
            sensor,
            SAMPLING_PERIOD_US,
            MAX_REPORT_LATENCY_US,
            Handler(handlerThread.looper),
        )
        if (!registered) {
            handlerThread.quitSafely()
            return false
        }
        thread = handlerThread
        listener = sensorListener
        return true
    }

    fun stop() {
        listener?.let { sensorManager?.unregisterListener(it) }
        listener = null
        thread?.quitSafely()
        thread = null
    }

    companion object {
        /** 25 muestras por segundo. */
        private const val SAMPLING_PERIOD_US = 40_000

        /** El sistema puede juntar hasta 2 s de muestras y entregarlas de una vez. */
        private const val MAX_REPORT_LATENCY_US = 2_000_000

        fun isAvailable(context: Context): Boolean =
            context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null
    }
}
