package com.workoutwarden.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.workoutwarden.WardenApplication

/** Notification buttons → the same controller methods the in-app buttons call. */
fun handleTimerAction(controller: TimerController, action: String?) {
    when (action) {
        TimerAction.PAUSE.intentAction -> controller.pause()
        TimerAction.RESUME.intentAction -> controller.resume()
        TimerAction.RESTART.intentAction -> controller.restart()
        TimerAction.STOP.intentAction -> controller.stop()
    }
}

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        handleTimerAction((context.applicationContext as WardenApplication).container.timer, intent.action)
}

/** The exact alarm at the timer's end (Doze path; after a process death it also carries
 * the timer back — see TimerController.onExpiryAlarm). */
class TimerExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        (context.applicationContext as WardenApplication).container.timer.onExpiryAlarm(expiryAlarmOf(intent))
}
