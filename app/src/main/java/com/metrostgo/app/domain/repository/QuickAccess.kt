package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.NearbyStation
import com.metrostgo.app.domain.model.Station

/** Atajos del ícono de la app (mantener presionado) hacia las rutas usadas. */
interface RouteShortcuts {
    /** Agrega o actualiza el atajo de la ruta [origin] → [destination] como el más reciente. */
    fun publish(origin: Station, destination: Station)

    /** Quita los atajos de rutas, por ejemplo al borrar las búsquedas recientes. */
    fun clear()
}

/** Widget de pantalla de inicio con la estación más cercana. */
interface NearestStationPublisher {
    /** Guarda la estación más cercana recién calculada y refresca el widget. */
    fun publish(nearest: NearbyStation, lineColorArgb: Long?)
}
