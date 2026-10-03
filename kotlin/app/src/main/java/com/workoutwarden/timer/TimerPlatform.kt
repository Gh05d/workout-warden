package com.workoutwarden.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.content.ContextCompat
import com.workoutwarden.R

/** Everything the timer needs from Android, as commands (see timerCommands). */
interface TimerPlatform {
    fun startService()

    fun stopService()

    fun scheduleExpiry(atMillis: Long)

    fun cancelExpiry()

    fun startAlarm()

    fun stopAlarm()
}

class AndroidTimerPlatform(
    private val context: Context,
    private val alarm: TimerAlarm = TimerAlarm(context),
) : TimerPlatform {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    override fun startService() = ContextCompat.startForegroundService(context, Intent(context, TimerService::class.java))

    override fun stopService() {
        context.stopService(Intent(context, TimerService::class.java))
    }

    /** Doze belt-and-braces: fires at the end even if the process' tick stalled. */
    override fun scheduleExpiry(atMillis: Long) {
        val pending = expiryIntent(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }

    override fun cancelExpiry() = alarms.cancel(expiryIntent(context))

    override fun startAlarm() = alarm.start()

    override fun stopAlarm() = alarm.stop()
}

internal fun expiryIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
    context,
    0,
    Intent(context, TimerExpiryReceiver::class.java),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** [wait, buzz, wait, buzz, …] — the first element is a wait, so it must be 0. */
val ALARM_PATTERN = longArrayOf(0, 600, 250, 600, 250, 1200)

/** timerSound.ts + TimerSoundModule.kt: timer_done.mp3 once on the ALARM stream (alarm
 * volume, not muted by vibrate mode) plus repeating vibration until [stop]. A broken
 * player never blocks the vibration. */
class TimerAlarm(private val context: Context) {
    private var player: MediaPlayer? = null

    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }

    @Synchronized
    fun start() {
        vibrate()
        if (player != null) return // idempotent
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                context.resources.openRawResourceFd(R.raw.timer_done).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { mp ->
                    synchronized(this@TimerAlarm) { if (player === mp) player = null }
                    mp.release()
                }
                prepare()
                start()
            }
        }.getOrNull()
    }

    @Synchronized
    fun stop() {
        vibrator.cancel()
        val mp = player ?: return
        player = null
        runCatching { if (mp.isPlaying) mp.stop() }
        mp.release()
    }

    private fun vibrate() {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                vibrator.vibrate(VibrationEffect.createWaveform(ALARM_PATTERN, 0), VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    VibrationEffect.createWaveform(ALARM_PATTERN, 0),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
                )
            else ->
                @Suppress("DEPRECATION")
                vibrator.vibrate(ALARM_PATTERN, 0)
        }
    }
}
