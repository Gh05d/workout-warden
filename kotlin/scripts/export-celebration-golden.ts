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
  return {rot: p.rot, x, y, w, h, sc, x0, y0, cx: x + w / 2, cy: y + h / 2, outline: polygon(p.pts), dotsPath: dots(dx, dy, w + 2 * step, h + 2 * step, step, 2.2 * sc)};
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
