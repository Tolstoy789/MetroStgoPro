package com.metrostgo.app.domain.model

/** Tema de la app. */
enum class ThemeMode(val label: String) {
    SYSTEM("Según el sistema"),
    LIGHT("Claro"),
    DARK("Oscuro"),
}

/** Preferencias del usuario guardadas en DataStore. */
data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val expressMode: ExpressMode = ExpressMode.AUTO,
    val transferPenaltyMinutes: Double = RouteOptions.DEFAULT_TRANSFER_PENALTY,
    val fareProfile: FareProfile = FareProfile.ADULTO,
    val alertStopsBefore: Int = 1,
    val alertVibrate: Boolean = true,
    val showFutureLines: Boolean = true,
    /** Mapa esquemático (tramos a 45°/90°) en vez de las posiciones geográficas. */
    val schematicMap: Boolean = true,
    /** Buscar datos de la red nuevos al abrir la app (a lo más una vez al día). */
    val autoUpdateData: Boolean = true,
    /** Corregir la alerta de bajada con las paradas que detecta el acelerómetro (beta). */
    val detectStops: Boolean = false,
) {
    val routeOptions: RouteOptions
        get() = RouteOptions(expressMode = expressMode, transferPenaltyMinutes = transferPenaltyMinutes)
}
