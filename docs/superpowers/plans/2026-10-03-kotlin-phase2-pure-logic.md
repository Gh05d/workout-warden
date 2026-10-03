# Kotlin Rewrite — Phase 2: Pure Logic Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Port every piece of UI-independent logic the screens and celebrations need — colour identities incl. the diagonal day bands, heatmap/week-strip math, activity week stats (+ running pace), and the celebration timeline/scenes/cues — as plain Kotlin with JUnit tests ported 1:1 from the RN Jest suite.

**Architecture:** Pure functions and data in `domain/` (palette, heatmap math, activity stats) and `celebration/` (timeline, scenes, cues). Dates are `java.time.LocalDate` (no `Date` + local-midnight tricks); colours are Compose `Color` values (a pure JVM value class — already used in Phase 0 JVM tests). The only Compose-runtime piece is `ui/theme/DiagonalBands.kt` (a `ShaderBrush`); its geometry is a pure function and is what gets tested. Activity colours are keyed by **slug** (ids have gaps on the real device — run/climb are 181/182).

**Tech Stack:** Kotlin 2.4.20, JUnit 4, `java.time`, Compose `ui-graphics`/`ui-geometry` value types. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` (sections "Phases" row 2, "Data model → Activity colors", "UI and navigation → Day bands / Week strip", "Celebrations").

## Global Constraints

- Everything new in `kotlin/`; RN code stays unchanged. Exceptions: `CLAUDE.md`, the spec.
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`. All tests in this phase are plain JUnit (no Robolectric) except where a test needs nothing Android anyway.
- Ports are behaviour-for-behaviour from `src/components/heatmapMath.ts`, `src/components/activityStats.ts`, `src/common/planColor.ts`, `src/celebration/timeline.ts`, `src/celebration/scenes.ts`, `src/celebration/cues.ts`; every Jest case in the matching `__tests__/*.test.ts` gets a Kotlin counterpart.
- Activity colours (spec, verbatim): surf `#B3E5FC`/`#0277BD`, altinha `#FFF59D`/`#F9A825`, run `#DCEDC8`/`#689F38`, climb `#B2DFDB`/`#00897B`; unknown slug → fallback palette via a stable hash of the slug. Plan palette unchanged from `planColor.ts`.
- Colours are **never** averaged/mixed: multi-source days are hard-edged diagonal bands (135°, first colour top-left), one source = plain fill (bands helper returns `null` below two colours).
- Dates: local `YYYY-MM-DD` strings = `LocalDate.toString()`; `sessions.trained_at` is UTC without a zone marker and must be converted to the device zone (`ZoneId` parameter, default `ZoneId.systemDefault()`).
- Celebration words/glyphs, cue tables, timings: values copied verbatim from the TS files.
- `run`/`climb` have no own character until Phase 5: they go into `FALLBACK_ACTIVITIES` (Taro/Mochi on their activity colour).
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (no `$VAR`, no complex pipes) — the worktree guard refuses them; put logic into helper scripts.
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **The user lives at UTC+7:** a session finished late in the evening UTC is the *next* local day — `trainedAtLocalDay` and the week-strip check marks must follow the device zone, including across the Sunday→Monday week boundary → pinned in Task 2 (Asia/Bangkok tests).
2. **Activity ids with gaps (181/182 on the device)** must still get their own colours, never a palette wrap by id → pinned in Tasks 1 and 2 (`activityColor` by slug; `dayPaintBands` with ids 181/182).
3. **ISO week labels around New Year** (2027-01-01 is W53 of 2026) → pinned in Task 3.
4. **Pace rounding** must never render `4:60 /km`; missing/zero distance or duration → no pace → pinned in Task 3.
5. **Reduced motion schedules cues from the pinned pose:** `scheduleCues` with a `fromT` past every cue schedules nothing and `cancel()` is idempotent → pinned in Task 6.

---

## File Structure

```
kotlin/app/src/main/java/com/workoutwarden/
  domain/Palette.kt          # Palette, planColor, activityColor (by slug), diagonalBandStops
  domain/HeatmapMath.kt      # startOfWeek, streak, daysInLast, weekday labels, trainedAtLocalDay,
                             # completedScheduledWeekdays, currentWeekCells, DaySources, dayPaintBands
  domain/ActivityStats.kt    # isoWeekNumber, groupByIsoWeek, formatTotals, weeklyBarData, formatPace
  ui/theme/DiagonalBands.kt  # cssGradientLine (pure geometry) + DiagonalBandsBrush (ShaderBrush)
  celebration/Timeline.kt    # Ease, Seg, DayShow, WeekShow, cubicBezier, track, slams, loops, effectiveT
  celebration/Scenes.kt      # CharacterId, events, ScenePicker, words/glyphs, captions, recap, gate
  celebration/Cues.kt        # Cue tables, REDUCED_CUES, ALL_SOUNDS, CueRunner, scheduleCues
kotlin/app/src/test/java/com/workoutwarden/
  domain/PaletteTest.kt, domain/HeatmapMathTest.kt, domain/ActivityStatsTest.kt
  ui/theme/DiagonalBandsTest.kt
  celebration/TimelineTest.kt, celebration/ScenesTest.kt, celebration/CuesTest.kt
```

---

### Task 1: Palette, diagonal bands, palette check

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/Palette.kt`, `kotlin/app/src/main/java/com/workoutwarden/ui/theme/DiagonalBands.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/domain/PaletteTest.kt`, `kotlin/app/src/test/java/com/workoutwarden/ui/theme/DiagonalBandsTest.kt`

**Interfaces:**
- Produces: `data class Palette(val bg: Color, val fg: Color)`; `val PLAN_PALETTE: List<Palette>`; `fun planColor(planId: Long): Palette`; `val ACTIVITY_PALETTE: Map<String, Palette>`; `val ACTIVITY_FALLBACK: List<Palette>`; `fun activityColor(slug: String?): Palette`; `fun diagonalBandStops(colors: List<Color>): List<Pair<Float, Color>>?`; `fun cssGradientLine(angleDeg: Float, size: Size): Pair<Offset, Offset>`; `class DiagonalBandsBrush(stops: List<Pair<Float, Color>>) : ShaderBrush`; `fun diagonalBandsBrush(colors: List<Color>): Brush?`.

- [ ] **Step 1: Write the failing tests**

`kotlin/app/src/test/java/com/workoutwarden/domain/PaletteTest.kt`:

```kotlin
package com.workoutwarden.domain

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

class PaletteTest {
    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

    @Test
    fun `activity identities match the spec, keyed by slug`() {
        val expected = mapOf(
            "surf" to ("#B3E5FC" to "#0277BD"),
            "altinha" to ("#FFF59D" to "#F9A825"),
            "run" to ("#DCEDC8" to "#689F38"),
            "climb" to ("#B2DFDB" to "#00897B"),
        )
        for ((slug, pair) in expected) {
            val p = activityColor(slug)
            assertEquals(slug, pair, hex(p.bg) to hex(p.fg))
        }
    }

    @Test
    fun `unknown slugs get a stable fallback, never another activity's identity`() {
        val a = activityColor("kitesurf")
        assertEquals(a, activityColor("kitesurf"))
        assertTrue(a in ACTIVITY_FALLBACK)
        assertTrue(activityColor(null) in ACTIVITY_FALLBACK)
        assertTrue(ACTIVITY_FALLBACK.none { it in ACTIVITY_PALETTE.values })
    }

    @Test
    fun `plan palette is unchanged and wraps stably`() {
        assertEquals("#FFE0B2" to "#EF6C00", planColor(1).let { hex(it.bg) to hex(it.fg) })
        assertEquals(planColor(1), planColor(7))
        assertNotEquals(planColor(1), planColor(2))
    }

    @Test
    fun `activity colours are disjoint from the plan palette`() {
        val planColours = PLAN_PALETTE.flatMap { listOf(it.bg, it.fg) }.toSet()
        for (p in ACTIVITY_PALETTE.values + ACTIVITY_FALLBACK) {
            assertTrue(p.bg !in planColours && p.fg !in planColours)
        }
    }

    @Test
    fun `activity colours are perceptually distinct from each other and from plans`() {
        // CIE76 ΔE in Lab. Values at writing: fg ≥ 29.8, bg ≥ 13.1 (climb vs slate) —
        // the thresholds pin "hue-distant" so a palette edit can't drift two identities together.
        val acts = ACTIVITY_PALETTE.entries.toList()
        for (i in acts.indices) {
            for (j in i + 1 until acts.size) {
                assertTrue("${acts[i].key}/${acts[j].key} fg", deltaE(acts[i].value.fg, acts[j].value.fg) >= 25.0)
                assertTrue("${acts[i].key}/${acts[j].key} bg", deltaE(acts[i].value.bg, acts[j].value.bg) >= 12.0)
            }
            for (plan in PLAN_PALETTE) {
                assertTrue("${acts[i].key} fg vs plan", deltaE(acts[i].value.fg, plan.fg) >= 25.0)
                assertTrue("${acts[i].key} bg vs plan", deltaE(acts[i].value.bg, plan.bg) >= 12.0)
            }
        }
    }

    @Test
    fun `band stops are null below two colours`() {
        assertNull(diagonalBandStops(emptyList()))
        assertNull(diagonalBandStops(listOf(Color.Red)))
    }

    @Test
    fun `two colours split in half with a hard edge`() {
        val a = Color(0xFFEF6C00)
        val b = Color(0xFF0277BD)
        assertEquals(listOf(0f to a, 0.5f to a, 0.5f to b, 1f to b), diagonalBandStops(listOf(a, b)))
    }

    @Test
    fun `three colours split into equal thirds, each colour exactly twice`() {
        val cs = listOf(Color(0xFFAAAAAA), Color(0xFFBBBBBB), Color(0xFFCCCCCC))
        val stops = diagonalBandStops(cs)!!
        assertEquals(listOf(0f, 1f / 3, 1f / 3, 2f / 3, 2f / 3, 1f), stops.map { it.first })
        for (c in cs) assertEquals(2, stops.count { it.second == c })
    }

    private fun deltaE(a: Color, b: Color): Double {
        val (l1, a1, b1) = lab(a)
        val (l2, a2, b2) = lab(b)
        return sqrt((l1 - l2).pow(2) + (a1 - a2).pow(2) + (b1 - b2).pow(2))
    }

    private fun lab(c: Color): Triple<Double, Double, Double> {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        val r = lin(c.red)
        val g = lin(c.green)
        val bl = lin(c.blue)
        val x = (r * 0.4124 + g * 0.3576 + bl * 0.1805) / 0.95047
        val y = r * 0.2126 + g * 0.7152 + bl * 0.0722
        val z = (r * 0.0193 + g * 0.1192 + bl * 0.9505) / 1.08883
        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116
        return Triple(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
}
```

`kotlin/app/src/test/java/com/workoutwarden/ui/theme/DiagonalBandsTest.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagonalBandsTest {
    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 1e-3f)
        assertEquals(expected.y, actual.y, 1e-3f)
    }

    @Test
    fun `135 degrees on a square runs corner to corner, top-left first`() {
        val (from, to) = cssGradientLine(135f, Size(15f, 15f))
        assertOffset(Offset(0f, 0f), from)
        assertOffset(Offset(15f, 15f), to)
    }

    @Test
    fun `135 degrees on a wide box follows CSS gradient-line length`() {
        // CSS: the line passes the centre at 135°, long enough that 0 %/100 % touch the corners.
        val (from, to) = cssGradientLine(135f, Size(20f, 10f))
        assertOffset(Offset(2.5f, -2.5f), from)
        assertOffset(Offset(17.5f, 12.5f), to)
    }

    @Test
    fun `90 degrees runs left to right through the middle`() {
        val (from, to) = cssGradientLine(90f, Size(20f, 10f))
        assertOffset(Offset(0f, 5f), from)
        assertOffset(Offset(20f, 5f), to)
    }

    @Test
    fun `brush is null below two colours and value-equal otherwise`() {
        assertNull(diagonalBandsBrush(listOf(Color.Red)))
        val a = diagonalBandsBrush(listOf(Color.Red, Color.Blue))
        assertTrue(a is DiagonalBandsBrush)
        assertEquals(a, diagonalBandsBrush(listOf(Color.Red, Color.Blue)))
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.PaletteTest' --tests 'com.workoutwarden.ui.theme.DiagonalBandsTest'`
Expected: compile errors `Unresolved reference 'activityColor'`, `'cssGradientLine'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/domain/Palette.kt`:

```kotlin
package com.workoutwarden.domain

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/** One colour identity: light [bg] for fills, vivid [fg] (600–800 range) for rails,
 * bars and marks — Material-900 fgs read as near-black at small sizes. */
data class Palette(val bg: Color, val fg: Color)

private fun rgb(hex: Long) = Color(0xFF000000 or hex)

// Concept: warm tones for plans (gym — the app's orange accent family), cool
// water/nature tones for activities, so the two never look alike in the heatmap
// or the legends. Ported from planColor.ts.
val PLAN_PALETTE: List<Palette> = listOf(
    Palette(rgb(0xFFE0B2), rgb(0xEF6C00)), // orange — matches the app accent
    Palette(rgb(0xFFCDD2), rgb(0xD32F2F)), // red
    Palette(rgb(0xE1BEE7), rgb(0x8E24AA)), // violet
    Palette(rgb(0xF8BBD0), rgb(0xC2185B)), // magenta
    Palette(rgb(0xD7CCC8), rgb(0x6D4C41)), // bronze
    Palette(rgb(0xCFD8DC), rgb(0x546E7A)), // slate
)

fun planColor(planId: Long): Palette = PLAN_PALETTE[(abs(planId - 1) % PLAN_PALETTE.size).toInt()]

/** Activity identities, keyed by **slug** — never by id: ids have gaps on real
 * devices (every catalogue upsert burns an AUTOINCREMENT value; run/climb landed
 * on 181/182 on the Pixel). Surfing ocean blue and altinha all-yellow are user-
 * chosen identities; run/climb per the rewrite spec. PaletteTest pins the ΔE
 * distances between all of them and the plan palette. */
val ACTIVITY_PALETTE: Map<String, Palette> = linkedMapOf(
    "surf" to Palette(rgb(0xB3E5FC), rgb(0x0277BD)), // ocean blue
    "altinha" to Palette(rgb(0xFFF59D), rgb(0xF9A825)), // sun gold on yellow
    "run" to Palette(rgb(0xDCEDC8), rgb(0x689F38)), // light green
    "climb" to Palette(rgb(0xB2DFDB), rgb(0x00897B)), // teal
)

/** For a slug without an identity yet (a new activity before it gets one).
 * Stable per slug via String.hashCode (fixed by the JVM spec). */
val ACTIVITY_FALLBACK: List<Palette> = listOf(
    Palette(rgb(0xB2EBF2), rgb(0x0097A7)), // cyan
    Palette(rgb(0xC5CAE9), rgb(0x3949AB)), // indigo
)

fun activityColor(slug: String?): Palette =
    ACTIVITY_PALETTE[slug] ?: ACTIVITY_FALLBACK[Math.floorMod((slug ?: "").hashCode(), ACTIVITY_FALLBACK.size)]

/** Colour stops for equal-width, hard-edged bands: every colour twice, at the start
 * and the end of its slice — the repeated offset is what makes the edge hard
 * instead of a blur. Null below two colours: one source is a plain fill, cheaper
 * than a gradient.
 *
 * Bands replaced averaging in the RN app: warm plan + cool activity averaged to an
 * olive-brown belonging to neither — in any colour space, and a duration/kcal
 * weighting only moves the mud. Never reintroduce a blend. */
fun diagonalBandStops(colors: List<Color>): List<Pair<Float, Color>>? {
    if (colors.size < 2) return null
    val n = colors.size
    return colors.flatMapIndexed { i, c -> listOf(i.toFloat() / n to c, (i + 1).toFloat() / n to c) }
}
```

`kotlin/app/src/main/java/com/workoutwarden/ui/theme/DiagonalBands.kt`:

```kotlin
package com.workoutwarden.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import com.workoutwarden.domain.diagonalBandStops
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Endpoints of a CSS `linear-gradient(<angle>deg, …)` line for a box of [size]: it
 * passes through the centre, pointing along the angle (0° = up, 90° = right), and is
 * just long enough for the 0 % / 100 % stops to touch the corners — so 135° runs
 * top-left → bottom-right for any aspect ratio, like the RN cells did. */
fun cssGradientLine(angleDeg: Float, size: Size): Pair<Offset, Offset> {
    val rad = Math.toRadians(angleDeg.toDouble())
    val dx = sin(rad).toFloat()
    val dy = -cos(rad).toFloat()
    val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
    val cx = size.width / 2f
    val cy = size.height / 2f
    return Offset(cx - dx * half, cy - dy * half) to Offset(cx + dx * half, cy + dy * half)
}

/** Hard-edged diagonal bands, first colour top-left — the Compose counterpart of
 * the RN `diagonalBands` CSS gradient. Callers still paint a plain background of
 * `bands[0]` underneath, so a cell degrades to one solid colour, never to nothing. */
class DiagonalBandsBrush(private val stops: List<Pair<Float, Color>>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val (from, to) = cssGradientLine(135f, size)
        return LinearGradientShader(from, to, stops.map { it.second }, stops.map { it.first })
    }

    override fun equals(other: Any?): Boolean = other is DiagonalBandsBrush && other.stops == stops

    override fun hashCode(): Int = stops.hashCode()
}

fun diagonalBandsBrush(colors: List<Color>): Brush? = diagonalBandStops(colors)?.let(::DiagonalBandsBrush)
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.PaletteTest' --tests 'com.workoutwarden.ui.theme.DiagonalBandsTest'`
Expected: `BUILD SUCCESSFUL`; PaletteTest 8, DiagonalBandsTest 4, 0 failures.

- [ ] **Step 5: Render the palette for the user's eye (spec: "checked once rendered as 15 px cells")**

Write `.superpowers/sdd/render-palette.py` (workspace, not committed) and run it with `python3 .superpowers/sdd/render-palette.py`; it writes `.superpowers/sdd/palette-15px.png`:

```python
"""15 px heatmap-style swatches: every activity/plan as bg (1 session) and fg (2+),
plus two-band days — what the Home heatmap will show. For the user's eyeball check."""
from PIL import Image, ImageDraw

ACT = {'surf': ('#B3E5FC', '#0277BD'), 'altinha': ('#FFF59D', '#F9A825'),
       'run': ('#DCEDC8', '#689F38'), 'climb': ('#B2DFDB', '#00897B')}
PLAN = [('#FFE0B2', '#EF6C00'), ('#FFCDD2', '#D32F2F'), ('#E1BEE7', '#8E24AA')]
CELL, GAP, SCALE = 15, 3, 4  # drawn at 4x so the PNG is viewable; cells stay 15 px "logical"

def cell(draw, x, y, colors):
    s = CELL * SCALE
    if len(colors) == 1:
        draw.rectangle([x, y, x + s - 1, y + s - 1], fill=colors[0])
        return
    n = len(colors)
    for px in range(s):
        for py in range(s):
            t = (px + py) / (2 * (s - 1))  # 135°: top-left 0 → bottom-right 1
            draw.point((x + px, y + py), fill=colors[min(n - 1, int(t * n))])

rows = [[(n, [ACT[n][0]]) for n in ACT] + [('plan', [p[0]]) for p in PLAN],
        [(n, [ACT[n][1]]) for n in ACT] + [('plan', [p[1]]) for p in PLAN],
        [('surf+climb', [ACT['surf'][1], ACT['climb'][1]]), ('run+climb', [ACT['run'][1], ACT['climb'][1]]),
         ('plan+surf', [PLAN[0][1], ACT['surf'][1]]), ('plan+run+climb', [PLAN[0][1], ACT['run'][1], ACT['climb'][1]]),
         ('surf+climb bg', [ACT['surf'][0], ACT['climb'][0]])]]
w = max(len(r) for r in rows) * (CELL + GAP) * SCALE
img = Image.new('RGB', (w, len(rows) * (CELL + GAP) * SCALE), '#FAFAF7')
d = ImageDraw.Draw(img)
for ri, r in enumerate(rows):
    for ci, (_, colors) in enumerate(r):
        cell(d, ci * (CELL + GAP) * SCALE, ri * (CELL + GAP) * SCALE, colors)
img.save('.superpowers/sdd/palette-15px.png')
print('rows: 1 = bg (1 session: surf altinha run climb | plans), 2 = fg (2+), 3 = bands')
```

Look at the PNG (Read tool). Record in the ledger whether surf/climb and climb/slate are distinguishable at 15 px; the final report shows the PNG to the user for a yes/no (non-blocking — a palette change later is two hex values + this test's thresholds).

- [ ] **Step 6: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/domain/Palette.kt kotlin/app/src/main/java/com/workoutwarden/ui/theme/DiagonalBands.kt kotlin/app/src/test/java/com/workoutwarden/domain/PaletteTest.kt kotlin/app/src/test/java/com/workoutwarden/ui/theme/DiagonalBandsTest.kt
git commit -m "feat(kotlin): colour identities by slug and hard-edged diagonal band brush

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Heatmap and week-strip math

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/HeatmapMath.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/domain/HeatmapMathTest.kt`

**Interfaces:**
- Consumes: `Palette`, `planColor`, `activityColor` (Task 1); `HeatmapDatum`, `ActivityDayEntry`, `Session`, `PlanDay` (`com.workoutwarden.data`, Phase 1).
- Produces: `fun startOfWeek(d: LocalDate): LocalDate`; `fun currentWeekStreak(trained: Set<String>, today: LocalDate): Int`; `fun daysInLast(n: Int, trained: Set<String>, today: LocalDate): Int`; `val WEEKDAY_LABELS: List<String>`; `fun weekdayIndexFromLabel(label: String?): Int?`; `fun weekdaySetFromLabels(labels: Iterable<String?>): Set<Int>`; `fun trainedAtLocalDay(trainedAt: String, zone: ZoneId = ZoneId.systemDefault()): String?`; `fun completedScheduledWeekdays(sessions: List<Session>, planDays: List<PlanDay>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Set<Int>`; `data class WeekDayCell(key: String, label: String, isToday: Boolean, isFuture: Boolean, trained: Boolean, planId: Long?, scheduled: Boolean)`; `fun currentWeekCells(data: Map<String, HeatmapDatum>, today: LocalDate, scheduledWeekdays: Set<Int> = emptySet()): List<WeekDayCell>`; `data class DaySources(plan: HeatmapDatum? = null, activities: List<ActivityDayEntry> = emptyList())`; `fun dayTotalCount(s: DaySources): Int`; `fun dayPaintBands(s: DaySources, slugOf: (Long) -> String?): List<Palette>`.

- [ ] **Step 1: Write the failing test** (every case of `__tests__/heatmapMath.test.ts`, dates as `LocalDate`; `trainedAtLocalDay` with an explicit zone; plus the UTC+7 and id-gap cases)

`kotlin/app/src/test/java/com/workoutwarden/domain/HeatmapMathTest.kt`:

```kotlin
package com.workoutwarden.domain

import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class HeatmapMathTest {
    private fun set(vararg d: String) = d.toSet()
    private val utc: ZoneId = ZoneOffset.UTC
    private val bangkok: ZoneId = ZoneId.of("Asia/Bangkok") // UTC+7, no DST — where the user lives
    private val la: ZoneId = ZoneId.of("America/Los_Angeles")

    // ----- startOfWeek -----

    @Test
    fun `startOfWeek returns the Monday of any weekday`() {
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 18))) // Monday itself
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 20))) // Wednesday
        assertEquals(LocalDate.of(2026, 5, 18), startOfWeek(LocalDate.of(2026, 5, 24))) // Sunday rolls back
    }

    // ----- currentWeekStreak -----

    private val wednesday = LocalDate.of(2026, 5, 20)

    @Test
    fun `streak is 0 without training`() = assertEquals(0, currentWeekStreak(set(), wednesday))

    @Test
    fun `streak counts the current week`() = assertEquals(1, currentWeekStreak(set("2026-05-18"), wednesday))

    @Test
    fun `streak walks back across consecutive weeks`() =
        assertEquals(3, currentWeekStreak(set("2026-05-19", "2026-05-12", "2026-05-05"), wednesday))

    @Test
    fun `streak stops at the first gap`() = assertEquals(1, currentWeekStreak(set("2026-05-19", "2026-05-05"), wednesday))

    @Test
    fun `an empty current week does not reset an active streak`() =
        assertEquals(3, currentWeekStreak(set("2026-05-15", "2026-05-08", "2026-05-01"), LocalDate.of(2026, 5, 18)))

    @Test
    fun `streak is 0 when current and previous week are empty`() =
        assertEquals(0, currentWeekStreak(set("2026-04-30", "2026-04-23"), LocalDate.of(2026, 5, 18)))

    @Test
    fun `Sunday still belongs to its week`() = assertEquals(1, currentWeekStreak(set("2026-05-24"), wednesday))

    @Test
    fun `streak crosses a month boundary`() =
        assertEquals(4, currentWeekStreak(set("2026-04-27", "2026-05-04", "2026-05-11", "2026-05-18"), wednesday))

    // ----- daysInLast -----

    @Test
    fun `daysInLast counts only days inside the window`() {
        assertEquals(0, daysInLast(30, set(), wednesday))
        assertEquals(3, daysInLast(30, set("2026-05-20", "2026-04-21", "2026-04-20", "2026-05-01"), wednesday))
        assertEquals(1, daysInLast(30, set("2026-05-15"), wednesday))
        assertEquals(2, daysInLast(7, set("2026-05-14", "2026-05-13", "2026-05-20"), wednesday))
    }

    // ----- currentWeekCells -----

    private val julyWed = LocalDate.of(2026, 7, 22) // ISO week Mon 07-20 .. Sun 07-26

    @Test
    fun `seven cells labelled MO to SU, today and future marked`() {
        val cells = currentWeekCells(emptyMap(), julyWed)
        assertEquals(WEEKDAY_LABELS, cells.map { it.label })
        assertEquals(listOf(false, false, true, false, false, false, false), cells.map { it.isToday })
        assertEquals(listOf(false, false, false, true, true, true, true), cells.map { it.isFuture })
        assertEquals(List(7) { false }, cells.map { it.scheduled })
    }

    @Test
    fun `cells resolve trained days and their plan`() {
        val cells = currentWeekCells(mapOf("2026-07-20" to HeatmapDatum(count = 1, planId = 3)), julyWed)
        assertTrue(cells[0].trained)
        assertEquals(3L, cells[0].planId)
        assertEquals(false, cells[1].trained)
        assertNull(cells[1].planId)
    }

    @Test
    fun `cells flag scheduled weekdays, also when trained`() {
        val cells = currentWeekCells(mapOf("2026-07-20" to HeatmapDatum(1, 1)), julyWed, setOf(0, 1, 2, 3, 4))
        assertEquals(listOf(true, true, true, true, true, false, false), cells.map { it.scheduled })
        assertTrue(cells[0].trained && cells[0].scheduled)
        assertTrue(!cells[1].trained && cells[1].scheduled) // the "quiet dot" case
    }

    // ----- weekday labels -----

    @Test
    fun `weekday labels map to Monday-first indices`() {
        assertEquals((0..6).toList(), listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").map { weekdayIndexFromLabel(it) })
        assertEquals(0, weekdayIndexFromLabel("Monday"))
        assertEquals(6, weekdayIndexFromLabel("SUNDAY"))
        assertEquals(0, weekdayIndexFromLabel("mo"))
        assertEquals(3, weekdayIndexFromLabel("  thu  "))
        assertNull(weekdayIndexFromLabel(null))
        assertNull(weekdayIndexFromLabel(""))
        assertNull(weekdayIndexFromLabel("Day 1"))
    }

    @Test
    fun `weekdaySetFromLabels collects, drops and de-duplicates`() {
        assertEquals(setOf(0, 2, 4), weekdaySetFromLabels(listOf("Mon", "Wed", null, "garbage", "Fri")))
        assertEquals(emptySet<Int>(), weekdaySetFromLabels(listOf(null, null)))
        assertEquals(setOf(0), weekdaySetFromLabels(listOf("Mon", "Monday", "MO")))
    }

    // ----- trainedAtLocalDay -----

    @Test
    fun `bare SQLite datetimes are UTC, rendered in the device zone`() {
        assertEquals("2026-07-22", trainedAtLocalDay("2026-07-22 12:00:00", utc))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-22 18:30:00", bangkok)) // 01:30 next day at UTC+7
        assertEquals("2026-07-21", trainedAtLocalDay("2026-07-22 03:00:00", la))
    }

    @Test
    fun `zone-suffixed and minute-precision timestamps parse`() {
        assertEquals(trainedAtLocalDay("2026-07-22 21:59:00", bangkok), trainedAtLocalDay("2026-07-22T21:59:00Z", bangkok))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-23T01:00:00+07:00", bangkok))
        assertEquals("2026-07-23", trainedAtLocalDay("2026-07-23T01:00:00+0700", bangkok))
        assertEquals("2026-01-05", trainedAtLocalDay("2026-01-05 12:00", utc))
    }

    @Test
    fun `unparseable timestamps are null`() = assertNull(trainedAtLocalDay("not a date", utc))

    // ----- completedScheduledWeekdays -----

    private val planDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri").mapIndexed { i, l -> planDay(i + 1, l) }

    private fun planDay(dayIndex: Int, label: String?) =
        PlanDay(id = dayIndex.toLong(), planId = 1, sessionTemplateId = 1, dayIndex = dayIndex, weekdayLabel = label, sessionTemplateName = "T")

    private fun session(dayIndex: Int, trainedAt: String?, finished: Boolean = true, label: String? = null) =
        Session(
            id = dayIndex.toLong(), weekId = 1, dayIndex = dayIndex, weekdayLabel = label, sessionName = "S",
            trainedAt = trainedAt, finished = finished, notes = null, kcal = null, exercises = emptyList(),
        )

    private fun at(day: String) = "$day 12:00:00"

    @Test
    fun `credits the scheduled weekday, not the day it was trained`() {
        assertEquals(setOf(1), completedScheduledWeekdays(listOf(session(2, at("2026-07-22"))), planDays, julyWed, utc))
        assertEquals(setOf(4), completedScheduledWeekdays(listOf(session(5, at("2026-07-22"))), planDays, julyWed, utc))
    }

    @Test
    fun `collects every finished session of the week`() {
        val s = listOf(session(1, at("2026-07-20")), session(2, at("2026-07-22")), session(5, at("2026-07-22")))
        assertEquals(setOf(0, 1, 4), completedScheduledWeekdays(s, planDays, julyWed, utc))
    }

    @Test
    fun `ignores unfinished, untrained and other-week sessions`() {
        val s = listOf(session(1, at("2026-07-20"), finished = false), session(2, null), session(3, at("2026-07-15")), session(4, at("2026-07-29")))
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(s, planDays, julyWed, utc))
    }

    @Test
    fun `falls back to the session's own label when the plan lost its day`() =
        assertEquals(setOf(5), completedScheduledWeekdays(listOf(session(9, at("2026-07-21"), label = "Sat")), planDays, julyWed, utc))

    @Test
    fun `drops sessions whose day has no weekday label`() =
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(listOf(session(1, at("2026-07-20"))), listOf(planDay(1, null)), julyWed, utc))

    @Test
    fun `at UTC+7 a Sunday-evening-UTC finish counts for the new local week`() {
        // Finished Mon 2026-07-27 01:00 in Bangkok = Sun 2026-07-26 18:00 UTC.
        val s = listOf(session(1, "2026-07-26 18:00:00"))
        val mondayLocal = LocalDate.of(2026, 7, 27)
        assertEquals(setOf(0), completedScheduledWeekdays(s, planDays, mondayLocal, bangkok))
        assertEquals(emptySet<Int>(), completedScheduledWeekdays(s, planDays, mondayLocal, utc))
    }

    // ----- day sources / bands -----

    private val slugs = mapOf(1L to "surf", 2L to "altinha", 181L to "run", 182L to "climb")

    @Test
    fun `no bands for an empty day`() {
        assertEquals(emptyList<Palette>(), dayPaintBands(DaySources(), slugs::get))
    }

    @Test
    fun `plan-only and activity-only days get their own pair`() {
        assertEquals(listOf(planColor(1)), dayPaintBands(DaySources(plan = HeatmapDatum(1, 1)), slugs::get))
        assertEquals(listOf(activityColor("altinha")), dayPaintBands(DaySources(activities = listOf(ActivityDayEntry(2, 3))), slugs::get))
    }

    @Test
    fun `mixed day keeps every identity, plan first, activities by id`() {
        val s = DaySources(plan = HeatmapDatum(1, 1), activities = listOf(ActivityDayEntry(2, 1), ActivityDayEntry(1, 1)))
        assertEquals(listOf(planColor(1), activityColor("surf"), activityColor("altinha")), dayPaintBands(s, slugs::get))
    }

    @Test
    fun `gapped ids still get their slug identity`() {
        // run/climb are 181/182 on the device — an id-based palette would wrap them onto surf/altinha.
        val s = DaySources(activities = listOf(ActivityDayEntry(182, 1), ActivityDayEntry(181, 1)))
        assertEquals(listOf(activityColor("run"), activityColor("climb")), dayPaintBands(s, slugs::get))
    }

    @Test
    fun `bands never invent a colour outside the palettes`() {
        val known = (PLAN_PALETTE + ACTIVITY_PALETTE.values + ACTIVITY_FALLBACK).flatMap { listOf(it.bg, it.fg) }.toSet()
        val bands = dayPaintBands(DaySources(HeatmapDatum(1, 1), listOf(ActivityDayEntry(1, 1), ActivityDayEntry(99, 1))), slugs::get)
        assertEquals(3, bands.size)
        assertTrue(bands.all { it.bg in known && it.fg in known })
    }

    @Test
    fun `dayTotalCount sums plan and activities`() {
        assertEquals(0, dayTotalCount(DaySources()))
        assertEquals(6, dayTotalCount(DaySources(HeatmapDatum(count = 2, planId = 1), listOf(ActivityDayEntry(1, 1), ActivityDayEntry(2, 3)))))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.HeatmapMathTest'`
Expected: compile errors `Unresolved reference 'startOfWeek'`, `'dayPaintBands'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/domain/HeatmapMath.kt`:

```kotlin
package com.workoutwarden.domain

import com.workoutwarden.data.ActivityDayEntry
import com.workoutwarden.data.HeatmapDatum
import com.workoutwarden.data.PlanDay
import com.workoutwarden.data.Session
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.time.temporal.TemporalAdjusters

// Pure date / streak / colour helpers for the Home heatmap and week strip, ported
// from heatmapMath.ts. Days are LOCAL calendar days (LocalDate; toString() is the
// YYYY-MM-DD key the DB uses); the caller passes `today` from the device clock.

/** Monday on-or-before [d] — ISO weeks start on Monday. */
fun startOfWeek(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

private fun weekHasTraining(monday: LocalDate, trained: Set<String>): Boolean =
    (0L until 7L).any { monday.plusDays(it).toString() in trained }

/** Consecutive ISO weeks ending at the current week with at least one trained day.
 * An empty current week (Monday morning) starts the walk at the previous week, so a
 * long streak stays visible until the user's usual training day arrives. */
fun currentWeekStreak(trained: Set<String>, today: LocalDate): Int {
    var cursor = startOfWeek(today)
    if (!weekHasTraining(cursor, trained)) {
        cursor = cursor.minusWeeks(1)
        if (!weekHasTraining(cursor, trained)) return 0
    }
    var streak = 0
    while (weekHasTraining(cursor, trained)) {
        streak++
        cursor = cursor.minusWeeks(1)
    }
    return streak
}

/** Distinct days of the inclusive window (today − (n−1)) .. today present in [trained]. */
fun daysInLast(n: Int, trained: Set<String>, today: LocalDate): Int =
    (0L until n.toLong()).count { today.minusDays(it).toString() in trained }

/** Monday-first initials — index 0 aligns with startOfWeek and the heatmap rows. */
val WEEKDAY_LABELS: List<String> = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

// Two-letter prefixes are unique across English weekday names: 'Mon', 'Monday',
// 'MO' and 'monday' all resolve. Index 0 = Monday.
private val WEEKDAY_PREFIXES = listOf("mo", "tu", "we", "th", "fr", "sa", "su")

/** Monday-first index (0..6) of a weekday_label, or null when missing/unrecognised —
 * plans may omit labels entirely, so null is an expected result. */
fun weekdayIndexFromLabel(label: String?): Int? {
    if (label.isNullOrEmpty()) return null
    return WEEKDAY_PREFIXES.indexOf(label.trim().lowercase().take(2)).takeIf { it >= 0 }
}

/** The weekdays a plan schedules training on (empty = schedule unknown). */
fun weekdaySetFromLabels(labels: Iterable<String?>): Set<Int> = labels.mapNotNull(::weekdayIndexFromLabel).toSet()

private val ZONE_SUFFIX = Regex("(?:Z|[+-]\\d{2}:?\\d{2})$", RegexOption.IGNORE_CASE)
private val COMPACT_OFFSET = Regex("([+-]\\d{2})(\\d{2})$")

/** Local calendar day (YYYY-MM-DD) of a sessions.trained_at value in [zone], or null
 * when it doesn't parse. finishSession stamps trained_at with SQLite datetime('now')
 * — UTC without a zone marker — so a bare timestamp is read as UTC, matching the SQL
 * side's DATE(trained_at, 'localtime'). Zone-suffixed ISO strings keep their offset. */
fun trainedAtLocalDay(trainedAt: String, zone: ZoneId = ZoneId.systemDefault()): String? {
    var s = trainedAt.trim().replaceFirst(' ', 'T')
    if ('T' !in s) s += "T00:00:00"
    return try {
        val instant = if (ZONE_SUFFIX.containsMatchIn(s)) {
            val iso = s.replace(COMPACT_OFFSET, "$1:$2").let { if (it.endsWith("z")) it.dropLast(1) + "Z" else it }
            OffsetDateTime.parse(iso).toInstant()
        } else {
            LocalDateTime.parse(s).toInstant(ZoneOffset.UTC)
        }
        instant.atZone(zone).toLocalDate().toString()
    } catch (_: DateTimeParseException) {
        null
    }
}

/** Monday-first weekdays whose *scheduled* session is done: every finished session
 * trained within the ISO week containing [today] marks the weekday its plan schedules
 * it on (via day_index in [planDays]) — not the day it happened to be trained.
 * Tuesday's plan finished on Wednesday checks off Tuesday; Friday's plan pre-trained
 * on Thursday checks off Friday. The trained-this-week window matters because week
 * rows are not calendar-anchored. The session's own weekday_label copy is the
 * fallback when its day is gone from the plan. */
fun completedScheduledWeekdays(
    sessions: List<Session>,
    planDays: List<PlanDay>,
    today: LocalDate,
    zone: ZoneId = ZoneId.systemDefault(),
): Set<Int> {
    val from = startOfWeek(today).toString()
    val to = startOfWeek(today).plusDays(6).toString()
    val done = LinkedHashSet<Int>()
    for (s in sessions) {
        if (!s.finished) continue
        val day = s.trainedAt?.let { trainedAtLocalDay(it, zone) } ?: continue
        if (day < from || day > to) continue
        // A plan day with a NULL label yields no mark — only a *missing* plan day
        // falls back to the session's own label copy (heatmapMath.ts semantics).
        val planDay = planDays.firstOrNull { it.dayIndex == s.dayIndex }
        val label = if (planDay != null) planDay.weekdayLabel else s.weekdayLabel
        weekdayIndexFromLabel(label)?.let(done::add)
    }
    return done
}

data class WeekDayCell(
    val key: String,
    val label: String,
    val isToday: Boolean,
    val isFuture: Boolean,
    val trained: Boolean,
    /** Dominant plan trained that day, else null. */
    val planId: Long?,
    /** The active plan schedules training on this weekday. */
    val scheduled: Boolean,
)

/** The seven cells (Mon..Sun) of the ISO week containing [today]. An empty
 * [scheduledWeekdays] (plan without labels) reports every day unscheduled. */
fun currentWeekCells(
    data: Map<String, HeatmapDatum>,
    today: LocalDate,
    scheduledWeekdays: Set<Int> = emptySet(),
): List<WeekDayCell> {
    val monday = startOfWeek(today)
    return (0 until 7).map { i ->
        val d = monday.plusDays(i.toLong())
        val key = d.toString()
        val datum = data[key]
        WeekDayCell(
            key = key,
            label = WEEKDAY_LABELS[i],
            isToday = d == today,
            isFuture = d.isAfter(today),
            trained = datum != null,
            planId = datum?.planId,
            scheduled = i in scheduledWeekdays,
        )
    }
}

/** Everything painted on one calendar day: the plan side (already collapsed to the
 * dominant plan by fetchHeatmapData) plus one entry per distinct activity. */
data class DaySources(
    val plan: HeatmapDatum? = null,
    val activities: List<ActivityDayEntry> = emptyList(),
)

fun dayTotalCount(s: DaySources): Int = (s.plan?.count ?: 0) + s.activities.sumOf { it.count }

/** One palette pair per colour source, in a stable order: dominant plan first, then
 * activities by ascending id — sorted here, so the band order never depends on row
 * order. Colours come from the activity's **slug** ([slugOf]), never its id.
 * Never mixed: multi-source days are drawn as diagonal bands. Callers pick the
 * variant: the heatmap uses fg from dayTotalCount ≥ 2, the week strip bands bg for
 * the cell and fg for the rail, and takes bands[0].fg for border/label/mark. */
fun dayPaintBands(s: DaySources, slugOf: (Long) -> String?): List<Palette> = buildList {
    s.plan?.let { add(planColor(it.planId)) }
    s.activities.sortedBy { it.activityId }.forEach { add(activityColor(slugOf(it.activityId))) }
}
```


- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.HeatmapMathTest'`
Expected: `BUILD SUCCESSFUL`, 30 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/domain/HeatmapMath.kt kotlin/app/src/test/java/com/workoutwarden/domain/HeatmapMathTest.kt
git commit -m "feat(kotlin): heatmap and week-strip math (zone-aware trained_at, slug-coloured bands)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Activity week stats and running pace

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/domain/ActivityStats.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/domain/ActivityStatsTest.kt`

**Interfaces:**
- Consumes: `startOfWeek` (Task 2); `ActivitySession` (`com.workoutwarden.data`).
- Produces: `fun isoWeekNumber(d: LocalDate): Int`; `data class ActivityTotals(activityId: Long, activityName: String, count: Int, minutes: Int, kcal: Int)`; `data class WeekGroup(key: String, label: String, sessions: List<ActivitySession>, totals: List<ActivityTotals>)`; `fun groupByIsoWeek(sessions: List<ActivitySession>): List<WeekGroup>`; `fun formatTotals(totals: List<ActivityTotals>): String`; `const val UNTIMED_PLINTH_MINUTES = 15`; `data class BarSegment(activityId: Long, minutes: Int)`; `data class WeekBar(key: String, label: String, segments: List<BarSegment>, totalMinutes: Int, timedMinutes: Int)`; `fun weeklyBarData(sessions: List<ActivitySession>, today: LocalDate, weeksBack: Int = 8): List<WeekBar>`; `fun formatPace(durationMinutes: Int?, distanceKm: Double?): String?`.

- [ ] **Step 1: Write the failing test** (all cases of `__tests__/activityStats.test.ts` + pace)

`kotlin/app/src/test/java/com/workoutwarden/domain/ActivityStatsTest.kt`:

```kotlin
package com.workoutwarden.domain

import com.workoutwarden.data.ActivitySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ActivityStatsTest {
    private fun sess(
        id: Long = 1,
        activityId: Long = 1,
        slug: String = "surf",
        name: String = "Surf",
        performedAt: String = "2026-08-05",
        durationMinutes: Int? = null,
        kcal: Int? = null,
        distanceKm: Double? = null,
    ) = ActivitySession(id, activityId, slug, name, performedAt, durationMinutes, distanceKm, null, null, null, kcal, "2026-08-05 12:00:00")

    @Test
    fun `iso week numbers across year edges`() {
        assertEquals(32, isoWeekNumber(LocalDate.parse("2026-08-05")))
        assertEquals(1, isoWeekNumber(LocalDate.parse("2026-01-01")))
        assertEquals(53, isoWeekNumber(LocalDate.parse("2027-01-01"))) // Fri → ISO week 53 of 2026
    }

    @Test
    fun `groups into ISO weeks, newest first, totals by activity`() {
        val groups = groupByIsoWeek(
            listOf(
                sess(id = 3, performedAt = "2026-08-05", durationMinutes = 90),
                sess(id = 2, performedAt = "2026-08-03", activityId = 2, name = "Altinha", slug = "altinha", durationMinutes = 120),
                sess(id = 1, performedAt = "2026-07-28", durationMinutes = 60),
            ),
        )
        assertEquals(listOf("2026-08-03", "2026-07-27"), groups.map { it.key })
        assertEquals("W32 2026", groups[0].label)
        assertEquals(listOf(3L, 2L), groups[0].sessions.map { it.id })
        assertEquals(
            listOf(ActivityTotals(1, "Surf", 1, 90, 0), ActivityTotals(2, "Altinha", 1, 120, 0)),
            groups[0].totals,
        )
    }

    @Test
    fun `labels a New-Year week with its ISO year`() {
        // Mon 2026-12-28 .. Sun 2027-01-03 is W53 of 2026, anchored on its Thursday.
        assertEquals("W53 2026", groupByIsoWeek(listOf(sess(performedAt = "2027-01-02"))).single().label)
        assertEquals("W1 2027", groupByIsoWeek(listOf(sess(performedAt = "2027-01-04"))).single().label)
    }

    @Test
    fun `untimed sessions count without minutes, null kcal counts as 0`() {
        val g = groupByIsoWeek(
            listOf(
                sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90, kcal = 455),
                sess(id = 2, performedAt = "2026-08-05", durationMinutes = 60, kcal = 300),
                sess(id = 3, performedAt = "2026-08-06", durationMinutes = null, kcal = null),
            ),
        ).single()
        assertEquals(listOf(ActivityTotals(1, "Surf", 3, 150, 755)), g.totals)
    }

    @Test
    fun `formatTotals renders counts, hours and known kcal`() {
        assertEquals(
            "SURF 3× / 5.0H · ALTINHA 1×",
            formatTotals(listOf(ActivityTotals(1, "Surf", 3, 300, 0), ActivityTotals(2, "Altinha", 1, 0, 0))),
        )
        assertEquals(
            "SURF 2× / 2.5H · ALTINHA 1× · ~755 KCAL",
            formatTotals(listOf(ActivityTotals(1, "Surf", 2, 150, 755), ActivityTotals(2, "Altinha", 1, 0, 0))),
        )
        assertEquals("SURF 1× / 1.0H", formatTotals(listOf(ActivityTotals(1, "Surf", 1, 60, 0))))
    }

    private val today = LocalDate.parse("2026-08-05") // Wednesday, ISO week 32

    @Test
    fun `one bar per week incl gap weeks, oldest first`() {
        val bars = weeklyBarData(listOf(sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90), sess(id = 2, performedAt = "2026-07-20", durationMinutes = 60)), today, 4)
        assertEquals(listOf("W29", "W30", "W31", "W32"), bars.map { it.label })
        assertEquals(listOf(0, 60, 0, 90), bars.map { it.totalMinutes })
    }

    @Test
    fun `bars stack per activity and add the plinth for untimed sessions`() {
        val bars = weeklyBarData(
            listOf(
                sess(id = 1, performedAt = "2026-08-04", durationMinutes = 90),
                sess(id = 2, performedAt = "2026-08-05", activityId = 2, name = "Altinha", slug = "altinha", durationMinutes = null),
            ),
            today,
            1,
        )
        assertEquals(listOf(BarSegment(1, 90), BarSegment(2, UNTIMED_PLINTH_MINUTES)), bars.single().segments)
        assertEquals(90 + UNTIMED_PLINTH_MINUTES, bars.single().totalMinutes)
        assertEquals(90, bars.single().timedMinutes)
    }

    @Test
    fun `bars ignore sessions older than the window`() {
        assertTrue(weeklyBarData(listOf(sess(performedAt = "2026-01-05", durationMinutes = 60)), today, 2).all { it.totalMinutes == 0 })
    }

    @Test
    fun `pace is minutes and seconds per km`() {
        assertEquals("4:46 /km", formatPace(50, 10.5)) // 285.7 s
        assertEquals("1:15 /km", formatPace(1, 0.8))
    }

    @Test
    fun `pace rounds the total seconds, never renders 60 seconds`() {
        assertEquals("5:00 /km", formatPace(5, 1.00001)) // 299.997 s
    }

    @Test
    fun `no pace without a positive duration and distance`() {
        assertNull(formatPace(null, 10.0))
        assertNull(formatPace(50, null))
        assertNull(formatPace(0, 10.0))
        assertNull(formatPace(50, 0.0))
        assertNull(formatPace(50, -1.0))
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.ActivityStatsTest'`
Expected: compile errors `Unresolved reference 'isoWeekNumber'`, `'formatPace'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/domain/ActivityStats.kt`:

```kotlin
package com.workoutwarden.domain

import com.workoutwarden.data.ActivitySession
import java.time.LocalDate
import java.time.temporal.IsoFields
import java.util.Locale
import java.util.SortedMap
import kotlin.math.roundToLong

// ISO-week grouping/aggregation for the Activities tab, ported from activityStats.ts.
// performed_at is a local YYYY-MM-DD: LocalDate.parse, never via a UTC timestamp.

/** ISO-8601 week number (the week containing the year's first Thursday). */
fun isoWeekNumber(d: LocalDate): Int = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)

data class ActivityTotals(
    val activityId: Long,
    val activityName: String,
    val count: Int,
    val minutes: Int,
    val kcal: Int,
)

data class WeekGroup(
    val key: String,
    val label: String,
    val sessions: List<ActivitySession>,
    val totals: List<ActivityTotals>,
)

/** Fold newest-first sessions into ISO-week groups (newest week first — input order
 * is preserved; fetchActivitySessions already sorts DESC). Totals sorted by id. */
fun groupByIsoWeek(sessions: List<ActivitySession>): List<WeekGroup> {
    class Acc(val label: String) {
        val sessions = mutableListOf<ActivitySession>()
        val totals: SortedMap<Long, ActivityTotals> = sortedMapOf()
    }
    val groups = LinkedHashMap<String, Acc>()
    for (s in sessions) {
        val monday = startOfWeek(LocalDate.parse(s.performedAt))
        // The ISO week-numbering year can differ from the Monday's calendar year
        // around New Year: anchor the label's year on the week's Thursday.
        val acc = groups.getOrPut(monday.toString()) { Acc("W${isoWeekNumber(monday)} ${monday.plusDays(3).year}") }
        acc.sessions += s
        val t = acc.totals[s.activityId] ?: ActivityTotals(s.activityId, s.activityName, 0, 0, 0)
        acc.totals[s.activityId] = t.copy(
            count = t.count + 1,
            minutes = t.minutes + (s.durationMinutes ?: 0),
            kcal = t.kcal + (s.kcal ?: 0),
        )
    }
    return groups.map { (key, acc) -> WeekGroup(key, acc.label, acc.sessions.toList(), acc.totals.values.toList()) }
}

/** 'SURF 3× / 5.0H · ALTINHA 1× · ~1240 KCAL' — hours omitted when nothing was
 * timed, kcal omitted when no snapshot is known. */
fun formatTotals(totals: List<ActivityTotals>): String {
    val parts = totals.map { t ->
        val hours = if (t.minutes > 0) " / ${String.format(Locale.ROOT, "%.1f", t.minutes / 60.0)}H" else ""
        "${t.activityName.uppercase(Locale.ROOT)} ${t.count}×$hours"
    }.toMutableList()
    val kcal = totals.sumOf { it.kcal }
    if (kcal > 0) parts += "~$kcal KCAL"
    return parts.joinToString(" · ")
}

const val UNTIMED_PLINTH_MINUTES = 15

data class BarSegment(val activityId: Long, val minutes: Int)

data class WeekBar(
    val key: String,
    val label: String,
    val segments: List<BarSegment>,
    val totalMinutes: Int,
    val timedMinutes: Int,
)

/** The last [weeksBack] ISO weeks (ending with today's) as stacked-bar data, oldest
 * first; empty weeks present so the x-axis has no gaps. Untimed sessions add a fixed
 * plinth so they stay visible — gauge only; the list totals stay honest. */
fun weeklyBarData(sessions: List<ActivitySession>, today: LocalDate, weeksBack: Int = 8): List<WeekBar> {
    class Acc(val monday: LocalDate) {
        val segments: SortedMap<Long, Int> = sortedMapOf()
        var total = 0
        var timed = 0
    }
    val current = startOfWeek(today)
    val bars = (weeksBack - 1 downTo 0).map { Acc(current.minusWeeks(it.toLong())) }
    val byKey = bars.associateBy { it.monday.toString() }
    for (s in sessions) {
        val acc = byKey[startOfWeek(LocalDate.parse(s.performedAt)).toString()] ?: continue
        val minutes = s.durationMinutes ?: UNTIMED_PLINTH_MINUTES
        acc.segments[s.activityId] = (acc.segments[s.activityId] ?: 0) + minutes
        acc.total += minutes
        if (s.durationMinutes != null) acc.timed += s.durationMinutes
    }
    return bars.map { acc ->
        WeekBar(
            key = acc.monday.toString(),
            label = "W${isoWeekNumber(acc.monday)}",
            segments = acc.segments.map { (id, m) -> BarSegment(id, m) },
            totalMinutes = acc.total,
            timedMinutes = acc.timed,
        )
    }
}

/** "4:46 /km" for running, or null unless duration and distance are both positive.
 * Rounds the total seconds first, so a near-whole minute never reads "4:60". */
fun formatPace(durationMinutes: Int?, distanceKm: Double?): String? {
    if (durationMinutes == null || durationMinutes <= 0 || distanceKm == null || !(distanceKm > 0)) return null
    val secondsPerKm = (durationMinutes * 60 / distanceKm).roundToLong()
    return "%d:%02d /km".format(Locale.ROOT, secondsPerKm / 60, secondsPerKm % 60)
}
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.domain.ActivityStatsTest'`
Expected: `BUILD SUCCESSFUL`, 11 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/domain/ActivityStats.kt kotlin/app/src/test/java/com/workoutwarden/domain/ActivityStatsTest.kt
git commit -m "feat(kotlin): activity week grouping, bars and running pace

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Celebration timeline

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/Timeline.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/TimelineTest.kt`

**Interfaces:**
- Produces: `data class Ease(x1, y1, x2, y2: Double)` + `LINEAR, EASE_OUT, EASE_IN_OUT, RISE, FALL, OVERSHOOT, OVERSHOOT_SOFT, OVERSHOOT_PANEL`; `data class Seg(t0, t1, from, to: Double, ease: Ease = LINEAR)`; `object DayShow { DURATION, P2, SHAKE_END, FADE_START, HOLD }`; `object WeekShow { PANEL_T0, PANEL_STEP, PANEL_MS, DIM_T0, BANNER_T0, BANNER_MS, THUD_T0, THUD_MS, CONFETTI_T0, STATS_T0, END, RUN }` (all `Double` ms); `fun cubicBezier(e: Ease, p: Double): Double`; `fun track(segs: List<Seg>, t: Double): Double`; `fun ph1(t: Double): Double`; `fun ph2(t: Double): Double`; `fun popScale(t: Double): Double`; `fun popSquash(t: Double): Double`; `fun dayFade(t: Double): Double`; `data class SlamState(opacity: Double, scale: Double)`; `fun slam(t, t0, ms, fromScale: Double): SlamState`; `data class PanelSlam(opacity, scale, rot: Double)`; `fun slamPanel(t, t0, rotDeg: Double): PanelSlam`; `data class Vec2(x: Double, y: Double)`; `fun shake(t, clock, t0, t1, amp: Double): Vec2`; `fun thud(t: Double): Vec2`; `fun pingPong(clock, period: Double): Double`; `fun saw(clock, period: Double): Double`; `enum class ShowKind { DAY, WEEK }`; `fun effectiveT(kind: ShowKind, reduced: Boolean, t: Double): Double`.

- [ ] **Step 1: Write the failing test** (all cases of `__tests__/celebrationTimeline.test.ts`)

`kotlin/app/src/test/java/com/workoutwarden/celebration/TimelineTest.kt`:

```kotlin
package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TimelineTest {
    @Test
    fun `cubicBezier pins endpoints, is identity for linear, symmetric for ease-in-out`() {
        assertEquals(0.0, cubicBezier(OVERSHOOT, 0.0), 0.0)
        assertEquals(1.0, cubicBezier(OVERSHOOT, 1.0), 0.0)
        assertEquals(0.3, cubicBezier(LINEAR, 0.3), 1e-4)
        assertEquals(0.5, cubicBezier(Ease(0.42, 0.0, 0.58, 1.0), 0.5), 1e-3)
    }

    @Test
    fun `the overshoot curve rises above 1`() {
        assertTrue((1..99).maxOf { cubicBezier(OVERSHOOT, it / 100.0) } > 1.05)
    }

    private val segs = listOf(Seg(100.0, 200.0, 0.0, 10.0), Seg(300.0, 400.0, 10.0, 20.0))

    @Test
    fun `track holds, interpolates, holds in gaps and after the end`() {
        assertEquals(0.0, track(segs, 0.0), 0.0)
        assertEquals(5.0, track(segs, 150.0), 1e-6)
        assertEquals(10.0, track(segs, 250.0), 0.0)
        assertEquals(20.0, track(segs, 999.0), 0.0)
        assertEquals(10.0, track(segs, 199.999), 1e-2)
    }

    @Test
    fun `track treats t1 at or before t0 as a step and is 0 when empty`() {
        val step = listOf(Seg(50.0, 50.0, 0.0, 1.0))
        assertEquals(0.0, track(step, 49.0), 0.0)
        assertEquals(1.0, track(step, 50.0), 0.0)
        assertEquals(0.0, track(emptyList(), 10.0), 0.0)
    }

    @Test
    fun `day phases switch exactly at P2 and HOLD sits in phase 2 before the fade`() {
        assertEquals(1.0 to 0.0, ph1(DayShow.P2 - 1) to ph2(DayShow.P2 - 1))
        assertEquals(0.0 to 1.0, ph1(DayShow.P2) to ph2(DayShow.P2))
        assertTrue(DayShow.HOLD > DayShow.P2 + 400)
        assertTrue(DayShow.HOLD < DayShow.FADE_START)
    }

    @Test
    fun `pop scale and fade`() {
        assertEquals(0.0, popScale(0.0), 0.0)
        assertEquals(1.0, popScale(450.0), 0.0)
        assertEquals(1.0, popScale(5000.0), 0.0)
        assertEquals(1.0, dayFade(DayShow.FADE_START), 0.0)
        assertEquals(0.0, dayFade(DayShow.DURATION), 0.0)
        assertEquals(0.0, popSquash(0.0), 1e-12)
        assertEquals(0.0, popSquash(450.0), 1e-12)
    }

    @Test
    fun `slams hide before start and settle exactly`() {
        assertEquals(SlamState(0.0, 2.8), slam(0.0, 100.0, 200.0, 2.8))
        assertEquals(SlamState(1.0, 1.0), slam(400.0, 100.0, 200.0, 2.8))
        assertEquals(PanelSlam(0.0, 1.7, -6.0), slamPanel(0.0, 350.0, -6.0))
        val settled = slamPanel(350 + WeekShow.PANEL_MS, 350.0, -6.0)
        assertEquals(1.0, settled.opacity, 0.0)
        assertEquals(1.0, settled.scale, 1e-6)
        assertEquals(0.0, settled.rot, 1e-6)
    }

    @Test
    fun `loops`() {
        assertEquals(0.0, pingPong(0.0, 1000.0), 1e-9)
        assertEquals(1.0, pingPong(500.0, 1000.0), 1e-9)
        assertEquals(0.0, pingPong(1000.0, 1000.0), 1e-9)
        assertEquals(0.25, saw(250.0, 1000.0), 1e-9)
        assertEquals(0.75, saw(-250.0, 1000.0), 1e-9)
    }

    @Test
    fun `shake is zero outside its window and bounded inside`() {
        assertEquals(Vec2(0.0, 0.0), shake(0.0, 123.0, 100.0, 200.0, 4.0))
        var c = 0.0
        while (c < 2000) {
            val o = shake(150.0, c, 100.0, 200.0, 4.0)
            assertTrue(abs(o.x) <= 4.0 && abs(o.y) <= 3.0)
            c += 37
        }
    }

    @Test
    fun `thud is zero outside its window and starts from rest`() {
        assertEquals(Vec2(0.0, 0.0), thud(0.0))
        assertEquals(Vec2(0.0, 0.0), thud(WeekShow.THUD_T0))
        assertEquals(Vec2(0.0, 0.0), thud(WeekShow.THUD_T0 + WeekShow.THUD_MS))
    }

    @Test
    fun `effectiveT passes through and pins the pose with reduced motion`() {
        assertEquals(42.0, effectiveT(ShowKind.DAY, false, 42.0), 0.0)
        assertEquals(DayShow.HOLD, effectiveT(ShowKind.DAY, true, 0.0), 0.0)
        assertEquals(WeekShow.END, effectiveT(ShowKind.WEEK, true, 0.0), 0.0)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.TimelineTest'`
Expected: compile errors `Unresolved reference 'cubicBezier'`, `'DayShow'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/celebration/Timeline.kt`:

```kotlin
package com.workoutwarden.celebration

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Timing for the celebrations (docs/superpowers/specs/2026-09-25-celebrations-design.md),
// ported 1:1 from timeline.ts. Times in ms (Double, like the frame clock).
// Motion rule from the design review: one easing curve per motion axis, never a stop
// at an intermediate keyframe — per-segment easing made the first prototype choppy.

/** CSS cubic-bezier(x1, y1, x2, y2). */
data class Ease(val x1: Double, val y1: Double, val x2: Double, val y2: Double)

val LINEAR = Ease(0.0, 0.0, 1.0, 1.0)
val EASE_OUT = Ease(0.2, 0.8, 0.4, 1.0)
val EASE_IN_OUT = Ease(0.4, 0.0, 0.45, 1.0)

/** Ballistic rise: decelerates upwards. */
val RISE = Ease(0.25, 0.6, 0.45, 1.0)

/** Ballistic fall: accelerates downwards. */
val FALL = Ease(0.55, 0.0, 0.75, 0.4)
val OVERSHOOT = Ease(0.34, 1.5, 0.64, 1.0)
val OVERSHOOT_SOFT = Ease(0.34, 1.4, 0.64, 1.0)
val OVERSHOOT_PANEL = Ease(0.34, 1.45, 0.64, 1.0)

/** One eased segment of a keyframe track. */
data class Seg(val t0: Double, val t1: Double, val from: Double, val to: Double, val ease: Ease = LINEAR)

/** Day / activity celebration timings (fractions of the approved 3.2 s prototype). */
object DayShow {
    const val DURATION = 3200.0

    /** Switch to phase 2 (38 %). */
    const val P2 = 1216.0
    const val SHAKE_END = 2752.0
    const val FADE_START = 2950.0

    /** The pose that stands for the whole celebration: phase 2, every slam settled,
     * every one-shot flight finished. Reduced motion shows it; the week finale
     * freezes its panels on it. */
    const val HOLD = 2200.0
}

object WeekShow {
    const val PANEL_T0 = 350.0
    const val PANEL_STEP = 350.0
    const val PANEL_MS = 420.0
    const val DIM_T0 = 2150.0
    const val BANNER_T0 = 2200.0
    const val BANNER_MS = 500.0
    const val THUD_T0 = 2300.0
    const val THUD_MS = 350.0
    const val CONFETTI_T0 = 2250.0
    const val STATS_T0 = 3000.0

    /** Show over: everything settled, stats visible, a tap closes. */
    const val END = 3500.0

    /** Length of the week clock run — loops (tears, confetti) keep going after END. */
    const val RUN = 600000.0
}

private fun bez(a: Double, b: Double, s: Double): Double {
    val u = 1 - s
    return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s
}

private fun bezSlope(a: Double, b: Double, s: Double): Double {
    val u = 1 - s
    return 3 * u * u * a + 6 * u * s * (b - a) + 3 * s * s * (1 - b)
}

/** CSS cubic-bezier evaluated at progress p ∈ [0, 1] (Newton, bisection fallback). */
fun cubicBezier(e: Ease, p: Double): Double {
    if (p <= 0) return 0.0
    if (p >= 1) return 1.0
    var s = p
    for (i in 0 until 8) {
        val dx = bez(e.x1, e.x2, s) - p
        if (abs(dx) < 1e-6) break
        val slope = bezSlope(e.x1, e.x2, s)
        if (abs(slope) < 1e-6) break
        s -= dx / slope
    }
    if (s < 0 || s > 1 || abs(bez(e.x1, e.x2, s) - p) > 1e-4) {
        var lo = 0.0
        var hi = 1.0
        repeat(40) {
            s = (lo + hi) / 2
            if (bez(e.x1, e.x2, s) < p) lo = s else hi = s
        }
    }
    return bez(e.y1, e.y2, s)
}

/** Value of a piecewise track at t. Before the first segment → its `from`; in gaps
 * and after the end → the previous segment's `to`. t1 <= t0 is a step. */
fun track(segs: List<Seg>, t: Double): Double {
    if (segs.isEmpty()) return 0.0
    if (t < segs[0].t0) return segs[0].from
    var v = segs[0].from
    for (s in segs) {
        if (t < s.t0) return v
        if (t >= s.t1) {
            v = s.to
            continue
        }
        val p = (t - s.t0) / (s.t1 - s.t0)
        return s.from + (s.to - s.from) * cubicBezier(s.ease, p)
    }
    return v
}

fun ph1(t: Double): Double = if (t < DayShow.P2) 1.0 else 0.0

fun ph2(t: Double): Double = if (t < DayShow.P2) 0.0 else 1.0

private const val POP_MS = 450.0

/** Character pop-in: 0 → 1 on one overshoot curve. */
fun popScale(t: Double): Double = cubicBezier(OVERSHOOT, min(1.0, max(0.0, t / POP_MS)))

/** Squash & stretch riding on the pop (0 at both ends). */
fun popSquash(t: Double): Double = 0.12 * sin(PI * min(1.0, max(0.0, t / POP_MS)))

fun dayFade(t: Double): Double =
    if (t < DayShow.FADE_START) 1.0 else max(0.0, 1 - (t - DayShow.FADE_START) / (DayShow.DURATION - DayShow.FADE_START))

data class SlamState(val opacity: Double, val scale: Double)

/** Text / banner slam: from [fromScale] down to 1 on one overshoot curve. */
fun slam(t: Double, t0: Double, ms: Double, fromScale: Double): SlamState {
    if (t < t0) return SlamState(0.0, fromScale)
    val p = min(1.0, (t - t0) / ms)
    // Exact settled value: 2.8 + (1 - 2.8) is 1.0000000000000002 in floats.
    if (p >= 1) return SlamState(1.0, 1.0)
    return SlamState(min(1.0, p / 0.4), fromScale + (1 - fromScale) * cubicBezier(OVERSHOOT, p))
}

data class PanelSlam(val opacity: Double, val scale: Double, val rot: Double)

/** Week-finale panel slam: from 1.7× and tilted [rotDeg] to 1× and straight. */
fun slamPanel(t: Double, t0: Double, rotDeg: Double): PanelSlam {
    if (t < t0) return PanelSlam(0.0, 1.7, rotDeg)
    val p = min(1.0, (t - t0) / WeekShow.PANEL_MS)
    val e = cubicBezier(OVERSHOOT_PANEL, p)
    return PanelSlam(min(1.0, p / 0.4), 1.7 - 0.7 * e, rotDeg * (1 - e))
}

data class Vec2(val x: Double, val y: Double)

private val ZERO = Vec2(0.0, 0.0)

/** Manga shake (px): deterministic pseudo-noise, zero outside [t0, t1). */
fun shake(t: Double, clock: Double, t0: Double, t1: Double, amp: Double): Vec2 {
    if (t < t0 || t >= t1) return ZERO
    return Vec2(amp * sin(clock * 0.19) * cos(clock * 0.071), amp * 0.75 * sin(clock * 0.23 + 1.3))
}

/** Decaying page shake when the week banner lands. */
fun thud(t: Double): Vec2 {
    if (t <= WeekShow.THUD_T0 || t >= WeekShow.THUD_T0 + WeekShow.THUD_MS) return ZERO
    val p = (t - WeekShow.THUD_T0) / WeekShow.THUD_MS
    val d = 1 - p
    return Vec2(6 * d * sin(p * PI * 5), 4 * d * sin(p * PI * 7))
}

/** 0 → 1 → 0 over [period] ms, smooth (CSS `alternate` look). */
fun pingPong(clock: Double, period: Double): Double = 0.5 - 0.5 * cos(2 * PI * clock / period)

/** 0 → 1 sawtooth over [period] ms; negative clocks wrap correctly. */
fun saw(clock: Double, period: Double): Double = ((clock % period) + period) % period / period

enum class ShowKind { DAY, WEEK }

/** Reduced motion pins the pose that stands for the whole celebration. */
fun effectiveT(kind: ShowKind, reduced: Boolean, t: Double): Double =
    if (!reduced) t else if (kind == ShowKind.DAY) DayShow.HOLD else WeekShow.END
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.TimelineTest'`
Expected: `BUILD SUCCESSFUL`, 11 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/celebration/Timeline.kt kotlin/app/src/test/java/com/workoutwarden/celebration/TimelineTest.kt
git commit -m "feat(kotlin): celebration timeline (bezier, tracks, slams, loops)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Celebration scenes

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/ScenesTest.kt`

**Interfaces:**
- Consumes: `activityColor` (Task 1); `WeekRecap` (`com.workoutwarden.data`); `ACTIVITIES` (`com.workoutwarden.seeds`).
- Produces: `enum class CharacterId { TARO, MOCHI, NAMI, CAPI }`; `sealed interface CelebrationEvent`; `sealed interface SceneEvent : CelebrationEvent`; `data class DayEvent(sessionName: String) : SceneEvent`; `data class ActivityEvent(slug: String, name: String, durationMinutes: Int?) : SceneEvent`; `data class WeekEvent(weekId: Long) : CelebrationEvent`; `data class SceneBg(color: Color, dot: Color)`; `data class DayScene(characterId: CharacterId, bg: SceneBg?, word: String, caption: String)`; `val DAY_CAST`, `val ACTIVITY_CHARACTER: Map<String, CharacterId>`, `val FALLBACK_ACTIVITIES: List<String>`, `val WORDS: Map<CharacterId, List<String>>`, `const val BANNER_WORD`, `const val SFX_GLYPHS`; `fun <T> pickNoRepeat(pool: List<T>, last: T?, random: () -> Double): T`; `fun fallbackBg(slug: String): SceneBg`; `fun dayCaption(sessionName: String): String`; `fun activityCaption(name: String, durationMinutes: Int?): String`; `class ScenePicker(random: () -> Double = { Random.nextDouble() }) { fun pick(event: SceneEvent): DayScene }`; `enum class FinishOutcome { UPDATED, DAY, WEEK }`; `fun finishOutcome(wasFinished: Boolean, weekFinished: Boolean): FinishOutcome`; `data class RecapColumn(value: String, label: String)`; `fun recapColumns(r: WeekRecap): List<RecapColumn>`; `fun weekHeader(r: WeekRecap): String`; `class CelebrationGate { fun tryOpen(): Boolean; fun release() }`.

- [ ] **Step 1: Write the failing test** (all cases of `__tests__/celebrationScenes.test.ts`; seeded random for determinism)

`kotlin/app/src/test/java/com/workoutwarden/celebration/ScenesTest.kt`:

```kotlin
package com.workoutwarden.celebration

import com.workoutwarden.data.WeekRecap
import com.workoutwarden.domain.activityColor
import com.workoutwarden.seeds.ACTIVITIES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ScenesTest {
    private val rnd = Random(42)
    private val random = { rnd.nextDouble() }

    @Test
    fun `pickNoRepeat never repeats back-to-back and handles a single item`() {
        var last: String? = null
        repeat(200) {
            val next = pickNoRepeat(listOf("a", "b", "c"), last, random)
            assertNotEquals(last, next)
            last = next
        }
        assertEquals("a", pickNoRepeat(listOf("a"), "a", random))
    }

    @Test
    fun `days alternate Taro and Mochi, never twice in a row`() {
        val picker = ScenePicker(random)
        var last: CharacterId? = null
        repeat(50) {
            val scene = picker.pick(DayEvent("Foundation A"))
            assertTrue(scene.characterId in listOf(CharacterId.TARO, CharacterId.MOCHI))
            assertNotEquals(last, scene.characterId)
            assertNull(scene.bg)
            assertEquals("DAY CLEAR · FOUNDATION A", scene.caption)
            last = scene.characterId
        }
    }

    @Test
    fun `surf goes to Nami and altinha to Capi on their own backgrounds`() {
        val picker = ScenePicker(random)
        val surf = picker.pick(ActivityEvent("surf", "Surfing", 90))
        assertEquals(CharacterId.NAMI, surf.characterId)
        assertNull(surf.bg)
        assertEquals("SURFING LOGGED · 90 MIN", surf.caption)
        val altinha = picker.pick(ActivityEvent("altinha", "Altinha", null))
        assertEquals(CharacterId.CAPI, altinha.characterId)
        assertEquals("ALTINHA LOGGED", altinha.caption)
    }

    @Test
    fun `run and climb fall back to Taro or Mochi on their activity colour`() {
        val scene = ScenePicker(random).pick(ActivityEvent("climb", "Climbing", 60))
        assertTrue(scene.characterId in listOf(CharacterId.TARO, CharacterId.MOCHI))
        assertEquals(fallbackBg("climb"), scene.bg)
        assertEquals(activityColor("climb").bg, scene.bg!!.color)
        assertEquals(0x55 / 255f, scene.bg!!.dot.alpha, 0.01f)
    }

    @Test
    fun `an SFX word never repeats back-to-back for one character`() {
        val picker = ScenePicker(random)
        var last: String? = null
        repeat(100) {
            val scene = picker.pick(ActivityEvent("surf", "Surfing", null))
            assertTrue(scene.word in WORDS.getValue(CharacterId.NAMI))
            assertNotEquals(last, scene.word)
            last = scene.word
        }
    }

    @Test
    fun `every SFX glyph is in the font subset`() {
        val all = WORDS.values.flatten().joinToString("") + BANNER_WORD
        for (ch in all) assertTrue("missing glyph '$ch'", SFX_GLYPHS.contains(ch))
    }

    @Test
    fun `every seeded activity has its own character or a deliberate fallback`() {
        for (a in ACTIVITIES) assertTrue(a.slug, a.slug in ACTIVITY_CHARACTER || a.slug in FALLBACK_ACTIVITIES)
    }

    @Test
    fun `captions`() {
        assertEquals("DAY CLEAR · FOUNDATION A", dayCaption("Foundation A"))
        assertEquals("SURFING LOGGED · 45 MIN", activityCaption("Surfing", 45))
        assertEquals("ALTINHA LOGGED", activityCaption("Altinha", null))
    }

    @Test
    fun `only a first finish celebrates`() {
        assertEquals(FinishOutcome.UPDATED, finishOutcome(wasFinished = true, weekFinished = false))
        assertEquals(FinishOutcome.UPDATED, finishOutcome(wasFinished = true, weekFinished = true))
        assertEquals(FinishOutcome.DAY, finishOutcome(wasFinished = false, weekFinished = false))
        assertEquals(FinishOutcome.WEEK, finishOutcome(wasFinished = false, weekFinished = true))
    }

    private val recap = WeekRecap(planName = "Surf 2.0", weekNumber = 38, sessionsDone = 5, sessionsTotal = 5, activityCount = 3, kcal = 2340)

    @Test
    fun `recap columns with kcal, without kcal and singular activity`() {
        assertEquals(
            listOf(RecapColumn("5/5", "SESSIONS"), RecapColumn("3", "ACTIVITIES"), RecapColumn("~2340", "KCAL")),
            recapColumns(recap),
        )
        assertEquals(
            listOf(RecapColumn("5/5", "SESSIONS"), RecapColumn("1", "ACTIVITY")),
            recapColumns(recap.copy(kcal = null, activityCount = 1)),
        )
        assertEquals("WEEK 38 · SURF 2.0", weekHeader(recap))
    }

    @Test
    fun `the gate drops a second celebration while one runs`() {
        val gate = CelebrationGate()
        assertTrue(gate.tryOpen())
        assertFalse(gate.tryOpen())
        gate.release()
        assertTrue(gate.tryOpen())
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ScenesTest'`
Expected: compile errors `Unresolved reference 'ScenePicker'`, `'CharacterId'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt`:

```kotlin
package com.workoutwarden.celebration

import androidx.compose.ui.graphics.Color
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.domain.activityColor
import java.util.Locale
import kotlin.random.Random

// Pure celebration logic, ported from scenes.ts: which crew member celebrates what,
// the SFX word pools (drawn without immediate repetition — in memory, resets on
// restart), captions, week-recap formatting and the "one show at a time" gate.

enum class CharacterId { TARO, MOCHI, NAMI, CAPI }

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

val ACTIVITY_CHARACTER: Map<String, CharacterId> = mapOf(
    "surf" to CharacterId.NAMI,
    "altinha" to CharacterId.CAPI,
)

/** Seeded activities that deliberately use the Taro/Mochi fallback — run and climb
 * until Phase 5 gives them the Roadrunner and the Mountain Goat. */
val FALLBACK_ACTIVITIES: List<String> = listOf("run", "climb")

val WORDS: Map<CharacterId, List<String>> = mapOf(
    CharacterId.TARO to listOf("ヤッタ!!", "サイコー!!", "カンペキ!!"),
    CharacterId.MOCHI to listOf("ムキムキ!!", "パワー!!", "ドーン!!"),
    CharacterId.NAMI to listOf("スゴイ!!", "サイコー!!", "ヤッタ!!"),
    CharacterId.CAPI to listOf("ヤバイ!!", "スゴイ!!", "ナイス!!"),
)

const val BANNER_WORD = "週クリア!!"

/** Every non-ASCII glyph the SFX font subset must contain (the font is cut to exactly
 * this + ASCII). A new word needs its glyphs here *and* a re-subset of the font. */
const val SFX_GLYPHS = "ヤッタサイコーカンペキムパワドスゴバナ週クリア!"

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
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.ScenesTest'`
Expected: `BUILD SUCCESSFUL`, 11 tests, 0 failures.

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt kotlin/app/src/test/java/com/workoutwarden/celebration/ScenesTest.kt
git commit -m "feat(kotlin): celebration scenes (cast, words, captions, recap, gate; run/climb fallback)

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 6: Celebration cues

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/Cues.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/CuesTest.kt`

**Interfaces:**
- Consumes: `DayShow`, `WeekShow` (Task 4); `CharacterId` (Task 5).
- Produces: `data class Cue(at: Long, sound: String? = null, vibrate: List<Long>? = null, stopAll: Boolean = false, fadeOut: Long? = null)`; `enum class CueKey { TARO, MOCHI, NAMI, CAPI, WEEK; companion object { fun of(id: CharacterId): CueKey } }`; `val CUES: Map<CueKey, List<Cue>>`; `val REDUCED_CUES: List<Cue>`; `val ALL_SOUNDS: List<String>`; `interface CueRunner { sound(name), vibrate(pattern: List<Long>), stopAll(), fadeOut(ms: Long) }`; `fun <H> scheduleCues(cues: List<Cue>, fromT: Long, run: CueRunner, setTimer: (delayMs: Long, block: () -> Unit) -> H, clearTimer: (H) -> Unit): () -> Unit`.

- [ ] **Step 1: Write the failing test** (all cases of `__tests__/celebrationCues.test.ts`; fake timers; manifest read from the RN `scripts/` until Phase 5 moves it)

`kotlin/app/src/test/java/com/workoutwarden/celebration/CuesTest.kt`:

```kotlin
package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CuesTest {
    private val dayKeys = listOf(CueKey.TARO, CueKey.MOCHI, CueKey.NAMI, CueKey.CAPI)

    @Test
    fun `cues exist for every crew member and the week`() {
        for (k in CueKey.entries) assertTrue(k.name, CUES.getValue(k).isNotEmpty())
        for (c in CharacterId.entries) assertEquals(c.name, CueKey.of(c).name)
    }

    @Test
    fun `day cues stay inside the day show, week cues before the end`() {
        for (k in dayKeys) for (c in CUES.getValue(k)) assertTrue(c.at in 0 until DayShow.DURATION.toLong())
        for (c in CUES.getValue(CueKey.WEEK)) assertTrue(c.at in 0 until WeekShow.END.toLong())
    }

    @Test
    fun `every vibration pattern starts with a zero wait`() {
        for (c in CUES.values.flatten() + REDUCED_CUES) {
            val v = c.vibrate ?: continue
            assertEquals(0L, v[0])
            assertTrue(v.size >= 2 && v.drop(1).all { it > 0 })
        }
    }

    @Test
    fun `the zen flute is cut before Capi freaks out`() {
        val capi = CUES.getValue(CueKey.CAPI)
        val stop = capi.firstOrNull { it.stopAll }
        val firstPhase2Sound = capi.first { it.sound != null && it.at >= DayShow.P2 }
        assertNotNull(stop)
        assertTrue(stop!!.at < firstPhase2Sound.at)
    }

    @Test
    fun `every day show fades its sound out with the visual fade`() {
        for (k in dayKeys) {
            assertEquals(
                Cue(at = DayShow.FADE_START.toLong(), fadeOut = (DayShow.DURATION - DayShow.FADE_START).toLong()),
                CUES.getValue(k).first { it.fadeOut != null },
            )
        }
    }

    @Test
    fun `reduced motion plays no sound, one buzz`() {
        assertFalse(REDUCED_CUES.any { it.sound != null })
        assertEquals(1, REDUCED_CUES.count { it.vibrate != null })
    }

    // Manifest: the RN scripts/celebration-sounds.txt until Phase 5 moves it to kotlin/scripts/.
    private val manifestFile = File("../../scripts/celebration-sounds.txt")
    private fun manifest(): List<List<String>> =
        manifestFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { it.split(Regex("\\s+")) }

    @Test
    fun `the clip manifest matches the cues exactly`() {
        assumeTrue("sound manifest not found", manifestFile.exists())
        val entries = manifest()
        for ((name, url) in entries) {
            assertTrue(name, Regex("^cel_[a-z0-9_]+$").matches(name))
            assertTrue(url, Regex("^https://soundeffect-lab\\.info/.+\\.mp3$").matches(url))
        }
        val names = entries.map { it[0] }
        for (s in ALL_SOUNDS) assertTrue("cue clip $s missing from manifest (would be silence)", s in names)
        for (n in names) assertTrue("manifest clip $n unused", n in ALL_SOUNDS)
    }

    // ----- scheduleCues with fake timers -----

    private class FakeTimers {
        private var now = 0L
        private var nextId = 0
        private val pending = mutableListOf<Triple<Int, Long, () -> Unit>>()
        val setCount get() = nextId

        fun set(delay: Long, block: () -> Unit): Int = nextId++.also { pending += Triple(it, now + delay, block) }

        fun clear(id: Int) {
            pending.removeAll { it.first == id }
        }

        fun advanceBy(ms: Long) {
            val target = now + ms
            while (true) {
                val next = pending.filter { it.second <= target }.minByOrNull { it.second } ?: break
                pending.remove(next)
                now = next.second
                next.third()
            }
            now = target
        }
    }

    private class Recorder : CueRunner {
        val calls = mutableListOf<String>()
        override fun sound(name: String) { calls += "sound:$name" }
        override fun vibrate(pattern: List<Long>) { calls += "vibrate:$pattern" }
        override fun stopAll() { calls += "stopAll" }
        override fun fadeOut(ms: Long) { calls += "fadeOut:$ms" }
    }

    @Test
    fun `passes a fade-out duration to the runner`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(at = 5, fadeOut = 250)), 0, run, timers::set, timers::clear)
        timers.advanceBy(5)
        assertEquals(listOf("fadeOut:250"), run.calls)
    }

    @Test
    fun `fires relative to fromT and skips earlier cues`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(50, sound = "early"), Cue(100, sound = "a"), Cue(300, vibrate = listOf(0, 10))), 60, run, timers::set, timers::clear)
        timers.advanceBy(39)
        assertEquals(emptyList<String>(), run.calls)
        timers.advanceBy(1)
        assertEquals(listOf("sound:a"), run.calls)
        timers.advanceBy(200)
        assertEquals(listOf("sound:a", "vibrate:[0, 10]"), run.calls)
        timers.advanceBy(10_000)
        assertFalse("sound:early" in run.calls)
    }

    @Test
    fun `cancel stops every pending cue and is idempotent`() {
        val timers = FakeTimers()
        val run = Recorder()
        val cancel = scheduleCues(listOf(Cue(10, sound = "a"), Cue(500, sound = "b", vibrate = listOf(0, 20))), 0, run, timers::set, timers::clear)
        timers.advanceBy(10)
        cancel()
        cancel()
        timers.advanceBy(10_000)
        assertEquals(listOf("sound:a"), run.calls)
    }

    @Test
    fun `stopAll runs before the sound of the same cue`() {
        val timers = FakeTimers()
        val run = Recorder()
        scheduleCues(listOf(Cue(0, sound = "x", stopAll = true)), 0, run, timers::set, timers::clear)
        timers.advanceBy(0)
        assertEquals(listOf("stopAll", "sound:x"), run.calls)
    }

    @Test
    fun `scheduling from past the last cue sets no timer`() {
        // A show restarted from its end (or a pinned pose past every cue) must stay silent.
        val timers = FakeTimers()
        scheduleCues(CUES.getValue(CueKey.TARO), DayShow.DURATION.toLong(), Recorder(), timers::set, timers::clear)()
        assertEquals(0, timers.setCount)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CuesTest'`
Expected: compile errors `Unresolved reference 'CueKey'`, `'scheduleCues'`.

- [ ] **Step 3: Implement**

`kotlin/app/src/main/java/com/workoutwarden/celebration/Cues.kt`:

```kotlin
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
    CAPI,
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
    CueKey.CAPI to listOf(
        Cue(0, sound = "cel_shakuhachi1"),
        // The zen flute cuts off the instant Capi loses it.
        Cue(P2 - 6, stopAll = true),
        Cue(P2, sound = "cel_kotsudumi1"),
        Cue(P2, sound = "cel_air_horn1", vibrate = listOf(0, 90, 60, 90, 120, 400)),
        Cue(1500, sound = "cel_line_girl1_gyaaa1"),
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
```

- [ ] **Step 4: Run the test to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.CuesTest'`
Expected: `BUILD SUCCESSFUL`, 12 tests, 0 failures, 0 skipped (the RN manifest exists).

- [ ] **Step 5: Commit**

```bash
git add kotlin/app/src/main/java/com/workoutwarden/celebration/Cues.kt kotlin/app/src/test/java/com/workoutwarden/celebration/CuesTest.kt
git commit -m "feat(kotlin): celebration cue tables and scheduler

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 7: Docs

**Files:**
- Modify: `CLAUDE.md`, `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md`

- [ ] **Step 1: CLAUDE.md** — append to the section "Kotlin rewrite (in progress)":

```markdown
- Pure logic lives in `domain/` (`Palette`, `HeatmapMath`, `ActivityStats`) and `celebration/` (`Timeline`, `Scenes`, `Cues`), JUnit-only. Dates are `LocalDate`; `trainedAtLocalDay(…, zone)` converts the UTC `trained_at` to the device zone (the user is at UTC+7 — late-evening-UTC finishes are the next local day). Colours: `activityColor(slug)`, never by id; multi-source days via `diagonalBandsBrush` (`ui/theme/DiagonalBands.kt`) — never blend colours.
```

- [ ] **Step 2: Spec carry-overs** — in "Carry-overs from the Phase 0 review" add:

```markdown
- **Phase 3 (from Phase 2):** `dayPaintBands` needs `slugOf: (activityId) -> slug` — build it from `fetchActivities`. Heatmap cell fill = `bands[0]` plain background + `diagonalBandsBrush(…)` on top.
- **Phase 5 (from Phase 2):** replace `FALLBACK_ACTIVITIES = run, climb` by `ACTIVITY_CHARACTER` entries for the Roadrunner / Mountain Goat; move the sound manifest to `kotlin/scripts/` and update `CuesTest`'s path.
```

- [ ] **Step 3: Full suite + commit**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: `BUILD SUCCESSFUL`, 0 failures.

```bash
git add CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md
git commit -m "docs: Phase 2 pure-logic notes and carry-overs

Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```
