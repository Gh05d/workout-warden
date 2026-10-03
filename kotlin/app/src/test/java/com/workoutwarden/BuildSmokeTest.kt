package com.workoutwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun `release is the real app, debug lives next to it`() {
        // Runs for both variants (testDebugUnitTest + testReleaseUnitTest). A debug build on
        // com.workoutwarden would replace the real app with a debuggable dev copy; a release
        // build on .kt would never reach the user's data.
        val expected = if (BuildConfig.DEBUG) "com.workoutwarden.kt" else "com.workoutwarden"
        assertEquals(expected, BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `version is above the last RN release`() {
        // RN shipped versionCode 40; every install over com.workoutwarden must be an upgrade —
        // a downgrade means uninstalling = losing warden.db.
        assertTrue("versionCode ${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 40)
    }
}
