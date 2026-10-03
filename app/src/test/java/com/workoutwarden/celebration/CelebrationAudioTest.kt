package com.workoutwarden.celebration

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.R
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.setSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CelebrationAudioTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a loaded clip plays while the switch is on, never while it is off`() {
        // Review focus 3. timer_done stands in for a fetched cel_* clip (those aren't in git).
        val audio = SoundPoolCelebrationAudio(ctx) { if (it == "cel_kira1") R.raw.timer_done else 0 }
        audio.preload(listOf("cel_kira1", "cel_missing"))
        val pool = shadowOf(audio.poolForTest!!)
        pool.notifyResourceLoaded(R.raw.timer_done, true)
        shadowOf(Looper.getMainLooper()).idle()
        audio.sound("cel_kira1")
        assertTrue(pool.wasResourcePlayed(R.raw.timer_done))
        pool.clearPlayed()
        audio.setEnabled(false)
        audio.sound("cel_kira1")
        assertFalse(pool.wasResourcePlayed(R.raw.timer_done))
        audio.sound("cel_missing") // a clip that was never fetched is silence, not a crash
    }

    @Test
    fun `the switch defaults to on and reads the stored flag`() {
        assertTrue(soundEnabledFromSetting(null))
        assertFalse(soundEnabledFromSetting("0"))
        assertTrue(soundEnabledFromSetting("1"))
    }

    private fun container(name: String, audio: CelebrationAudio): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = Dispatchers.Unconfined, celebrationAudio = audio).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `app start preloads every clip and restores the stored switch`() {
        val audio = RecordingAudio()
        val c = container("audio-off.db", audio)
        setSetting(c.db, SOUND_SETTING_KEY, "0")
        runBlocking { restoreCelebrationAudio(c) }
        assertEquals(listOf("preload:${ALL_SOUNDS.size}", "enabled:false"), audio.events)
    }

    @Test
    fun `nothing stored means sound on`() {
        val audio = RecordingAudio()
        runBlocking { restoreCelebrationAudio(container("audio-default.db", audio)) }
        assertTrue(audio.enabled)
    }
}
