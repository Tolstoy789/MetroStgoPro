package com.metrostgo.app.quickaccess

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.metrostgo.app.R
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.presentation.navigation.LaunchRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Atajos dinámicos: al mantener presionado el ícono aparecen las últimas rutas, y cada una abre
 * la app con origen y destino listos. pushDynamicShortcut reemplaza el más antiguo al llegar al
 * máximo que permite el launcher.
 */
@Singleton
class AndroidRouteShortcuts @Inject constructor(
    @ApplicationContext private val context: Context,
) : RouteShortcuts {

    override fun publish(origin: Station, destination: Station) {
        val shortcut = ShortcutInfoCompat.Builder(context, "ruta:${origin.id}>${destination.id}")
            .setShortLabel("A ${destination.name}")
            .setLongLabel("${origin.name} → ${destination.name}")
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_route))
            .setIntent(LaunchRequest.OpenRoute(origin.id, destination.id).toIntent(context))
            .setRank(0)
            .build()
        // Un launcher sin soporte de atajos no debe romper el cálculo de la ruta.
        runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
    }

    override fun clear() {
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
    }
}
