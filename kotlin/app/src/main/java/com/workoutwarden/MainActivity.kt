package com.workoutwarden

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.startup.StartupState
import com.workoutwarden.startup.StartupViewModel
import com.workoutwarden.ui.nav.WardenApp
import com.workoutwarden.ui.splash.FullSplash
import com.workoutwarden.ui.startup.StartupErrorScreen
import com.workoutwarden.ui.startup.StartupLoadingScreen
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.theme.WardenTheme

class MainActivity : ComponentActivity() {
    private val startup: StartupViewModel by viewModels {
        StartupViewModel.factory((application as WardenApplication).container::initialize)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // RN: light-content on an ink status bar; the bottom tab bar is ink too.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(WardenColors.ink.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(WardenColors.ink.toArgb()),
        )
        // Only the first Loading holds the system splash; once it is gone, a
        // retry shows StartupLoadingScreen instead.
        splash.setKeepOnScreenCondition { startup.state.value == StartupState.Loading }

        setContent {
            WardenTheme {
                val state by startup.state.collectAsStateWithLifecycle()
                var splashDone by rememberSaveable { mutableStateOf(false) }
                when (val s = state) {
                    StartupState.Loading -> StartupLoadingScreen()
                    is StartupState.Failed -> StartupErrorScreen(s.message, onRetry = startup::retry)
                    StartupState.Ready -> Box(Modifier.fillMaxSize()) {
                        WardenApp((application as WardenApplication).container)
                        if (!splashDone) FullSplash(onFinished = { splashDone = true })
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Recompute the timer from the wall clock when the app comes back.
        (application as WardenApplication).container.timer.refresh()
    }
}
