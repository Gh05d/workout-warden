package com.workoutwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun `debug build lives next to the RN app`() {
        // Unit tests run against the debug variant: the .kt suffix keeps the
        // RN app (com.workoutwarden) and its warden.db untouched.
        assertEquals("com.workoutwarden.kt", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `version is above the last RN release`() {
        // RN shipped versionCode 40; the cutover install must be an upgrade.
        assertTrue("versionCode ${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 40)
    }
}
