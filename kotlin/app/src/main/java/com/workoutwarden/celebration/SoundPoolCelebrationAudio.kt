package com.workoutwarden.celebration

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.annotation.VisibleForTesting

/**
 * Short celebration clips (voices + SFX) via SoundPool on the media stream (USAGE_GAME).
 * Clips are res/raw/cel_* files fetched by kotlin/scripts/fetch-celebration-sounds.sh and
 * never committed, so they're resolved by name at runtime ([resolve], default getIdentifier)
 * — a missing clip is just silence and the app still builds without them.
 */
@SuppressLint("DiscouragedApi")
class SoundPoolCelebrationAudio(
    private val context: Context,
    private val resolve: (String) -> Int = { context.resources.getIdentifier(it, "raw", context.packageName) },
) : CelebrationAudio {
    // Guarded by `this`: callers run on the main thread, the load-complete listener and the
    // fade steps too — the lock is defence in depth.
    private var pool: SoundPool? = null
    private val soundIds = HashMap<String, Int>()
    private val loaded = HashSet<Int>()
    private val streams = ArrayList<Int>()
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var enabled = true

    @get:VisibleForTesting
    internal val poolForTest: SoundPool? get() = pool

    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    @Synchronized
    private fun ensurePool(): SoundPool {
        pool?.let { return it }
        val p = SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        p.setOnLoadCompleteListener { _, sampleId, status ->
            synchronized(this) { if (status == 0) loaded.add(sampleId) }
        }
        pool = p
        return p
    }

    @Synchronized
    override fun preload(names: List<String>) {
        val p = ensurePool()
        for (name in names) {
            if (soundIds.containsKey(name)) continue
            val res = resolve(name)
            if (res == 0) continue
            soundIds[name] = p.load(context, res, 1)
        }
    }

    override fun setEnabled(on: Boolean) {
        enabled = on
        if (!on) stopAll()
    }

    @Synchronized
    override fun sound(name: String) {
        if (!enabled) return
        val p = pool ?: return
        val id = soundIds[name] ?: return
        if (id !in loaded) return
        val stream = p.play(id, 1f, 1f, 1, 0, 1f)
        if (stream == 0) return
        streams.add(stream)
        if (streams.size > MAX_TRACKED) streams.removeAt(0)
    }

    override fun vibrate(pattern: List<Long>) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern.toLongArray(), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern.toLongArray(), -1)
            }
        }
    }

    @Synchronized
    override fun stopAll() {
        val p = pool ?: return
        for (s in streams) p.stop(s)
        streams.clear()
    }

    /** Steps every playing stream's volume down to 0 over [ms], then stops it — the audio
     * fades with the visual fade instead of clips being chopped mid-word at close. */
    @Synchronized
    override fun fadeOut(ms: Long) {
        val p = pool ?: return
        val fading = ArrayList(streams)
        if (fading.isEmpty()) return
        val stepMs = (ms / FADE_STEPS).coerceAtLeast(1)
        for (i in 1..FADE_STEPS) {
            val volume = 1f - i.toFloat() / FADE_STEPS
            handler.postDelayed(
                {
                    synchronized(this) {
                        for (s in fading) if (i == FADE_STEPS) p.stop(s) else p.setVolume(s, volume, volume)
                        if (i == FADE_STEPS) streams.removeAll(fading.toSet())
                    }
                },
                stepMs * i,
            )
        }
    }

    private companion object {
        const val MAX_STREAMS = 6
        const val MAX_TRACKED = 32
        const val FADE_STEPS = 10
    }
}
