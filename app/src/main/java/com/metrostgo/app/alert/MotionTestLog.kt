package com.metrostgo.app.alert

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.metrostgo.app.domain.motion.MotionEvent
import com.metrostgo.app.domain.motion.MotionSecond
import com.metrostgo.app.domain.motion.TripProgress
import java.io.BufferedWriter
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Registro del último viaje con detección de paradas, para ajustar los umbrales con datos reales.
 *
 * Guarda un CSV en la carpeta privada de la app (`sensor-logs/ultimo-viaje.csv`) con un resumen
 * del movimiento por segundo y cada evento con lo que se hizo con él. No guarda ubicación. Solo
 * sale del teléfono si el usuario lo comparte desde Ajustes.
 */
object MotionTestLog {
    private const val DIR = "sensor-logs"
    private const val FILE = "ultimo-viaje.csv"
    private const val PREFS = "motion_test"
    private const val KEY_SUMMARY = "summary"
    private val LOCALE: Locale = Locale.forLanguageTag("es-CL")
    private val TITLE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM HH:mm", LOCALE)

    fun file(context: Context): File = File(File(context.filesDir, DIR), FILE)

    /** Resumen del último viaje con detección, o null si aún no hay ninguno. */
    fun summary(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SUMMARY, null)

    fun start(context: Context, names: List<String>, minutes: List<Double>, startedAtMillis: Long): Session? = runCatching {
        val target = file(context)
        target.parentFile?.mkdirs()
        val writer = target.bufferedWriter(Charsets.UTF_8)
        val startedAt = Instant.ofEpochMilli(startedAtMillis).atZone(ZoneId.systemDefault())
        writer.write("# MetroStgo Pro: registro de detección de paradas\n")
        writer.write("# viaje: ${names.first()} -> ${names.last()}, inicio ${startedAt.toOffsetDateTime()}\n")
        writer.write("# paradas (minuto estimado): " + names.indices.joinToString("; ") { "${names[it]}@${fmt(minutes[it])}" } + "\n")
        writer.write("# s = segundo (seg_desde_inicio, sostenida_m_s2, vibracion_m_s2, estado P=frena/acelera S=quieto M=marcha)\n")
        writer.write("# e = evento (seg_desde_inicio, tipo, decision, parada, minuto_esperado)\n")
        Session(context.applicationContext, writer, names, minutes, startedAtMillis, startedAt.format(TITLE_TIME))
    }.getOrNull()

    /** Intent para compartir el último registro, o null si no existe. */
    fun shareIntent(context: Context): Intent? {
        val log = file(context).takeIf { it.isFile } ?: return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", log)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "MetroStgo Pro: registro de detección de paradas")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("registro", uri)
        return Intent.createChooser(send, "Compartir registro")
    }

    private fun fmt(value: Double) = String.format(Locale.ROOT, "%.2f", value)

    class Session internal constructor(
        private val context: Context,
        private val writer: BufferedWriter,
        private val names: List<String>,
        private val minutes: List<Double>,
        private val startedAtMillis: Long,
        private val title: String,
    ) {
        private var arrivals = 0
        private var advanced = 0
        private var ignored = 0
        private var calibrated = false
        private var lines = 0
        private var closed = false

        @Synchronized
        fun second(second: MotionSecond) {
            if (closed) return
            write(
                String.format(
                    Locale.ROOT,
                    "s,%.0f,%.3f,%.3f,%c\n",
                    (second.atMillis - startedAtMillis) / 1000.0,
                    second.sustained,
                    second.vibration,
                    second.state,
                ),
            )
        }

        @Synchronized
        /** [shiftBeforeMinutes]: desfase del reloj antes del evento, para anotar el minuto que se esperaba. */
        fun event(event: MotionEvent, atMinutes: Double, outcome: TripProgress.Outcome, shiftBeforeMinutes: Double) {
            if (closed) return
            when (outcome.decision) {
                TripProgress.Decision.ADVANCED -> { arrivals++; advanced++ }
                TripProgress.Decision.TRACKED -> arrivals++
                TripProgress.Decision.CALIBRATED -> calibrated = true
                TripProgress.Decision.TOO_EARLY, TripProgress.Decision.IGNORED -> ignored++
            }
            val kind = if (event is MotionEvent.Arrival) "llegada" else "partida"
            val stop = outcome.stopIndex?.let { names[it] } ?: ""
            val expected = outcome.stopIndex?.let { fmt(minutes[it] + shiftBeforeMinutes) } ?: ""
            write("e,${fmt(atMinutes * 60)},$kind,${outcome.decision.name},$stop,$expected\n")
            runCatching { writer.flush() }
        }

        /** Cierra el archivo y guarda el resumen que se muestra en Ajustes. */
        @Synchronized
        fun close() {
            if (closed) return
            closed = true
            val stops = names.size - 1
            val summary = buildString {
                append("$title, ${names.first()} → ${names.last()}: $arrivals de $stops paradas detectadas")
                if (advanced > 0) append(", $advanced adelantaron el aviso")
                if (calibrated) append(", descontó la espera en el andén")
                if (ignored > 0) append(", $ignored eventos ignorados")
                append(".")
            }
            runCatching {
                writer.write("# resumen: $summary\n")
                writer.close()
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_SUMMARY, summary) }
        }

        private fun write(line: String) {
            runCatching {
                writer.write(line)
                if (++lines % FLUSH_EVERY_LINES == 0) writer.flush()
            }
        }

        private companion object {
            const val FLUSH_EVERY_LINES = 30
        }
    }
}
