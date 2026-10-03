# Kotlin Rewrite — Phase 5a: Celebrations Port Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The four RN celebration characters (Taro, Mochi, Nami, Capi), the day/activity show and the week-finale manga page run natively in Compose, with their sound and vibration cues, replacing the Phase 3 "DAY FINISHED" / "WEEK FINISHED" toasts. Every character and the finale art are checked numerically against fixtures exported from the RN code.

**Architecture:** The art is plain Kotlin data. `Layer`s of SVG-path `Shape`s carry an optional `anim: (t, clock) -> LayerState`. Characters and the finale page are ported 1:1 from `src/celebration/**.ts`. A Node exporter evaluates the RN art at fixed times and writes `golden.json`. JUnit/Robolectric tests compare the Kotlin port against it: static shape data per node, plus every animated node's state per sample.

Rendering is a thin `DrawScope` walk over the layer tree:
- transforms via `withTransform`;
- group opacity via `saveLayer`;
- paths parsed once by `PathParser`;
- white sticker outline as a second fat-stroke pass, as in Skia.

A `Celebrations` controller in `AppContainer` holds the active show: one at a time, a second event is dropped. ViewModels call `celebrate(...)`. A `CelebrationHost` in `WardenApp` shows the active show in a full-screen transparent `Dialog`. Sound runs through a `SoundPool` `CelebrationAudio` driven by the existing `Cues.kt` tables.

**Tech Stack:** Kotlin, Compose `Canvas`/`DrawScope` (`withTransform`, `clipPath`, `drawText`, `TextMeasurer`), `androidx.compose.ui.graphics.vector.PathParser`, `PathMeasure`, `SoundPool` (`USAGE_GAME`), `Vibrator`, coroutines (`withFrameMillis`, `runTest` virtual time), Robolectric 4.17 (`org.json`, `ShadowSoundPool`, `@GraphicsMode(NATIVE)`), Node `tsx` for the one-shot exporter.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — "Celebrations (Phase 5)", carry-overs "Phase 5 (from the Phase 2 review)". Behavior source of truth: `docs/superpowers/specs/2026-09-25-celebrations-design.md`, `docs/superpowers/specs/2026-09-26-celebration-sound-design.md`, and the RN code in `src/celebration/`.

## Scope split (decision)

The spec's Phase 5 has two parts: the 1:1 port, then Roadrunner and Mountain Goat (prototype → user approval → port). The new characters can't be planned concretely before their prototype is approved, so they get their own plan:
- **5a (this plan):** the port.
- **5b:** the HTML prototype `crew-2-prototype.html`, approval, then a Kotlin port that reuses everything built here.

Until 5b, `run`/`climb` keep the Taro/Mochi fallback (`FALLBACK_ACTIVITIES`, unchanged).

## Global Constraints

- Everything new lives in `kotlin/`. RN code stays unchanged (exceptions: `CLAUDE.md`, the spec).
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`, plus `:app:assembleDebug` for UI/resource tasks. Composables have no automated tests; their decisions live in pure functions.
- **Behavior identical to RN:**
  - Taro/Mochi celebrate a newly finished day; the activity's character celebrates a newly *created* activity.
  - The week finale plays when `finishSession` returns `weekFinished`.
  - "Update Day" and activity edits never celebrate.
  - One show at a time: a second event is dropped, not queued.
  - Day show: 3.2 s, tap skips.
  - Week finale: the first tap jumps to the end, a tap after the end closes; it never auto-closes.
- **Timing** comes only from `celebration/Timeline.kt` (`DayShow`, `WeekShow`, `track`, `cubicBezier`, `slam`, `slamPanel`, `thud`, `effectiveT`). One easing curve per motion axis. Everything one-shot is finished by `DayShow.HOLD`; the finale freezes characters there.
- **Golden tolerance:**
  - Animated states: 1e-3 (spec).
  - Path data: compared token by token. Commands must match exactly; numbers within 1e-6. JS and Kotlin print doubles differently (`120` vs `120.0`).
- **Sound:**
  - `SoundPool` on `USAGE_GAME`; it ignores the ringer mode. The only mute is the Home switch (`settings.sound_enabled`, default on).
  - Clips are `res/raw/cel_*`, fetched by `kotlin/scripts/fetch-celebration-sounds.sh` and **never committed**. They are resolved via `getIdentifier`; a fresh clone builds and stays silent.
  - Cue tables come from `Cues.kt` unchanged.
  - Schedule a show only via `scheduleShow` (carry-over).
- **Reduced motion** = `Settings.Global.ANIMATOR_DURATION_SCALE == 0`: the still pose from `effectiveT`, one buzz, no sound.
- **SFX font:** the Dela Gothic One subset from `assets/fonts/DelaGothicOne-celebration.ttf` (SIL OFL). Text is measured in art units (density 1, font scale 1).
- Colours: `WardenColors` tokens for UI chrome; art colours are literal data (as in RN).
- Never install a `-Pcutover` build; device steps use `com.workoutwarden.kt`.
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (helper scripts for anything with variables, pipes or heredocs).
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **A show closed early never leaves sound or vibration running.** Tap-skip, back, auto-close and the activity sheet closing underneath must all end the show's audio. The week skip stops pending cues but lets the playing clip finish, as in RN. → pinned in Task 7 (`ShowCues.stop()` / `cancelPending()` with virtual time).
2. **Celebrations race each other.** Example: a day show is running when another finish arrives, or a quick second save follows. The second is dropped, and the gate reopens after close. → pinned in Task 8 (`Celebrations` tests).
3. **Sound switch off / phone on vibrate.**
   - Switch off: no clip ever plays, vibration still buzzes.
   - Vibrate mode does not mute.
   - The switch survives an app restart.
   → pinned in Task 7 (`SoundPoolCelebrationAudio` gate, `restoreCelebrationAudio`).
4. **"Remove animations" on.** Still pose, one buzz, no sound, closes after 3.2 s; the week page is shown finished and a tap closes it. → pinned in Task 7 (reduced cues) and Task 9 (`reducedMotion` reads the setting).
5. **The week recap can't be read** (row gone, DB error). The finale still plays, just without the stats bar. → pinned in Task 10 (`loadWeekRecap` returns null).

---

## File Structure

```
kotlin/scripts/
  export-celebration-golden.ts        # NEW (T2): RN art → golden.json (one-shot, run while src/ exists)
  fetch-celebration-sounds.sh         # NEW (T7): Kotlin copy of the RN fetch script (writes kotlin res/raw)
  celebration-sounds.txt              # NEW (T7): copy of scripts/celebration-sounds.txt
kotlin/licenses/OFL-DelaGothicOne.txt # NEW (T6): font licence
kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf   # NEW (T6)
kotlin/app/src/main/java/com/workoutwarden/
  celebration/
    Shapes.kt                         # NEW (T1): Shape/Layer/LayerState/CharacterDef + path builders
    FinaleArt.kt                      # NEW (T5): page layers, confetti, panel layout, tap-hint blink
    CelebrationAudio.kt               # NEW (T7): interface, Silent, switch key, restore, ShowCues
    SoundPoolCelebrationAudio.kt      # NEW (T7): SoundPool + vibrator implementation
    Celebrations.kt                   # NEW (T8): active show, gate, picker, activity delay
    ReducedMotion.kt                  # NEW (T9)
    WeekRecap.kt                      # NEW (T10): isoWeekRange + loadWeekRecap
    characters/Common.kt              # NEW (T2): phase1/2, popAndShake, sparkle, drip, …
    characters/Taro.kt                # NEW (T2)
    characters/Mochi.kt, Capi.kt      # NEW (T3)
    characters/Nami.kt, Characters.kt # NEW (T4): NAMI, NAMI_CLOSE, CHARACTERS registry
    render/LayerRenderer.kt           # NEW (T6): DrawScope walk, PathCache, outline pass
    render/SfxText.kt                 # NEW (T6): font, measureSfx, drawSfx, skewX
    render/FinaleRenderer.kt          # NEW (T10): drawFinalePage
  ui/celebration/
    DayCelebration.kt                 # NEW (T9)
    CelebrationHost.kt                # NEW (T9)
    WeekFinale.kt                     # NEW (T10)
  AppContainer.kt                     # MODIFY (T8): celebrationAudio + celebrations
  WardenApplication.kt                # MODIFY (T8): SoundPoolCelebrationAudio
  ui/nav/WardenApp.kt                 # MODIFY (T9): CelebrationHost()
  ui/home/HomeViewModel.kt            # MODIFY (T7): switch drives the audio; key moves to celebration/
  ui/session/SessionViewModel.kt, SessionModels.kt   # MODIFY (T8): celebrate instead of toasts
  ui/activities/ActivitiesViewModel.kt               # MODIFY (T8): celebrate a new entry
kotlin/app/src/test/resources/celebration/golden.json # NEW (T2)
kotlin/app/src/test/java/com/workoutwarden/celebration/
  ShapesTest.kt (T1), GoldenSupport.kt + CelebrationGoldenTest.kt (T2–T5),
  CharacterInvariantsTest.kt (T4), FinaleArtTest.kt (T5), RecordingAudio.kt + ShowCuesTest.kt +
  CelebrationAudioTest.kt (T7), CelebrationsTest.kt (T8), ReducedMotionTest.kt (T9),
  WeekRecapTest.kt (T10), render/LayerRendererTest.kt (T6)
.gitignore                            # MODIFY (T7): kotlin/app/src/main/res/raw/cel_*
```

---

### Task 1: Shape model and SVG path builders

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/Shapes.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/ShapesTest.kt`

**Interfaces:**
- Consumes: `Seg`, `Ease`, `LINEAR` (Timeline.kt), `SceneBg` (Scenes.kt).
- Produces:
  - `INK`, `WHITE: Color`; `enum Cap { ROUND, BUTT, SQUARE }`, `enum Join { ROUND, MITER, BEVEL }`.
  - `data class Dash(on, off, speed: Double)`.
  - `data class Shape(d: String, fill: Color? = null, stroke: Color? = null, sw: Double? = null, cap: Cap? = null, join: Join? = null, opacity: Double? = null, dash: Dash? = null, trimEnd: List<Seg>? = null, noOutline: Boolean = false)`.
  - `data class LayerState(opacity = 1.0, tx = 0.0, ty = 0.0, rot = 0.0, sx = 1.0, sy = 1.0, ox = 0.0, oy = 0.0)`.
  - `typealias LayerAnim = (t: Double, clock: Double) -> LayerState`.
  - `data class Layer(shapes: List<Shape> = emptyList(), children: List<Layer> = emptyList(), anim: LayerAnim? = null, clip: String? = null)`.
  - `data class SfxSpec(x, y: Double, fill: Color, t0, size: Double)`; `data class CharacterDef(bg: SceneBg, back, body, front: List<Layer>, sfx: SfxSpec)`.
  - Builders: `ellipse(cx, cy, rx, ry, rot = 0)`, `circle(cx, cy, r)`, `rect(x, y, w, h, r = 0)`, `polygon(pts: List<Pair<Number, Number>>)`, `polygon(vararg Pair<Number, Number>)`, `dots(x0, y0, w, h, step, r)`, `star4(x, y, sc)`, `star5(x, y, sc)` — all `Number` params, all return `String`.
  - Shape factories: `ink(d, fill: Color, sw: Number = 4): Shape`, `fill(d, color, opacity: Number? = null): Shape`, `line(d, color, sw: Number, cap = Cap.ROUND): Shape`.
  - Helpers: `sfxCenter(x: Double, width: Double, span = 240.0, margin = 12.0): Double`, `seg(t0, t1, from, to: Number, ease = LINEAR): Seg`, `internal fun n(x: Double): String`.

- [ ] **Step 1: Write the failing test** — ported from `__tests__/celebrationShapes.test.ts`, plus the JS number format.

```kotlin
package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapesTest {
    @Test
    fun `builds an ellipse from two half arcs`() =
        assertEquals("M15 20 A5 3 0 1 0 5 20 A5 3 0 1 0 15 20 Z", ellipse(10, 20, 5, 3))

    @Test
    fun `rotates the ellipse start point with the arc rotation`() =
        assertEquals("M0 10 A10 5 90 1 0 0 -10 A10 5 90 1 0 0 10 Z", ellipse(0, 0, 10, 5, 90))

    @Test
    fun `builds a circle as a round ellipse`() = assertEquals(ellipse(1, 2, 3, 3), circle(1, 2, 3))

    @Test
    fun `builds sharp and rounded rects`() {
        assertEquals("M0 0H10V5H0Z", rect(0, 0, 10, 5))
        assertEquals("M2 0H8A2 2 0 0 1 10 2V8A2 2 0 0 1 8 10H2A2 2 0 0 1 0 8V2A2 2 0 0 1 2 0Z", rect(0, 0, 10, 10, 2))
    }

    @Test
    fun `clamps the corner radius to half the short side`() = assertEquals(rect(0, 0, 10, 4, 2), rect(0, 0, 10, 4, 9))

    @Test
    fun `builds polygons`() = assertEquals("M0 0L1 0L1 1Z", polygon(0 to 0, 1 to 0, 1 to 1))

    @Test
    fun `lays halftone dots on a grid offset by half a step`() {
        val d = dots(0, 0, 20, 20, 10, 2)
        assertEquals(4, d.count { it == 'M' })
        assertTrue(d.startsWith(circle(5, 5, 2)))
    }

    @Test
    fun `scales stars around their centre`() {
        assertTrue(star4(0, 0, 1).startsWith("M0 -10L"))
        assertTrue(star4(10, 10, 2).startsWith("M10 -10L"))
        assertEquals(9, star5(0, 0, 1).count { it == 'L' })
    }

    @Test
    fun `never emits NaN`() = assertFalse(ellipse(1.0 / 3, 2.0 / 3, 1, 1, 33).contains("NaN"))

    @Test
    fun `numbers print like JS String(Math round(x times 100) div 100)`() {
        assertEquals("1.5", n(1.5))
        assertEquals("120", n(120.0))
        assertEquals("0", n(-0.001))
        assertEquals("-3.25", n(-3.249))
        assertEquals("0.33", n(1.0 / 3))
    }

    @Test
    fun `ink = filled shape with a 4px ink outline`() =
        assertEquals(Shape("M0 0Z", fill = Color(0xFFFF0000), stroke = INK, sw = 4.0, join = Join.ROUND), ink("M0 0Z", Color(0xFFFF0000)))

    @Test
    fun `fill = fill only`() =
        assertEquals(Shape("M0 0Z", fill = Color(0xFF00FF00), opacity = 0.5), fill("M0 0Z", Color(0xFF00FF00), 0.5))

    @Test
    fun `line = round-capped stroke`() =
        assertEquals(Shape("M0 0L1 1", stroke = INK, sw = 3.0, cap = Cap.ROUND, join = Join.ROUND), line("M0 0L1 1", INK, 3))

    @Test
    fun `sfxCenter keeps a word that fits where it was placed`() = assertEquals(120.0, sfxCenter(120.0, 100.0), 0.0)

    @Test
    fun `sfxCenter pushes a long word left of centre back inside the canvas`() =
        // サイコー!! is ~166 units wide at size 36; Nami places SFX at x=66.
        assertEquals(12.0 + 83, sfxCenter(66.0, 166.0), 0.0)

    @Test
    fun `sfxCenter pushes a word off the right edge back inside`() = assertEquals(240.0 - 12 - 50, sfxCenter(230.0, 100.0), 0.0)

    @Test
    fun `sfxCenter centres a word wider than the usable span`() = assertEquals(120.0, sfxCenter(66.0, 230.0), 0.0)
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ShapesTest'`
Expected: FAIL — compilation errors `Unresolved reference 'ellipse'` (and the other builders).

- [ ] **Step 3: Implement `Shapes.kt`**

```kotlin
package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Data model + SVG-path builders for the celebration art, ported 1:1 from shapes.ts.
// Characters are plain data (layers of shapes, characters/*.kt); render/LayerRenderer.kt
// draws them. Nothing here touches Android, so it all runs in plain JUnit. Builders take
// Number so the character ports read like their TS originals (ellipse(120, 198, 44, 34)).

val INK = Color(0xFF111111)
val WHITE = Color(0xFFFFFFFF)

enum class Cap { ROUND, BUTT, SQUARE }

enum class Join { ROUND, MITER, BEVEL }

/** Marching dashes along the stroke: [speed] px per ms of clock. */
data class Dash(val on: Double, val off: Double, val speed: Double)

data class Shape(
    /** SVG path data. */
    val d: String,
    val fill: Color? = null,
    val stroke: Color? = null,
    /** Stroke width. */
    val sw: Double? = null,
    val cap: Cap? = null,
    val join: Join? = null,
    val opacity: Double? = null,
    val dash: Dash? = null,
    /** Stroke drawn only up to track(trimEnd, t) ∈ [0, 1] of its length. */
    val trimEnd: List<Seg>? = null,
    /** Skipped by the white sticker-outline pass. */
    val noOutline: Boolean = false,
)

/** Rotate (degrees) and scale about (ox, oy), then translate by (tx, ty). Defaults = TS `{}`. */
data class LayerState(
    val opacity: Double = 1.0,
    val tx: Double = 0.0,
    val ty: Double = 0.0,
    val rot: Double = 0.0,
    val sx: Double = 1.0,
    val sy: Double = 1.0,
    val ox: Double = 0.0,
    val oy: Double = 0.0,
)

/** (t, clock) → state; captures only numbers and plain data. */
typealias LayerAnim = (t: Double, clock: Double) -> LayerState

data class Layer(
    val shapes: List<Shape> = emptyList(),
    val children: List<Layer> = emptyList(),
    val anim: LayerAnim? = null,
    /** SVG path in the layer's own coordinates. */
    val clip: String? = null,
)

/** Where and when the katakana SFX slams in (240×240 character space). */
data class SfxSpec(val x: Double, val y: Double, val fill: Color, val t0: Double, val size: Double)

/** A crew member: background scenery ([back]), the sticker-outlined character ([body]),
 * overlays ([front]) — all in 240×240 space. */
data class CharacterDef(val bg: SceneBg, val back: List<Layer>, val body: List<Layer>, val front: List<Layer>, val sfx: SfxSpec)

/** JS `String(Math.round(x * 100) / 100)`: two decimals, no trailing zeros, never "-0".
 * Math.round(Double) rounds half up exactly like JS Math.round. */
internal fun n(x: Double): String {
    val r = Math.round(x * 100) / 100.0
    return if (r == Math.rint(r)) r.toLong().toString() else r.toString()
}

fun seg(t0: Number, t1: Number, from: Number, to: Number, ease: Ease = LINEAR): Seg =
    Seg(t0.toDouble(), t1.toDouble(), from.toDouble(), to.toDouble(), ease)

fun ellipse(cx: Number, cy: Number, rx: Number, ry: Number, rot: Number = 0): String {
    val x = cx.toDouble()
    val y = cy.toDouble()
    val a = rot.toDouble() * PI / 180
    val dx = rx.toDouble() * cos(a)
    val dy = rx.toDouble() * sin(a)
    val arc = "A${n(rx.toDouble())} ${n(ry.toDouble())} ${n(rot.toDouble())} 1 0"
    val p0 = "${n(x + dx)} ${n(y + dy)}"
    val p1 = "${n(x - dx)} ${n(y - dy)}"
    return "M$p0 $arc $p1 $arc $p0 Z"
}

fun circle(cx: Number, cy: Number, r: Number): String = ellipse(cx, cy, r, r)

fun rect(x: Number, y: Number, w: Number, h: Number, r: Number = 0): String {
    val x0 = x.toDouble()
    val y0 = y.toDouble()
    val ww = w.toDouble()
    val hh = h.toDouble()
    if (r.toDouble() <= 0) return "M${n(x0)} ${n(y0)}H${n(x0 + ww)}V${n(y0 + hh)}H${n(x0)}Z"
    val k = min(r.toDouble(), min(ww / 2, hh / 2))
    val a = "A${n(k)} ${n(k)} 0 0 1"
    return "M${n(x0 + k)} ${n(y0)}H${n(x0 + ww - k)}$a ${n(x0 + ww)} ${n(y0 + k)}" +
        "V${n(y0 + hh - k)}$a ${n(x0 + ww - k)} ${n(y0 + hh)}" +
        "H${n(x0 + k)}$a ${n(x0)} ${n(y0 + hh - k)}" +
        "V${n(y0 + k)}$a ${n(x0 + k)} ${n(y0)}Z"
}

fun polygon(pts: List<Pair<Number, Number>>): String =
    "M" + pts.joinToString("L") { (x, y) -> "${n(x.toDouble())} ${n(y.toDouble())}" } + "Z"

fun polygon(vararg pts: Pair<Number, Number>): String = polygon(pts.toList())

/** Halftone dot grid as one path; dots sit at (x0 + step/2 + k·step, …). */
fun dots(x0: Number, y0: Number, w: Number, h: Number, step: Number, r: Number): String {
    val sb = StringBuilder()
    val st = step.toDouble()
    var y = y0.toDouble() + st / 2
    while (y < y0.toDouble() + h.toDouble()) {
        var x = x0.toDouble() + st / 2
        while (x < x0.toDouble() + w.toDouble()) {
            sb.append(circle(x, y, r))
            x += st
        }
        y += st
    }
    return sb.toString()
}

private val STAR4 = listOf(0.0 to -10.0, 2.5 to -2.5, 10.0 to 0.0, 2.5 to 2.5, 0.0 to 10.0, -2.5 to 2.5, -10.0 to 0.0, -2.5 to -2.5)
private val STAR5 = listOf(
    0.0 to -10.0, 3.0 to -3.0, 10.0 to -3.0, 4.5 to 2.0, 6.5 to 9.5,
    0.0 to 5.2, -6.5 to 9.5, -4.5 to 2.0, -10.0 to -3.0, -3.0 to -3.0,
)

private fun placed(pts: List<Pair<Double, Double>>, x: Number, y: Number, sc: Number): String =
    polygon(pts.map { (px, py) -> (x.toDouble() + px * sc.toDouble()) to (y.toDouble() + py * sc.toDouble()) })

/** 4-point sparkle centred on (x, y). */
fun star4(x: Number, y: Number, sc: Number): String = placed(STAR4, x, y, sc)

/** 5-point star (star eyes) centred on (x, y). */
fun star5(x: Number, y: Number, sc: Number): String = placed(STAR5, x, y, sc)

/** Filled shape with the 4px ink outline of the sticker style. */
fun ink(d: String, fill: Color, sw: Number = 4): Shape = Shape(d, fill = fill, stroke = INK, sw = sw.toDouble(), join = Join.ROUND)

fun fill(d: String, color: Color, opacity: Number? = null): Shape = Shape(d, fill = color, opacity = opacity?.toDouble())

fun line(d: String, color: Color, sw: Number, cap: Cap = Cap.ROUND): Shape =
    Shape(d, stroke = color, sw = sw.toDouble(), cap = cap, join = Join.ROUND)

/** Horizontal centre for an SFX word of [width], kept [margin] inside the 240-wide
 * character canvas — the margin absorbs the ink stroke, the −8° tilt and the italic skew.
 * Words wider than the usable span are simply centred (Nami's サイコー!! at x=66 clipped). */
fun sfxCenter(x: Double, width: Double, span: Double = 240.0, margin: Double = 12.0): Double {
    if (width > span - 2 * margin) return span / 2
    return min(span - margin - width / 2, max(margin + width / 2, x))
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ShapesTest'`
Expected: PASS (18 tests).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/Shapes.kt kotlin/app/src/test/java/com/workoutwarden/celebration/ShapesTest.kt
/usr/bin/git commit -m "feat(kotlin): celebration shape model and SVG path builders" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Golden exporter, golden harness, common helpers, Taro

**Files:**
- Create: `kotlin/scripts/export-celebration-golden.ts`
- Create: `kotlin/app/src/test/resources/celebration/golden.json` (generated)
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Common.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Taro.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/GoldenSupport.kt`, `kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt`

**Interfaces:**
- Consumes: Task 1 (everything in `Shapes.kt`); Timeline.kt (`ph1`, `ph2`, `popScale`, `popSquash`, `shake`, `pingPong`, `saw`, `DayShow`).
- Produces:
  - Package `com.workoutwarden.celebration.characters`: colours `TEAR_BLUE`, `MOUTH`, `TONGUE`.
  - Layer helpers: `phase1(children: List<Layer>): Layer`, `phase2(...)`, `popAndShake(children, ox: Double = 120.0, oy: Double = 230.0)`, `place(tx, ty, s: Number, children)`.
  - More helpers: `sparkleEyes(xs: List<Number>, y, rx, ry: Number): List<Layer>`, `sparkle(x, y, sc: Number, color: Color)`, `starEye(x, y, sc: Number)`, `hatch(lx, rx, y: Number): Shape`, `drip(shape: Shape, delay: Number, period: Number = 500)`, `flick(shapes: List<Shape>, ox: Number, oy: Number)`, `tearFountains(paths: List<String>): Layer`.
  - `val TARO: CharacterDef`.
  - Test side: `flattenScene(groups)`, `assertScene(name, json, groups)`, `assertPathEquals(msg, expected, actual)`, `Color.hex()`.

- [ ] **Step 1: Write the exporter** `kotlin/scripts/export-celebration-golden.ts`

```ts
// One-shot: evaluates the RN celebration art (src/celebration) at fixed times and writes
// the golden fixture the Kotlin port is checked against (CelebrationGoldenTest).
// Run from the repo root while the RN code exists:
//   node_modules/.bin/tsx kotlin/scripts/export-celebration-golden.ts
// (In a worktree without node_modules: call the main checkout's tsx by absolute path —
// this script only imports relative RN sources and node builtins.)
// Per scene: every layer node in pre-order (static data), plus every animated node's
// state at each (t, clock) sample. The finale panel layout is copied from
// FinalePanels.tsx, which imports Skia and can't load under Node.
import {existsSync, mkdirSync, writeFileSync} from 'node:fs';
import {dirname} from 'node:path';
import {CHARACTERS, NAMI_CLOSE} from '../../src/celebration/characters';
import {BANNER_BAR, CONFETTI, DIM, FLASH, FLASH2, PAGE_BG} from '../../src/celebration/finaleArt';
import {dots, polygon, type Layer, type LayerState, type Shape} from '../../src/celebration/shapes';
import {DAY} from '../../src/celebration/timeline';

if (!existsSync('kotlin/settings.gradle.kts')) throw new Error('run from the repo root');
const OUT = 'kotlin/app/src/test/resources/celebration/golden.json';

interface Node {
  path: string;
  clip: string | null;
  shapes: Shape[];
  anim?: Layer['anim'];
}

function flatten(layers: Layer[], prefix: string, out: Node[]): void {
  layers.forEach((l, i) => {
    const path = `${prefix}.${i}`;
    out.push({path, clip: l.clip ?? null, shapes: l.shapes ?? [], anim: l.anim});
    if (l.children) flatten(l.children, path, out);
  });
}

const full = (s: LayerState) => ({
  opacity: s.opacity ?? 1,
  tx: s.tx ?? 0,
  ty: s.ty ?? 0,
  rot: s.rot ?? 0,
  sx: s.sx ?? 1,
  sy: s.sy ?? 1,
  ox: s.ox ?? 0,
  oy: s.oy ?? 0,
});

const shapeJson = (s: Shape) => ({
  d: s.d,
  fill: s.fill ?? null,
  stroke: s.stroke ?? null,
  sw: s.sw ?? null,
  cap: s.cap ?? null,
  join: s.join ?? null,
  opacity: s.opacity ?? null,
  dash: s.dash ?? null,
  trimEnd: s.trimEnd ? s.trimEnd.map(g => ({t0: g.t0, t1: g.t1, from: g.from, to: g.to, ease: g.ease ?? [0, 0, 1, 1]})) : null,
  noOutline: s.noOutline ?? false,
});

function scene(groups: Array<[string, Layer[]]>, times: Array<[number, number]>) {
  const nodes: Node[] = [];
  for (const [name, layers] of groups) flatten(layers, name, nodes);
  const animated = nodes.filter(n => n.anim);
  return {
    nodes: nodes.map(n => ({path: n.path, clip: n.clip, animated: !!n.anim, shapes: n.shapes.map(shapeJson)})),
    samples: times.map(([t, clock]) => ({t, clock, states: animated.map(n => full(n.anim!(t, clock)))})),
  };
}

const DAY_T = [0, 200, 600, DAY.P2 - 1, DAY.P2, 1248, 1472, 1600, 1984, 2016, 2048, DAY.HOLD, 2400, DAY.FADE_START, DAY.DURATION];
const dayTimes: Array<[number, number]> = DAY_T.flatMap(t => [
  [t, t],
  [t, 777],
  [t, 123456],
] as Array<[number, number]>);

const characters: Record<string, unknown> = {};
for (const [id, def] of [...Object.entries(CHARACTERS), ['namiClose', NAMI_CLOSE] as const]) {
  characters[id] = {
    bg: def.bg,
    sfx: def.sfx,
    ...scene(
      [
        ['back', def.back],
        ['body', def.body],
        ['front', def.front],
      ],
      dayTimes,
    ),
  };
}

// ---- copied from FinalePanels.tsx (layoutPanel / PANEL_SPECS) ----
type Pt = readonly [number, number];
const PANEL_SPECS: Array<{fit: 'meet' | 'slice'; rot: number; pts: Pt[]}> = [
  {fit: 'meet', rot: -6, pts: [[10, 66], [290, 66], [290, 214], [10, 240]]},
  {fit: 'slice', rot: 7, pts: [[10, 252], [144, 236], [136, 404], [10, 404]]},
  {fit: 'slice', rot: -5, pts: [[156, 234], [290, 218], [290, 404], [148, 404]]},
  {fit: 'meet', rot: 6, pts: [[10, 416], [290, 416], [290, 560], [10, 560]]},
];

function layoutPanel(p: (typeof PANEL_SPECS)[number]) {
  const xs = p.pts.map(q => q[0]);
  const ys = p.pts.map(q => q[1]);
  const x = Math.min(...xs);
  const y = Math.min(...ys);
  const w = Math.max(...xs) - x;
  const h = Math.max(...ys) - y;
  const sc = (p.fit === 'meet' ? Math.min(w, h) : Math.max(w, h)) / 240;
  const x0 = x + (w - 240 * sc) / 2;
  const y0 = y + (h - 240 * sc) / 2;
  const step = 10 * sc;
  const dx = x0 - Math.ceil((x0 - x) / step) * step;
  const dy = y0 - Math.ceil((y0 - y) / step) * step;
  return {x, y, w, h, sc, x0, y0, cx: x + w / 2, cy: y + h / 2, outline: polygon(p.pts), dotsPath: dots(dx, dy, w + 2 * step, h + 2 * step, step, 2.2 * sc)};
}
// ---- end copy ----

const WEEK_T = [0, 250, 500, 700, 1400, 2150, 2200, 2300, 2350, 2550, 3000, 3500, 5000, 60000];
const finale = {
  ...scene(
    [
      ['page', [PAGE_BG, DIM, FLASH, FLASH2]],
      ['confetti', CONFETTI],
    ],
    WEEK_T.map(t => [t, t] as [number, number]),
  ),
  bannerBar: BANNER_BAR,
  panels: PANEL_SPECS.map(layoutPanel),
};

mkdirSync(dirname(OUT), {recursive: true});
writeFileSync(OUT, JSON.stringify({characters, finale}, null, 1) + '\n');
console.log(`wrote ${OUT}`);
```

- [ ] **Step 2: Run the exporter**

Run (repo root): `node_modules/.bin/tsx kotlin/scripts/export-celebration-golden.ts`. In a worktree, use `/home/pascal/Code/workout-warden/node_modules/.bin/tsx kotlin/scripts/export-celebration-golden.ts`.
Expected: `wrote kotlin/app/src/test/resources/celebration/golden.json`. Then check `python3 -c "import json; d=json.load(open('kotlin/app/src/test/resources/celebration/golden.json')); print(sorted(d['characters']), len(d['finale']['panels']))"`.
Expected: `['capi', 'mochi', 'nami', 'namiClose', 'taro'] 4`.

- [ ] **Step 3: Write the golden harness and the failing Taro test**

`kotlin/app/src/test/java/com/workoutwarden/celebration/GoldenSupport.kt`:

```kotlin
package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import java.util.Locale

// Kotlin side of kotlin/scripts/export-celebration-golden.ts: the same pre-order walk over
// a scene, compared against the RN evaluation. Paths token by token (commands exact,
// numbers 1e-6 — JS and Kotlin print doubles differently), animated states within 1e-3.

val golden: JSONObject by lazy { JSONObject(object {}.javaClass.getResource("/celebration/golden.json")!!.readText()) }

data class GNode(val path: String, val layer: Layer)

fun flattenScene(groups: List<Pair<String, List<Layer>>>): List<GNode> {
    val out = ArrayList<GNode>()
    fun walk(layers: List<Layer>, prefix: String) {
        layers.forEachIndexed { i, l ->
            val p = "$prefix.$i"
            out += GNode(p, l)
            walk(l.children, p)
        }
    }
    for ((name, layers) in groups) walk(layers, name)
    return out
}

fun characterGroups(def: CharacterDef) = listOf("back" to def.back, "body" to def.body, "front" to def.front)

fun Color.hex(): String = String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF)

private val TOKEN = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

fun assertPathEquals(msg: String, expected: String?, actual: String?) {
    if (expected == null || actual == null) {
        assertEquals(msg, expected, actual)
        return
    }
    val e = TOKEN.findAll(expected).map { it.value }.toList()
    val a = TOKEN.findAll(actual).map { it.value }.toList()
    assertEquals("$msg: token count\n  rn: $expected\n  kt: $actual", e.size, a.size)
    e.zip(a).forEachIndexed { i, (x, y) ->
        val xn = x.toDoubleOrNull()
        val yn = y.toDoubleOrNull()
        if (xn == null || yn == null) {
            assertEquals("$msg: token $i\n  rn: $expected\n  kt: $actual", x, y)
        } else {
            assertEquals("$msg: token $i\n  rn: $expected\n  kt: $actual", xn, yn, 1e-6)
        }
    }
}

private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)

private fun JSONObject.num(k: String): Double? = if (isNull(k)) null else getDouble(k)

private fun assertNum(msg: String, e: Double?, a: Double?) {
    if (e == null || a == null) assertEquals(msg, e, a) else assertEquals(msg, e, a, 1e-9)
}

private fun assertSegs(at: String, j: JSONArray, segs: List<Seg>) {
    assertEquals("$at seg count", j.length(), segs.size)
    segs.forEachIndexed { i, s ->
        val g = j.getJSONObject(i)
        assertEquals("$at seg $i t0", g.getDouble("t0"), s.t0, 1e-9)
        assertEquals("$at seg $i t1", g.getDouble("t1"), s.t1, 1e-9)
        assertEquals("$at seg $i from", g.getDouble("from"), s.from, 1e-9)
        assertEquals("$at seg $i to", g.getDouble("to"), s.to, 1e-9)
        val e = g.getJSONArray("ease")
        assertEquals("$at seg $i ease", listOf(e.getDouble(0), e.getDouble(1), e.getDouble(2), e.getDouble(3)), listOf(s.ease.x1, s.ease.y1, s.ease.x2, s.ease.y2))
    }
}

fun assertShape(at: String, j: JSONObject, s: Shape) {
    assertPathEquals("$at d", j.getString("d"), s.d)
    assertEquals("$at fill", j.str("fill")?.uppercase(Locale.ROOT), s.fill?.hex())
    assertEquals("$at stroke", j.str("stroke")?.uppercase(Locale.ROOT), s.stroke?.hex())
    assertNum("$at sw", j.num("sw"), s.sw)
    assertEquals("$at cap", j.str("cap"), s.cap?.name?.lowercase(Locale.ROOT))
    assertEquals("$at join", j.str("join"), s.join?.name?.lowercase(Locale.ROOT))
    assertNum("$at opacity", j.num("opacity"), s.opacity)
    assertEquals("$at noOutline", j.getBoolean("noOutline"), s.noOutline)
    val dash = j.optJSONObject("dash")
    if (dash == null) {
        assertNull("$at dash", s.dash)
    } else {
        val d = checkNotNull(s.dash) { "$at dash missing" }
        assertEquals("$at dash on", dash.getDouble("on"), d.on, 1e-9)
        assertEquals("$at dash off", dash.getDouble("off"), d.off, 1e-9)
        assertEquals("$at dash speed", dash.getDouble("speed"), d.speed, 1e-9)
    }
    val trim = j.optJSONArray("trimEnd")
    if (trim == null) assertNull("$at trimEnd", s.trimEnd) else assertSegs("$at trimEnd", trim, checkNotNull(s.trimEnd) { "$at trimEnd missing" })
}

fun assertState(at: String, j: JSONObject, s: LayerState) {
    val tol = 1e-3
    assertEquals("$at opacity", j.getDouble("opacity"), s.opacity, tol)
    assertEquals("$at tx", j.getDouble("tx"), s.tx, tol)
    assertEquals("$at ty", j.getDouble("ty"), s.ty, tol)
    assertEquals("$at rot", j.getDouble("rot"), s.rot, tol)
    assertEquals("$at sx", j.getDouble("sx"), s.sx, tol)
    assertEquals("$at sy", j.getDouble("sy"), s.sy, tol)
    assertEquals("$at ox", j.getDouble("ox"), s.ox, tol)
    assertEquals("$at oy", j.getDouble("oy"), s.oy, tol)
}

fun assertScene(name: String, json: JSONObject, groups: List<Pair<String, List<Layer>>>) {
    val nodes = flattenScene(groups)
    val jNodes = json.getJSONArray("nodes")
    for (i in 0 until minOf(jNodes.length(), nodes.size)) {
        val j = jNodes.getJSONObject(i)
        val n = nodes[i]
        val at = "$name ${j.getString("path")}"
        assertEquals("$name: node $i path", j.getString("path"), n.path)
        assertEquals("$at animated", j.getBoolean("animated"), n.layer.anim != null)
        assertPathEquals("$at clip", if (j.isNull("clip")) null else j.getString("clip"), n.layer.clip)
        val shapes = j.getJSONArray("shapes")
        assertEquals("$at shape count", shapes.length(), n.layer.shapes.size)
        n.layer.shapes.forEachIndexed { k, s -> assertShape("$at shape $k", shapes.getJSONObject(k), s) }
    }
    assertEquals("$name: node count", jNodes.length(), nodes.size)
    val animated = nodes.filter { it.layer.anim != null }
    val samples = json.getJSONArray("samples")
    for (i in 0 until samples.length()) {
        val sample = samples.getJSONObject(i)
        val t = sample.getDouble("t")
        val c = sample.getDouble("clock")
        val states = sample.getJSONArray("states")
        assertEquals("$name: animated count", states.length(), animated.size)
        animated.forEachIndexed { k, n -> assertState("$name ${n.path} @t=$t clock=$c", states.getJSONObject(k), n.layer.anim!!(t, c)) }
    }
}

fun assertCharacter(id: String, def: CharacterDef) {
    val j = golden.getJSONObject("characters").getJSONObject(id)
    val bg = j.getJSONObject("bg")
    assertEquals("$id bg", bg.getString("color").uppercase(Locale.ROOT), def.bg.color.hex())
    assertEquals("$id dot", bg.getString("dot").uppercase(Locale.ROOT), def.bg.dot.hex())
    val sfx = j.getJSONObject("sfx")
    assertEquals("$id sfx", listOf(sfx.getDouble("x"), sfx.getDouble("y"), sfx.getDouble("t0"), sfx.getDouble("size")), listOf(def.sfx.x, def.sfx.y, def.sfx.t0, def.sfx.size))
    assertEquals("$id sfx fill", sfx.getString("fill").uppercase(Locale.ROOT), def.sfx.fill.hex())
    assertScene(id, j, characterGroups(def))
}
```

`kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt`:

```kotlin
package com.workoutwarden.celebration

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.characters.TARO
import org.junit.Test
import org.junit.runner.RunWith

/** The Kotlin art against golden.json (kotlin/scripts/export-celebration-golden.ts, run on the
 * RN code). Robolectric only for org.json. */
@RunWith(AndroidJUnit4::class)
class CelebrationGoldenTest {
    @Test
    fun `taro matches RN`() = assertCharacter("taro", TARO)
}
```

- [ ] **Step 4: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CelebrationGoldenTest'`
Expected: FAIL — `Unresolved reference 'TARO'`.

- [ ] **Step 5: Implement `characters/Common.kt`** (port of `characters/common.ts`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.ph1
import com.workoutwarden.celebration.ph2
import com.workoutwarden.celebration.popScale
import com.workoutwarden.celebration.popSquash
import com.workoutwarden.celebration.saw
import com.workoutwarden.celebration.shake
import com.workoutwarden.celebration.star4
import com.workoutwarden.celebration.star5

// Art helpers shared by the crew, ported 1:1 from characters/common.ts. Plain data; every
// anim captures only numbers.

val TEAR_BLUE = Color(0xFF5EC8FF)
val MOUTH = Color(0xFF6B1B1B)
val TONGUE = Color(0xFFFF7A7A)
private val TEAR_POOL = Color(0xFF7FD3FF)
private val STAR_YELLOW = Color(0xFFFFEB3B)
private val HATCH_RED = Color(0xFFE5533D)

fun phase1(children: List<Layer>): Layer = Layer(children = children, anim = { t, _ -> LayerState(opacity = ph1(t)) })

fun phase2(children: List<Layer>): Layer = Layer(children = children, anim = { t, _ -> LayerState(opacity = ph2(t)) })

/** Pop-in with squash & stretch around (ox, oy), then manga shake in phase 2. */
fun popAndShake(children: List<Layer>, ox: Double = 120.0, oy: Double = 230.0): Layer = Layer(
    anim = { t, _ ->
        val s = popScale(t)
        val q = popSquash(t)
        LayerState(sx = s * (1 + q), sy = s * (1 - q), ox = ox, oy = oy)
    },
    children = listOf(
        Layer(
            anim = { t, c ->
                val o = shake(t, c, DayShow.P2, DayShow.SHAKE_END, 4.0)
                LayerState(tx = o.x, ty = o.y)
            },
            children = children,
        ),
    ),
)

/** Static SVG `translate(tx ty) scale(s)`. */
fun place(tx: Number, ty: Number, s: Number, children: List<Layer>): Layer {
    val x = tx.toDouble()
    val y = ty.toDouble()
    val k = s.toDouble()
    return Layer(children = children, anim = { _, _ -> LayerState(tx = x, ty = y, sx = k, sy = k) })
}

/** Big glossy anime eyes with a tear pool and two highlights; they wobble. */
fun sparkleEyes(xs: List<Number>, y: Number, rx: Number, ry: Number): List<Layer> {
    val yy = y.toDouble()
    val rxx = rx.toDouble()
    val ryy = ry.toDouble()
    return xs.map { xn ->
        val cx = xn.toDouble()
        Layer(
            anim = { _, c ->
                val p = pingPong(c, 700.0)
                LayerState(sx = 1 + 0.06 * p, sy = 1 - 0.04 * p, ox = cx, oy = yy)
            },
            shapes = listOf(
                fill(ellipse(cx, yy, rxx, ryy), INK),
                fill(ellipse(cx, yy + ryy * 0.6, rxx * 0.7, ryy * 0.28), TEAR_POOL, 0.9),
                fill(circle(cx + rxx * 0.35, yy - ryy * 0.42, rxx * 0.38), WHITE),
                fill(circle(cx - rxx * 0.35, yy + ryy * 0.33, rxx * 0.18), WHITE),
            ),
        )
    }
}

private fun twinkle(x: Number, y: Number): LayerAnim {
    val ox = x.toDouble()
    val oy = y.toDouble()
    return { _, c ->
        val p = pingPong(c, 1400.0)
        val s = 0.4 + 0.7 * p
        LayerState(sx = s, sy = s, rot = 25 * p, ox = ox, oy = oy)
    }
}

/** 4-point sparkle that pulses and turns. */
fun sparkle(x: Number, y: Number, sc: Number, color: Color): Layer = Layer(
    anim = twinkle(x, y),
    shapes = listOf(Shape(star4(x, y, sc), fill = color, stroke = INK, sw = 2 * sc.toDouble(), join = Join.ROUND)),
)

/** Yellow 5-point star eye that pulses and turns. */
fun starEye(x: Number, y: Number, sc: Number): Layer = Layer(
    anim = twinkle(x, y),
    shapes = listOf(Shape(star5(x, y, sc), fill = STAR_YELLOW, stroke = INK, sw = 3.0, join = Join.ROUND)),
)

/** Manga blush: three diagonal strokes under each eye. */
fun hatch(lx: Number, rx: Number, y: Number): Shape {
    val l = lx.toDouble()
    val r = rx.toDouble()
    val yy = y.toDouble()
    return line(listOf(l, l + 8, l + 16, r, r + 8, r + 16).joinToString("") { "M$it ${yy}l6 -8" }, HATCH_RED, 2.5)
}

/** Falling droplet: drops 40px and fades over [period], offset by [delay]. */
fun drip(shape: Shape, delay: Number, period: Number = 500): Layer {
    val dl = delay.toDouble()
    val pe = period.toDouble()
    return Layer(
        shapes = listOf(shape),
        anim = { _, c ->
            val p = saw(c - dl, pe)
            LayerState(ty = 40 * p, opacity = 1 - p)
        },
    )
}

/** Flame / splash flicker anchored at (ox, oy). */
fun flick(shapes: List<Shape>, ox: Number, oy: Number): Layer {
    val x = ox.toDouble()
    val y = oy.toDouble()
    return Layer(
        shapes = shapes,
        anim = { _, c ->
            val p = pingPong(c, 280.0)
            LayerState(sx = 1 + 0.04 * p, sy = 1 + 0.09 * p, ox = x, oy = y)
        },
    )
}

/** Taro's tear fountains: ink rim, blue stream, marching white highlight. */
fun tearFountains(paths: List<String>): Layer = Layer(
    shapes = paths.flatMap { d ->
        listOf(
            line(d, INK, 19),
            line(d, TEAR_BLUE, 12),
            Shape(d, stroke = WHITE, sw = 4.0, cap = Cap.ROUND, dash = Dash(10.0, 14.0, 48.0 / 350), noOutline = true),
        )
    },
)
```

- [ ] **Step 6: Implement `characters/Taro.kt`** (port of `characters/taro.ts`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.polygon

// Taro the Shiba (training day), ported 1:1 from characters/taro.ts.
// Phase 2 big effect: twin tear fountains.

private val FUR = Color(0xFFF29A38)
private val CREAM = Color(0xFFFFF1DC)
private val EAR = Color(0xFFFFB4A2)
private val GOLD = Color(0xFFFFD54F)

val TARO = CharacterDef(
    bg = SceneBg(Color(0xFFFF9800), Color(0xFFE68A00)),
    back = listOf(
        phase1(listOf(sparkle(38, 60, 1.3, GOLD), sparkle(205, 110, 1, GOLD), sparkle(212, 40, 1.2, WHITE))),
    ),
    body = listOf(
        popAndShake(
            listOf(
                Layer(
                    shapes = listOf(
                        ink(circle(170, 200, 14), FUR),
                        fill(circle(170, 200, 6), CREAM),
                        ink(ellipse(120, 198, 44, 34), FUR),
                        fill(ellipse(120, 206, 24, 20), CREAM),
                    ),
                ),
                phase1(listOf(Layer(shapes = listOf(ink(ellipse(82, 200, 11, 9), CREAM), ink(ellipse(158, 200, 11, 9), CREAM))))),
                Layer(
                    shapes = listOf(
                        ink(polygon(60 to 88, 66 to 30, 104 to 62), FUR),
                        fill(polygon(68 to 74, 71 to 44, 92 to 62), EAR),
                        ink(polygon(180 to 88, 174 to 30, 136 to 62), FUR),
                        fill(polygon(172 to 74, 169 to 44, 148 to 62), EAR),
                        ink(ellipse(120, 112, 78, 62), FUR),
                        fill("M62 124 Q120 70 178 124 Q170 172 120 172 Q70 172 62 124 Z", CREAM),
                        fill(ellipse(94, 80, 7, 4.5), CREAM),
                        fill(ellipse(146, 80, 7, 4.5), CREAM),
                        hatch(60, 158, 146),
                        fill(ellipse(120, 128, 7, 5), INK),
                    ),
                ),
                phase1(
                    sparkleEyes(listOf(92, 148), 110, 17, 21) +
                        Layer(shapes = listOf(line("M106 137 Q113 146 120 137 Q127 146 134 137", INK, 3.5))),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                line("M78 100 L104 112 L78 124", INK, 6),
                                line("M162 100 L136 112 L162 124", INK, 6),
                                ink("M100 138 Q120 132 140 138 Q136 170 120 170 Q104 170 100 138 Z", MOUTH, 3.5),
                                fill("M108 162 Q120 153 132 162 Q126 169 120 169 Q114 169 108 162 Z", TONGUE),
                                ink(ellipse(62, 168, 11, 9), CREAM),
                                ink(ellipse(178, 168, 11, 9), CREAM),
                            ),
                        ),
                        tearFountains(listOf("M80 114 C 58 86, 28 98, 16 176", "M160 114 C 182 86, 212 98, 224 176")),
                        drip(fill(circle(16, 186, 5), TEAR_BLUE), 0),
                        drip(fill(circle(224, 186, 5), TEAR_BLUE), 250),
                    ),
                ),
            ),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
```

- [ ] **Step 7: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CelebrationGoldenTest'`
Expected: PASS. A mismatch message names the node path (`taro body.0.0.2 shape 5 d`), the field and both values. Fix the port, never the fixture.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add kotlin/scripts/export-celebration-golden.ts kotlin/app/src/test/resources/celebration/golden.json kotlin/app/src/main/java/com/workoutwarden/celebration/characters kotlin/app/src/test/java/com/workoutwarden/celebration/GoldenSupport.kt kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt
/usr/bin/git commit -m "feat(kotlin): celebration golden fixtures from the RN art; common helpers and Taro" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Mochi and Capi

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Mochi.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Capi.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt`

**Interfaces:**
- Consumes: Task 1 + Task 2 helpers; Timeline.kt `cubicBezier`, `EASE_OUT`, `pingPong`, `saw`.
- Produces: `val MOCHI: CharacterDef`, `val CAPI: CharacterDef`, `fun flyOff(ox: Double, oy: Double): LayerAnim`.

- [ ] **Step 1: Add the failing tests** to `CelebrationGoldenTest` (imports `MOCHI`, `CAPI`):

```kotlin
    @Test
    fun `mochi matches RN`() = assertCharacter("mochi", MOCHI)

    @Test
    fun `capi matches RN`() = assertCharacter("capi", CAPI)
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CelebrationGoldenTest'`
Expected: FAIL — `Unresolved reference 'MOCHI'`.

- [ ] **Step 3: Implement `characters/Mochi.kt`** (port of `characters/mochi.ts`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.polygon
import com.workoutwarden.celebration.rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Mochi the hamster gym bro (training day), ported 1:1 from characters/mochi.ts.
// Phase 2 big effect: flame aura. Flexed arms are drawn after the belly so the body doesn't
// hide the biceps.

private val FUR = Color(0xFFE9A95B)
private val CREAM = Color(0xFFFFF6E8)
private val EAR = Color(0xFFFFB4A2)
private val RED = Color(0xFFE53935)
private val FLAME = Color(0xFFFF5722)
private val YELLOW = Color(0xFFFFEB3B)

private fun auraPoints(): List<Pair<Double, Double>> = List(26) { i ->
    val a = i / 26.0 * PI * 2 - PI / 2
    val up = max(0.0, -sin(a))
    val r = if (i % 2 == 1) 100.0 else 118 + up * 40
    (120 + cos(a) * r) to (150 + sin(a) * r * (if (i % 2 == 1) 1.0 else 1.05))
}

private const val FLAME_L =
    "M95 104 C 106 116 110 124 106 134 C 102 142 88 142 84 134 C 80 126 86 118 91 112 C 92 120 97 120 95 104 Z"
private const val FLAME_L_CORE =
    "M95 118 C 101 124 102 130 99 135 C 96 139 92 139 90 135 C 88 131 91 127 95 118 Z"
private const val FLAME_R =
    "M145 104 C 156 116 160 124 156 134 C 152 142 138 142 134 134 C 130 126 136 118 141 112 C 142 120 147 120 145 104 Z"
private const val FLAME_R_CORE =
    "M145 118 C 151 124 152 130 149 135 C 146 139 142 139 140 135 C 138 131 141 127 145 118 Z"

val MOCHI = CharacterDef(
    bg = SceneBg(Color(0xFFFF9800), Color(0xFFE68A00)),
    back = listOf(phase1(listOf(sparkle(30, 40, 1.2, Color(0xFFFFD54F)), sparkle(212, 176, 1, WHITE)))),
    body = listOf(
        popAndShake(
            listOf(
                phase2(listOf(flick(listOf(ink(polygon(auraPoints()), YELLOW)), 120, 250))),
                Layer(
                    shapes = listOf(
                        ink(circle(62, 76, 18), FUR),
                        fill(circle(62, 76, 9), EAR),
                        ink(circle(178, 76, 18), FUR),
                        fill(circle(178, 76, 9), EAR),
                        ink(ellipse(120, 142, 80, 78), FUR),
                        fill(ellipse(120, 168, 54, 50), CREAM),
                    ),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(ellipse(44, 150, 24, 17, -25), FUR),
                                ink(ellipse(30, 116, 12, 22, 10), FUR),
                                ink(circle(32, 92, 13), CREAM),
                                line("M40 144 q6 -8 14 -6", INK, 2.5),
                                ink(ellipse(196, 150, 24, 17, 25), FUR),
                                ink(ellipse(210, 116, 12, 22, -10), FUR),
                                ink(circle(208, 92, 13), CREAM),
                                line("M200 144 q-6 -8 -14 -6", INK, 2.5),
                            ),
                        ),
                    ),
                ),
                Layer(
                    shapes = listOf(
                        ink("M46 104 Q120 70 194 104 L192 120 Q120 88 48 120 Z", RED),
                        ink(polygon(190 to 108, 218 to 94, 212 to 116), RED, 3),
                        ink(polygon(190 to 114, 214 to 126, 200 to 134), RED, 3),
                        hatch(60, 158, 158),
                        ink(polygon(114 to 146, 126 to 146, 120 to 153), Color(0xFFFF8A9A), 2.5),
                    ),
                ),
                phase1(
                    sparkleEyes(listOf(95, 145), 132, 14, 17) +
                        Layer(
                            shapes = listOf(
                                line("M110 157 Q115 162 120 157 Q125 162 130 157", INK, 3),
                                ink(rect(114, 159, 6, 8), WHITE, 2),
                                ink(rect(120, 159, 6, 8), WHITE, 2),
                                ink(rect(72, 202, 96, 7), Color(0xFF555555), 2.5),
                                ink(rect(64, 190, 14, 30), Color(0xFF333333)),
                                ink(rect(162, 190, 14, 30), Color(0xFF333333)),
                                ink(ellipse(96, 205, 11, 9), CREAM),
                                ink(ellipse(144, 205, 11, 9), CREAM),
                            ),
                        ),
                ),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(FLAME_L, FLAME, 3),
                                fill(FLAME_L_CORE, YELLOW),
                                ink(FLAME_R, FLAME, 3),
                                fill(FLAME_R_CORE, YELLOW),
                                ink("M100 156 Q120 150 140 156 Q138 196 120 198 Q102 196 100 156 Z", MOUTH, 3.5),
                                ink(rect(113, 154, 7, 10), WHITE, 2),
                                ink(rect(120, 154, 7, 10), WHITE, 2),
                                line("M154 80 q6 6 0 12 M170 80 q-6 6 0 12 M156 78 q6 -6 12 0 M156 94 q6 6 12 0", RED, 3.5),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, YELLOW, DayShow.P2, 36.0),
)
```

- [ ] **Step 4: Implement `characters/Capi.kt`** (port of `characters/capi.ts`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.EASE_OUT
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.cubicBezier
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.polygon
import com.workoutwarden.celebration.rect
import com.workoutwarden.celebration.saw
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Capi the capybara (activity: altinha), ported 1:1 from characters/capi.ts.
// Phase 1: zen on the beach, humming (drawn eighth notes — the SFX font subset has no ♪),
// ball bouncing on his knee. Phase 2 big effect: rotating gold sunburst + sand burst; yuzu
// and ball fly off.

private val FUR = Color(0xFFA1734B)
private val SNOUT = Color(0xFFB88A5F)
private val DARK = Color(0xFF6D4C41)
private val NOSE = Color(0xFF3E2723)
private val SAND = Color(0xFFFFE082)
private val GOLD = Color(0xFFFFCA28)
private val LEAF = Color(0xFF66BB6A)

private fun rays(): List<Shape> {
    fun p(a: Double) = (120 + cos(a) * 260) to (120 + sin(a) * 260)
    return List(16) { i ->
        val a0 = i / 16.0 * PI * 2
        fill(polygon(listOf(120.0 to 120.0, p(a0), p(a0 + PI / 16))), GOLD)
    }
}

private fun sandPoints(): List<Pair<Double, Double>> = List(18) { i ->
    val a = PI + i / 17.0 * PI
    val r = if (i % 2 == 1) 50.0 else 84.0
    (120 + cos(a) * r * 1.5) to (236 + sin(a) * r)
}

private fun ball(x: Double, y: Double): List<Shape> = listOf(
    ink(circle(x, y, 17), WHITE, 3.5),
    fill("M$x ${y - 6}L${x + 6} ${y - 2}L${x + 3.6} ${y + 5.4}L${x - 3.6} ${y + 5.4}L${x - 6} ${y - 2}Z", INK),
    line(
        "M$x ${y - 6}L$x ${y - 16}M${x + 6} ${y - 2}L${x + 15} ${y - 6}M${x + 3.6} ${y + 5.4}L${x + 9} ${y + 13}" +
            "M${x - 3.6} ${y + 5.4}L${x - 9} ${y + 13}M${x - 6} ${y - 2}L${x - 15} ${y - 6}",
        INK,
        2.2,
        Cap.BUTT,
    ),
)

/** Eighth note that floats up and down (the prototype's ♪). */
private fun note(x: Double, y: Double, s: Double, offset: Double): Layer = Layer(
    anim = { _, c -> LayerState(ty = -10 * pingPong(c + offset, 4000.0)) },
    shapes = listOf(
        fill(ellipse(x, y, 5 * s, 3.6 * s, -20), INK),
        line("M${x + 4.5 * s} ${y}L${x + 4.5 * s} ${y - 16 * s}", INK, 2.2 * s, Cap.BUTT),
        line("M${x + 4.5 * s} ${y - 16 * s}q${6 * s} ${3 * s} ${5 * s} ${9 * s}", INK, 2.2 * s),
    ),
)

private const val FLIGHT_MS = 880.0

/** Yuzu / ball flight off-screen from P2. Must be over before DayShow.HOLD — the week
 * finale renders Capi frozen at HOLD (CharacterInvariantsTest). */
fun flyOff(ox: Double, oy: Double): LayerAnim = { t, _ ->
    if (t < DayShow.P2) {
        LayerState()
    } else {
        val p = min(1.0, (t - DayShow.P2) / FLIGHT_MS)
        LayerState(tx = 120 * p, ty = -170 * cubicBezier(EASE_OUT, p), rot = 520 * p, ox = ox, oy = oy, opacity = if (p >= 1) 0.0 else 1.0)
    }
}

val CAPI = CharacterDef(
    bg = SceneBg(Color(0xFFFFF59D), Color(0xFFF9A825)),
    back = listOf(
        phase2(listOf(Layer(anim = { _, c -> LayerState(rot = 360 * saw(c, 6000.0), ox = 120.0, oy = 120.0) }, shapes = rays()))),
        phase1(
            listOf(
                Layer(
                    shapes = listOf(
                        ink(circle(200, 40, 24), Color(0xFFFFB300)),
                        ink("M0 150 H240 V178 H0 Z", Color(0xFF4FC3F7)),
                        line("M150 160 q8 -5 16 0 M190 166 q8 -5 16 0 M16 162 q8 -5 16 0", WHITE, 3),
                        ink("M0 176 Q120 164 240 176 V240 H0 Z", SAND),
                        line("M-4 150 C 6 110 10 70 22 40", DARK, 10),
                        ink(
                            "M22 40 C 40 22 64 26 74 40 C 56 34 40 36 22 40 Z M22 40 C 30 18 18 4 0 2 C 12 14 16 26 22 40 Z " +
                                "M22 40 C 50 44 60 62 58 78 C 48 62 36 50 22 40 Z",
                            LEAF,
                            3,
                        ),
                    ),
                ),
                note(150.0, 34.0, 1.0, 0.0),
                note(170.0, 22.0, 0.8, 1600.0),
                Layer(
                    anim = { _, c ->
                        val p = pingPong(c, 1000.0)
                        LayerState(ty = 70 * p * p)
                    },
                    shapes = ball(216.0, 118.0),
                ),
            ),
        ),
    ),
    body = listOf(
        popAndShake(
            listOf(
                phase2(listOf(flick(listOf(ink(polygon(sandPoints()), SAND)), 120, 236))),
                Layer(shapes = listOf(ink(rect(64, 170, 112, 80, 34), FUR))),
                phase1(listOf(Layer(shapes = listOf(ink(ellipse(60, 204, 11, 20, 20), FUR), ink(ellipse(184, 214, 20, 11, -20), FUR))))),
                phase2(
                    listOf(
                        Layer(
                            shapes = listOf(
                                ink(ellipse(42, 150, 10, 26, -35), FUR),
                                ink(ellipse(198, 150, 10, 26, 35), FUR),
                                ink(circle(30, 130, 11), SNOUT),
                                ink(circle(210, 130, 11), SNOUT),
                            ),
                        ),
                    ),
                ),
                Layer(
                    shapes = listOf(
                        ink(circle(64, 70, 13), FUR),
                        fill(circle(64, 70, 6), DARK),
                        ink(circle(176, 70, 13), FUR),
                        fill(circle(176, 70, 6), DARK),
                        ink(rect(46, 64, 148, 112, 52), FUR),
                        ink(ellipse(120, 150, 50, 26), SNOUT),
                        fill(ellipse(106, 142, 5, 3.5), NOSE),
                        fill(ellipse(134, 142, 5, 3.5), NOSE),
                        hatch(52, 166, 136),
                    ),
                ),
                Layer(
                    anim = flyOff(120.0, 52.0),
                    shapes = listOf(ink(circle(120, 52, 18), Color(0xFFFFA726)), ink("M120 35 q9 -11 18 -4 q-9 7 -18 4 Z", LEAF, 2)),
                ),
                phase1(
                    listOf(
                        Layer(
                            shapes = listOf(
                                line("M76 110 Q90 122 104 110", INK, 5),
                                line("M136 110 Q150 122 164 110", INK, 5),
                                line("M110 160 Q120 167 130 160", INK, 3.5),
                            ),
                        ),
                    ),
                ),
                phase2(
                    sparkleEyes(listOf(90, 150), 106, 21, 25) +
                        Layer(
                            shapes = listOf(
                                ink("M100 158 Q120 152 140 158 Q144 206 120 210 Q96 206 100 158 Z", MOUTH, 3.5),
                                fill("M106 192 Q120 180 134 192 Q130 207 120 207 Q110 207 106 192 Z", TONGUE),
                            ),
                        ),
                ),
            ),
        ),
    ),
    front = listOf(phase2(listOf(Layer(anim = flyOff(186.0, 150.0), shapes = ball(186.0, 150.0))))),
    sfx = SfxSpec(120.0, 40.0, Color(0xFFFF9800), DayShow.P2, 36.0),
)
```

- [ ] **Step 5: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CelebrationGoldenTest'`
Expected: PASS (3 tests).

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/characters kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt
/usr/bin/git commit -m "feat(kotlin): Mochi and Capi ported, golden-checked" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Nami, Nami close-up, the crew registry

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Nami.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Characters.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/CharacterInvariantsTest.kt`

**Interfaces:**
- Consumes: Tasks 1–3; Timeline.kt `track`, `cubicBezier`, `shake`, `RISE`, `FALL`, `EASE_IN_OUT`, `EASE_OUT`, `OVERSHOOT`, `OVERSHOOT_SOFT`.
- Produces: `val NAMI: CharacterDef`, `val NAMI_CLOSE: CharacterDef`, `val CHARACTERS: Map<CharacterId, CharacterDef>`.

- [ ] **Step 1: Write the failing tests**

Add to `CelebrationGoldenTest` (imports `NAMI`, `NAMI_CLOSE`):

```kotlin
    @Test
    fun `nami matches RN`() = assertCharacter("nami", NAMI)

    @Test
    fun `nami close-up matches RN`() = assertCharacter("namiClose", NAMI_CLOSE)
```

`CharacterInvariantsTest.kt` (port of `__tests__/celebrationCharacters.test.ts`):

```kotlin
package com.workoutwarden.celebration

import com.workoutwarden.celebration.characters.CHARACTERS
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.flyOff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterInvariantsTest {
    private val all = CHARACTERS.map { (id, def) -> id.name to def } + ("NAMI_CLOSE" to NAMI_CLOSE)
    private val sampleT = listOf(0.0, 200.0, DayShow.P2 - 1, DayShow.P2, 1600.0, 2016.0, DayShow.HOLD, DayShow.DURATION)
    private val sampleClock = listOf(0.0, 777.0, 123456.0)

    private fun walk(layers: List<Layer>, visit: (Layer) -> Unit) {
        for (l in layers) {
            visit(l)
            walk(l.children, visit)
        }
    }

    @Test
    fun `every crew member is registered`() = assertEquals(CharacterId.entries.toSet(), CHARACTERS.keys)

    @Test
    fun `only well-formed SVG paths`() {
        for ((name, def) in all) {
            walk(def.back + def.body + def.front) { l ->
                for (s in l.shapes) {
                    assertTrue("$name ${s.d}", s.d.startsWith("M"))
                    assertFalse("$name ${s.d}", Regex("NaN|Infinity").containsMatchIn(s.d))
                }
                l.clip?.let { assertTrue(name, it.startsWith("M")) }
            }
        }
    }

    @Test
    fun `animates to finite numbers at every sample time`() {
        for ((name, def) in all) {
            walk(def.back + def.body + def.front) { l ->
                val anim = l.anim ?: return@walk
                for (t in sampleT) for (c in sampleClock) {
                    val s = anim(t, c)
                    for (v in listOf(s.opacity, s.tx, s.ty, s.rot, s.sx, s.sy, s.ox, s.oy)) assertTrue("$name t=$t c=$c", v.isFinite())
                }
            }
        }
    }

    @Test
    fun `SFX settled by DayShow HOLD (the finale freezes there)`() {
        for ((name, def) in all) assertTrue(name, def.sfx.t0 + 256 <= DayShow.HOLD)
    }

    @Test
    fun `every character has a body to outline`() {
        for ((name, def) in all) assertTrue(name, def.body.isNotEmpty())
    }

    @Test
    fun `capi's yuzu stays put before phase 2 and is gone by HOLD`() {
        assertEquals(LayerState(), flyOff(120.0, 52.0)(DayShow.P2 - 1, 0.0))
        assertEquals(0.0, flyOff(120.0, 52.0)(DayShow.HOLD, 0.0).opacity, 0.0)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*'`
Expected: FAIL — `Unresolved reference 'NAMI'` / `'CHARACTERS'`.

- [ ] **Step 3: Implement `characters/Nami.kt`** (port of `characters/nami.ts`; top-level declaration order matters — vals used while building `NAMI`/`NAMI_CLOSE` come first)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.EASE_IN_OUT
import com.workoutwarden.celebration.EASE_OUT
import com.workoutwarden.celebration.FALL
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.OVERSHOOT_SOFT
import com.workoutwarden.celebration.RISE
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.cubicBezier
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.polygon
import com.workoutwarden.celebration.rect
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.shake
import com.workoutwarden.celebration.track
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Nami the otter (activity: surf), ported 1:1 from characters/nami.ts.
// NAMI: small rider on a Hokusai wave → backflip with board off the lip → landing splash →
// close-up inset panel with star eyes (the phase-2 big effect). The flip follows the motion
// rule: X linear, Y rise/fall, one continuous rotation curve.
// NAMI_CLOSE: close-up with splash crown, used only by the week finale and only rendered at
// DayShow.HOLD — phase-2 pose only.

private val FUR = Color(0xFF8D5B3E)
private val LIGHT = Color(0xFFE8CBA0)
private val SEA = Color(0xFF0277BD)
private val SEA_LIGHT = Color(0xFF4FC3F7)
private val BOARD = Color(0xFFFFEB3B)
private val STRIPE = Color(0xFFE53935)
private val NOSE = Color(0xFF3E2723)
private val EAR_INNER = Color(0xFFC48B6A)
private val BG = SceneBg(Color(0xFFB3E5FC), Color(0xFF81D4FA))

private const val WAVE =
    "M0 240 L0 70 C 20 30, 80 20, 115 50 C 118 54, 116 60, 110 60 C 92 56, 76 66, 78 86 C 80 104, 98 110, 108 104 " +
        "C 96 140, 96 180, 120 214 L240 214 L240 240 Z"
private const val TRAIL = "M128 150 C 110 40, 210 30, 196 196"

// Timings = prototype percentages of 3.2 s.
private val FX = listOf(seg(1216, 2016, 0, 66))
private val FY = listOf(seg(1216, 1600, 0, -90, RISE), seg(1600, 2016, -90, 30, FALL))
private val FR = listOf(seg(1216, 1984, 0, -360, EASE_IN_OUT))
private val SQX = listOf(seg(1984, 2080, 1, 1.18, EASE_OUT), seg(2080, 2304, 1.18, 1, OVERSHOOT))
private val SQY = listOf(seg(1984, 2080, 1, 0.8, EASE_OUT), seg(2080, 2304, 0.8, 1, OVERSHOOT))
private val TRAIL_END = listOf(seg(1248, 1920, 0, 1))
private val TRAIL_OPACITY = listOf(seg(1216, 1248, 0, 1), seg(1920, 2400, 1, 0))
private val LAUNCH_OPACITY = listOf(seg(1216, 1248, 0, 1), seg(1760, 1920, 1, 0))
private val LAND_SCALE = listOf(seg(1984, 2304, 0, 1, OVERSHOOT))
private const val INSET_T0 = 2048.0
private const val INSET_MS = 288.0

private fun foam(x: Number, y: Number, r: Number) = Shape(circle(x, y, r), fill = WHITE, stroke = INK, sw = 2.5)

private val fx: LayerAnim = { t, _ -> LayerState(tx = track(FX, t)) }
private val fy: LayerAnim = { t, _ -> LayerState(ty = track(FY, t)) }
private val fr: LayerAnim = { t, _ -> LayerState(rot = track(FR, t), ox = 128.0, oy = 146.0) }
private val squash: LayerAnim = { t, _ -> LayerState(sx = track(SQX, t), sy = track(SQY, t), ox = 128.0, oy = 182.0) }
private val carve: LayerAnim = { _, c ->
    val p = pingPong(c, 2200.0)
    LayerState(ty = -4 * p, rot = -3 + 7 * p, ox = 128.0, oy = 180.0)
}

/** Full-body rider in its own 240² space (board centre ≈ 146,204). */
private fun rider(): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(ellipse(146, 204, 74, 12, -10), BOARD),
            line("M86 212 L206 191", STRIPE, 4, Cap.BUTT),
            ink("M126 186 Q100 194 90 206 Q112 206 132 196 Z", FUR),
            ink(ellipse(138, 200, 10, 6), FUR),
            ink(ellipse(164, 196, 10, 6), FUR),
            ink(ellipse(150, 168, 30, 32), FUR),
            fill(ellipse(150, 174, 18, 21), LIGHT),
        ),
    ),
    phase1(listOf(Layer(shapes = listOf(ink(ellipse(112, 160, 18, 8, -20), FUR), ink(ellipse(188, 158, 18, 8, 20), FUR))))),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(114, 136, 8, 20, -35), FUR),
                    ink(ellipse(186, 136, 8, 20, 35), FUR),
                    ink(circle(104, 118, 8), LIGHT),
                    ink(circle(196, 118, 8), LIGHT),
                ),
            ),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(circle(116, 92, 10), FUR),
            ink(circle(184, 92, 10), FUR),
            ink(ellipse(150, 118, 42, 36), FUR),
            fill(ellipse(150, 130, 30, 21), LIGHT),
            fill(rect(126, 90, 20, 9, 3), INK),
            fill(rect(154, 90, 20, 9, 3), INK),
            line("M146 94 L154 94", INK, 3, Cap.BUTT),
            fill(ellipse(150, 126, 7, 5), NOSE),
        ),
    ),
    phase1(sparkleEyes(listOf(136, 164), 114, 8, 10) + Layer(shapes = listOf(line("M142 134 Q146 139 150 134 Q154 139 158 134", INK, 3)))),
    phase2(
        listOf(
            starEye(136, 116, 1.2),
            starEye(164, 116, 1.2),
            Layer(shapes = listOf(ink("M138 134 Q150 130 162 134 Q160 154 150 154 Q140 154 138 134 Z", MOUTH, 3))),
        ),
    ),
)

/** Star-eyed close-up face (240² space) — inset panel and NAMI_CLOSE. */
private fun faceStar(): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(circle(58, 70, 16), FUR),
            fill(circle(58, 70, 7), EAR_INNER),
            ink(circle(182, 70, 16), FUR),
            fill(circle(182, 70, 7), EAR_INNER),
            ink(ellipse(120, 112, 74, 60), FUR),
            fill(ellipse(120, 134, 54, 34), LIGHT),
            fill(rect(76, 62, 36, 15, 6), INK),
            fill(rect(128, 62, 36, 15, 6), INK),
            line("M112 68 L128 68", INK, 4, Cap.BUTT),
            line("M82 66 l8 0", SEA_LIGHT, 3),
            line("M134 66 l8 0", SEA_LIGHT, 3),
            hatch(58, 160, 148),
            fill(ellipse(120, 130, 11, 7.5), NOSE),
            fill(ellipse(116, 127, 3.5, 2), WHITE, 0.8),
            line("M74 140 L46 134 M74 146 L46 150 M166 140 L194 134 M166 146 L194 150", INK, 2.5),
        ),
    ),
    starEye(90, 112, 2.1),
    starEye(150, 112, 2.1),
    Layer(
        shapes = listOf(
            ink("M98 142 Q120 136 142 142 Q138 174 120 174 Q102 174 98 142 Z", MOUTH, 3.5),
            fill("M108 164 Q120 155 132 164 Q128 172 120 172 Q112 172 108 164 Z", TONGUE),
        ),
    ),
)

private fun panelFocusLines(): List<Shape> = List(36) { i ->
    val a = i / 36.0 * PI * 2
    val w = 0.03
    fun p(ang: Double, r: Double) = (50 + cos(ang) * r) to (46 + sin(ang) * r)
    fill(polygon(listOf(p(a - w, 90.0), p(a + w, 90.0), p(a, 30.0 + (i % 3) * 6))), INK)
}

/** Inset panel: 100×92, `translate(132 10) rotate(5 50 46)`, slams in after landing. */
private val INSET = Layer(
    anim = { t, _ ->
        if (t < INSET_T0) {
            LayerState(opacity = 0.0)
        } else {
            val p = min(1.0, (t - INSET_T0) / INSET_MS)
            val e = cubicBezier(OVERSHOOT_SOFT, p)
            val s = 2.4 - 1.4 * e
            LayerState(opacity = min(1.0, p / 0.4), sx = s, sy = s, rot = -12 * (1 - e), ox = 182.0, oy = 56.0)
        }
    },
    children = listOf(
        Layer(
            anim = { _, _ -> LayerState(tx = 132.0, ty = 10.0, rot = 5.0, ox = 50.0, oy = 46.0) },
            children = listOf(
                Layer(
                    clip = rect(0, 0, 100, 92),
                    shapes = listOf(fill(rect(0, 0, 100, 92), WHITE)) + panelFocusLines(),
                    children = listOf(place(-3, -14, 0.44, faceStar())),
                ),
                Layer(shapes = listOf(Shape(rect(0, 0, 100, 92), stroke = INK, sw = 5.0, join = Join.MITER))),
            ),
        ),
    ),
)

private val BURST = listOf(Triple(-14, -10, 5), Triple(-4, -18, 6), Triple(8, -14, 4), Triple(14, -4, 5), Triple(-10, 4, 4))

val NAMI = CharacterDef(
    bg = BG,
    back = listOf(
        Layer(
            shapes = listOf(
                ink(WAVE, SEA),
                line("M14 80 C 30 50, 70 42, 100 54", SEA_LIGHT, 5),
                line("M20 130 C 30 110, 50 104, 66 110", SEA_LIGHT, 5),
                foam(112, 56, 6),
                foam(102, 46, 5),
                foam(90, 41, 4),
                line("M118 214 Q150 206 180 214 T240 212", WHITE, 5),
            ),
        ),
        Layer(
            anim = { t, _ -> LayerState(opacity = track(TRAIL_OPACITY, t)) },
            shapes = listOf(
                Shape(TRAIL, stroke = INK, sw = 12.0, cap = Cap.ROUND, trimEnd = TRAIL_END),
                Shape(TRAIL, stroke = WHITE, sw = 7.0, cap = Cap.ROUND, trimEnd = TRAIL_END),
            ),
        ),
        Layer(
            anim = { t, _ -> LayerState(opacity = track(LAUNCH_OPACITY, t)) },
            children = BURST.mapIndexed { i, (dx, dy, r) ->
                drip(Shape(circle(116 + dx, 104 + dy, r), fill = WHITE, stroke = INK, sw = 2.0), i * 70)
            },
        ),
        Layer(
            anim = { t, _ ->
                val s = track(LAND_SCALE, t)
                LayerState(opacity = if (t >= 1984) 1.0 else 0.0, sx = s, sy = s, ox = 192.0, oy = 214.0)
            },
            shapes = listOf(ink(polygon(170 to 214, 176 to 190, 184 to 206, 192 to 184, 200 to 206, 208 to 188, 214 to 214), WHITE, 3)),
        ),
    ),
    body = listOf(
        Layer(
            anim = fx,
            children = listOf(
                Layer(
                    anim = fy,
                    children = listOf(
                        Layer(
                            anim = fr,
                            children = listOf(
                                Layer(
                                    anim = squash,
                                    children = listOf(Layer(anim = carve, children = listOf(place(37.5, 49.5, 0.62, rider())))),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    ),
    front = listOf(INSET),
    sfx = SfxSpec(66.0, 40.0, WHITE, 1472.0, 36.0),
)

private fun crownPoints(): List<Pair<Double, Double>> = List(30) { i ->
    val a = i / 30.0 * PI * 2
    val r = if (i % 2 == 1) 92.0 else 124.0 + (if (i % 4 == 0) 14 else 0)
    (120 + cos(a) * r) to (140 + sin(a) * r)
}

private val DROPS = listOf(Triple(30, 60, 7), Triple(206, 70, 6), Triple(22, 150, 5), Triple(218, 150, 7), Triple(60, 20, 5), Triple(184, 18, 5))

val NAMI_CLOSE = CharacterDef(
    bg = BG,
    back = listOf(
        flick(listOf(ink(polygon(crownPoints()), Color(0xFFE1F5FE))), 120, 260),
        Layer(shapes = listOf(fill(circle(120, 140, 84), SEA_LIGHT, 0.55))),
    ) +
        DROPS.mapIndexed { i, (x, y, r) -> drip(Shape(circle(x, y, r), fill = SEA_LIGHT, stroke = INK, sw = 2.5), i * 80) } +
        Layer(shapes = listOf(ink("M0 222 Q30 212 60 222 T120 222 T180 222 T240 222 V240 H0 Z", SEA))),
    body = listOf(
        Layer(
            anim = { t, c ->
                val o = shake(t, c, DayShow.P2, DayShow.SHAKE_END, 4.0)
                LayerState(tx = o.x, ty = -18 + o.y, rot = -5.0, ox = 120.0, oy = 230.0)
            },
            children = listOf(
                Layer(
                    shapes = listOf(
                        ink(ellipse(120, 230, 100, 13, -5), BOARD),
                        line("M26 236 L214 220", STRIPE, 4, Cap.BUTT),
                        ink(ellipse(120, 200, 42, 30), FUR),
                        fill(ellipse(120, 206, 24, 20), LIGHT),
                        ink(ellipse(60, 166, 9, 24, -40), FUR),
                        ink(ellipse(180, 166, 9, 24, 40), FUR),
                        ink(circle(44, 148, 11), LIGHT),
                        ink(circle(196, 148, 11), LIGHT),
                    ),
                ),
            ) + faceStar(),
        ),
    ),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
```

`characters/Characters.kt`:

```kotlin
package com.workoutwarden.celebration.characters

import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.CharacterId

/** The crew registry (characters/index.ts). */
val CHARACTERS: Map<CharacterId, CharacterDef> = mapOf(
    CharacterId.TARO to TARO,
    CharacterId.MOCHI to MOCHI,
    CharacterId.NAMI to NAMI,
    CharacterId.CAPI to CAPI,
)
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*'`
Expected: PASS (golden 5, invariants 6, plus the existing Timeline/Scenes/Cues tests).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/characters kotlin/app/src/test/java/com/workoutwarden/celebration
/usr/bin/git commit -m "feat(kotlin): Nami, Nami close-up and the crew registry, golden-checked" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Week-finale art

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/FinaleArt.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationGoldenTest.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/FinaleArtTest.kt`

**Interfaces:**
- Consumes: Tasks 1–4; `WeekShow`, `track`, `EASE_OUT`; `WORDS`, `CharacterId`.
- Produces:
  - Page geometry: `PAGE_W = 300.0`, `PAGE_H = 640.0`, `BANNER_BAR: String`, `BANNER_SUB = "W E E K   C L E A R"`.
  - Page layers: `PAGE_BG`, `DIM`, `FLASH`, `FLASH2: Layer`, `CONFETTI: List<Layer>`.
  - Panels: `enum PanelFit { MEET, SLICE }`, `data class PanelSpec(def, word, fit, rot: Double, pts: List<Pair<Number, Number>>)`, `data class Panel(spec, x, y, w, h, sc, x0, y0, cx, cy: Double, outline: String, dotsPath: String)`, `fun layoutPanel(p: PanelSpec): Panel`, `val PANELS: List<Panel>`.
  - `fun tapHintAlpha(t: Double): Float`.

- [ ] **Step 1: Write the failing tests**

Add to `CelebrationGoldenTest`:

```kotlin
    @Test
    fun `finale page layers match RN`() =
        assertScene("finale", golden.getJSONObject("finale"), listOf("page" to listOf(PAGE_BG, DIM, FLASH, FLASH2), "confetti" to CONFETTI))

    @Test
    fun `finale banner and panel layout match RN`() {
        val f = golden.getJSONObject("finale")
        assertPathEquals("banner bar", f.getString("bannerBar"), BANNER_BAR)
        val panels = f.getJSONArray("panels")
        assertEquals(panels.length(), PANELS.size)
        PANELS.forEachIndexed { i, p ->
            val j = panels.getJSONObject(i)
            for ((k, v) in listOf("x" to p.x, "y" to p.y, "w" to p.w, "h" to p.h, "sc" to p.sc, "x0" to p.x0, "y0" to p.y0, "cx" to p.cx, "cy" to p.cy)) {
                assertEquals("panel $i $k", j.getDouble(k), v, 1e-9)
            }
            assertPathEquals("panel $i outline", j.getString("outline"), p.outline)
            assertPathEquals("panel $i dots", j.getString("dotsPath"), p.dotsPath)
        }
    }
```

(imports: `org.junit.Assert.assertEquals`.)

`FinaleArtTest.kt`:

```kotlin
package com.workoutwarden.celebration

import com.workoutwarden.celebration.characters.CAPI
import com.workoutwarden.celebration.characters.MOCHI
import com.workoutwarden.celebration.characters.NAMI_CLOSE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Test

class FinaleArtTest {
    @Test
    fun `the four panels are Taro, Mochi, Nami close-up, Capi with each one's first word`() {
        assertEquals(listOf(TARO, MOCHI, NAMI_CLOSE, CAPI), PANELS.map { it.spec.def })
        assertEquals(
            listOf(CharacterId.TARO, CharacterId.MOCHI, CharacterId.NAMI, CharacterId.CAPI).map { WORDS.getValue(it)[0] },
            PANELS.map { it.spec.word },
        )
    }

    @Test
    fun `tap hint stays hidden, then blinks every half second`() {
        assertEquals(0f, tapHintAlpha(WeekShow.STATS_T0 + 399), 0f)
        assertEquals(1f, tapHintAlpha(WeekShow.STATS_T0 + 400), 0f)
        assertEquals(0.25f, tapHintAlpha(WeekShow.STATS_T0 + 900), 0f)
        assertEquals(1f, tapHintAlpha(WeekShow.STATS_T0 + 1400), 0f)
    }

    @Test
    fun `confetti waits for its delay, then falls`() {
        val c = CONFETTI.first()
        assertEquals(0.0, c.anim!!(0.0, 0.0).opacity, 0.0)
        assertEquals(1.0, c.anim!!(WeekShow.CONFETTI_T0 + 1300, 0.0).opacity, 0.0)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*'`
Expected: FAIL — `Unresolved reference 'PAGE_BG'`.

- [ ] **Step 3: Implement `FinaleArt.kt`** (port of `finaleArt.ts` + `layoutPanel`/`PANEL_SPECS` of `FinalePanels.tsx`)

```kotlin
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
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/FinaleArt.kt kotlin/app/src/test/java/com/workoutwarden/celebration
/usr/bin/git commit -m "feat(kotlin): week-finale art and panel layout, golden-checked" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Renderer — layers, sticker outline, SFX text

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/render/LayerRenderer.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/render/SfxText.kt`
- Create: `kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf` (copy of `assets/fonts/DelaGothicOne-celebration.ttf`)
- Create: `kotlin/licenses/OFL-DelaGothicOne.txt` (copy of `assets/fonts/OFL-DelaGothicOne.txt`)
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/render/LayerRendererTest.kt`

**Interfaces:**
- Consumes: Tasks 1–4 (`Layer`, `Shape`, `CharacterDef`, `SfxSpec`, `sfxCenter`, `TARO`); Timeline `track`, `slam`.
- Produces (package `com.workoutwarden.celebration.render`):
  - `object PathCache { fun get(d: String): Path }`, `enum DrawMode { NORMAL, OUTLINE }`, `fun dashPhase(dash: Dash, clock: Double): Double`.
  - Drawing: `fun DrawScope.drawLayer(layer, t, clock, mode)`, `fun DrawScope.drawLayers(layers, t, clock, mode)`, `fun DrawScope.drawCharacter(def, t, clock)`, `fun DrawScope.withAlpha(alpha: Double, block: DrawScope.() -> Unit)`.
  - Text: `val SFX_FONT: FontFamily`, `fun measureSfx(measurer: TextMeasurer, text: String, size: Float): TextLayoutResult`, `fun DrawScope.drawSfx(layout, spec: SfxSpec, t: Double)`, `fun skewX(k: Float): Matrix`, `ITALIC_SKEW = -0.18f`.
  - Sizes: `BANNER_SIZE = 52f`, `BANNER_SUB_SIZE = 15f`.

- [ ] **Step 1: Copy the font and licence**

```bash
mkdir -p kotlin/app/src/main/res/font kotlin/licenses
cp assets/fonts/DelaGothicOne-celebration.ttf kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf
cp assets/fonts/OFL-DelaGothicOne.txt kotlin/licenses/OFL-DelaGothicOne.txt
```

- [ ] **Step 2: Write the failing test** — a real-pixel render under Robolectric native graphics, plus the dash phase.

```kotlin
package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.characters.TARO
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerRendererTest {
    @Test
    fun `Taro in phase 1 draws background, ink nose and the white sticker border`() {
        val bmp = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(240f, 240f)) {
            drawRect(TARO.bg.color)
            // t = 1000: pop finished, before phase 2's shake.
            drawCharacter(TARO, 1000.0, 1000.0)
        }
        val px = bmp.toPixelMap()
        assertEquals(TARO.bg.color, px[2, 2]) // background corner
        assertEquals(INK, px[120, 128]) // nose: fill(ellipse(120, 128, 7, 5), INK)
        assertEquals(WHITE, px[37, 112]) // sticker border left of the head (ellipse rx 78 at x=42)
    }

    @Test
    fun `dashes march with the clock`() {
        val d = Dash(10.0, 14.0, 48.0 / 350)
        assertEquals(24.0, dashPhase(d, 0.0), 1e-9)
        assertEquals(24.0 - 48.0 / 350 * 100, dashPhase(d, 100.0), 1e-9)
        assertEquals(24.0, dashPhase(d, 175.0), 1e-9) // one full period travelled
        assertEquals(0.0, dashPhase(Dash(0.0, 0.0, 1.0), 50.0), 0.0)
    }
}
```

- [ ] **Step 3: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.*'`
Expected: FAIL — `Unresolved reference 'drawCharacter'`.

- [ ] **Step 4: Implement `render/LayerRenderer.kt`**

```kotlin
package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import com.workoutwarden.celebration.Cap
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.Join
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.track

// Draws celebration Layers on a Compose DrawScope (RN render/LayerView.tsx + CharacterView.tsx).
// Every layer's anim(t, clock) is evaluated per frame; static layers just draw. The sticker
// border is the body drawn once more underneath with fat white strokes — identical to the
// prototype's feMorphology dilate, no image filter.

/** Extra stroke width of the white sticker border (≈ 6 px each side). */
const val OUTLINE_EXTRA = 12.0

enum class DrawMode { NORMAL, OUTLINE }

/** Parsed SVG paths, shared by every frame: a character is ~100 shapes, drawn twice. */
object PathCache {
    private val cache = HashMap<String, Path>()

    fun get(d: String): Path = synchronized(cache) { cache.getOrPut(d) { PathParser().parsePathString(d).toPath() } }
}

/** Marching-dash phase: dashes travel [Dash.speed] px per ms of clock. */
fun dashPhase(dash: Dash, clock: Double): Double {
    val period = dash.on + dash.off
    return if (period > 0) period - (clock * dash.speed) % period else 0.0
}

private val EVERYWHERE = Rect(-8192f, -8192f, 8192f, 8192f)

/** Group opacity like Skia's `<Group opacity>`: the subtree composites once, so overlapping
 * shapes don't show through each other. Full opacity draws directly (no offscreen layer). */
fun DrawScope.withAlpha(alpha: Double, block: DrawScope.() -> Unit) {
    if (alpha >= 1.0) {
        block()
        return
    }
    val canvas = drawContext.canvas
    canvas.saveLayer(EVERYWHERE, Paint().apply { this.alpha = alpha.toFloat() })
    try {
        block()
    } finally {
        canvas.restore()
    }
}

/** back scenery → white sticker outline of the body → body → front overlays. */
fun DrawScope.drawCharacter(def: CharacterDef, t: Double, clock: Double) {
    drawLayers(def.back, t, clock, DrawMode.NORMAL)
    drawLayers(def.body, t, clock, DrawMode.OUTLINE)
    drawLayers(def.body, t, clock, DrawMode.NORMAL)
    drawLayers(def.front, t, clock, DrawMode.NORMAL)
}

fun DrawScope.drawLayers(layers: List<Layer>, t: Double, clock: Double, mode: DrawMode) {
    for (l in layers) drawLayer(l, t, clock, mode)
}

/** Rotate + scale about (ox, oy), then translate — RN's transform list, same order. */
fun DrawScope.drawLayer(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    val anim = layer.anim ?: return drawBody(layer, t, clock, mode)
    val s = anim(t, clock)
    if (s.opacity <= 0.0) return
    withTransform({
        translate((s.tx + s.ox).toFloat(), (s.ty + s.oy).toFloat())
        rotate(s.rot.toFloat(), Offset.Zero)
        scale(s.sx.toFloat(), s.sy.toFloat(), Offset.Zero)
        translate(-s.ox.toFloat(), -s.oy.toFloat())
    }) {
        withAlpha(s.opacity) { drawBody(layer, t, clock, mode) }
    }
}

private fun DrawScope.drawBody(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    val clip = layer.clip
    if (clip == null) drawContent(layer, t, clock, mode) else clipPath(PathCache.get(clip)) { drawContent(layer, t, clock, mode) }
}

private fun DrawScope.drawContent(layer: Layer, t: Double, clock: Double, mode: DrawMode) {
    for (s in layer.shapes) drawShape(s, t, clock, mode)
    for (c in layer.children) drawLayer(c, t, clock, mode)
}

private fun Cap?.toStrokeCap(): StrokeCap = when (this) {
    Cap.ROUND -> StrokeCap.Round
    Cap.SQUARE -> StrokeCap.Square
    Cap.BUTT, null -> StrokeCap.Butt
}

private fun Join?.toStrokeJoin(): StrokeJoin = when (this) {
    Join.MITER -> StrokeJoin.Miter
    Join.BEVEL -> StrokeJoin.Bevel
    Join.ROUND, null -> StrokeJoin.Round
}

/** The first [end] fraction of [src]'s length (Skia `end`); single-contour paths only. */
private fun trimmed(src: Path, end: Double): Path {
    if (end >= 1.0) return src
    val out = Path()
    if (end <= 0.0) return out
    val pm = PathMeasure()
    pm.setPath(src, false)
    pm.getSegment(0f, (pm.length * end).toFloat(), out, true)
    return out
}

private fun DrawScope.drawShape(shape: Shape, t: Double, clock: Double, mode: DrawMode) {
    // Dashed / trimmed shapes are strokes only (RN AnimatedShape).
    val animated = shape.dash != null || shape.trimEnd != null
    val base = PathCache.get(shape.d)
    val path = shape.trimEnd?.let { trimmed(base, track(it, t)) } ?: base
    if (mode == DrawMode.OUTLINE) {
        if (shape.noOutline) return
        if (!animated && shape.fill != null) drawPath(path, WHITE)
        val strokeWidth = if (animated || shape.stroke != null) shape.sw ?: 1.0 else 0.0
        drawPath(path, WHITE, style = Stroke((strokeWidth + OUTLINE_EXTRA).toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        return
    }
    val alpha = (shape.opacity ?: 1.0).toFloat()
    if (!animated) shape.fill?.let { drawPath(path, it, alpha) }
    val stroke = if (animated) shape.stroke ?: WHITE else shape.stroke
    if (stroke != null) {
        val effect = shape.dash?.let { PathEffect.dashPathEffect(floatArrayOf(it.on.toFloat(), it.off.toFloat()), dashPhase(it, clock).toFloat()) }
        drawPath(
            path,
            stroke,
            alpha,
            style = Stroke((shape.sw ?: 1.0).toFloat(), cap = shape.cap.toStrokeCap(), join = shape.join.toStrokeJoin(), pathEffect = effect),
        )
    }
}
```

- [ ] **Step 5: Implement `render/SfxText.kt`**

```kotlin
package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.sfxCenter
import com.workoutwarden.celebration.slam

// Katakana SFX ("ヤッタ!!", render/SfxText.tsx): ink stroke under a coloured fill, −8° tilt,
// skewed for the italic look (Dela Gothic One has no italic), slams in from 2.8× at spec.t0.
// The font is the subset in res/font: scenes.SFX_GLYPHS + ASCII. Android falls back for a
// missing glyph (no tofu as with Skia), but a new word still needs its glyphs added to
// SFX_GLYPHS and the font re-subset so every word looks the same.

val SFX_FONT = FontFamily(Font(R.font.dela_gothic_one_celebration))
const val BANNER_SIZE = 52f
const val BANNER_SUB_SIZE = 15f
const val ITALIC_SKEW = -0.18f
private const val SLAM_MS = 256.0
private const val TILT = -8f

/** Text in art units: measured without density or font scale, so 36 = 36 units of the 240² canvas. */
private val ART_DENSITY = Density(1f, 1f)

fun measureSfx(measurer: TextMeasurer, text: String, size: Float): TextLayoutResult =
    measurer.measure(text, TextStyle(fontFamily = SFX_FONT, fontSize = size.sp), density = ART_DENSITY)

/** Skia skewX(k): x' = x + k·y. */
fun skewX(k: Float): Matrix = Matrix().apply { values[Matrix.SkewX] = k }

fun DrawScope.drawSfx(layout: TextLayoutResult, spec: SfxSpec, t: Double) {
    val s = slam(t, spec.t0, SLAM_MS, 2.8)
    if (s.opacity <= 0.0) return
    val width = layout.size.width.toDouble()
    // Long words would run off the canvas at the character's anchor.
    val x = sfxCenter(spec.x, width).toFloat()
    val cy = (spec.y - spec.size * 0.35).toFloat()
    val topLeft = Offset(x - width.toFloat() / 2, spec.y.toFloat() - layout.firstBaseline)
    withTransform({
        translate(x, cy)
        rotate(TILT, Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        transform(skewX(ITALIC_SKEW))
        translate(-x, -cy)
    }) {
        withAlpha(s.opacity) {
            drawText(layout, INK, topLeft, drawStyle = Stroke(width = 6f, join = StrokeJoin.Round))
            drawText(layout, spec.fill, topLeft)
        }
    }
}
```

- [ ] **Step 6: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.*'`
Expected: PASS (2 tests). If Robolectric can't load native graphics on this machine (`GraphicsMode` error at class load), the pixel test is removed and the rendering check moves to the device (Task 11). Ledger that as a ruling; never weaken the asserted pixels to make the test pass.

- [ ] **Step 7: Build to check the font resource**

Run: `kotlin/gradlew -p kotlin :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/render kotlin/app/src/main/res/font kotlin/licenses kotlin/app/src/test/java/com/workoutwarden/celebration/render
/usr/bin/git commit -m "feat(kotlin): celebration renderer — layer walk, sticker outline, SFX text" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Celebration audio, cues per show, the Home switch

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/CelebrationAudio.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/SoundPoolCelebrationAudio.kt`
- Create: `kotlin/scripts/fetch-celebration-sounds.sh`, `kotlin/scripts/celebration-sounds.txt` (copy of `scripts/celebration-sounds.txt`)
- Modify: `.gitignore`, `kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeViewModel.kt`, `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/CuesTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/ui/home/HomeViewModelTest.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/RecordingAudio.kt`, `ShowCuesTest.kt`, `CelebrationAudioTest.kt`

**Interfaces:**
- Consumes: `CueRunner`, `CueKey`, `scheduleShow`, `ALL_SOUNDS` (Cues.kt); `getSetting` (data).
- Produces:
  - `const val SOUND_SETTING_KEY = "sound_enabled"`, `fun soundEnabledFromSetting(value: String?): Boolean` (moved from `ui/home/HomeViewModel.kt` into `celebration/CelebrationAudio.kt`).
  - `interface CelebrationAudio : CueRunner { fun preload(names: List<String>); fun setEnabled(on: Boolean); object Silent }`.
  - `suspend fun restoreCelebrationAudio(container: AppContainer)`.
  - `class ShowCues { fun cancelPending(); fun stop() }`, `fun startShowCues(scope: CoroutineScope, key: CueKey, reducedMotion: Boolean, audio: CelebrationAudio): ShowCues`.
  - `class SoundPoolCelebrationAudio(context: Context, resolve: (String) -> Int = …) : CelebrationAudio`.
  - `AppContainer(…, celebrationAudio: CelebrationAudio = CelebrationAudio.Silent)`.

- [ ] **Step 1: Copy the manifest, add the Kotlin fetch script, extend `.gitignore`**

```bash
cp scripts/celebration-sounds.txt kotlin/scripts/celebration-sounds.txt
```

`kotlin/scripts/fetch-celebration-sounds.sh` (then `chmod +x`):

```bash
#!/usr/bin/env bash
# Downloads the celebration clips (効果音ラボ) into the Kotlin app's res/raw/. They must NOT
# be committed: the licence allows embedding them in an app but forbids redistributing the
# files, and this repo is public (.gitignore excludes res/raw/cel_*). Without them the app
# still builds — celebrations are silent. Run before a release build.
# Until the Phase 6 cutover the RN app keeps its own copy (scripts/); CuesTest keeps both
# manifests identical.
set -euo pipefail
cd "$(dirname "$0")/.."
DEST=app/src/main/res/raw
MANIFEST=scripts/celebration-sounds.txt
mkdir -p "$DEST"
fail=0
while read -r name url; do
  [[ -z "${name:-}" || "$name" == \#* ]] && continue
  out="$DEST/$name.mp3"
  [[ -s "$out" ]] && continue
  if curl -fsSL --retry 2 -m 30 -e https://soundeffect-lab.info/ -o "$out.tmp" "$url"; then
    mv "$out.tmp" "$out"
    echo "fetched $name"
  else
    rm -f "$out.tmp"
    echo "FAILED $name ($url)" >&2
    fail=1
  fi
done < "$MANIFEST"
exit $fail
```

`.gitignore` — directly below the line `android/app/src/main/res/raw/cel_*` add:

```
kotlin/app/src/main/res/raw/cel_*
```

- [ ] **Step 2: Write the failing tests**

`RecordingAudio.kt` (test support):

```kotlin
package com.workoutwarden.celebration

/** Records what a show asks of the audio, in order. Honors the switch like the real one. */
class RecordingAudio : CelebrationAudio {
    val events = mutableListOf<String>()
    var enabled = true
        private set

    override fun sound(name: String) {
        if (enabled) events += "sound:$name"
    }

    override fun vibrate(pattern: List<Long>) {
        events += "vibrate:$pattern"
    }

    override fun stopAll() {
        events += "stopAll"
    }

    override fun fadeOut(ms: Long) {
        events += "fadeOut:$ms"
    }

    override fun preload(names: List<String>) {
        events += "preload:${names.size}"
    }

    override fun setEnabled(on: Boolean) {
        enabled = on
        events += "enabled:$on"
    }
}
```

`ShowCuesTest.kt`:

```kotlin
package com.workoutwarden.celebration

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShowCuesTest {
    @Test
    fun `a show plays its cues on time`() = runTest {
        val audio = RecordingAudio()
        startShowCues(backgroundScope, CueKey.TARO, reducedMotion = false, audio = audio)
        runCurrent()
        assertEquals(listOf("sound:cel_kira1"), audio.events)
        advanceTimeBy(DayShow.P2.toLong())
        runCurrent()
        assertTrue("sound:cel_line_girl1_yattaa1" in audio.events)
        assertTrue(audio.events.any { it.startsWith("vibrate:") })
    }

    @Test
    fun `closing early stops everything — nothing starts afterwards`() = runTest {
        // Review focus 1: tap-skip / back / auto-close must leave no sound running.
        val audio = RecordingAudio()
        val cues = startShowCues(backgroundScope, CueKey.MOCHI, reducedMotion = false, audio = audio)
        advanceTimeBy(300)
        runCurrent()
        cues.stop()
        assertEquals("stopAll", audio.events.last())
        val before = audio.events.size
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(before, audio.events.size)
    }

    @Test
    fun `skipping the week finale stops pending cues but not the clip that plays`() = runTest {
        val audio = RecordingAudio()
        val cues = startShowCues(backgroundScope, CueKey.WEEK, reducedMotion = false, audio = audio)
        advanceTimeBy(400)
        runCurrent()
        cues.cancelPending()
        assertFalse("stopAll" in audio.events)
        val before = audio.events.size
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(before, audio.events.size)
    }

    @Test
    fun `reduced motion is one buzz and no sound`() = runTest {
        // Review focus 4.
        val audio = RecordingAudio()
        startShowCues(backgroundScope, CueKey.NAMI, reducedMotion = true, audio = audio)
        advanceTimeBy(5000)
        runCurrent()
        assertEquals(listOf("vibrate:[0, 80]"), audio.events)
    }
}
```

`CelebrationAudioTest.kt`:

```kotlin
package com.workoutwarden.celebration

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.R
import com.workoutwarden.data.WardenDb
import com.workoutwarden.data.setSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class CelebrationAudioTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `a loaded clip plays while the switch is on, never while it is off`() {
        // Review focus 3. timer_done stands in for a fetched cel_* clip (those aren't in git).
        val audio = SoundPoolCelebrationAudio(ctx) { if (it == "cel_kira1") R.raw.timer_done else 0 }
        audio.preload(listOf("cel_kira1", "cel_missing"))
        val pool = shadowOf(audio.poolForTest!!)
        pool.notifyResourceLoaded(R.raw.timer_done, true)
        shadowOf(Looper.getMainLooper()).idle()
        audio.sound("cel_kira1")
        assertTrue(pool.wasResourcePlayed(R.raw.timer_done))
        pool.clearPlayed()
        audio.setEnabled(false)
        audio.sound("cel_kira1")
        assertFalse(pool.wasResourcePlayed(R.raw.timer_done))
        audio.sound("cel_missing") // a clip that was never fetched is silence, not a crash
    }

    @Test
    fun `the switch defaults to on and reads the stored flag`() {
        assertTrue(soundEnabledFromSetting(null))
        assertFalse(soundEnabledFromSetting("0"))
        assertTrue(soundEnabledFromSetting("1"))
    }

    private fun container(name: String, audio: CelebrationAudio): AppContainer {
        ctx.getDatabasePath(name).delete()
        return AppContainer(WardenDb(ctx, name), io = Dispatchers.Unconfined, celebrationAudio = audio).also { runBlocking { it.initialize() } }
    }

    @Test
    fun `app start preloads every clip and restores the stored switch`() {
        val audio = RecordingAudio()
        val c = container("audio-off.db", audio)
        setSetting(c.db, SOUND_SETTING_KEY, "0")
        runBlocking { restoreCelebrationAudio(c) }
        assertEquals(listOf("preload:${ALL_SOUNDS.size}", "enabled:false"), audio.events)
    }

    @Test
    fun `nothing stored means sound on`() {
        val audio = RecordingAudio()
        runBlocking { restoreCelebrationAudio(container("audio-default.db", audio)) }
        assertTrue(audio.enabled)
    }
}
```

`CuesTest.kt` — replace the manifest block:

```kotlin
    // Manifest: the RN scripts/celebration-sounds.txt until Phase 5 moves it to kotlin/scripts/.
    private val manifestFile = File("../../scripts/celebration-sounds.txt")
```

with:

```kotlin
    // The Kotlin manifest (kotlin/scripts/). The RN app keeps its own copy until the Phase 6 cutover.
    private val manifestFile = File("../scripts/celebration-sounds.txt")
    private val rnManifestFile = File("../../scripts/celebration-sounds.txt")

    @Test
    fun `the Kotlin clip manifest equals the RN one while RN exists`() {
        assumeTrue("RN manifest gone (after the cutover)", rnManifestFile.exists())
        assertEquals(rnManifestFile.readText(), manifestFile.readText())
    }
```

`HomeViewModelTest.kt` — `sound toggles and persists`: the container gets a `RecordingAudio`, and the switch must reach it. Replace the test with:

```kotlin
    @Test
    fun `sound toggles, persists and drives the celebration audio`() {
        val audio = RecordingAudio()
        ctx.getDatabasePath("home-sound.db").delete()
        val c = AppContainer(WardenDb(ctx, "home-sound.db"), io = dispatcher, celebrationAudio = audio).also { runBlocking { it.initialize() } }
        val vm = HomeViewModel(c) { clock }
        vm.load()
        vm.toggleSound()
        assertFalse(vm.state.value.soundOn)
        assertEquals("0", getSetting(c.db, SOUND_SETTING_KEY))
        assertFalse(audio.enabled)
        vm.toggleSound()
        assertEquals("1", getSetting(c.db, SOUND_SETTING_KEY))
        assertTrue(audio.enabled)
    }
```

(imports: `com.workoutwarden.celebration.RecordingAudio`, `com.workoutwarden.celebration.SOUND_SETTING_KEY`.)

- [ ] **Step 3: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*' --tests 'com.workoutwarden.ui.home.*'`
Expected: FAIL — `Unresolved reference 'CelebrationAudio'` / `'startShowCues'`.

- [ ] **Step 4: Implement `CelebrationAudio.kt`**

```kotlin
package com.workoutwarden.celebration

import com.workoutwarden.AppContainer
import com.workoutwarden.data.getSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** settings key of the in-app sound switch on Home ("1" / "0"). */
const val SOUND_SETTING_KEY = "sound_enabled"

/** The switch defaults to on: nothing stored yet means sound. */
fun soundEnabledFromSetting(value: String?): Boolean = value != "0"

/** The sound + vibration side of the celebrations (RN sound.ts). The only mute is
 * [setEnabled] — the user keeps the phone on vibrate permanently, so the ringer mode
 * deliberately does NOT silence celebrations. Vibration ignores the switch. */
interface CelebrationAudio : CueRunner {
    fun preload(names: List<String>)

    fun setEnabled(on: Boolean)

    /** Tests and builds without a context. */
    object Silent : CelebrationAudio {
        override fun sound(name: String) = Unit

        override fun vibrate(pattern: List<Long>) = Unit

        override fun stopAll() = Unit

        override fun fadeOut(ms: Long) = Unit

        override fun preload(names: List<String>) = Unit

        override fun setEnabled(on: Boolean) = Unit
    }
}

/** App start: decode the clips long before the first show and restore the Home switch. A
 * failing read leaves the sound on — a celebration too loud beats a crash. */
suspend fun restoreCelebrationAudio(container: AppContainer) {
    container.celebrationAudio.preload(ALL_SOUNDS)
    val stored = try {
        container.withDb { getSetting(it, SOUND_SETTING_KEY) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
    container.celebrationAudio.setEnabled(soundEnabledFromSetting(stored))
}

/** One show's cues, running on coroutine timers. */
class ShowCues internal constructor(private val cancel: () -> Unit, private val audio: CelebrationAudio) {
    /** Week-finale skip: nothing new starts, what plays keeps playing (RN cancelCues). */
    fun cancelPending() = cancel()

    /** Close (auto, tap, back): nothing new starts and everything still playing stops. */
    fun stop() {
        cancel()
        audio.stopAll()
    }
}

/** Schedules [key]'s cues from 0 via [scheduleShow] (reduced motion = one buzz, no sound). */
fun startShowCues(scope: CoroutineScope, key: CueKey, reducedMotion: Boolean, audio: CelebrationAudio): ShowCues {
    val cancel = scheduleShow(
        key,
        reducedMotion,
        audio,
        setTimer = { delayMs, block ->
            scope.launch {
                delay(delayMs)
                block()
            }
        },
        clearTimer = { job: Job -> job.cancel() },
    )
    return ShowCues(cancel, audio)
}
```

- [ ] **Step 5: Implement `SoundPoolCelebrationAudio.kt`** (port of `android/.../CelebrationSoundModule.kt` + the switch + vibration)

```kotlin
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
```

- [ ] **Step 6: Wire the container and the Home switch**

`AppContainer.kt` — add the parameter after `timer` (import `com.workoutwarden.celebration.CelebrationAudio`):

```kotlin
    /** Celebration clips + vibration (SoundPool in the app, Silent in tests by default). */
    val celebrationAudio: CelebrationAudio = CelebrationAudio.Silent,
```

`HomeViewModel.kt`:
- Delete `const val SOUND_SETTING_KEY = "sound_enabled"` and `fun soundEnabledFromSetting(...)` (and their KDoc).
- Import both from `com.workoutwarden.celebration`.
- Make `toggleSound` drive the audio:

```kotlin
    fun toggleSound() = act {
        val next = !_state.value.soundOn
        _state.update { it.copy(soundOn = next) }
        container.celebrationAudio.setEnabled(next)
        container.withDb { setSetting(it, SOUND_SETTING_KEY, if (next) "1" else "0") }
    }
```

`HomeViewModelTest.kt`: replace the `ui.home` imports of `SOUND_SETTING_KEY`/`soundEnabledFromSetting` (same-package references) with `import com.workoutwarden.celebration.SOUND_SETTING_KEY`. `soundEnabledFromSetting` is no longer used there; its cases moved to `CelebrationAudioTest`.

- [ ] **Step 7: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*' --tests 'com.workoutwarden.ui.home.*'`
Expected: PASS.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add .gitignore kotlin/scripts/fetch-celebration-sounds.sh kotlin/scripts/celebration-sounds.txt kotlin/app/src/main/java/com/workoutwarden/celebration kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt kotlin/app/src/main/java/com/workoutwarden/ui/home/HomeViewModel.kt kotlin/app/src/test/java/com/workoutwarden
/usr/bin/git commit -m "feat(kotlin): celebration audio — SoundPool clips, cues per show, Home switch" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 8: The celebrations controller and its triggers

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/Celebrations.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/AppContainer.kt`, `kotlin/app/src/main/java/com/workoutwarden/WardenApplication.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/session/SessionViewModel.kt`, `ui/session/SessionModels.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/activities/ActivitiesViewModel.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/CelebrationsTest.kt`; modify `ui/session/SessionViewModelTest.kt`, `ui/session/SessionModelsTest.kt`, `ui/activities/ActivitiesViewModelTest.kt`

**Interfaces:**
- Consumes: `ScenePicker`, `CelebrationGate`, `CelebrationEvent`/`SceneEvent`/`DayEvent`/`ActivityEvent`/`WeekEvent`, `DayScene`, `FinishOutcome` (Scenes.kt); `SoundPoolCelebrationAudio` (Task 7).
- Produces:
  - `sealed interface ActiveShow { data class Day(scene: DayScene); data class Week(weekId: Long) }`.
  - `class Celebrations(scope: CoroutineScope, picker: ScenePicker = ScenePicker(), activityDelayMs: Long = 350)` with `active: StateFlow<ActiveShow?>`, `celebrate(event)`, `close()`.
  - `AppContainer.celebrations`; `const val DAY_UPDATED = "DAY UPDATED"` (replaces `finishMessage`).

- [ ] **Step 1: Write the failing tests**

`CelebrationsTest.kt`:

```kotlin
package com.workoutwarden.celebration

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CelebrationsTest {
    @Test
    fun `a finished day shows a day scene at once`() = runTest {
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 })
        c.celebrate(DayEvent("Push + Shoulder"))
        val show = c.active.value as ActiveShow.Day
        assertEquals("DAY CLEAR · PUSH + SHOULDER", show.scene.caption)
        assertTrue(show.scene.characterId in DAY_CAST)
    }

    @Test
    fun `one show at a time — a second event is dropped, the gate reopens after close`() = runTest {
        // Review focus 2.
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 })
        c.celebrate(DayEvent("A"))
        val first = c.active.value
        c.celebrate(WeekEvent(7))
        assertEquals(first, c.active.value)
        c.close()
        assertNull(c.active.value)
        c.celebrate(WeekEvent(7))
        assertEquals(ActiveShow.Week(7), c.active.value)
    }

    @Test
    fun `a new activity waits for its sheet to close, and holds the gate meanwhile`() = runTest {
        val c = Celebrations(backgroundScope, ScenePicker { 0.0 }, activityDelayMs = 350)
        c.celebrate(ActivityEvent("surf", "Surfing", 45))
        c.celebrate(DayEvent("B")) // dropped: the activity's show is already on its way
        runCurrent()
        assertNull(c.active.value)
        advanceTimeBy(351)
        runCurrent()
        val show = c.active.value as ActiveShow.Day
        assertEquals(CharacterId.NAMI, show.scene.characterId)
        assertEquals("SURFING LOGGED · 45 MIN", show.scene.caption)
    }
}
```

`SessionViewModelTest.kt`:
- In `finish, update, and the week's last day`, replace the lines from `day1.finishDay()` to `assertEquals("WEEK FINISHED", day2.state.value.toast)` with the block below.
- In `finish right after the last MARK COMPLETE sees it`, replace `assertEquals("DAY FINISHED", vm.state.value.toast)` with `assertTrue(c.celebrations.active.value is ActiveShow.Day)`.
- Imports: `com.workoutwarden.celebration.ActiveShow`, `org.junit.Assert.assertNull`.

```kotlin
        day1.finishDay()
        assertNull(day1.state.value.toast)
        assertTrue((c.celebrations.active.value as ActiveShow.Day).scene.caption.startsWith("DAY CLEAR · "))
        assertTrue(day1.state.value.session!!.finished)
        c.celebrations.close()
        day1.finishDay()
        // "Update Day" never celebrates.
        assertEquals(DAY_UPDATED, day1.state.value.toast)
        assertNull(c.celebrations.active.value)
        val day2 = SessionViewModel(c, w, 2)
        day2.load()
        day2.finishDay()
        assertEquals(ActiveShow.Week(w), c.celebrations.active.value)
```

`SessionModelsTest.kt` — replace the test `finish messages stand in for the Phase 5 celebrations` with:

```kotlin
    @Test
    fun `update and open-exercise messages`() {
        assertEquals("DAY UPDATED", DAY_UPDATED)
        assertEquals("There are still exercises open", OPEN_EXERCISES)
    }
```

(and drop its now-unused `FinishOutcome` import.)

`ActivitiesViewModelTest.kt` — add (imports: `com.workoutwarden.celebration.ActiveShow`, `com.workoutwarden.celebration.CharacterId`):

```kotlin
    @Test
    fun `a new entry celebrates with its activity's character, an edit never does`() {
        val c = container()
        val vm = vm(c)
        vm.openCreate() // first activity: surf
        vm.updateForm { it.copy(duration = "45") }
        vm.save()
        assertNull(c.celebrations.active.value) // waits for the sheet to animate out
        dispatcher.scheduler.advanceTimeBy(351)
        dispatcher.scheduler.runCurrent()
        val show = c.celebrations.active.value as ActiveShow.Day
        assertEquals(CharacterId.NAMI, show.scene.characterId)
        assertEquals("SURFING LOGGED · 45 MIN", show.scene.caption)
        c.celebrations.close()
        vm.openEdit(vm.state.value.sessions.single())
        vm.updateForm { it.copy(duration = "50") }
        vm.save()
        dispatcher.scheduler.advanceTimeBy(1000)
        dispatcher.scheduler.runCurrent()
        assertNull(c.celebrations.active.value)
    }
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*' --tests 'com.workoutwarden.ui.*'`
Expected: FAIL — `Unresolved reference 'Celebrations'` / `'DAY_UPDATED'`.

- [ ] **Step 3: Implement `Celebrations.kt`**

```kotlin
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
```

- [ ] **Step 4: Wire the container, the application and the ViewModels**

`AppContainer.kt` — after `celebrationAudio` (imports `com.workoutwarden.celebration.Celebrations`):

```kotlin
    /** The one celebration on screen (state only; CelebrationHost renders it). */
    val celebrations: Celebrations = Celebrations(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)),
```

`WardenApplication.kt`:

```kotlin
    val container: AppContainer by lazy { AppContainer(WardenDb(this), celebrationAudio = SoundPoolCelebrationAudio(this)) }
```

(import `com.workoutwarden.celebration.SoundPoolCelebrationAudio`.)

`SessionModels.kt` — replace `fun finishMessage(...)` and its body with:

```kotlin
/** "Update Day" (a second finish) only confirms — it never celebrates. */
const val DAY_UPDATED = "DAY UPDATED"
```

(drop the `FinishOutcome` import if unused.)

`SessionViewModel.kt` — `finishDay` becomes:

```kotlin
    /** Re-reads the session from the DB (behind every pending write) instead of trusting
     * the screen state, refuses while exercises are open, then finishes. A first finish
     * celebrates (the week finale when it closed the week); "Update Day" only confirms. */
    fun finishDay() {
        val sessionId = _state.value.session?.id ?: return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val (outcome, name) = writes.withLock {
                    container.withDb { db ->
                        val fresh = checkNotNull(fetchWeekById(db, weekId)?.sessions?.firstOrNull { it.id == sessionId }) { "Session not found" }
                        check(fresh.exercises.all { it.finished }) { OPEN_EXERCISES }
                        finishOutcome(fresh.finished, finishSession(db, sessionId, Year.now(clock()).value).weekFinished) to fresh.sessionName
                    }
                }
                val toast = if (outcome == FinishOutcome.UPDATED) DAY_UPDATED else null
                _state.update { it.copy(busy = false, toast = toast, toastIsError = false, finishCount = it.finishCount + 1) }
                when (outcome) {
                    FinishOutcome.UPDATED -> Unit
                    FinishOutcome.DAY -> container.celebrations.celebrate(DayEvent(name))
                    FinishOutcome.WEEK -> container.celebrations.celebrate(WeekEvent(weekId))
                }
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            }
        }
    }
```

(imports: `com.workoutwarden.celebration.DayEvent`, `FinishOutcome`, `WeekEvent`.)

`ActivitiesViewModel.kt` — `save` becomes (import `com.workoutwarden.celebration.ActivityEvent`):

```kotlin
    /** Only a *new* entry celebrates — edits never do. */
    fun save() {
        val s = _state.value
        val edit = s.edit ?: return
        val draft = edit.form.toDraft(s.runSelected) ?: return
        val year = Year.now(clock()).value
        sheetAction {
            container.withDb { db ->
                if (edit.editingId == null) createActivitySession(db, draft, year) else updateActivitySession(db, edit.editingId, draft.toPatch(), year)
            }
            if (edit.editingId == null) {
                s.activities.firstOrNull { it.id == draft.activityId }?.let {
                    container.celebrations.celebrate(ActivityEvent(it.slug, it.name, draft.durationMinutes))
                }
            }
        }
    }
```

- [ ] **Step 5: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: PASS (full suite).

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden
/usr/bin/git commit -m "feat(kotlin): celebrations controller; finishing a day/week and logging an activity celebrate" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 9: The day show and its host

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/ReducedMotion.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/celebration/DayCelebration.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/celebration/CelebrationHost.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/nav/WardenApp.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/ReducedMotionTest.kt`

**Interfaces:**
- Consumes: Tasks 1–8; `effectiveT`, `ShowKind`, `dayFade`, `track`, `OVERSHOOT`, `DayShow`, `CueKey.of`.
- Produces:
  - `fun reducedMotion(context: Context): Boolean`.
  - `@Composable fun DayCelebration(scene: DayScene, reduced: Boolean, onClose: () -> Unit)`.
  - `@Composable fun CelebrationHost()`.
  - Task 10 adds `WeekFinale` and fills the `ActiveShow.Week` branch of the host.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.workoutwarden.celebration

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReducedMotionTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `"Remove animations" means reduced motion`() {
        // Review focus 4.
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(reducedMotion(ctx))
        Settings.Global.putFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertFalse(reducedMotion(ctx))
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ReducedMotionTest'`
Expected: FAIL — `Unresolved reference 'reducedMotion'`.

- [ ] **Step 3: Implement `ReducedMotion.kt`**

```kotlin
package com.workoutwarden.celebration

import android.content.Context
import android.provider.Settings

/** RN useReducedMotion: the system's "Remove animations" (animator duration scale 0). */
fun reducedMotion(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ReducedMotionTest'`
Expected: PASS.

- [ ] **Step 5: Implement `ui/celebration/DayCelebration.kt`**

```kotlin
package com.workoutwarden.ui.celebration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.workoutwarden.celebration.CueKey
import com.workoutwarden.celebration.DayScene
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.ShowKind
import com.workoutwarden.celebration.characters.CHARACTERS
import com.workoutwarden.celebration.dayFade
import com.workoutwarden.celebration.dots
import com.workoutwarden.celebration.effectiveT
import com.workoutwarden.celebration.render.PathCache
import com.workoutwarden.celebration.render.drawCharacter
import com.workoutwarden.celebration.render.drawSfx
import com.workoutwarden.celebration.render.measureSfx
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.startShowCues
import com.workoutwarden.celebration.track
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.delay
import kotlin.math.min

private val DOTS_240 = dots(0, 0, 240, 240, 10, 2.2)
private val PANEL_POP = listOf(seg(0, 300, 0.6, 1, OVERSHOOT))

/** Day / activity celebration (DayCelebration.tsx): one crew member on a square sticker
 * panel, ~3.2 s, auto-closes; a tap anywhere skips. Reduced motion shows the HOLD pose, still. */
@Composable
fun DayCelebration(scene: DayScene, reduced: Boolean, onClose: () -> Unit) {
    val container = LocalAppContainer.current
    val def = CHARACTERS.getValue(scene.characterId)
    val bg = scene.bg ?: def.bg
    var t by remember { mutableDoubleStateOf(effectiveT(ShowKind.DAY, reduced, 0.0)) }
    val measurer = rememberTextMeasurer()
    val word = remember(scene.word) { measureSfx(measurer, scene.word, def.sfx.size.toFloat()) }
    val scope = rememberCoroutineScope()

    DisposableEffect(scene) {
        val cues = startShowCues(scope, CueKey.of(scene.characterId), reduced, container.celebrationAudio)
        // Auto-close, tap-skip and back all leave the composition: nothing may keep sounding.
        onDispose { cues.stop() }
    }
    LaunchedEffect(scene) {
        if (reduced) {
            delay(DayShow.DURATION.toLong())
        } else {
            val start = withFrameMillis { it }
            while (t < DayShow.DURATION) withFrameMillis { now -> t = min(DayShow.DURATION, (now - start).toDouble()) }
        }
        onClose()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = dayFade(t).toFloat() }
            .clickable(interactionSource = null, indication = null, onClickLabel = "Close celebration", onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().background(WardenColors.ink.copy(alpha = 0.6f)))
        val side = min(maxWidth - 32.dp, 380.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier
                    .graphicsLayer {
                        val s = track(PANEL_POP, t).toFloat()
                        scaleX = s
                        scaleY = s
                    }
                    .border(4.dp, WardenColors.ink)
                    .padding(4.dp)
                    .size(side),
            ) {
                drawRect(bg.color)
                val k = size.width / 240f
                withTransform({ scale(k, k, Offset.Zero) }) {
                    drawPath(PathCache.get(DOTS_240), bg.dot)
                    drawCharacter(def, t, t)
                    drawSfx(word, def.sfx, t)
                }
            }
            Column(Modifier.padding(top = 12.dp).width(side + 8.dp).background(WardenColors.ink)) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.primary))
                Text(
                    scene.caption,
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    color = WardenColors.cream,
                    fontSize = 13.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
```

- [ ] **Step 6: Implement `ui/celebration/CelebrationHost.kt`** (the week branch is a placeholder close until Task 10 replaces it in the same file)

```kotlin
package com.workoutwarden.ui.celebration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.celebration.ActiveShow
import com.workoutwarden.celebration.reducedMotion
import com.workoutwarden.celebration.restoreCelebrationAudio
import com.workoutwarden.ui.nav.LocalAppContainer

/** Shows the active celebration in a full-screen, transparent Dialog: a window of its own,
 * so it sits above open sheets and the session-detail screen (RN: a transparent Modal). */
@Composable
fun CelebrationHost() {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { restoreCelebrationAudio(container) }
    val active by container.celebrations.active.collectAsStateWithLifecycle()
    val show = active ?: return
    val reduced = remember(show) { reducedMotion(context) }
    Dialog(
        onDismissRequest = container.celebrations::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Our own backdrop (60 % ink / the ink page) — not the platform dim.
        (LocalView.current.parent as? DialogWindowProvider)?.window?.let { w -> SideEffect { w.setDimAmount(0f) } }
        when (show) {
            is ActiveShow.Day -> DayCelebration(show.scene, reduced, container.celebrations::close)
            is ActiveShow.Week -> LaunchedEffect(show) { container.celebrations.close() } // Task 10: WeekFinale
        }
    }
}
```

`WardenApp.kt` — inside `CompositionLocalProvider(LocalAppContainer provides container) { … }`, after the `Scaffold(…) { … }` call, add `CelebrationHost()` (import `com.workoutwarden.ui.celebration.CelebrationHost`).

- [ ] **Step 7: Build and run the suite**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all tests pass, no new compiler warnings.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden/celebration/ReducedMotionTest.kt
/usr/bin/git commit -m "feat(kotlin): day/activity celebration show in a full-screen dialog host" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 10: The week finale

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/WeekRecap.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/render/FinaleRenderer.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/ui/celebration/WeekFinale.kt`
- Modify: `kotlin/app/src/main/java/com/workoutwarden/ui/celebration/CelebrationHost.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/WeekRecapTest.kt`

**Interfaces:**
- Consumes: Tasks 1–9; `fetchWeekRecap`, `WeekRecap`; `recapColumns`, `weekHeader`, `BANNER_WORD`; Timeline `thud`, `slam`, `slamPanel`, `WeekShow`.
- Produces:
  - `fun isoWeekRange(today: LocalDate): Pair<String, String>`, `suspend fun loadWeekRecap(container, weekId, today): WeekRecap?`.
  - `fun DrawScope.drawFinalePage(t: Double, words: List<TextLayoutResult>, banner: TextLayoutResult, sub: TextLayoutResult)`.
  - `@Composable fun WeekFinale(weekId: Long, reduced: Boolean, onClose: () -> Unit)`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.workoutwarden.celebration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.AppContainer
import com.workoutwarden.data.WardenDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class WeekRecapTest {
    @Test
    fun `the activity count covers the ISO week (Monday to Sunday) of today`() {
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 10, 3))) // Saturday
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 9, 28))) // Monday itself
        assertEquals("2026-09-28" to "2026-10-04", isoWeekRange(LocalDate.of(2026, 10, 4))) // Sunday
    }

    @Test
    fun `a recap that can't be read is null — the finale plays without its stats`() {
        // Review focus 5.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getDatabasePath("recap.db").delete()
        val c = AppContainer(WardenDb(ctx, "recap.db"), io = Dispatchers.Unconfined).also { runBlocking { it.initialize() } }
        assertNull(runBlocking { loadWeekRecap(c, 999, LocalDate.of(2026, 10, 3)) })
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.WeekRecapTest'`
Expected: FAIL — `Unresolved reference 'isoWeekRange'`.

- [ ] **Step 3: Implement `WeekRecap.kt`**

```kotlin
package com.workoutwarden.celebration

import com.workoutwarden.AppContainer
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.data.fetchWeekRecap
import kotlinx.coroutines.CancellationException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** RN `startOfWeek(new Date())` … +6: the ISO week (Mon–Sun) whose activities the finale counts. */
fun isoWeekRange(today: LocalDate): Pair<String, String> {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    return monday.toString() to monday.plusDays(6).toString()
}

/** The finale still plays — just without the stats bar — when the recap can't be read. */
suspend fun loadWeekRecap(container: AppContainer, weekId: Long, today: LocalDate): WeekRecap? = try {
    val (from, to) = isoWeekRange(today)
    container.withDb { fetchWeekRecap(it, weekId, from, to) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
```

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.WeekRecapTest'`
Expected: PASS (2 tests).

- [ ] **Step 5: Implement `render/FinaleRenderer.kt`** (FinalePanels.tsx + the canvas part of WeekFinale.tsx)

```kotlin
package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import com.workoutwarden.celebration.BANNER_BAR
import com.workoutwarden.celebration.CONFETTI
import com.workoutwarden.celebration.DIM
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.FLASH
import com.workoutwarden.celebration.FLASH2
import com.workoutwarden.celebration.PAGE_BG
import com.workoutwarden.celebration.PANELS
import com.workoutwarden.celebration.Panel
import com.workoutwarden.celebration.WeekShow
import com.workoutwarden.celebration.slam
import com.workoutwarden.celebration.slamPanel
import com.workoutwarden.celebration.thud
import com.workoutwarden.ui.theme.WardenColors

/** The finale page in 300×640 page units: flash → four slanted panels slam in (each
 * character frozen at DayShow.HOLD, its loops on the week clock) → dim + 週クリア!! banner +
 * page thud + confetti. [words] = one measured SFX per panel. */
fun DrawScope.drawFinalePage(t: Double, words: List<TextLayoutResult>, banner: TextLayoutResult, sub: TextLayoutResult) {
    val o = thud(t)
    withTransform({ translate(o.x.toFloat(), o.y.toFloat()) }) {
        drawLayer(PAGE_BG, t, t, DrawMode.NORMAL)
        PANELS.forEachIndexed { i, p -> drawPanel(p, i, t, words[i]) }
        drawLayer(DIM, t, t, DrawMode.NORMAL)
    }
    drawBanner(t, banner, sub)
    drawLayers(CONFETTI, t, t, DrawMode.NORMAL)
    drawLayer(FLASH, t, t, DrawMode.NORMAL)
    drawLayer(FLASH2, t, t, DrawMode.NORMAL)
}

private fun DrawScope.drawPanel(p: Panel, index: Int, t: Double, word: TextLayoutResult) {
    val s = slamPanel(t, WeekShow.PANEL_T0 + index * WeekShow.PANEL_STEP, p.spec.rot)
    if (s.opacity <= 0.0) return
    val cx = p.cx.toFloat()
    val cy = p.cy.toFloat()
    withTransform({
        translate(cx, cy)
        rotate(s.rot.toFloat(), Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        translate(-cx, -cy)
    }) {
        withAlpha(s.opacity) {
            val outline = PathCache.get(p.outline)
            clipPath(outline) {
                drawRect(p.spec.def.bg.color, Offset(p.x.toFloat(), p.y.toFloat()), Size(p.w.toFloat(), p.h.toFloat()))
                drawPath(PathCache.get(p.dotsPath), p.spec.def.bg.dot)
                withTransform({
                    translate(p.x0.toFloat(), p.y0.toFloat())
                    scale(p.sc.toFloat(), p.sc.toFloat(), Offset.Zero)
                }) {
                    drawCharacter(p.spec.def, DayShow.HOLD, t)
                    drawSfx(word, p.spec.def.sfx, DayShow.HOLD)
                }
            }
            drawPath(outline, WardenColors.cream, style = Stroke(4f, join = StrokeJoin.Miter))
        }
    }
}

private fun DrawScope.drawBanner(t: Double, word: TextLayoutResult, sub: TextLayoutResult) {
    val s = slam(t, WeekShow.BANNER_T0, WeekShow.BANNER_MS, 3.0)
    if (s.opacity <= 0.0) return
    withTransform({
        translate(150f, 314f)
        rotate(-12f, Offset.Zero)
        scale(s.scale.toFloat(), s.scale.toFloat(), Offset.Zero)
        translate(-150f, -314f)
    }) {
        withAlpha(s.opacity) {
            val bar = PathCache.get(BANNER_BAR)
            drawPath(bar, WardenColors.primary)
            drawPath(bar, WardenColors.ink, style = Stroke(6f))
            val topLeft = Offset(150f - word.size.width / 2f, 324f - word.firstBaseline)
            withTransform({
                translate(150f, 324f)
                transform(skewX(ITALIC_SKEW))
                translate(-150f, -324f)
            }) {
                drawText(word, WardenColors.ink, topLeft, drawStyle = Stroke(width = 7f, join = StrokeJoin.Round))
                drawText(word, WardenColors.cream, topLeft)
            }
            drawText(sub, WardenColors.ink, Offset(150f - sub.size.width / 2f, 352f - sub.firstBaseline))
        }
    }
}
```

- [ ] **Step 6: Implement `ui/celebration/WeekFinale.kt`**

```kotlin
package com.workoutwarden.ui.celebration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.celebration.BANNER_SUB
import com.workoutwarden.celebration.BANNER_WORD
import com.workoutwarden.celebration.CueKey
import com.workoutwarden.celebration.Ease
import com.workoutwarden.celebration.PAGE_H
import com.workoutwarden.celebration.PAGE_W
import com.workoutwarden.celebration.PANELS
import com.workoutwarden.celebration.ShowCues
import com.workoutwarden.celebration.ShowKind
import com.workoutwarden.celebration.WeekShow
import com.workoutwarden.celebration.effectiveT
import com.workoutwarden.celebration.loadWeekRecap
import com.workoutwarden.celebration.recapColumns
import com.workoutwarden.celebration.render.BANNER_SIZE
import com.workoutwarden.celebration.render.BANNER_SUB_SIZE
import com.workoutwarden.celebration.render.drawFinalePage
import com.workoutwarden.celebration.render.measureSfx
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.startShowCues
import com.workoutwarden.celebration.tapHintAlpha
import com.workoutwarden.celebration.track
import com.workoutwarden.celebration.weekHeader
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import kotlin.math.min

private val HEADER_IN = listOf(seg(0, 450, -140, 0, Ease(0.3, 1.3, 0.6, 1.0)))
private val STATS_IN = listOf(seg(WeekShow.STATS_T0, WeekShow.STATS_T0 + 500, 180, 0, Ease(0.3, 1.2, 0.6, 1.0)))

/** Week finale "manga page" (WeekFinale.tsx). The first tap during the show jumps to the end;
 * a tap after the end closes. No auto-close. Reduced motion renders the finished page, still. */
@Composable
fun WeekFinale(weekId: Long, reduced: Boolean, onClose: () -> Unit) {
    val container = LocalAppContainer.current
    var t by remember { mutableDoubleStateOf(effectiveT(ShowKind.WEEK, reduced, 0.0)) }
    // Where the running week clock starts; null = not running (reduced motion).
    var runFrom by remember { mutableStateOf<Double?>(if (reduced) null else 0.0) }
    var recap by remember { mutableStateOf<WeekRecap?>(null) }
    val cues = remember { mutableStateOf<ShowCues?>(null) }
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val words = remember { PANELS.map { measureSfx(measurer, it.spec.word, it.spec.def.sfx.size.toFloat()) } }
    val banner = remember { measureSfx(measurer, BANNER_WORD, BANNER_SIZE) }
    val sub = remember { measureSfx(measurer, BANNER_SUB, BANNER_SUB_SIZE) }

    LaunchedEffect(weekId) { recap = loadWeekRecap(container, weekId, LocalDate.now()) }
    DisposableEffect(Unit) {
        val c = startShowCues(scope, CueKey.WEEK, reduced, container.celebrationAudio)
        cues.value = c
        onDispose { c.stop() }
    }
    LaunchedEffect(runFrom) {
        val from = runFrom ?: return@LaunchedEffect
        val start = withFrameMillis { it }
        // Loops (tears, confetti) keep going after END; RUN bounds the clock.
        while (t < from + WeekShow.RUN) withFrameMillis { now -> t = from + (now - start) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(WardenColors.ink)
            .clickable(interactionSource = null, indication = null, onClickLabel = "Week clear — tap to continue") {
                if (t < WeekShow.END) {
                    cues.value?.cancelPending()
                    t = WeekShow.END
                    runFrom = WeekShow.END
                } else {
                    onClose()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val k = min(maxWidth.value / PAGE_W, maxHeight.value / PAGE_H).toFloat()
        Canvas(Modifier.size((PAGE_W * k).dp, (PAGE_H * k).dp)) {
            val px = size.width / PAGE_W.toFloat()
            withTransform({ scale(px, px, Offset.Zero) }) { drawFinalePage(t, words, banner, sub) }
        }
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .graphicsLayer { translationY = track(HEADER_IN, t).toFloat() * density }
                .background(WardenColors.ink)
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Text("MISSION ACCOMPLISHED", color = WardenColors.primary, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text(recap?.let(::weekHeader) ?: "WEEK CLEAR", color = WardenColors.cream, fontSize = 18.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
        recap?.let { r ->
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = track(STATS_IN, t).toFloat() * density }
                    .background(WardenColors.ink),
            ) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.primary))
                Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in recapColumns(r)) {
                            Column(Modifier.weight(1f)) {
                                Text(c.value, color = WardenColors.cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(c.label, color = WardenColors.faint, fontSize = 9.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(
                        "TAP TO CLOSE",
                        Modifier.fillMaxWidth().padding(top = 6.dp).graphicsLayer { alpha = tapHintAlpha(t) },
                        color = WardenColors.primary,
                        fontSize = 9.sp,
                        letterSpacing = 2.4.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
```

`CelebrationHost.kt` — replace the placeholder branch:

```kotlin
            is ActiveShow.Week -> LaunchedEffect(show) { container.celebrations.close() } // Task 10: WeekFinale
```

with:

```kotlin
            is ActiveShow.Week -> WeekFinale(show.weekId, reduced, container.celebrations::close)
```

(and drop the now-unused `LaunchedEffect` import only if nothing else uses it — `restoreCelebrationAudio` still does.)

- [ ] **Step 7: Build and run the suite**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all tests pass.

- [ ] **Step 8: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden kotlin/app/src/test/java/com/workoutwarden/celebration/WeekRecapTest.kt
/usr/bin/git commit -m "feat(kotlin): week finale manga page with recap stats" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 11: Docs, version, device check

**Files:**
- Modify: `CLAUDE.md`, `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md`, `kotlin/app/build.gradle.kts`

- [ ] **Step 1: Docs**

`CLAUDE.md`, section "Kotlin rewrite (in progress)":
- Replace the bullet `Phase boundary still open: finish/new-activity show toasts until Phase 5 (celebrations). Exercise videos open externally (ACTION_VIEW), no embedded player.` with:

```
- Celebrations (`celebration/`): characters are plain data (`characters/*.kt`, `Layer`/`Shape` in `Shapes.kt`) ported 1:1 from `src/celebration/` and checked against `src/test/resources/celebration/golden.json` (`kotlin/scripts/export-celebration-golden.ts`, run on the RN code — re-run it if an RN character changes before the cutover). Changing art = change the data, re-check golden/invariants. `render/` draws them on a `DrawScope` (group opacity via `saveLayer`, sticker border = fat white outline pass). `Celebrations` (in `AppContainer`) holds the one active show — ViewModels call `celebrate(…)`, `ui/celebration/CelebrationHost` renders it in a full-screen `Dialog` (above sheets). Cues only via `startShowCues`/`scheduleShow`; clips `res/raw/cel_*` come from `kotlin/scripts/fetch-celebration-sounds.sh` (never committed; RN keeps its own copy until Phase 6, `CuesTest` keeps both manifests equal). The Home sound switch is the only mute (`CelebrationAudio.setEnabled`). `run`/`climb` use the Taro/Mochi fallback until Phase 5b (Roadrunner, Mountain Goat).
- Exercise videos open externally (`ACTION_VIEW`), no embedded player.
```

Spec, "Carry-overs" — replace the two "Phase 5" lines with:

```
- **Phase 5a:** done (2026-10-03) — 1:1 port (Taro, Mochi, Nami, Capi, week finale) golden-checked against the RN art; shows scheduled via `scheduleShow`; the sound manifest is *copied* to `kotlin/scripts/` (RN keeps its own until Phase 6, `CuesTest` keeps both equal).
- **Phase 5b:** Roadrunner (`run`) + Mountain Goat (`climb`): prototype `crew-2-prototype.html` → approval → port; replace `FALLBACK_ACTIVITIES` by `ACTIVITY_CHARACTER` entries; new SFX glyphs → `SFX_GLYPHS` + re-subset.
- **Phase 6 (from 5a):** delete `kotlin/scripts/export-celebration-golden.ts` with `src/` (the fixture stays as the regression oracle) and drop the RN-manifest equality test.
```

- [ ] **Step 2: Version**

`kotlin/app/build.gradle.kts`: `versionCode = 48`, `versionName = "3.0.0-dev.9"`.

- [ ] **Step 3: Full suite + build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all green, no new warnings.

- [ ] **Step 4: Commit**

```bash
/usr/bin/git add CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md kotlin/app/build.gradle.kts
/usr/bin/git commit -m "docs: Phase 5a notes; version 3.0.0-dev.9" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 5: Device check (Pixel 7, `com.workoutwarden.kt`)**

1. Fetch the clips: `bash kotlin/scripts/fetch-celebration-sounds.sh`. Expected: `fetched cel_…` lines, or nothing if they're already there. Rebuild with `kotlin/gradlew -p kotlin :app:assembleDebug`.
2. Install: `adb -s 34061FDH2005AW install -r kotlin/app/build/outputs/apk/debug/app-debug.apk`. Verify with `dumpsys package com.workoutwarden.kt | grep versionName`; expected `3.0.0-dev.9`.
3. Finish a day: Taro or Mochi pops in, phase 2 slams, the SFX word and the caption `DAY CLEAR · …` show, the clips play, the phone buzzes, and the show closes after ~3.2 s. A tap during the show closes it immediately, and no clip keeps playing.
4. Log a new surf entry: Nami's backflip plus the inset, with the caption `SURFING LOGGED · … MIN`. Edit that entry: nothing plays.
5. Week finale: finish the last open day of a week. The four panels slam in, then the banner 週クリア!!, page thud and confetti, then the stats. The first tap jumps to the end, the second closes. If no week is close to done, the user triggers it on a test week, or the reviewer accepts the Robolectric/golden evidence for this one path.
6. Home: SOUND OFF → finish a day: silent, but it still buzzes.
7. Hand the visual check to the user (spec: "user approves visually on the device").

---

## Self-Review notes

- **Spec coverage:**
  - Data model and 1:1 port: Tasks 1–5.
  - Motion through Timeline only: everywhere.
  - Rendering: Canvas + `withFrameMillis` + Dialog host (Tasks 6, 9, 10).
  - SFX font via `TextMeasurer`/`drawText` (Task 6).
  - Sound: SoundPool `USAGE_GAME`, the Home switch as the only mute, clips never committed, `getIdentifier` (Task 7).
  - Reduced motion (Tasks 7, 9).
  - Golden port verification (Tasks 2–5).
  - Carry-over `scheduleShow` (Task 7).
  - Carry-over manifest: copied, not moved, because RN still needs it (decision, Task 7).
  - New characters: Phase 5b (scope split).
- **Type consistency:**
  - `CharacterDef`/`SfxSpec` (T1) are used by T2–T6, T9, T10.
  - `ShowCues`/`startShowCues` (T7) are used by T9, T10.
  - `ActiveShow`/`Celebrations` (T8) are used by T9, T10.
  - `measureSfx`/`drawSfx`/`skewX`/`ITALIC_SKEW` (T6) are used by T9, T10.
  - `loadWeekRecap` (T10).
- **Review Focus:** each line has a test in its owning task: T7 (`ShowCuesTest`, `CelebrationAudioTest`), T8 (`CelebrationsTest`), T9 (`ReducedMotionTest`), T10 (`WeekRecapTest`).
