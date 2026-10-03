package com.workoutwarden.ui.splash

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SplashSequenceTest {
    @Test
    fun `image fades in, holds, then the whole splash fades out`() = runTest {
        val events = mutableListOf<String>()
        runSplashSequence(
            fadeInImage = { ms ->
                events += "in:$ms@$currentTime"
                delay(ms.toLong())
            },
            fadeOutSplash = { ms ->
                events += "out:$ms@$currentTime"
                delay(ms.toLong())
            },
        )
        // Same choreography as Splash.tsx: 750 fade-in, 750 minimum hold, 750 fade-out.
        assertEquals(listOf("in:750@0", "out:750@1500"), events)
        assertEquals(2250L, currentTime)
    }
}
