package com.workoutwarden.ui.celebration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.celebration.ActiveShow
import com.workoutwarden.celebration.reducedMotion
import com.workoutwarden.celebration.restoreCelebrationAudio
import com.workoutwarden.ui.nav.LocalAppContainer

/** Shows the active celebration in a full-screen, transparent Dialog: a window of its own,
 * so it sits above open sheets and the session-detail screen (RN: a transparent Modal). */
@Composable
fun CelebrationHost() {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { restoreCelebrationAudio(container) }
    // Frames stop in the background but the cue timers wouldn't: clips would play to an
    // invisible show that then closes on its first frame back. End it instead.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (container.celebrations.active.value != null) container.celebrations.close()
    }
    val active by container.celebrations.active.collectAsStateWithLifecycle()
    val show = active ?: return
    val reduced = remember(show) { reducedMotion(context) }
    Dialog(
        onDismissRequest = container.celebrations::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Our own backdrop (60 % ink / the ink page) — not the platform dim.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.let { w -> SideEffect { w.setDimAmount(0f) } }
        when (show) {
            is ActiveShow.Day -> DayCelebration(show.scene, reduced, container.celebrations::close)
            is ActiveShow.Week -> WeekFinale(show.weekId, reduced, container.celebrations::close)
        }
    }
}
