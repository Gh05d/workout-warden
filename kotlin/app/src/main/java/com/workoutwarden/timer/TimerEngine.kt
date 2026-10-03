package com.workoutwarden.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Applies the platform side of every state change: diff → commands → platform. A
 * failing command (FGS start refused, notifications denied, no exact alarms) is logged
 * and skipped — the in-app timer and the alarm must keep working without it. */
class TimerEngine(private val controller: TimerController, private val platform: TimerPlatform) {
    fun start(scope: CoroutineScope): Job = scope.launch {
        var previous = controller.state.value
        controller.state.collect { current ->
            for (command in timerCommands(previous, current)) {
                // System.err, not android.util.Log: lands in logcat on the device and keeps this class JVM-testable.
                runCatching { execute(command) }.onFailure { System.err.println("TimerEngine: $command failed: $it") }
            }
            previous = current
        }
    }

    private fun execute(command: TimerCommand) = when (command) {
        TimerCommand.StartService -> platform.startService()
        TimerCommand.StopService -> platform.stopService()
        is TimerCommand.ScheduleExpiry -> platform.scheduleExpiry(command.atMillis)
        TimerCommand.CancelExpiry -> platform.cancelExpiry()
        TimerCommand.StartAlarm -> platform.startAlarm()
        TimerCommand.StopAlarm -> platform.stopAlarm()
    }
}
