package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.characters.MOCHI
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.TARO
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// Static + timed layers of the week finale (finaleArt.ts) and the panel layout of
// FinalePanels.tsx. Page space is 300×640, scaled to the screen by WeekFinale.

const val PAGE_W = 300.0
const val PAGE_H = 640.0
val BANNER_BAR = rect(-60, 262, 420, 104)
const val BANNER_SUB = "W E E K   C L E A R"

private val PAGE = rect(0, 0, PAGE_W, PAGE_H)
private val FLASH_IN = listOf(seg(0, 500, 1, 0, EASE_OUT))
private val FLASH2_IN = listOf(
    seg(WeekShow.BANNER_T0, WeekShow.BANNER_T0, 0, 0.95),
    seg(WeekShow.BANNER_T0, WeekShow.BANNER_T0 + 350, 0.95, 0, EASE_OUT),
)
private val DIM_IN = listOf(seg(WeekShow.DIM_T0, WeekShow.DIM_T0 + 400, 0, 0.45, EASE_OUT))

val PAGE_BG = Layer(shapes = listOf(Shape(PAGE, fill = INK)))
val DIM = Layer(shapes = listOf(Shape(PAGE, fill = INK)), anim = { t, _ -> LayerState(opacity = track(DIM_IN, t)) })
val FLASH = Layer(shapes = listOf(Shape(PAGE, fill = WHITE)), anim = { t, _ -> LayerState(opacity = track(FLASH_IN, t)) })
val FLASH2 = Layer(shapes = listOf(Shape(PAGE, fill = WHITE)), anim = { t, _ -> LayerState(opacity = track(FLASH2_IN, t)) })

/** Deterministic LCG so the confetti layout is stable across renders (exact like the JS
 * version: every product stays below 2^53). */
private fun lcg(seed: Long): () -> Double {
    var s = seed % 4294967296L
    return {
        s = (s * 1664525L + 1013904223L) % 4294967296L
        s / 4294967296.0
    }
}

private val CONFETTI_COLORS = listOf(0xFFFF9800, 0xFFFFFFFF, 0xFF111111, 0xFFE53935, 0xFF4FC3F7, 0xFFFFEB3B, 0xFF66BB6A).map { Color(it) }

val CONFETTI: List<Layer> = run {
    val r = lcg(7)
    List(46) { i ->
        val x = r() * PAGE_W
        val dur = 1800 + r() * 1600
        val delay = WeekShow.CONFETTI_T0 + r() * 1200
        val dx = r() * 80 - 40
        val spin = r() * 900 - 450
        val d = if (i % 3 == 0) polygon(listOf(x to -6.0, x + 6 to 5.0, x - 6 to 5.0)) else rect(x - 5, -3, 10, 6)
        Layer(
            shapes = listOf(Shape(d, fill = CONFETTI_COLORS[i % CONFETTI_COLORS.size], stroke = INK, sw = 1.5)),
            anim = { t, _ ->
                if (t < delay) {
                    LayerState(opacity = 0.0)
                } else {
                    val p = ((t - delay) % dur) / dur
                    LayerState(tx = dx * p, ty = -40 + 740 * p, rot = spin * p, ox = x, oy = 0.0)
                }
            },
        )
    }
}

/** MEET = whole character visible (wide panels); SLICE = fill (tall panels). */
enum class PanelFit { MEET, SLICE }

data class PanelSpec(val def: CharacterDef, val word: String, val fit: PanelFit, val rot: Double, val pts: List<Pair<Number, Number>>)

data class Panel(
    val spec: PanelSpec,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val sc: Double,
    val x0: Double,
    val y0: Double,
    val cx: Double,
    val cy: Double,
    val outline: String,
    val dotsPath: String,
)

fun layoutPanel(p: PanelSpec): Panel {
    val xs = p.pts.map { it.first.toDouble() }
    val ys = p.pts.map { it.second.toDouble() }
    val x = xs.min()
    val y = ys.min()
    val w = xs.max() - x
    val h = ys.max() - y
    val sc = (if (p.fit == PanelFit.MEET) min(w, h) else max(w, h)) / 240
    val x0 = x + (w - 240 * sc) / 2
    val y0 = y + (h - 240 * sc) / 2
    // Continue the character's 10-unit dot grid outside its 240² viewport.
    val step = 10 * sc
    val dx = x0 - ceil((x0 - x) / step) * step
    val dy = y0 - ceil((y0 - y) / step) * step
    return Panel(p, x, y, w, h, sc, x0, y0, x + w / 2, y + h / 2, polygon(p.pts), dots(dx, dy, w + 2 * step, h + 2 * step, step, 2.2 * sc))
}

val PANELS: List<Panel> = listOf(
    PanelSpec(TARO, WORDS.getValue(CharacterId.TARO)[0], PanelFit.MEET, -6.0, listOf(10 to 66, 290 to 66, 290 to 214, 10 to 240)),
    PanelSpec(MOCHI, WORDS.getValue(CharacterId.MOCHI)[0], PanelFit.SLICE, 7.0, listOf(10 to 252, 144 to 236, 136 to 404, 10 to 404)),
    PanelSpec(NAMI_CLOSE, WORDS.getValue(CharacterId.NAMI)[0], PanelFit.SLICE, -5.0, listOf(156 to 234, 290 to 218, 290 to 404, 148 to 404)),
    PanelSpec(CAPI, WORDS.getValue(CharacterId.CAPI)[0], PanelFit.MEET, 6.0, listOf(10 to 416, 290 to 416, 290 to 560, 10 to 560)),
).map(::layoutPanel)

/** "TAP TO CLOSE" under the stats: hidden until 400 ms after they slide in, then blinking. */
fun tapHintAlpha(t: Double): Float {
    val since = t - WeekShow.STATS_T0 - 400
    if (since < 0) return 0f
    return if (floor(since / 500).toLong() % 2L == 1L) 0.25f else 1f
}
