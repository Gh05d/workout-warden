package com.workoutwarden.ui.splash

import kotlinx.coroutines.delay

object SplashTiming {
    const val FADE_IN_MS = 750
    const val HOLD_MS = 750L
    const val FADE_OUT_MS = 750
}

/**
 * Choreography of the full-screen splash, ported from Splash.tsx: the image
 * fades in, stays at least [SplashTiming.HOLD_MS], then the whole splash fades
 * out over the app. Kept free of Compose so the timing is unit-testable; the
 * system splash has already waited for the startup gate when this runs.
 */
suspend fun runSplashSequence(
    fadeInImage: suspend (durationMs: Int) -> Unit,
    fadeOutSplash: suspend (durationMs: Int) -> Unit,
) {
    fadeInImage(SplashTiming.FADE_IN_MS)
    delay(SplashTiming.HOLD_MS)
    fadeOutSplash(SplashTiming.FADE_OUT_MS)
}
