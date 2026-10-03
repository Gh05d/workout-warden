package com.workoutwarden.celebration

import com.workoutwarden.AppContainer
import com.workoutwarden.data.getSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** settings key of the in-app sound switch on Home ("1" / "0"). */
const val SOUND_SETTING_KEY = "sound_enabled"

/** The switch defaults to on: nothing stored yet means sound. */
fun soundEnabledFromSetting(value: String?): Boolean = value != "0"

/** The sound + vibration side of the celebrations (RN sound.ts). The only mute is
 * [setEnabled] — the user keeps the phone on vibrate permanently, so the ringer mode
 * deliberately does NOT silence celebrations. Vibration ignores the switch. */
interface CelebrationAudio : CueRunner {
    fun preload(names: List<String>)

    fun setEnabled(on: Boolean)

    /** Tests and builds without a context. */
    object Silent : CelebrationAudio {
        override fun sound(name: String) = Unit

        override fun vibrate(pattern: List<Long>) = Unit

        override fun stopAll() = Unit

        override fun fadeOut(ms: Long) = Unit

        override fun preload(names: List<String>) = Unit

        override fun setEnabled(on: Boolean) = Unit
    }
}

/** App start: decode the clips long before the first show and restore the Home switch. A
 * failing read leaves the sound on — a celebration too loud beats a crash. */
suspend fun restoreCelebrationAudio(container: AppContainer) {
    container.celebrationAudio.preload(ALL_SOUNDS)
    val stored = try {
        container.withDb { getSetting(it, SOUND_SETTING_KEY) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    container.celebrationAudio.setEnabled(soundEnabledFromSetting(stored))
}

/** One show's cues, running on coroutine timers. */
class ShowCues internal constructor(private val cancel: () -> Unit, private val audio: CelebrationAudio) {
    /** Week-finale skip: nothing new starts, what plays keeps playing (RN cancelCues). */
    fun cancelPending() = cancel()

    /** Close (auto, tap, back): nothing new starts and everything still playing stops. */
    fun stop() {
        cancel()
        audio.stopAll()
    }
}

/** Schedules [key]'s cues from 0 via [scheduleShow] (reduced motion = one buzz, no sound). */
fun startShowCues(scope: CoroutineScope, key: CueKey, reducedMotion: Boolean, audio: CelebrationAudio): ShowCues {
    val cancel = scheduleShow(
        key,
        reducedMotion,
        audio,
        setTimer = { delayMs, block ->
            scope.launch {
                delay(delayMs)
                block()
            }
        },
        clearTimer = { job: Job -> job.cancel() },
    )
    return ShowCues(cancel, audio)
}
