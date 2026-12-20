package com.metrostgo.app.presentation.navigation

import kotlinx.serialization.Serializable

/** Destinos de navegación con argumentos tipados (Navigation Compose 2.8+). */
@Serializable
data object MapDestination

@Serializable
data class RouteDestination(val originId: String? = null, val destinationId: String? = null)

@Serializable
data object NearbyDestination

@Serializable
data object FareDestination

@Serializable
data object BipDestination

@Serializable
data class StationDestination(val stationId: String)

@Serializable
data object SettingsDestination
