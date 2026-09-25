# Celebrations — Design

Date: 2026-09-25
Status: approved (design review in chat + visual companion)

## Goal

Replace the single hardcoded success toast on "Finish Day" ("Put your cheeso in
my taco, bro") with over-the-top, manga-style celebrations: a fixed crew of
chibi animals with huge eyes and exaggerated reactions. Celebrate three moments:
a finished training day, a finished training week, and a newly logged activity
(surf, altinha). Success = the user enjoys it every time, and after weeks it
still doesn't feel like "always the same".

## Approved visuals (source of truth)

Prototypes live next to this spec and are the geometry reference for the port:

- `2026-09-25-celebrations/crew-prototype.html` — the four characters, each with
  its signature reaction (Taro, Mochi, Nami ride + backflip, Capi on the beach).
- `2026-09-25-celebrations/week-finale-prototype.html` — the week finale
  (manga page), including the Nami close-up variant (`namiClose`) used in its panel.

Open them in a browser; all SVG coordinates, colours and timings are taken 1:1
from these files. Style: **LINE-sticker** — black 4px ink outlines, flat fills,
white sticker border around the character, halftone-dot background, manga hatch
blush, katakana SFX text (white/coloured fill, black stroke, italic, −8° tilt).

## Decisions (made in design review)

1. **Crew** (fixed cast, each has a job):

   | Character | Used for | Background | Signature reaction (phase 1 → phase 2) | SFX |
   |---|---|---|---|---|
   | **Taro** (Shiba) | training day | app orange `#FF9800` / dots `#E68A00` | sparkle eyes, ω mouth → `><` eyes, wailing mouth, twin tear fountains, shaking | ヤッタ!! |
   | **Mochi** (hamster, red headband) | training day (alternates with Taro) | app orange | sparkle eyes, holding dumbbell → flame eyes, flexed biceps, yellow flame aura, effort vein 💢 | ムキムキ!! |
   | **Nami** (otter, sunglasses on forehead) | activity `surf` | `#B3E5FC` / `#81D4FA` (surf `activityColor` bg) | small rider carving on a Hokusai wave → backflip with board off the lip (motion arc, launch spray), landing splash, close-up inset panel with star eyes | スゴイ!! |
   | **Capi** (capybara, yuzu on head) | activity `altinha` | `#FFF59D` / `#F9A825` (altinha bg) | on the beach, eyes closed humming ♪, ball bouncing on knee → rotating gold sunburst, giant sparkle eyes, arms up, sand burst, yuzu + ball fly off | ヤバイ!! |

2. **Design rule — every phase 2 has one big effect element** that takes over
   the panel (tear fountains, flame aura, inset close-up, sunburst). The first
   Nami/Capi drafts lacked it and were rejected as "boring". Applies to any
   future character.

3. **Design rule — smooth motion**: one easing curve per motion axis, never a
   stop at intermediate keyframes (per-segment `ease` made the first backflip
   choppy). Projectile = X linear, Y ease-out up / ease-in down, rotation one
   continuous ease-in-out. Pops/slams use a single overshoot curve
   (`cubic-bezier(.34, 1.4–1.56, .64, 1)`).

4. **Intensity escalates**: day/activity = ~3.2 s overlay, auto-close; week =
   full-screen manga page, stays until tapped.

5. **Variety in v1** comes from: Taro/Mochi alternation (random, never the same
   twice in a row), a per-character SFX word pool drawn without immediate
   repetition, and a tactical caption line. The no-repeat memory is in-memory
   (module state in `scenes.ts`), not persisted — it resets on app restart. **One signature reaction per
   character in v1**; more variants per character are a follow-up once we see
   how fast it wears off.

6. **No sound** — one short vibration per impact. Sound would need new raw
   assets + native module changes; revisit if missed.

## Triggers

Exactly one celebration per user action:

| Action | Celebration | Condition |
|---|---|---|
| "Finish Day" (`Session.tsx` `handleFinish`) | day: Taro or Mochi | only when the session was **not** finished before. "Update Day" on a finished session shows a plain toast `DAY UPDATED` instead |
| same click finishes the last open session of the week | **week finale instead of** the day celebration | only when the week transitions unfinished → finished in this call |
| save of a **new** activity (`Activities.tsx` `handleSave`, create path) | activity: `surf` → Nami, `altinha` → Capi, unknown slug → Taro/Mochi on that activity's `activityColor` bg | editing an existing entry celebrates nothing |

Caption line examples: `DAY CLEAR · FOUNDATION A`, `SURF LOGGED · 90 MIN`
(duration omitted when null), `ALTINHA LOGGED`.

## Data

- `finishSession(db, sessionId)` returns `Promise<{weekFinished: boolean}>`
  (was `void`). `weekFinished` is true only if the week's `finished` was 0
  before this call and all sessions are now finished. Read the week's
  `finished` flag before the cascade UPDATE.
- New `fetchWeekRecap(db, weekId): Promise<WeekRecap>`:
  ```ts
  interface WeekRecap {
    planName: string;
    weekNumber: number;        // 1-based ordinal of this week within its plan (by id)
    sessionsDone: number;
    sessionsTotal: number;
    activityCount: number;     // activity_sessions in the *current* ISO week (local dates)
    kcal: number | null;       // sum of known session + activity kcal; null if all NULL
  }
  ```
  Week rows are not calendar-anchored, so activities are counted for the ISO
  week containing today (the finale fires "now"). kcal follows the calorie
  spec: NULL = unknown, never 0; rendered with a `~` prefix.

## Architecture

```
src/celebration/
  CelebrationProvider.tsx   context, useCelebrate(), hosts the Modal, drops events while a show runs
  DayCelebration.tsx        day/activity player (one character, ~3.2 s)
  WeekFinale.tsx            manga page
  scenes.ts                 pure: event → scene (character, bg, SFX word, caption); no-repeat pickers
  timeline.ts               pure: phase boundaries + easing specs, skip/end-state helpers
  characters/Taro.tsx, Mochi.tsx, Nami.tsx (ride+flip and close-up), Capi.tsx
  fx/StickerOutline.tsx, FocusLines.tsx, Sparkle.tsx, Confetti.tsx, SfxText.tsx
assets/fonts/DelaGothicOne-celebration.ttf   subset font
```

- **API**: `celebrate(event)` with
  `event = {kind: 'day', sessionName} | {kind: 'week', weekId} | {kind: 'activity', slug, activityId, name, durationMinutes}`.
  `CelebrationProvider` wraps `Routes` in `App.tsx`.
- **Host**: a transparent RN `<Modal>` (`statusBarTranslucent`), not an
  absolute overlay — a native Modal layers above everything, so the celebration
  must itself be a Modal to appear above the Weeks session-detail modal. For
  activities, the celebration opens after the bottom sheet has closed (verify
  on device whether a short delay is needed for two Modal transitions).
- **Rendering**: Skia (`@shopify/react-native-skia`, already a dependency).
  Each SVG shape from the prototype becomes a Skia node (`Path` with the SVG
  path string, `Oval`, `Circle`, `Rect`) with identical coordinates in a 240×240
  local space, scaled to the screen. The week finale reuses the character
  components inside clip-path panels (`meet` fit for wide panels with the
  background pattern continued outside the 240² viewport, as in the prototype).
- **Animation**: Reanimated 4. One shared value `t` (ms) per show, driven by
  `withTiming` on the UI thread. Every layer derives transform/opacity from `t`
  via `timeline.ts` helpers (phase windows + easing curves). No JS-thread timers
  drive frames.
- **Sticker outline**: no image filters. Draw the character's shapes twice —
  first pass with a white stroke (≈16px) under everything, second pass normal.
  Visually identical to the prototype's `feMorphology` dilate.
- **Katakana font**: Skia `<Text>` has no font fallback; Roboto lacks katakana
  (→ tofu boxes). Bundle *Dela Gothic One* (SIL OFL) subset to the needed
  katakana + `A–Z 0–9 !·~/` via `pyftsubset`; load with `useFont`. Italic look
  via a skew transform. If the font fails to load, render without SFX text.
- **Haptics**: `Vibration` — day/activity `[0, 40]` at the phase-2 switch; week
  `[0, 30]` per panel slam and `[0, 60, 60, 90]` on the banner.

## Behaviour

| | Day / activity | Week |
|---|---|---|
| Duration | ~3.2 s, then fade out + close | ~3 s show, then the stats bar stays |
| Tap | skip → close immediately | 1st tap during the show jumps to the end state; next tap closes |
| Back button | close | close |

Day/activity timeline (fraction of 3.2 s): pop-in with squash/stretch 0–14 %;
phase 1 until 38 %; phase 2 (big effect, SFX slam, shake) 38–86 %; fade out at
the end. Nami's timeline: carve 0–38 %, flip 38–63 %, landing squash 62–72 %,
inset panel slam 64–73 %, SFX at 46–54 %.

Week timeline: flash 0–0.5 s; header slides in; four panels slam at
0.35 / 0.70 / 1.05 / 1.40 s (Taro, Mochi, Nami close-up, Capi); at 2.15–2.2 s
the page dims, second flash, diagonal banner `週クリア!! / WEEK CLEAR` slams
(page shake, confetti in app colours); at 3.0 s the stats bar slides up:
`5/5 SESSIONS · 3 ACTIVITIES · ~2340 KCAL` as three columns (number large,
label small caps), `TAP TO CLOSE` blinking. Header: `MISSION ACCOMPLISHED` /
`WEEK <weekNumber> · <PLAN NAME>`. Page background is ink `#111` with cream
panel frames.

Edge cases:
- A second `celebrate()` while a show is running is **dropped**, not queued.
- `useReducedMotion()` true → render the static end frame (phase-2 pose / full
  manga page), same close behaviour.
- The celebration is purely decorative and runs **after** the DB write
  succeeded; it never gates saving. Not on the startup path.

## Error handling

- `fetchWeekRecap` throws → the finale still plays, without the stats bar;
  log via `console.log`.
- Font load failure → no SFX text, everything else renders.
- Save errors keep the existing error paths (`finishError` toast in Session;
  in-modal `error` prop in `ActivitySessionModal`) — no celebration fires.

## Testing

Jest (TDD):
- `finishSession` against real SQLite (better-sqlite3 adapter as in
  `seedMigration.test.ts`): last open session → `weekFinished: true`; another
  session → `false`; re-finishing in an already finished week → `false`.
- `fetchWeekRecap`: session counts; activities outside the current ISO week
  excluded; kcal `null` when all NULL, summed otherwise.
- `scenes.ts`: day → Taro/Mochi without immediate repeat; `surf` → Nami;
  `altinha` → Capi; unknown slug → fallback on its activity colour; SFX picker
  never repeats back-to-back; every seeded activity slug is either mapped or
  deliberately on the fallback (sync test like `calories.test.ts`).
- `timeline.ts`: phase boundaries, skip → end state, reduced motion → end state.
- Skia components are not unit-tested (Skia doesn't render meaningfully in Jest).

Static checks: `tsc --noEmit` diffed against HEAD (worktree procedure in
CLAUDE.md), ESLint on new files.

Device verification (Pixel 7, release build, version bumped before sideload):
finish a day (Taro/Mochi); "Update Day" (toast only); finish the last day of a
week (finale); log surf and altinha (Nami, Capi); edit an activity (nothing);
finish a day from the Weeks session-detail modal (celebration on top);
reduced motion on (static). Check smooth 60 fps and no tofu glyphs.

## Out of scope (v1)

- Multiple reaction variants per character.
- Sound effects.
- Celebrations for streaks, PRs, or plan completion.
