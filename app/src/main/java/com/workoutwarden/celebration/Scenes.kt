package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.domain.activityColor
import java.util.Locale
import kotlin.random.Random

// Pure celebration logic, ported from scenes.ts: which crew member celebrates what,
// the SFX word pools (drawn without immediate repetition — in memory, resets on
// restart), captions, week-recap formatting and the "one show at a time" gate.

enum class CharacterId { TARO, MOCHI, NAMI, NAMI_SNOW, CAPI, HAYATE, YAMA }

sealed interface CelebrationEvent

/** Events that show a single character (day / activity). */
sealed interface SceneEvent : CelebrationEvent

data class DayEvent(val sessionName: String) : SceneEvent

data class ActivityEvent(val slug: String, val name: String, val durationMinutes: Int?) : SceneEvent

data class WeekEvent(val weekId: Long) : CelebrationEvent

data class SceneBg(val color: Color, val dot: Color)

data class DayScene(
    val characterId: CharacterId,
    /** null = the character's own background. */
    val bg: SceneBg?,
    val word: String,
    val caption: String,
)

val DAY_CAST: List<CharacterId> = listOf(CharacterId.TARO, CharacterId.MOCHI)

/** Activities with their own character. Any other slug (an activity added later) gets
 * Taro/Mochi on its activity colour — see [ScenePicker.pick]. */
val ACTIVITY_CHARACTER: Map<String, CharacterId> = mapOf(
    "surf" to CharacterId.NAMI,
    "altinha" to CharacterId.CAPI,
    "run" to CharacterId.HAYATE,
    "climb" to CharacterId.YAMA,
    "snowboard" to CharacterId.NAMI_SNOW,
)

val WORDS: Map<CharacterId, List<String>> = mapOf(
    CharacterId.TARO to listOf("ヤッタ!!", "サイコー!!", "カンペキ!!"),
    CharacterId.MOCHI to listOf("ムキムキ!!", "パワー!!", "ドーン!!"),
    CharacterId.NAMI to listOf("スゴイ!!", "サイコー!!", "ヤッタ!!"),
    CharacterId.NAMI_SNOW to listOf("スゴイ!!", "サイコー!!", "ヤッタ!!"),
    CharacterId.CAPI to listOf("ヤバイ!!", "スゴイ!!", "ナイス!!"),
    CharacterId.HAYATE to listOf("ビューン!!", "ハヤイ!!", "ダッシュ!!"),
    CharacterId.YAMA to listOf("テッペン!!", "ヨッシャ!!", "ガンバ!!"),
)

const val BANNER_WORD = "週クリア!!"

/** Every non-ASCII glyph the SFX font subset must contain (the font is cut to exactly
 * this + ASCII). A new word needs its glyphs here *and* a re-subset of the font
 * (scripts/subset-sfx-font.py; SfxFontTest fails until then). */
const val SFX_GLYPHS = "ヤッタサイコーカンペキムパワドスゴバナ週クリア!ビュハダシテヨャガ"

fun <T> pickNoRepeat(pool: List<T>, last: T?, random: () -> Double): T {
    val candidates = if (pool.size > 1 && last != null) pool.filter { it != last } else pool
    return candidates[(random() * candidates.size).toInt().coerceIn(0, candidates.size - 1)]
}

fun fallbackBg(slug: String): SceneBg = activityColor(slug).let { SceneBg(it.bg, it.fg.copy(alpha = 0x55 / 255f)) }

fun dayCaption(sessionName: String): String = "DAY CLEAR · ${sessionName.uppercase(Locale.ROOT)}"

fun activityCaption(name: String, durationMinutes: Int?): String {
    val base = "${name.uppercase(Locale.ROOT)} LOGGED"
    return if (durationMinutes != null) "$base · $durationMinutes MIN" else base
}

class ScenePicker(private val random: () -> Double = { Random.nextDouble() }) {
    private var lastDay: CharacterId? = null
    private val lastWord = HashMap<CharacterId, String>()

    private fun word(id: CharacterId): String =
        pickNoRepeat(WORDS.getValue(id), lastWord[id], random).also { lastWord[id] = it }

    private fun dayCharacter(): CharacterId = pickNoRepeat(DAY_CAST, lastDay, random).also { lastDay = it }

    fun pick(event: SceneEvent): DayScene = when (event) {
        is DayEvent -> dayCharacter().let { id -> DayScene(id, null, word(id), dayCaption(event.sessionName)) }
        is ActivityEvent -> {
            val mapped = ACTIVITY_CHARACTER[event.slug]
            val id = mapped ?: dayCharacter()
            DayScene(
                characterId = id,
                bg = if (mapped != null) null else fallbackBg(event.slug),
                word = word(id),
                caption = activityCaption(event.name, event.durationMinutes),
            )
        }
    }
}

enum class FinishOutcome { UPDATED, DAY, WEEK }

/** What a "Finish Day" / "Update Day" press shows: only a first finish celebrates. */
fun finishOutcome(wasFinished: Boolean, weekFinished: Boolean): FinishOutcome = when {
    wasFinished -> FinishOutcome.UPDATED
    weekFinished -> FinishOutcome.WEEK
    else -> FinishOutcome.DAY
}

data class RecapColumn(val value: String, val label: String)

/** Unknown kcal is omitted — never "~0". */
fun recapColumns(r: WeekRecap): List<RecapColumn> = buildList {
    add(RecapColumn("${r.sessionsDone}/${r.sessionsTotal}", "SESSIONS"))
    add(RecapColumn(r.activityCount.toString(), if (r.activityCount == 1) "ACTIVITY" else "ACTIVITIES"))
    r.kcal?.let { add(RecapColumn("~$it", "KCAL")) }
}

fun weekHeader(r: WeekRecap): String = "WEEK ${r.weekNumber} · ${r.planName.uppercase(Locale.ROOT)}"

/** One show at a time: a second celebrate() while one runs is dropped, not queued. */
class CelebrationGate {
    private var open = false

    fun tryOpen(): Boolean {
        if (open) return false
        open = true
        return true
    }

    fun release() {
        open = false
    }
}
