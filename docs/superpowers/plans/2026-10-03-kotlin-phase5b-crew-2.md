# Kotlin Rewrite — Phase 5b: Crew 2 (Hayate & Yama) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Logging a run celebrates with Hayate the roadrunner and logging a climb with Yama the mountain goat. Both are ported 1:1 from the approved prototype, with their own SFX words and sound cues, replacing the Taro/Mochi fallback for `run`/`climb`.

**Architecture:** The new characters are plain `CharacterDef` data on the Phase 5a model (`Layer`/`Shape`, `popAndShake`, `phase1/2`, `flick`, `sparkle`, `sparkleEyes`). Crew 2's recurring pieces get three new shared helpers in `characters/Common.kt`: `cloud`, `limb` and `burst`. The CSS keyframes of the prototype become `LayerAnim`s over `track`/`saw`/`pingPong`.

There is no RN source to golden-check against. Correctness comes from:
- real-pixel tests through the Phase 5a renderer (phase 1 vs. the phase-2 big effect at `DayShow.HOLD`),
- the existing invariants test, which covers every registered character,
- the user's visual approval on the device.

Registration is data only:
- `CharacterId`/`CueKey` entries, `ACTIVITY_CHARACTER`, `WORDS`, `SFX_GLYPHS`;
- the SFX font re-subset by a committed script.

**Tech Stack:** Kotlin, the Phase 5a celebration engine, Robolectric 4.17 `@GraphicsMode(NATIVE)` pixel tests, `java.awt.Font` (font glyph check in a plain JVM test), Python `fontTools.subset`.

**Spec:** `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md` — "Celebrations (Phase 5)" → "New characters" (Roadrunner `run`: phase-2 big effect = dust cloud + speed lines as it shoots past; Mountain Goat `climb`: phase-2 big effect = chalk cloud on the rock summit; prototype → approval → port; IDs, colours, SFX words fixed in the prototype; new glyphs → `SFX_GLYPHS` + re-subset; replace `FALLBACK_ACTIVITIES` by `ACTIVITY_CHARACTER` entries). Approved art: `docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html` (`hayate()` = v2 "cartoon classic" with the round beak, `yama()` = chibi head on broad shoulders; approved 2026-10-03).

## Scope decisions

1. **Cue tables reuse existing clips.** `CuesTest` keeps the Kotlin clip manifest identical to the RN one until the Phase 6 cutover. Reusing existing clips keeps that guard intact and needs no new downloads. New, character-specific clips can follow after the cutover. Cues:
   - Hayate: a kotsudumi tap at 0, then at P2 the doon boom + "yahoo" + a fast buzz, then a sparkle.
   - Yama: hyoushigi clappers at 0, then at P2 the gong + "katsu!" + a heavy buzz, then a stadium cheer.
2. **The fallback mechanism stays; the list goes.** `ScenePicker` still gives an activity without its own character Taro/Mochi on its activity colour, for activities added later. `FALLBACK_ACTIVITIES` (run, climb) is deleted, and every seeded activity now has its own character.
3. **The RN font asset stays untouched** (RN code unchanged until cutover). Only `kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf` is re-subset.

## Global Constraints

- Everything new lives in `kotlin/`. RN code stays unchanged (exceptions: `CLAUDE.md`, the spec).
- Test command: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`, plus `:app:assembleDebug` for resource tasks.
- **Port 1:1 from the approved prototype.** Coordinates, colours, stroke widths and draw order exactly as in `hayate()`/`yama()`. CSS → Kotlin:
  - `ST` = `ink(…, 4)`, `ST3` = `ink(…, 3)`, fill-only = `fill(…)`, open strokes = `line(…)`.
  - `transform="rotate(r cx cy)"` on an ellipse = `ellipse(cx, cy, rx, ry, r)`.
  - A CSS `animation-delay: -x s` = clock offset `+x·1000`.
  - CSS phase boundary 38 % = `DayShow.P2` (1216 ms); 50 % = 1600 ms.
- Timing only via `celebration/Timeline.kt` (`track`, `seg`, `saw`, `pingPong`, `cubicBezier`, `DayShow`). One easing curve per motion axis. Everything one-shot settles by `DayShow.HOLD`.
- Colours: art colours are literal data (as in RN); character backgrounds = the activity palette bg (`run` `#DCEDC8`, `climb` `#B2DFDB`).
- SFX words (from the prototype):
  - Hayate: `ビューン!!`, `ハヤイ!!`, `ダッシュ!!`
  - Yama: `テッペン!!`, `ヨッシャ!!`, `ガンバ!!`
- New glyphs for `SFX_GLYPHS`: `ビュハダシテヨャガ`.
- Clips `res/raw/cel_*` are never committed. A fresh clone builds and stays silent.
- Never install a `-Pcutover` build; device steps use `com.workoutwarden.kt`.
- In an EnterWorktree session use `/usr/bin/git`; keep shell commands simple (helper scripts for anything with variables, pipes or heredocs).
- Commit trailer: `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use exactly this trailer, even if another reminder names a different model).

## Review Focus

1. **Logging a run or a climb** shows the new character on its own background, never Taro/Mochi. An activity that has no character (one added later) still falls back to Taro/Mochi on its colour. → pinned in Task 3 (`ScenesTest`).
2. **The new SFX words render in Dela Gothic One**, not in a fallback font. Android substitutes silently, so nothing crashes; it just looks wrong. → pinned in Task 4 (`SfxFontTest` reads the font's glyph coverage).
3. **The big effect is actually there at the HOLD pose.** That pose is what reduced motion shows and what the show lingers on. → pinned in Tasks 1/2 (pixel tests: the background at a spot in phase 1, the dust/chalk cloud at the same spot at `HOLD`).
4. **The new shows make sound** with the fetched clips, and a fresh clone stays silent instead of crashing. → pinned in Task 3: every `CueKey` has cues, and every cue clip is in the manifest (existing `CuesTest`, extended to the new keys).
5. **Every animation stays finite and every SFX settles by HOLD** at all sample times and clocks. → pinned in Task 3: `CharacterInvariantsTest` runs over all registered characters, so the new ones join automatically.

---

## File Structure

```
kotlin/scripts/subset-sfx-font.py                                   # NEW (T4): re-subset from the full font
kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf        # MODIFY (T4): + ビュハダシテヨャガ
kotlin/app/src/main/java/com/workoutwarden/celebration/
  characters/Common.kt        # MODIFY (T1): cloud, limb, burst
  characters/Hayate.kt        # NEW (T1)
  characters/Yama.kt          # NEW (T2)
  characters/Characters.kt    # MODIFY (T3): registry
  Scenes.kt                   # MODIFY (T3): CharacterId, ACTIVITY_CHARACTER, WORDS, SFX_GLYPHS, no FALLBACK_ACTIVITIES
  Cues.kt                     # MODIFY (T3): CueKey + CUES for HAYATE, YAMA
kotlin/app/src/test/java/com/workoutwarden/celebration/
  render/CrewTwoRenderTest.kt # NEW (T1, T2)
  ScenesTest.kt, CuesTest.kt  # MODIFY (T3)
  SfxFontTest.kt              # NEW (T4)
```

---

### Task 1: Crew-2 helpers and Hayate

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Common.kt`
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Hayate.kt`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/render/CrewTwoRenderTest.kt`

**Interfaces:**
- Consumes (Phase 5a): `CharacterDef`, `SfxSpec`, `Layer`, `LayerState`, `LayerAnim`, `Shape`, `Dash`, `SceneBg`, `ink`, `fill`, `line`, `circle`, `ellipse`, `seg`, `track`, `saw`, `pingPong`, `OVERSHOOT`, `OVERSHOOT_SOFT`, `DayShow`, `INK`, `WHITE`, `MOUTH`, `TONGUE`, `phase1`, `phase2`, `popAndShake`, `flick`, `sparkle`, `sparkleEyes`, `drawCharacter`.
- Produces:
  - `fun cloud(puffs: List<Triple<Number, Number, Number>>, color: Color): List<Shape>`
  - `fun limb(d: String, color: Color): List<Shape>`
  - `fun burst(children: List<Layer>, ox: Double, oy: Double): Layer`
  - `val HAYATE: CharacterDef`

- [ ] **Step 1: Write the failing test** — real pixels: Hayate's beak in phase 1, then the dust cloud's big effect at `HOLD` on a spot that is hill-green in phase 1.

```kotlin
package com.workoutwarden.celebration.render

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.characters.HAYATE
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Crew 2 through the real renderer: phase-1 details, and the phase-2 big effect present at
 * DayShow.HOLD — the pose reduced motion shows and the show lingers on. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CrewTwoRenderTest {
    private fun render(def: CharacterDef, t: Double): PixelMap {
        val bmp = ImageBitmap(240, 240)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(240f, 240f)) {
            drawRect(def.bg.color)
            drawCharacter(def, t, t)
        }
        return bmp.toPixelMap()
    }

    @Test
    fun `Hayate waits in phase 1 with a yellow beak, the dust cloud only comes with phase 2`() {
        val calm = render(HAYATE, 1000.0) // pop done, before P2
        assertEquals(Color(0xFFFFC107), calm[210, 94]) // inside the shut beak
        assertEquals(Color(0xFFAED581), calm[40, 206]) // the hills behind the road
        val dash = render(HAYATE, DayShow.HOLD)
        assertEquals(Color(0xFFEFEBE9), dash[40, 206]) // the dust cloud burst over that spot
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.CrewTwoRenderTest'`
Expected: FAIL — `Unresolved reference 'HAYATE'`.

- [ ] **Step 3: Add the shared crew-2 helpers to `characters/Common.kt`** (append; add imports `com.workoutwarden.celebration.OVERSHOOT_SOFT`, `com.workoutwarden.celebration.seg`, `com.workoutwarden.celebration.track`)

```kotlin
/** Overlapping puffs with one outer outline (crew 2's dust and chalk clouds): the ink circles
 * first, then the same circles filled on top hide the inner outlines. */
fun cloud(puffs: List<Triple<Number, Number, Number>>, color: Color): List<Shape> =
    puffs.map { (x, y, r) -> ink(circle(x, y, r), color) } +
        puffs.map { (x, y, r) -> fill(circle(x, y, r.toDouble() - 2), color) }

/** A leg as an ink rim under a coloured stroke (crew 2, like Taro's tear fountains). */
fun limb(d: String, color: Color): List<Shape> = listOf(line(d, INK, 11), line(d, color, 5))

private val BURST = listOf(seg(DayShow.P2, 1600, 0, 1, OVERSHOOT_SOFT))

/** Crew 2's phase-2 big effect: grows from nothing at P2 to full size on one soft overshoot
 * curve (opacity rides the same curve, clamped), anchored at (ox, oy) — the effect's bottom
 * centre (CSS `.burst`, transform-origin center bottom). */
fun burst(children: List<Layer>, ox: Double, oy: Double): Layer = Layer(
    children = children,
    anim = { t, _ ->
        val s = track(BURST, t)
        LayerState(opacity = s.coerceIn(0.0, 1.0), sx = s, sy = s, ox = ox, oy = oy)
    },
)
```

- [ ] **Step 4: Implement `characters/Hayate.kt`** (port of `hayate()`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.Dash
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.INK
import com.workoutwarden.celebration.Layer
import com.workoutwarden.celebration.LayerAnim
import com.workoutwarden.celebration.LayerState
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.SceneBg
import com.workoutwarden.celebration.SfxSpec
import com.workoutwarden.celebration.Shape
import com.workoutwarden.celebration.WHITE
import com.workoutwarden.celebration.circle
import com.workoutwarden.celebration.ellipse
import com.workoutwarden.celebration.fill
import com.workoutwarden.celebration.ink
import com.workoutwarden.celebration.line
import com.workoutwarden.celebration.pingPong
import com.workoutwarden.celebration.saw
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.track

// Hayate the roadrunner (activity: run), ported 1:1 from hayate() in
// docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html (approved v2, the
// cartoon classic). Phase 1: crouched at the start, back foot scuffing, determined look.
// Phase 2 big effect: shoots off — dust cloud bursts behind, speed lines, wheel legs, plume
// blown flat back, beak wide open.

private val BODY = Color(0xFF5E6AD2)
private val DARK = Color(0xFF3F4BB0)
private val PALE = Color(0xFFD9DBF7)
private val LEG = Color(0xFFFF8F00)
private val BEAK = Color(0xFFFFC107)
private val DUST = Color(0xFFEFEBE9)
private val PEACH = Color(0xFFFFE0B2)
private val SKY = Color(0xFF5EC8FF)
private val GOLD = Color(0xFFFFD54F)
private val YELLOW = Color(0xFFFFEB3B)

/** CSS `.zip` (.3 s linear): a speed line slides 50 px left, fading in over the first 30 %. */
private fun zip(offset: Double): LayerAnim = { _, c ->
    val p = saw(c + offset, 300.0)
    LayerState(tx = 20 - 50 * p, opacity = if (p < 0.3) p / 0.3 else (1 - p) / 0.7)
}

/** CSS `.gust` (.5 s linear): a sweat drop blown back, fading. */
private fun gust(offset: Double): LayerAnim = { _, c ->
    val p = saw(c + offset, 500.0)
    LayerState(tx = -34 * p, ty = 8 * p, opacity = 1 - p)
}

private val LEAN_X = listOf(seg(DayShow.P2, 1600, 0, 6, OVERSHOOT))
private val LEAN_Y = listOf(seg(DayShow.P2, 1600, 0, 4, OVERSHOOT))

/** CSS `.lean`: the whole bird lurches forward at P2 on one overshoot curve. */
private val lean: LayerAnim = { t, _ -> LayerState(tx = track(LEAN_X, t), ty = track(LEAN_Y, t)) }

/** CSS `.paw` (.45 s alternate): the back foot scuffing. */
private val paw: LayerAnim = { _, c -> LayerState(rot = 14 * pingPong(c, 900.0), ox = 104.0, oy = 182.0) }

/** CSS `.wheel` (.22 s linear, rotate −360°): the legs as a spinning wheel. */
private val wheel: LayerAnim = { _, c -> LayerState(rot = -360 * saw(c, 220.0), ox = 116.0, oy = 204.0) }

/** Static road marking (dash speed 0) and the streaming one: CSS `.road`, dash offset +28 per
 * 250 ms — the marking runs backwards (left), the negative speed of dashPhase. */
private val ROAD_STILL = Dash(16.0, 12.0, 0.0)
private val ROAD_STREAM = Dash(16.0, 12.0, -28.0 / 250)

private fun feather(cx: Number, cy: Number, rx: Number, ry: Number, rot: Number, color: Color): Shape =
    ink(ellipse(cx, cy, rx, ry, rot), color, 3)

private val DUST_PUFFS = listOf(Triple(66, 196, 28), Triple(36, 186, 20), Triple(98, 206, 20), Triple(42, 206, 22), Triple(14, 196, 16), Triple(72, 170, 16))
private val SPEED_LINES = listOf(Triple(52, 6, 64), Triple(78, 2, 50), Triple(104, 12, 60), Triple(130, 0, 44), Triple(156, 8, 56))

private fun bird(): List<Layer> = listOf(
    Layer(shapes = listOf(feather(48, 124, 36, 9, 32, DARK), feather(46, 136, 38, 9, 22, BODY), feather(52, 148, 34, 9, 12, DARK))),
    phase1(
        listOf(
            Layer(shapes = limb("M124 182 L132 202 L150 206", LEG)),
            Layer(anim = paw, shapes = limb("M104 182 L94 202 L76 204", LEG)),
            flick(listOf(ink(circle(74, 210, 6), DUST, 3), ink(circle(62, 205, 4.5), DUST, 3)), 69, 216),
        ),
    ),
    phase2(
        listOf(
            Layer(
                anim = wheel,
                shapes = listOf(
                    fill(circle(116, 204, 22), PEACH),
                    Shape(circle(116, 204, 22), stroke = INK, sw = 3.0, dash = Dash(6.0, 8.0, 0.0)),
                ) + limb("M98 198 Q116 178 134 198", LEG) + limb("M98 210 Q116 230 134 210", LEG),
            ),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(ellipse(110, 158, 42, 27, -18), BODY),
            fill(ellipse(124, 168, 24, 13, -18), PALE),
            ink("M86 150 Q108 132 136 146 Q118 166 92 164 Z", DARK, 3),
            ink("M126 150 Q146 134 154 112 L178 116 Q172 142 146 162 Z", BODY),
            fill("M142 152 Q158 136 163 118 L171 120 Q166 140 150 156 Z", PALE),
        ),
    ),
    phase1(listOf(Layer(shapes = listOf(feather(152, 72, 20, 7, 45, DARK), feather(160, 66, 22, 7, 62, BODY), feather(170, 68, 20, 7, 82, DARK))))),
    phase2(listOf(Layer(shapes = listOf(feather(146, 80, 22, 7, 15, DARK), feather(148, 72, 24, 7, 25, BODY), feather(154, 66, 22, 7, 38, DARK))))),
    Layer(shapes = listOf(ink(ellipse(172, 96, 25, 21), BODY), line("M162 108 l5 -7 M169 108 l5 -7", Color(0xFFE5533D), 2.5))),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    ink("M192 90 Q214 89 228 95 Q235 99 229 103 Q214 106 192 102 Z", BEAK, 3),
                    line("M196 97 Q212 98 226 100", INK, 2.5),
                    ink(ellipse(178, 90, 10, 11), WHITE, 3),
                    fill(circle(181, 91, 5.5), INK),
                    fill(circle(183.5, 88, 2), WHITE),
                    line("M164 76 L190 83", INK, 4.5),
                ),
            ),
        ),
    ),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    fill("M192 96 L214 100 L194 104 Z", MOUTH),
                    ink("M192 88 Q210 84 224 89 Q231 93 225 97 Q210 97 194 96 Z", BEAK, 3),
                    ink("M194 101 Q208 104 218 110 Q223 115 216 116 Q206 113 192 105 Z", BEAK, 3),
                    line("M198 102 L208 105", TONGUE, 3),
                ),
            ),
        ) + sparkleEyes(listOf(179), 90, 10, 12) +
            Layer(shapes = listOf(line("M164 74 L192 78", INK, 4.5))) +
            listOf(150 to 84, 144 to 98).mapIndexed { i, (x, y) ->
                Layer(anim = gust(i * 250.0), shapes = listOf(Shape(circle(x, y, 4), fill = SKY, stroke = INK, sw = 2.0)))
            },
    ),
)

val HAYATE = CharacterDef(
    bg = SceneBg(Color(0xFFDCEDC8), Color(0xFFC5E1A5)),
    back = listOf(
        Layer(
            shapes = listOf(
                ink("M0 214 L0 186 Q34 160 70 184 Q118 150 166 182 Q204 160 240 180 L240 214 Z", Color(0xFFAED581)),
                ink("M0 214 H240 V240 H0 Z", Color(0xFF78909C)),
            ),
        ),
        phase1(
            listOf(
                Layer(shapes = listOf(Shape("M0 228 H240", stroke = WHITE, sw = 4.0, dash = ROAD_STILL))),
                sparkle(40, 52, 1.2, GOLD),
                sparkle(212, 148, 1, WHITE),
            ),
        ),
        phase2(
            listOf(Layer(shapes = listOf(Shape("M0 228 H240", stroke = WHITE, sw = 4.0, dash = ROAD_STREAM)))) +
                SPEED_LINES.mapIndexed { i, (y, x, len) -> Layer(anim = zip(i * 70.0), shapes = listOf(line("M$x $y h$len", INK, 4))) } +
                burst(
                    listOf(flick(cloud(DUST_PUFFS, DUST) + line("M42 192 q8 -6 16 0 M70 206 q8 -6 16 0 M60 168 q6 -5 12 0", Color(0xFFBCAAA4), 3), 58, 228)),
                    58.0,
                    228.0,
                ),
        ),
    ),
    body = listOf(popAndShake(listOf(Layer(anim = lean, children = bird())))),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, YELLOW, DayShow.P2, 36.0),
)
```

Anchor notes, kept as in the prototype's CSS `transform-box: fill-box; transform-origin: center bottom`:
- The phase-1 scuff dust (circles 74/210 r6, 62/205 r4.5) has its bounding box bottom-centre at (69, 216).
- The dust cloud (puffs + hatch) has its bottom-centre at (58, 228).

- [ ] **Step 5: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.CrewTwoRenderTest'`
Expected: PASS. If a pixel sits on an anti-aliased edge, read the actual colour from the failure message. Check the coordinate against the prototype geometry and move the probe inside the intended shape; never weaken the assertion to "not equal".

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/characters kotlin/app/src/test/java/com/workoutwarden/celebration/render/CrewTwoRenderTest.kt
/usr/bin/git commit -m "feat(kotlin): crew 2 helpers and Hayate the roadrunner" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 2: Yama

**Files:**
- Create: `kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Yama.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/render/CrewTwoRenderTest.kt`

**Interfaces:**
- Consumes: Task 1 (`cloud`, `burst`, `CrewTwoRenderTest.render`); Phase 5a helpers; Timeline `cubicBezier`, `Ease`.
- Produces: `val YAMA: CharacterDef`.

- [ ] **Step 1: Add the failing test** to `CrewTwoRenderTest` (import `com.workoutwarden.celebration.characters.YAMA`)

```kotlin
    @Test
    fun `Yama dips into the red chalk bag in phase 1, the chalk cloud covers the summit at HOLD`() {
        val focus = render(YAMA, 1000.0)
        assertEquals(Color(0xFFEF5350), focus[120, 196]) // the chalk bag
        assertEquals(Color(0xFF9FD3CC), focus[30, 226]) // the mountain range beside the summit rock
        val summit = render(YAMA, DayShow.HOLD)
        assertEquals(Color(0xFFFFFFFF), summit[30, 226]) // the chalk cloud burst over that spot
    }
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.CrewTwoRenderTest'`
Expected: FAIL — `Unresolved reference 'YAMA'`.

- [ ] **Step 3: Implement `characters/Yama.kt`** (port of `yama()`)

```kotlin
package com.workoutwarden.celebration.characters

import androidx.compose.ui.graphics.Color
import com.workoutwarden.celebration.CharacterDef
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.Ease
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
import com.workoutwarden.celebration.rect
import com.workoutwarden.celebration.saw

// Yama the mountain goat (activity: climb), ported 1:1 from yama() in
// docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html (approved: chibi head
// on broad shoulders, hinted muscles). Phase 1: on the summit rock, hooves dipped in the chalk
// bag, tongue out in focus. Phase 2 big effect: double-biceps flex — a chalk cloud bursts over
// the summit, chalk flies off the hooves.

private val FUR = Color(0xFFFAFAFA)
private val SHADE = Color(0xFFECEFF1)
private val HORN = Color(0xFFA1887F)
private val HOOF = Color(0xFF5D4037)
private val ROCK = Color(0xFF90A4AE)
private val BAG = Color(0xFFEF5350)
private val PINK = Color(0xFFF8BBD0)
private val BLUSH = Color(0xFFF48FB1)
private val GOLD = Color(0xFFFFD54F)

/** CSS `ease-out` — the chalk specks' timing. */
private val CSS_EASE_OUT = Ease(0.0, 0.0, 0.58, 1.0)

/** CSS `.float` (2 s alternate, ease-in-out): a cloud bobbing 8 px. */
private fun float(offset: Double): LayerAnim = { _, c -> LayerState(ty = -8 * pingPong(c + offset, 4000.0)) }

/** CSS `.chalkL`/`.chalkR` (.7 s ease-out): a chalk speck flying up and out, fading. */
private fun chalk(dx: Double, offset: Double): LayerAnim = { _, c ->
    val e = cubicBezier(CSS_EASE_OUT, saw(c + offset, 700.0))
    LayerState(tx = dx * e, ty = -34 * e, opacity = 1 - e)
}

private val CHALK_PUFFS = listOf(
    Triple(50, 204, 24), Triple(84, 214, 22), Triple(156, 214, 22), Triple(190, 204, 24), Triple(120, 222, 18),
    Triple(30, 218, 16), Triple(210, 220, 16), Triple(68, 186, 16), Triple(172, 186, 16),
)
private val SPECKS = listOf(
    Triple(40, 172, -26.0), Triple(74, 152, -26.0), Triple(104, 166, -26.0),
    Triple(136, 166, 26.0), Triple(166, 152, 26.0), Triple(200, 172, 26.0),
)

private fun goat(): List<Layer> = listOf(
    Layer(
        shapes = listOf(
            ink(rect(96, 194, 20, 18, 7), FUR),
            ink(rect(124, 194, 20, 18, 7), FUR),
            ink(rect(94, 206, 24, 9, 3), HOOF),
            ink(rect(122, 206, 24, 9, 3), HOOF),
            ink("M74 138 Q120 126 166 138 Q180 148 172 166 Q158 192 146 200 L94 200 Q82 192 68 166 Q60 148 74 138 Z", FUR),
            ink(circle(72, 148, 13), FUR),
            ink(circle(168, 148, 13), FUR),
            line("M88 152 Q102 164 118 156 M122 156 Q138 164 152 152 M120 146 L120 168", INK, 3.5),
            line("M108 178 q5 3 10 0 M122 178 q5 3 10 0 M108 188 q5 3 10 0 M122 188 q5 3 10 0", INK, 3),
        ),
    ),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(68, 172, 13, 22, 12), FUR),
                    ink(ellipse(172, 172, 13, 22, -12), FUR),
                    line("M61 166 q7 -5 14 0 M165 166 q7 -5 14 0", INK, 3),
                    ink(ellipse(88, 190, 9, 17, -60), FUR),
                    ink(ellipse(152, 190, 9, 17, 60), FUR),
                    ink(rect(106, 182, 28, 20, 7), BAG),
                    ink(ellipse(120, 183, 11, 4), WHITE, 2.5),
                    ink(circle(106, 186, 6), HOOF, 3),
                    ink(circle(134, 186, 6), HOOF, 3),
                ),
            ),
        ),
    ),
    phase2(
        listOf(
            Layer(
                shapes = listOf(
                    ink(ellipse(48, 140, 22, 13, -10), FUR),
                    ink(ellipse(192, 140, 22, 13, 10), FUR),
                    ink(ellipse(32, 114, 10, 19, 8), FUR),
                    ink(ellipse(208, 114, 10, 19, -8), FUR),
                    ink(circle(46, 131, 11), FUR),
                    ink(circle(194, 131, 11), FUR),
                    line("M37 133 q9 -7 18 0 M185 133 q9 -7 18 0", INK, 3),
                    ink(circle(32, 92, 9), HOOF),
                    ink(circle(208, 92, 9), HOOF),
                ),
            ),
            flick(listOf(ink(circle(26, 79, 7), WHITE, 3), ink(circle(214, 79, 7), WHITE, 3)), 120, 86),
        ),
    ),
    Layer(
        shapes = listOf(
            ink(ellipse(76, 90, 17, 8, -20), FUR),
            fill(ellipse(76, 90, 10, 4, -20), PINK),
            ink(ellipse(164, 90, 17, 8, 20), FUR),
            fill(ellipse(164, 90, 10, 4, 20), PINK),
            ink("M104 68 Q86 40 102 26 Q98 46 114 64 Z", HORN, 3),
            ink("M136 68 Q154 40 138 26 Q142 46 126 64 Z", HORN, 3),
            ink(ellipse(120, 96, 38, 33), FUR),
            fill(ellipse(92, 108, 7, 4), BLUSH, 0.85),
            fill(ellipse(148, 108, 7, 4), BLUSH, 0.85),
            ink("M110 126 Q120 150 130 126 Q120 133 110 126 Z", WHITE, 3),
            ink(ellipse(120, 114, 19, 13), SHADE, 3),
            fill(ellipse(120, 108, 6, 4), Color(0xFF8D6E63)),
        ),
    ),
    phase1(
        listOf(
            Layer(
                shapes = listOf(
                    fill(ellipse(104, 90, 5.5, 7.5), INK),
                    fill(circle(106.5, 87, 2), WHITE),
                    fill(ellipse(136, 90, 5.5, 7.5), INK),
                    fill(circle(138.5, 87, 2), WHITE),
                    line("M92 77 L113 83 M148 77 L127 83", INK, 4),
                    line("M112 119 Q120 123 128 119", INK, 3),
                    ink("M125 120 q7 6 2 12 q-7 -2 -2 -12 Z", TONGUE, 2.5),
                ),
            ),
        ),
    ),
    phase2(
        sparkleEyes(listOf(104, 136), 90, 11, 13) +
            Layer(
                shapes = listOf(
                    ink("M110 116 Q120 112 130 116 Q128 134 120 134 Q112 134 110 116 Z", MOUTH, 3),
                    fill("M113 128 Q120 122 127 128 Q124 133 120 133 Q116 133 113 128 Z", TONGUE),
                ),
            ),
    ),
)

val YAMA = CharacterDef(
    bg = SceneBg(Color(0xFFB2DFDB), Color(0xFF80CBC4)),
    back = listOf(
        Layer(
            shapes = listOf(
                ink("M0 176 L36 128 L64 156 L104 96 L144 150 L184 112 L240 168 V240 H0 Z", Color(0xFF9FD3CC)),
                ink("M92 112 L104 96 L116 112 L109 108 L103 114 L97 108 Z", WHITE, 3),
                ink("M176 122 L184 112 L194 124 L188 120 L182 126 Z", WHITE, 3),
            ),
        ),
        Layer(anim = float(0.0), shapes = listOf(ink("M18 62 q0 -14 14 -14 q4 -10 16 -8 q12 -4 16 8 q12 0 12 14 Z", WHITE, 3))),
        Layer(anim = float(1000.0), shapes = listOf(ink("M168 46 q0 -11 11 -11 q4 -8 13 -6 q10 -3 13 6 q10 0 10 11 Z", WHITE, 3))),
        Layer(
            shapes = listOf(
                ink("M24 240 L58 200 L86 208 L120 188 L154 206 L182 198 L216 240 Z", ROCK),
                line("M80 220 L92 236 M150 218 L160 234 M112 210 L118 222", Color(0xFF607D8B), 4),
            ),
        ),
        phase1(listOf(sparkle(30, 104, 1.1, GOLD), sparkle(214, 92, 1, WHITE))),
        phase2(
            listOf(
                burst(
                    listOf(flick(cloud(CHALK_PUFFS, WHITE) + line("M44 200 q8 -6 16 0 M176 200 q8 -6 16 0 M110 218 q8 -6 16 0", Color(0xFFCFD8DC), 3), 120, 240)),
                    120.0,
                    240.0,
                ),
            ) + SPECKS.mapIndexed { i, (x, y, dx) ->
                Layer(anim = chalk(dx, i * 110.0), shapes = listOf(Shape(circle(x, y, 3.5), fill = WHITE, stroke = INK, sw = 2.0)))
            },
        ),
    ),
    body = listOf(popAndShake(goat())),
    front = emptyList(),
    sfx = SfxSpec(120.0, 40.0, WHITE, DayShow.P2, 36.0),
)
```

Anchor notes:
- The chalk cloud's bounding box bottom-centre is (120, 240).
- The hoof chalk puffs (26/79 r7, 214/79 r7) have theirs at (120, 86).

- [ ] **Step 4: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.render.CrewTwoRenderTest'`
Expected: PASS (2 tests).

- [ ] **Step 5: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration/characters/Yama.kt kotlin/app/src/test/java/com/workoutwarden/celebration/render/CrewTwoRenderTest.kt
/usr/bin/git commit -m "feat(kotlin): Yama the mountain goat" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 3: Register the crew for run and climb — words and cues

**Files:**
- Modify: `kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt`, `Cues.kt`, `characters/Characters.kt`
- Modify: `kotlin/app/src/test/java/com/workoutwarden/celebration/ScenesTest.kt`, `CuesTest.kt`

**Interfaces:**
- Consumes: `HAYATE`, `YAMA` (Tasks 1–2).
- Produces:
  - `CharacterId.HAYATE`, `CharacterId.YAMA`; `CueKey.HAYATE`, `CueKey.YAMA`.
  - `ACTIVITY_CHARACTER` with `run`/`climb`; `WORDS` for both; `SFX_GLYPHS` + `ビュハダシテヨャガ`.
  - `FALLBACK_ACTIVITIES` removed.

- [ ] **Step 1: Write the failing tests**

`ScenesTest.kt`:
- Replace the test `run and climb fall back to Taro or Mochi on their activity colour` with the two tests below.
- Replace the test `every seeded activity has its own character or a deliberate fallback` with the third test below.

```kotlin
    @Test
    fun `run goes to Hayate and climb to Yama on their own backgrounds`() {
        // Review focus 1.
        val picker = ScenePicker(random)
        val run = picker.pick(ActivityEvent("run", "Running", 30))
        assertEquals(CharacterId.HAYATE, run.characterId)
        assertNull(run.bg)
        assertTrue(run.word in WORDS.getValue(CharacterId.HAYATE))
        assertEquals("RUNNING LOGGED · 30 MIN", run.caption)
        val climb = picker.pick(ActivityEvent("climb", "Climbing", null))
        assertEquals(CharacterId.YAMA, climb.characterId)
        assertNull(climb.bg)
        assertTrue(climb.word in WORDS.getValue(CharacterId.YAMA))
    }

    @Test
    fun `an activity without its own character falls back to Taro or Mochi on its colour`() {
        val scene = ScenePicker(random).pick(ActivityEvent("yoga", "Yoga", 60))
        assertTrue(scene.characterId in listOf(CharacterId.TARO, CharacterId.MOCHI))
        assertEquals(fallbackBg("yoga"), scene.bg)
    }

    @Test
    fun `every seeded activity has its own character`() {
        for (a in ACTIVITIES) assertTrue(a.slug, a.slug in ACTIVITY_CHARACTER)
    }
```

`CuesTest.kt` — derive the day keys instead of listing them:

```kotlin
    private val dayKeys = CueKey.entries - CueKey.WEEK
```

(replacing `private val dayKeys = listOf(CueKey.TARO, CueKey.MOCHI, CueKey.NAMI, CueKey.CAPI)`).

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.*'`
Expected: FAIL — `Unresolved reference 'HAYATE'` (on `CharacterId`).

- [ ] **Step 3: Register in `Scenes.kt`**

```kotlin
enum class CharacterId { TARO, MOCHI, NAMI, CAPI, HAYATE, YAMA }
```

```kotlin
val ACTIVITY_CHARACTER: Map<String, CharacterId> = mapOf(
    "surf" to CharacterId.NAMI,
    "altinha" to CharacterId.CAPI,
    "run" to CharacterId.HAYATE,
    "climb" to CharacterId.YAMA,
)
```

- Delete `FALLBACK_ACTIVITIES` and its KDoc.
- Add to the `ScenePicker` KDoc, or above `pick`: `// An activity without its own character (one added later) gets Taro/Mochi on its activity colour.`

```kotlin
val WORDS: Map<CharacterId, List<String>> = mapOf(
    CharacterId.TARO to listOf("ヤッタ!!", "サイコー!!", "カンペキ!!"),
    CharacterId.MOCHI to listOf("ムキムキ!!", "パワー!!", "ドーン!!"),
    CharacterId.NAMI to listOf("スゴイ!!", "サイコー!!", "ヤッタ!!"),
    CharacterId.CAPI to listOf("ヤバイ!!", "スゴイ!!", "ナイス!!"),
    CharacterId.HAYATE to listOf("ビューン!!", "ハヤイ!!", "ダッシュ!!"),
    CharacterId.YAMA to listOf("テッペン!!", "ヨッシャ!!", "ガンバ!!"),
)
```

```kotlin
const val SFX_GLYPHS = "ヤッタサイコーカンペキムパワドスゴバナ週クリア!ビュハダシテヨャガ"
```

- [ ] **Step 4: Cues in `Cues.kt`.** Add `HAYATE` and `YAMA` to `CueKey` (before `WEEK`). Add to `CUES`, reusing existing clips only (scope decision 1):

```kotlin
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
```

- [ ] **Step 5: Registry in `characters/Characters.kt`**

```kotlin
val CHARACTERS: Map<CharacterId, CharacterDef> = mapOf(
    CharacterId.TARO to TARO,
    CharacterId.MOCHI to MOCHI,
    CharacterId.NAMI to NAMI,
    CharacterId.CAPI to CAPI,
    CharacterId.HAYATE to HAYATE,
    CharacterId.YAMA to YAMA,
)
```

- [ ] **Step 6: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest`
Expected: PASS. In particular:
- `CharacterInvariantsTest`: well-formed paths, finite anims and SFX settled by HOLD now also run for HAYATE and YAMA (review focus 5).
- `CuesTest`: every key has cues, day cues inside the show, every clip in the manifest, Kotlin manifest = RN manifest (review focus 4).
- `ScenesTest` `every SFX glyph is in the font subset`.

- [ ] **Step 7: Commit**

```bash
/usr/bin/git add kotlin/app/src/main/java/com/workoutwarden/celebration kotlin/app/src/test/java/com/workoutwarden/celebration
/usr/bin/git commit -m "feat(kotlin): run celebrates with Hayate, climb with Yama — words and cues" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 4: Re-subset the SFX font

**Files:**
- Create: `kotlin/scripts/subset-sfx-font.py`
- Modify: `kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf`
- Test: `kotlin/app/src/test/java/com/workoutwarden/celebration/SfxFontTest.kt`

**Interfaces:**
- Consumes: `SFX_GLYPHS`, `BANNER_WORD`, `WORDS` (Scenes.kt, Task 3), `BANNER_SUB` (FinaleArt.kt). The test runs with the module dir `kotlin/app` as working directory (as `CuesTest`'s manifest files do).
- Produces: a font file that covers every SFX glyph, and a script to repeat the subset for future words.

- [ ] **Step 1: Write the failing test** — the bundled font itself must cover every glyph. Android would silently substitute another font (review focus 2).

```kotlin
package com.workoutwarden.celebration

import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.Font
import java.io.File

/** The bundled Dela Gothic One subset covers every SFX glyph. Android falls back to another
 * font silently for a missing one, so only this test notices. Re-subset with
 * kotlin/scripts/subset-sfx-font.py when a word gets new glyphs. */
class SfxFontTest {
    private val font = Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/dela_gothic_one_celebration.ttf"))

    @Test
    fun `every SFX word and the banner render in the subset font`() {
        val text = WORDS.values.flatten().joinToString("") + BANNER_WORD + BANNER_SUB + SFX_GLYPHS
        val missing = text.toSet().filterNot { font.canDisplay(it) }
        assertEquals(emptyList<Char>(), missing)
    }
}
```

- [ ] **Step 2: Run to verify it fails**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest --tests 'com.workoutwarden.celebration.SfxFontTest'`
Expected: FAIL — `expected:<[]> but was:<[ビ, ュ, ハ, ダ, シ, テ, ヨ, ャ, ガ]>` (in some order).

- [ ] **Step 3: Add `kotlin/scripts/subset-sfx-font.py`**

```python
#!/usr/bin/env python3
"""Re-subset the SFX font: Dela Gothic One (SIL OFL) cut to SFX_GLYPHS + printable ASCII.

Usage (repo root):  python3 kotlin/scripts/subset-sfx-font.py <DelaGothicOne-Regular.ttf>
Full font: https://github.com/google/fonts/raw/main/ofl/delagothicone/DelaGothicOne-Regular.ttf
Run it whenever a new SFX word brings new glyphs (SfxFontTest fails until then).
"""
import re
import subprocess
import sys

from fontTools.ttLib import TTFont

SCENES = 'kotlin/app/src/main/java/com/workoutwarden/celebration/Scenes.kt'
OUT = 'kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf'

full = sys.argv[1]
glyphs = re.search(r'const val SFX_GLYPHS = "([^"]*)"', open(SCENES, encoding='utf-8').read()).group(1)
subprocess.run(
    [sys.executable, '-m', 'fontTools.subset', full, f'--text={glyphs}', '--unicodes=U+0020-007E', f'--output-file={OUT}'],
    check=True,
)
cmap = TTFont(OUT).getBestCmap()
missing = [c for c in glyphs if ord(c) not in cmap]
print(f'wrote {OUT}; glyphs {len(glyphs)}; missing {missing}')
sys.exit(1 if missing else 0)
```

- [ ] **Step 4: Download the full font and re-subset**

Run (repo root; in a worktree too; the download goes to a scratch file, never into the repo):
```bash
rtk proxy curl -sSL -o /tmp/DelaGothicOne-Regular.ttf https://github.com/google/fonts/raw/main/ofl/delagothicone/DelaGothicOne-Regular.ttf
python3 kotlin/scripts/subset-sfx-font.py /tmp/DelaGothicOne-Regular.ttf
```
Expected: `wrote kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf; glyphs 33; missing []`. If the download fails (proxy/VPN), follow the `laptop-netz-debug` skill; never substitute another font.

- [ ] **Step 5: Run to verify it passes**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: PASS, BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
/usr/bin/git add kotlin/scripts/subset-sfx-font.py kotlin/app/src/main/res/font/dela_gothic_one_celebration.ttf kotlin/app/src/test/java/com/workoutwarden/celebration/SfxFontTest.kt
/usr/bin/git commit -m "feat(kotlin): SFX font re-subset for the crew 2 words" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

---

### Task 5: Docs, version, device check

**Files:**
- Modify: `CLAUDE.md`, `docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md`, `kotlin/app/build.gradle.kts`

- [ ] **Step 1: Docs**

In `CLAUDE.md`, "Kotlin rewrite (in progress)", celebrations bullet:
- Replace `` `run`/`climb` use the Taro/Mochi fallback until Phase 5b (Roadrunner, Mountain Goat). `` with:

```
`run` celebrates with Hayate (roadrunner), `climb` with Yama (mountain goat) — crew 2, ported from `docs/superpowers/specs/2026-10-03-kotlin-rewrite/crew-2-prototype.html` (no RN source: checked by `CrewTwoRenderTest` pixels + invariants). An activity without its own character falls back to Taro/Mochi on its colour. A new SFX word with new glyphs: add them to `SFX_GLYPHS`, then `python3 kotlin/scripts/subset-sfx-font.py <full DelaGothicOne-Regular.ttf>` (`SfxFontTest` fails until then).
```

In the spec, "Carry-overs", replace the `**Phase 5b:**` line with:

```
- **Phase 5b:** done (2026-10-03) — Hayate (`run`) and Yama (`climb`) from the approved `crew-2-prototype.html`; `FALLBACK_ACTIVITIES` replaced by `ACTIVITY_CHARACTER` entries (the fallback for future activities stays); cue tables reuse existing clips (manifest unchanged); SFX font re-subset via `kotlin/scripts/subset-sfx-font.py`.
```

- [ ] **Step 2: Version** — `kotlin/app/build.gradle.kts`: `versionCode = 49`, `versionName = "3.0.0-dev.10"`.

- [ ] **Step 3: Full suite + build**

Run: `kotlin/gradlew -p kotlin :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL, all green, no new warnings.

- [ ] **Step 4: Commit**

```bash
/usr/bin/git add CLAUDE.md docs/superpowers/specs/2026-10-03-kotlin-rewrite-design.md kotlin/app/build.gradle.kts
/usr/bin/git commit -m "docs: Phase 5b notes; version 3.0.0-dev.10" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

- [ ] **Step 5: Device check (Pixel 7, `com.workoutwarden.kt`)**

1. Clips are already in the main checkout's `kotlin/app/src/main/res/raw`. In a worktree, copy them in first, or run `bash kotlin/scripts/fetch-celebration-sounds.sh`. Then `assembleDebug`, install, and verify `versionName=3.0.0-dev.10`.
2. Activities → log a run (30 min): Hayate on light green.
   - Phase 1: crouched, scuffing.
   - Phase 2: dust cloud, speed lines, wheel legs, ビューン/ハヤイ/ダッシュ in Dela Gothic One.
   - Caption `RUNNING LOGGED · 30 MIN`, sound plays.
3. Log a climb: Yama on teal.
   - Phase 1: chalk bag.
   - Phase 2: double biceps, chalk cloud, テッペン/ヨッシャ/ガンバ.
4. Delete both test entries again; the list is back to its prior state.
5. Hand the visual check to the user.

---

## Self-Review notes

- **Spec coverage:**
  - Roadrunner with dust cloud + speed lines: Task 1.
  - Goat with chalk cloud on the summit: Task 2.
  - Prototype → approval → port: approved 2026-10-03, ported 1:1.
  - IDs, colours and SFX words fixed in the prototype: Tasks 1–3.
  - New glyphs → `SFX_GLYPHS` + re-subset: Tasks 3–4.
  - `FALLBACK_ACTIVITIES` replaced: Task 3.
- **Type consistency:**
  - `cloud`/`limb`/`burst` (T1) are used by T1–T2.
  - `HAYATE`/`YAMA` (T1–T2) are registered in T3.
  - `CharacterId`/`CueKey` names match (`CueKey.of` maps by name, guarded by `CuesTest`).
- **Review Focus:** every line is pinned. T3 covers (1) ScenesTest, (4) CuesTest and (5) invariants; T4 covers (2) SfxFontTest; T1–T2 cover (3) the pixel tests.
