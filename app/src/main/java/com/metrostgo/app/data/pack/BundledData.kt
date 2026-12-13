package com.metrostgo.app.data.pack

import com.metrostgo.app.data.catalog.ChileanHolidaysCatalog
import com.metrostgo.app.data.catalog.MetroLinesCatalog
import com.metrostgo.app.data.catalog.MetroStationsCatalog
import com.metrostgo.app.data.catalog.MetroTimetableCatalog
import com.metrostgo.app.domain.model.FareTable
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.repository.MetroDataProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Datos embebidos en el APK: siempre disponibles, sin conexión.
 *
 * Al cambiar los catálogos hay que subir [VERSION] y regenerar `data/metro-pack.json` (ver
 * README). Un test compara ambos para que no se desalineen.
 */
object BundledData {
    /** Forma aaaammddnn: fecha del cambio y un correlativo del día. */
    const val VERSION: Long = 2026121301

    val dataSet: MetroDataSet by lazy {
        MetroDataSet(
            version = VERSION,
            source = MetroDataSet.Source.BUNDLED,
            lines = MetroLinesCatalog.lines,
            stations = MetroStationsCatalog.stations,
            holidays = ChileanHolidaysCatalog.holidays.toSortedMap(),
            holidaysCoveredUntil = ChileanHolidaysCatalog.coveredUntil,
            fares = FareTable.DEFAULT,
            timetable = DataPackCodec.decodeTimetable(
                MetroTimetableCatalog.JSON,
                MetroLinesCatalog.lines,
                MetroStationsCatalog.stations,
            ),
        )
    }
}

/** Proveedor que solo usa los datos embebidos (tests y vistas previas). */
object BundledDataProvider : MetroDataProvider {
    private val state = MutableStateFlow(BundledData.dataSet)
    override val dataSet: StateFlow<MetroDataSet> = state.asStateFlow()
}
