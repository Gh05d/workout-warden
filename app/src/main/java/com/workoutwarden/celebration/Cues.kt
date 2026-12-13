package com.workoutwarden.celebration

// Sound + vibration choreography of the celebrations
// (docs/superpowers/specs/2026-09-26-celebration-sound-design.md), ported from cues.ts.
// Clip names are res/raw resources listed in scripts/celebration-sounds.txt (fetched,
// never committed); swapping a clip = this table + the manifest (CuesTest keeps both
// in sync). Vibration patterns start with 0: the first element is a wait.

data class Cue(
    val at: Long,
    val sound: String? = null,
    val vibrate: List<Long>? = null,
    val stopAll: Boolean = false,
    /** Fade every playing clip out over this many ms, then stop it. */
    val fadeOut: Long? = null,
)

enum class CueKey {
    TARO,
    MOCHI,
    NAMI,
    NAMI_SNOW,
    CAPI,
    HAYATE,
    YAMA,
    WEEK,
    ;

    companion object {
        fun of(id: CharacterId): CueKey = valueOf(id.name)
    }
}

private val P2 = DayShow.P2.toLong()

/** Clips longer than the show fade out with the visual fade instead of being chopped
 * mid-word when the overlay closes (Taro's cry runs ~1.4 s past it). */
private val FADE = Cue(at = DayShow.FADE_START.toLong(), fadeOut = (DayShow.DURATION - DayShow.FADE_START).toLong())

val CUES: Map<CueKey, List<Cue>> = mapOf(
    CueKey.TARO to listOf(
        Cue(0, sound = "cel_kira1"),
        Cue(P2, sound = "cel_line_girl1_yattaa1"),
        Cue(P2, sound = "cel_drum_japanese1", vibrate = listOf(0, 60, 50, 60, 50, 60, 50, 60, 50, 60, 50, 250)),
        Cue(1700, sound = "cel_line_girl1_ueeen1"),
        Cue(1900, sound = "cel_teardrop1"),
        FADE,
    ),
    CueKey.MOCHI to listOf(
        Cue(0, sound = "cel_jean1"),
        Cue(P2, sound = "cel_mens_katsu1"),
        Cue(P2, sound = "cel_gong_played1", vibrate = listOf(0, 70, 90, 140, 300, 70, 90, 140)),
        Cue(1900, sound = "cel_mens_yeah1"),
        FADE,
    ),
    CueKey.NAMI to listOf(
        Cue(0, sound = "cel_koto_glissando1"),
        Cue(P2, sound = "cel_mens_yahoo1", vibrate = listOf(0, 30, 40, 40, 30, 60)),
        Cue(1984, sound = "cel_doon1", vibrate = listOf(0, 120)),
        Cue(2048, sound = "cel_eye_shine1"),
        Cue(2100, sound = "cel_line_girl1_wow1"),
        FADE,
    ),
    // Same ride, same clips.
    CueKey.NAMI_SNOW to listOf(
        Cue(0, sound = "cel_koto_glissando1"),
        Cue(P2, sound = "cel_mens_yahoo1", vibrate = listOf(0, 30, 40, 40, 30, 60)),
        Cue(1984, sound = "cel_doon1", vibrate = listOf(0, 120)),
        Cue(2048, sound = "cel_eye_shine1"),
        Cue(2100, sound = "cel_line_girl1_wow1"),
        FADE,
    ),
    CueKey.CAPI to listOf(
        Cue(0, sound = "cel_shakuhachi1"),
        // The zen flute cuts off the instant Capi loses it.
        Cue(P2 - 6, stopAll = true),
        Cue(P2, sound = "cel_kotsudumi1"),
        Cue(P2, sound = "cel_air_horn1", vibrate = listOf(0, 90, 60, 90, 120, 400)),
        Cue(1500, sound = "cel_line_girl1_gyaaa1"),
        FADE,
    ),
    // Crew 2 reuses existing clips for now; own Hayate/Yama clips are an open carry-over
    // (add them to scripts/celebration-sounds.txt and here).
    CueKey.HAYATE to listOf(
        Cue(0, sound = "cel_kotsudumi1"),
        Cue(P2, sound = "cel_doon1", vibrate = listOf(0, 40, 30, 40, 30, 40, 30, 140)),
        Cue(P2, sound = "cel_mens_yahoo1"),
        Cue(1700, sound = "cel_kira1"),
        FADE,
    ),
    CueKey.YAMA to listOf(
        Cue(0, sound = "cel_hyoushigi1"),
        Cue(P2, sound = "cel_gong_played1", vibrate = listOf(0, 90, 60, 90, 60, 300)),
        Cue(P2, sound = "cel_mens_katsu1"),
        Cue(1800, sound = "cel_people_stadium_cheer1"),
        FADE,
    ),
    CueKey.WEEK to listOf(Cue(0, sound = "cel_hyoushigi1")) +
        listOf(350L, 700L, 1050L, 1400L).map { Cue(it, sound = "cel_drum_japanese2", vibrate = listOf(0, 50)) } +
        listOf(
            Cue(2200, sound = "cel_gong_played2"),
            Cue(2200, sound = "cel_people_stadium_cheer1", vibrate = listOf(0, 40, 60, 80, 60, 120, 60, 400)),
            Cue(2350, sound = "cel_line_girl1_banzai1"),
        ),
)

/** Reduced motion: no sound, one buzz. */
val REDUCED_CUES: List<Cue> = listOf(Cue(0, vibrate = listOf(0, 80)))

val ALL_SOUNDS: List<String> = CUES.values.flatten().mapNotNull { it.sound }.distinct()

interface CueRunner {
    fun sound(name: String)
    fun vibrate(pattern: List<Long>)
    fun stopAll()
    fun fadeOut(ms: Long)
}

/** Schedules every cue with `at >= fromT` at `at - fromT` ms via [setTimer]; returns a
 * cancel function (idempotent). Within one cue: stopAll, sound, vibrate, fadeOut. */
fun <H> scheduleCues(
    cues: List<Cue>,
    fromT: Long,
    run: CueRunner,
    setTimer: (delayMs: Long, block: () -> Unit) -> H,
    clearTimer: (H) -> Unit,
): () -> Unit {
    val handles = cues.filter { it.at >= fromT }.map { c ->
        setTimer(c.at - fromT) {
            if (c.stopAll) run.stopAll()
            c.sound?.let(run::sound)
            c.vibrate?.let(run::vibrate)
            c.fadeOut?.let(run::fadeOut)
        }
    }
    return { handles.forEach(clearTimer) }
}

/** The sound/vibration side of one show — what the Phase 5 renderer calls. Reduced
 * motion plays REDUCED_CUES (one buzz, no sound); every show is scheduled from 0, as in
 * RN. effectiveT pins only the *pose* a reduced-motion show renders, never the cue
 * clock: scheduling from the pinned pose would drop the only cue. */
fun <H> scheduleShow(
    key: CueKey,
    reducedMotion: Boolean,
    run: CueRunner,
    setTimer: (delayMs: Long, block: () -> Unit) -> H,
    clearTimer: (H) -> Unit,
): () -> Unit = scheduleCues(if (reducedMotion) REDUCED_CUES else CUES.getValue(key), 0, run, setTimer, clearTimer)
