package com.workoutwarden.celebration

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReducedMotionTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `Remove animations means reduced motion`() {
        // Review focus 4.
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(reducedMotion(ctx))
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertFalse(reducedMotion(ctx))
    }
}
