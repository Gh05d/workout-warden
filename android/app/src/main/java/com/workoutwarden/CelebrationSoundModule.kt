package com.workoutwarden

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray

/**
 * Short celebration clips (voices + SFX) via SoundPool on the media stream.
 * Silent unless the ringer mode is Normal. Clips are res/raw/cel_* files
 * fetched by scripts/fetch-celebration-sounds.sh and never committed, so
 * they're resolved by name at runtime — a missing clip is just silence and
 * the app still builds without them.
 */
class CelebrationSoundModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

  // Guarded by `this`: @ReactMethod calls run on the NativeModulesQueue
  // thread, SoundPool's load-complete listener on another one.
  private var pool: SoundPool? = null
  private val soundIds = HashMap<String, Int>()
  private val loaded = HashSet<Int>()
  private val streams = ArrayList<Int>()

  override fun getName(): String = NAME

  @Synchronized
  private fun ensurePool(): SoundPool {
    pool?.let { return it }
    val p = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
        .build()
    p.setOnLoadCompleteListener { _, sampleId, status ->
      synchronized(this) { if (status == 0) loaded.add(sampleId) }
    }
    pool = p
    return p
  }

  // getIdentifier is deliberate: the clips are optional (not in git), so a
  // compile-time R.raw reference would break fresh clones.
  @SuppressLint("DiscouragedApi")
  @ReactMethod
  @Synchronized
  fun preload(names: ReadableArray) {
    val p = ensurePool()
    val ctx = reactApplicationContext
    for (i in 0 until names.size()) {
      val name = names.getString(i) ?: continue
      if (soundIds.containsKey(name)) continue
      val res = ctx.resources.getIdentifier(name, "raw", ctx.packageName)
      if (res == 0) continue
      soundIds[name] = p.load(ctx, res, 1)
    }
  }

  @ReactMethod
  @Synchronized
  fun play(name: String) {
    val audio =
        reactApplicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
    val p = pool ?: return
    val id = soundIds[name] ?: return
    if (id !in loaded) return
    val stream = p.play(id, 1f, 1f, 1, 0, 1f)
    if (stream == 0) return
    streams.add(stream)
    if (streams.size > MAX_TRACKED) streams.removeAt(0)
  }

  @ReactMethod
  @Synchronized
  fun stopAll() {
    val p = pool ?: return
    for (s in streams) p.stop(s)
    streams.clear()
  }

  companion object {
    const val NAME = "CelebrationSound"
    private const val MAX_STREAMS = 6
    private const val MAX_TRACKED = 32
  }
}
