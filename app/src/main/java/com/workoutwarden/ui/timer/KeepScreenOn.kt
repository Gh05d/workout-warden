package com.workoutwarden.ui.timer

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.workoutwarden.R
import com.workoutwarden.timer.KeepAwakeCounter

/** FLAG_KEEP_SCREEN_ON while composed (useKeepAwake). Ref-counted per window view, so
 * one of several timer cards leaving doesn't turn it off for the others. */
@Composable
fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        val counter = view.keepAwakeCounter()
        if (counter.acquire()) view.keepScreenOn = true
        onDispose { if (counter.release()) view.keepScreenOn = false }
    }
}

private fun View.keepAwakeCounter(): KeepAwakeCounter =
    (getTag(R.id.keep_awake_counter) as? KeepAwakeCounter) ?: KeepAwakeCounter().also { setTag(R.id.keep_awake_counter, it) }
