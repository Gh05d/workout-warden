package com.workoutwarden.celebration

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The show on screen (rendered by ui/celebration/CelebrationHost). */
sealed interface ActiveShow {
    data class Day(val scene: DayScene) : ActiveShow

    data class Week(val weekId: Long) : ActiveShow
}

/** RN CelebrationProvider without the UI: one show at a time (a second event while one runs —
 * or is on its way — is dropped, not queued); scenes picked without immediate repeats. */
class Celebrations(
    private val scope: CoroutineScope,
    private val picker: ScenePicker = ScenePicker(),
    /** The activity sheet is still animating out when its save lands; opening the show at
     * once stacks two window transitions. Tune on device. */
    private val activityDelayMs: Long = 350,
) {
    private val gate = CelebrationGate()
    private val _active = MutableStateFlow<ActiveShow?>(null)
    val active: StateFlow<ActiveShow?> = _active.asStateFlow()

    fun celebrate(event: CelebrationEvent) {
        if (!gate.tryOpen()) return
        val show = {
            _active.value = when (event) {
                is WeekEvent -> ActiveShow.Week(event.weekId)
                is SceneEvent -> ActiveShow.Day(picker.pick(event))
            }
        }
        if (event is ActivityEvent && activityDelayMs > 0) {
            scope.launch {
                delay(activityDelayMs)
                show()
            }
        } else {
            show()
        }
    }

    fun close() {
        _active.value = null
        gate.release()
    }
}
