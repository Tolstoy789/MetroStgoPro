package com.metrostgo.app.presentation.navigation

import android.content.Context
import android.content.Intent
import com.metrostgo.app.MainActivity

/**
 * Pantalla que se pide abrir desde fuera de la app: un atajo del ícono o el widget.
 *
 * Los intents llevan NEW_TASK y CLEAR_TASK para que la app siempre abra en la pantalla pedida,
 * aunque ya estuviera abierta en otra.
 */
sealed interface LaunchRequest {
    data class OpenRoute(val originId: String, val destinationId: String) : LaunchRequest

    data object OpenNearby : LaunchRequest

    fun toIntent(context: Context): Intent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return when (this) {
            is OpenRoute -> intent.setAction(ACTION_OPEN_ROUTE)
                .putExtra(EXTRA_ORIGIN, originId)
                .putExtra(EXTRA_DESTINATION, destinationId)
            OpenNearby -> intent.setAction(ACTION_OPEN_NEARBY)
        }
    }

    companion object {
        const val ACTION_OPEN_ROUTE = "com.metrostgo.app.action.OPEN_ROUTE"
        const val ACTION_OPEN_NEARBY = "com.metrostgo.app.action.OPEN_NEARBY"
        private const val EXTRA_ORIGIN = "origin_id"
        private const val EXTRA_DESTINATION = "destination_id"

        fun from(intent: Intent?): LaunchRequest? {
            if (intent == null) return null
            return when (intent.action) {
                ACTION_OPEN_ROUTE -> {
                    val origin = intent.getStringExtra(EXTRA_ORIGIN)
                    val destination = intent.getStringExtra(EXTRA_DESTINATION)
                    if (origin != null && destination != null) OpenRoute(origin, destination) else null
                }
                ACTION_OPEN_NEARBY -> OpenNearby
                else -> null
            }
        }
    }
}
