package com.workoutwarden

import android.app.Application
import com.workoutwarden.celebration.SoundPoolCelebrationAudio
import com.workoutwarden.data.WardenDb
import com.workoutwarden.timer.AndroidTimerPlatform
import com.workoutwarden.timer.TimerEngine
import com.workoutwarden.timer.startOnMainThread

class WardenApplication : Application() {
    val container: AppContainer by lazy { AppContainer(WardenDb(this), celebrationAudio = SoundPoolCelebrationAudio(this)) }

    override fun onCreate() {
        super.onCreate()
        // Service, exact alarm and alarm sound follow the timer state from here on.
        TimerEngine(container.timer, AndroidTimerPlatform(this)).startOnMainThread()
    }
}
