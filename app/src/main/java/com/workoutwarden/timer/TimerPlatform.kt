package com.workoutwarden.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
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

    fun scheduleExpiry(alarm: ExpiryAlarm)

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

    /** Deliberately nothing: TimerService stops itself once it sees IDLE, always after its
     * startForeground(). An explicit stopService() racing a just-dispatched
     * startForegroundService() crashes the app ("did not then call startForeground"). */
    override fun stopService() = Unit

    /** Doze belt-and-braces: fires at the end even if the process' tick stalled. */
    override fun scheduleExpiry(alarm: ExpiryAlarm) {
        val atMillis = alarm.endAtMillis
        val pending = expiryIntent(context, alarm)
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

private const val EXTRA_END_AT = "com.workoutwarden.timer.END_AT"
private const val EXTRA_TARGET = "com.workoutwarden.timer.TARGET"
private const val EXTRA_OWNER = "com.workoutwarden.timer.OWNER"
private const val EXTRA_LABEL = "com.workoutwarden.timer.LABEL"

/** One PendingIntent for the expiry alarm (extras don't count for matching, so cancel
 * finds it without them); [alarm] rides along as extras for a fresh process. */
internal fun expiryIntent(context: Context, alarm: ExpiryAlarm? = null): PendingIntent = PendingIntent.getBroadcast(
    context,
    0,
    Intent(context, TimerExpiryReceiver::class.java).apply {
        if (alarm != null) {
            putExtra(EXTRA_END_AT, alarm.endAtMillis)
            putExtra(EXTRA_TARGET, alarm.target)
            putExtra(EXTRA_OWNER, alarm.ownerKey)
            putExtra(EXTRA_LABEL, alarm.label)
        }
    },
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

/** The timer an expiry alarm carries, or null for an intent without one. */
fun expiryAlarmOf(intent: Intent): ExpiryAlarm? {
    val owner = intent.getStringExtra(EXTRA_OWNER) ?: return null
    if (!intent.hasExtra(EXTRA_END_AT)) return null
    return ExpiryAlarm(intent.getLongExtra(EXTRA_END_AT, 0L), intent.getIntExtra(EXTRA_TARGET, 0), owner, intent.getStringExtra(EXTRA_LABEL))
}

/** [wait, buzz, wait, buzz, …] — the first element is a wait, so it must be 0. */
val ALARM_PATTERN = longArrayOf(0, 600, 250, 600, 250, 1200)

/** timerSound.ts + TimerSoundModule.kt: timer_done.mp3 once on the ALARM stream (alarm
 * volume, not muted by vibrate mode) plus repeating vibration until [stop]. A broken
 * player never blocks the vibration. */
class TimerAlarm(private val context: Context) {
    private var player: MediaPlayer? = null

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val audio = context.getSystemService(AudioManager::class.java)

    /** Music etc. ducks while the clip plays (transient: it comes back by itself). */
    private val focus: AudioFocusRequest? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        } else {
            null
        }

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
        requestFocus()
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attributes)
                context.resources.openRawResourceFd(R.raw.timer_done).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setOnCompletionListener { mp ->
                    synchronized(this@TimerAlarm) {
                        if (player === mp) {
                            player = null
                            abandonFocus()
                        }
                    }
                    mp.release()
                }
                prepare()
                start()
            }
        }.getOrNull()
        if (player == null) abandonFocus()
    }

    @Synchronized
    fun stop() {
        vibrator.cancel()
        val mp = player ?: return
        player = null
        runCatching { if (mp.isPlaying) mp.stop() }
        mp.release()
        abandonFocus()
    }

    private fun requestFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focus != null) {
                audio.requestAudioFocus(focus)
            } else {
                @Suppress("DEPRECATION")
                audio.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonFocus() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focus != null) {
                audio.abandonAudioFocusRequest(focus)
            } else {
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(null)
            }
        }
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
