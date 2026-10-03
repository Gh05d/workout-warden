package com.workoutwarden.celebration

/** Records what a show asks of the audio, in order. Honors the switch like the real one. */
class RecordingAudio : CelebrationAudio {
    val events = mutableListOf<String>()
    var enabled = true
        private set

    override fun sound(name: String) {
        if (enabled) events += "sound:$name"
    }

    override fun vibrate(pattern: List<Long>) {
        events += "vibrate:$pattern"
    }

    override fun stopAll() {
        events += "stopAll"
    }

    override fun fadeOut(ms: Long) {
        events += "fadeOut:$ms"
    }

    override fun preload(names: List<String>) {
        events += "preload:${names.size}"
    }

    override fun setEnabled(on: Boolean) {
        enabled = on
        events += "enabled:$on"
    }
}
