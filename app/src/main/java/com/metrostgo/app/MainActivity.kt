package com.metrostgo.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.presentation.MainViewModel
import com.metrostgo.app.presentation.navigation.LaunchRequest
import com.metrostgo.app.presentation.navigation.MetroApp
import com.metrostgo.app.presentation.theme.MetroStgoTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Pantalla pedida por un atajo o el widget, pendiente de abrir. */
    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Tras rotar la pantalla el intent sigue siendo el mismo: no volver a navegar.
        if (savedInstanceState == null) launchRequest.value = LaunchRequest.from(intent)
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val request by launchRequest.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MetroStgoTheme(darkTheme = dark) {
                MetroApp(launchRequest = request, onLaunchRequestHandled = { launchRequest.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        LaunchRequest.from(intent)?.let { launchRequest.value = it }
    }
}
