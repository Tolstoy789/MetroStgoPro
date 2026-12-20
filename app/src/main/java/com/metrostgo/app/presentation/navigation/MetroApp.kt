package com.metrostgo.app.presentation.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.metrostgo.app.presentation.bip.BipScreen
import com.metrostgo.app.presentation.fare.FareScreen
import com.metrostgo.app.presentation.map.MapScreen
import com.metrostgo.app.presentation.nearby.NearbyScreen
import com.metrostgo.app.presentation.route.RouteScreen
import com.metrostgo.app.presentation.settings.SettingsScreen
import com.metrostgo.app.presentation.station.StationDetailScreen
import kotlin.reflect.KClass

private data class TopLevelTab(val label: String, val icon: ImageVector, val route: Any, val routeClass: KClass<*>)

private val tabs = listOf(
    TopLevelTab("Mapa", Icons.Filled.Map, MapDestination, MapDestination::class),
    TopLevelTab("Ruta", Icons.Filled.Route, RouteDestination(), RouteDestination::class),
    TopLevelTab("Cercanas", Icons.Filled.NearMe, NearbyDestination, NearbyDestination::class),
    TopLevelTab("Tarifas", Icons.Filled.Payments, FareDestination, FareDestination::class),
    TopLevelTab("bip!", Icons.Filled.CreditCard, BipDestination, BipDestination::class),
)

/**
 * Raíz de la UI: barra de navegación inferior y grafo de pantallas.
 *
 * @param launchRequest pantalla pedida por un atajo del ícono o el widget; se abre una vez y se
 * avisa con [onLaunchRequestHandled].
 */
@Composable
fun MetroApp(
    navController: NavHostController = rememberNavController(),
    launchRequest: LaunchRequest? = null,
    onLaunchRequestHandled: () -> Unit = {},
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val openStation: (String) -> Unit = { navController.navigate(StationDestination(it)) }
        val routeFrom: (String) -> Unit = { navController.navigate(RouteDestination(originId = it)) { launchSingleTop = true } }
        val routeTo: (String) -> Unit = { navController.navigate(RouteDestination(destinationId = it)) { launchSingleTop = true } }

        NavHost(
            navController = navController,
            startDestination = MapDestination,
            // La barra superior de cada pantalla ya maneja la barra de estado.
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding()),
        ) {
            composable<MapDestination> {
                MapScreen(
                    onOpenStation = openStation,
                    onRouteFrom = routeFrom,
                    onRouteTo = routeTo,
                    onOpenSettings = { navController.navigate(SettingsDestination) },
                )
            }
            composable<RouteDestination> { RouteScreen(onOpenStation = openStation) }
            composable<NearbyDestination> { NearbyScreen(onOpenStation = openStation, onRouteFrom = routeFrom) }
            composable<FareDestination> { FareScreen() }
            composable<BipDestination> { BipScreen() }
            composable<StationDestination> {
                StationDetailScreen(
                    onBack = { navController.popBackStack() },
                    onRouteFrom = routeFrom,
                    onRouteTo = routeTo,
                )
            }
            composable<SettingsDestination> { SettingsScreen(onBack = { navController.popBackStack() }) }
        }

        // Va después del NavHost para que el grafo ya esté armado al navegar.
        LaunchedEffect(launchRequest) {
            val request = launchRequest ?: return@LaunchedEffect
            val target: Any = when (request) {
                is LaunchRequest.OpenRoute -> RouteDestination(request.originId, request.destinationId)
                LaunchRequest.OpenNearby -> NearbyDestination
            }
            // Entrada nueva (sin singleTop): así la pantalla toma el origen y destino del atajo.
            navController.navigate(target) {
                popUpTo(navController.graph.findStartDestination().id)
            }
            onLaunchRequestHandled()
        }
    }
}
