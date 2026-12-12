package com.metrostgo.app.quickaccess

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import androidx.core.content.edit
import com.metrostgo.app.R
import com.metrostgo.app.presentation.navigation.LaunchRequest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Widget "Estación más cercana".
 *
 * No pide ubicación en segundo plano: muestra la última estación calculada en la pantalla
 * Cercanas y, al tocarlo, abre esa pantalla, que vuelve a ubicarte y lo actualiza.
 */
class NearestStationWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetManager.updateAppWidget(appWidgetIds, render(context))
    }

    companion object {
        private const val REQUEST_OPEN_NEARBY = 10
        private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")
        private val dateHourFormat = DateTimeFormatter.ofPattern("dd-MM HH:mm")

        /** Redibuja todos los widgets puestos en la pantalla de inicio. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NearestStationWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, render(context))
        }

        private fun render(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_nearest_station)
            val snapshot = NearestStationSnapshot.load(context)
            if (snapshot == null) {
                views.setTextViewText(R.id.widget_lines, "")
                views.setTextViewText(R.id.widget_station, context.getString(R.string.widget_nearest_empty))
                views.setTextViewText(R.id.widget_detail, context.getString(R.string.widget_nearest_hint))
            } else {
                val updated = Instant.ofEpochMilli(snapshot.updatedAtMillis).atZone(ZoneId.systemDefault())
                val updatedText = if (updated.toLocalDate() == LocalDate.now()) {
                    updated.format(hourFormat)
                } else {
                    updated.format(dateHourFormat)
                }
                views.setTextViewText(R.id.widget_lines, snapshot.lineCodes)
                snapshot.lineColorArgb?.let { views.setTextColor(R.id.widget_lines, it.toInt()) }
                views.setTextViewText(R.id.widget_station, snapshot.stationName)
                views.setTextViewText(
                    R.id.widget_detail,
                    "~${snapshot.walkingMinutes} min a pie · actualizado $updatedText",
                )
            }
            val open = PendingIntent.getActivity(
                context,
                REQUEST_OPEN_NEARBY,
                LaunchRequest.OpenNearby.toIntent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}

/** Última estación más cercana calculada, guardada para el widget. */
internal data class NearestStationSnapshot(
    val stationId: String,
    val stationName: String,
    val lineCodes: String,
    val lineColorArgb: Long?,
    val walkingMinutes: Int,
    val updatedAtMillis: Long,
) {
    fun save(context: Context) {
        prefs(context).edit {
            putString(KEY_ID, stationId)
            putString(KEY_NAME, stationName)
            putString(KEY_LINES, lineCodes)
            if (lineColorArgb != null) putLong(KEY_COLOR, lineColorArgb) else remove(KEY_COLOR)
            putInt(KEY_WALK, walkingMinutes)
            putLong(KEY_UPDATED, updatedAtMillis)
        }
    }

    companion object {
        private const val PREFS = "nearest_station_widget"
        private const val KEY_ID = "station_id"
        private const val KEY_NAME = "station_name"
        private const val KEY_LINES = "line_codes"
        private const val KEY_COLOR = "line_color"
        private const val KEY_WALK = "walking_minutes"
        private const val KEY_UPDATED = "updated_at"

        private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        fun load(context: Context): NearestStationSnapshot? {
            val p = prefs(context)
            val id = p.getString(KEY_ID, null) ?: return null
            val name = p.getString(KEY_NAME, null) ?: return null
            return NearestStationSnapshot(
                stationId = id,
                stationName = name,
                lineCodes = p.getString(KEY_LINES, null).orEmpty(),
                lineColorArgb = if (p.contains(KEY_COLOR)) p.getLong(KEY_COLOR, 0L) else null,
                walkingMinutes = p.getInt(KEY_WALK, 0),
                updatedAtMillis = p.getLong(KEY_UPDATED, 0L),
            )
        }
    }
}
