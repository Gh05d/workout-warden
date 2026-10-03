package com.workoutwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildSmokeTest {
    @Test
    fun `no build sits on the RN package before the cutover`() {
        // Runs for both variants (testDebugUnitTest + testReleaseUnitTest).
        // A release APK on com.workoutwarden would install over the RN app, and
        // going back (versionCode 41 → 40) means uninstalling = losing warden.db.
        // Only the Phase 6 build (-Pcutover) may target the real package.
        if (!BuildConfig.CUTOVER) {
            assertEquals("com.workoutwarden.kt", BuildConfig.APPLICATION_ID)
        }
    }

    @Test
    fun `version is above the last RN release`() {
        // RN shipped versionCode 40; the cutover install must be an upgrade.
        assertTrue("versionCode ${BuildConfig.VERSION_CODE}", BuildConfig.VERSION_CODE > 40)
    }
}
