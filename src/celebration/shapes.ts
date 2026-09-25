// src/celebration/shapes.ts
//
// Data model + SVG-path builders for the celebration art. Characters are
// plain data (layers of shapes) ported 1:1 from the approved prototypes in
// docs/superpowers/specs/2026-09-25-celebrations/; render/LayerView.tsx draws
// them with Skia. No React / Skia imports here, so it runs in Jest.

import type {Seg} from './timeline';

export const INK = '#111111';
export const WHITE = '#FFFFFF';

export interface Shape {
  /** SVG path data. */
  d: string;
  fill?: string;
  stroke?: string;
  /** Stroke width. */
  sw?: number;
  cap?: 'round' | 'butt' | 'square';
  join?: 'round' | 'miter' | 'bevel';
  opacity?: number;
  /** Marching dashes along the stroke: `speed` px per ms of clock. */
  dash?: {on: number; off: number; speed: number};
  /** Stroke drawn only up to track(trimEnd, t) ∈ [0, 1] of its length. */
  trimEnd?: readonly Seg[];
  /** Skipped by the white sticker-outline pass. */
  noOutline?: boolean;
}

/** Rotate (degrees) and scale about (ox, oy), then translate by (tx, ty). */
export interface LayerState {
  opacity?: number;
  tx?: number;
  ty?: number;
  rot?: number;
  sx?: number;
  sy?: number;
  ox?: number;
  oy?: number;
}

/** Must be a worklet: `(t, clock) => { 'worklet'; … }`. */
export type LayerAnim = (t: number, clock: number) => LayerState;

export interface Layer {
  shapes?: Shape[];
  children?: Layer[];
  anim?: LayerAnim;
  /** SVG path in the layer's own coordinates. */
  clip?: string;
}

const n = (x: number): string => String(Math.round(x * 100) / 100);

export function ellipse(
  cx: number,
  cy: number,
  rx: number,
  ry: number,
  rot = 0,
): string {
  const a = (rot * Math.PI) / 180;
  const dx = rx * Math.cos(a);
  const dy = rx * Math.sin(a);
  const arc = `A${n(rx)} ${n(ry)} ${n(rot)} 1 0`;
  const p0 = `${n(cx + dx)} ${n(cy + dy)}`;
  const p1 = `${n(cx - dx)} ${n(cy - dy)}`;
  return `M${p0} ${arc} ${p1} ${arc} ${p0} Z`;
}

export function circle(cx: number, cy: number, r: number): string {
  return ellipse(cx, cy, r, r);
}

export function rect(
  x: number,
  y: number,
  w: number,
  h: number,
  r = 0,
): string {
  if (r <= 0) return `M${n(x)} ${n(y)}H${n(x + w)}V${n(y + h)}H${n(x)}Z`;
  const k = Math.min(r, w / 2, h / 2);
  const a = `A${n(k)} ${n(k)} 0 0 1`;
  return (
    `M${n(x + k)} ${n(y)}H${n(x + w - k)}${a} ${n(x + w)} ${n(y + k)}` +
    `V${n(y + h - k)}${a} ${n(x + w - k)} ${n(y + h)}` +
    `H${n(x + k)}${a} ${n(x)} ${n(y + h - k)}` +
    `V${n(y + k)}${a} ${n(x + k)} ${n(y)}Z`
  );
}

export function polygon(pts: ReadonlyArray<readonly [number, number]>): string {
  return `M${pts.map(([x, y]) => `${n(x)} ${n(y)}`).join('L')}Z`;
}

/** Halftone dot grid as one path; dots sit at (x0 + step/2 + k·step, …). */
export function dots(
  x0: number,
  y0: number,
  w: number,
  h: number,
  step: number,
  r: number,
): string {
  let out = '';
  for (let y = y0 + step / 2; y < y0 + h; y += step) {
    for (let x = x0 + step / 2; x < x0 + w; x += step) out += circle(x, y, r);
  }
  return out;
}

const STAR4: ReadonlyArray<readonly [number, number]> = [
  [0, -10],
  [2.5, -2.5],
  [10, 0],
  [2.5, 2.5],
  [0, 10],
  [-2.5, 2.5],
  [-10, 0],
  [-2.5, -2.5],
];
const STAR5: ReadonlyArray<readonly [number, number]> = [
  [0, -10],
  [3, -3],
  [10, -3],
  [4.5, 2],
  [6.5, 9.5],
  [0, 5.2],
  [-6.5, 9.5],
  [-4.5, 2],
  [-10, -3],
  [-3, -3],
];

const placed = (
  pts: ReadonlyArray<readonly [number, number]>,
  x: number,
  y: number,
  sc: number,
) => polygon(pts.map(([px, py]) => [x + px * sc, y + py * sc] as const));

/** 4-point sparkle centred on (x, y). */
export function star4(x: number, y: number, sc: number): string {
  return placed(STAR4, x, y, sc);
}

/** 5-point star (star eyes) centred on (x, y). */
export function star5(x: number, y: number, sc: number): string {
  return placed(STAR5, x, y, sc);
}

/** Filled shape with the 4px ink outline of the sticker style. */
export function ink(d: string, fillColor: string, sw = 4): Shape {
  return {d, fill: fillColor, stroke: INK, sw, join: 'round'};
}

export function fill(d: string, color: string, opacity?: number): Shape {
  return opacity == null ? {d, fill: color} : {d, fill: color, opacity};
}

export function line(
  d: string,
  color: string,
  sw: number,
  cap: 'round' | 'butt' = 'round',
): Shape {
  return {d, stroke: color, sw, cap, join: 'round'};
}

/** Horizontal centre for an SFX word of `width`, kept `margin` inside the
 * 240-wide character canvas — the margin absorbs the ink stroke, the −8° tilt
 * and the italic skew. Words wider than the usable span are simply centred.
 * (Nami places her SFX at x=66; サイコー!! is ~166 wide and was clipped.) */
export function sfxCenter(
  x: number,
  width: number,
  span = 240,
  margin = 12,
): number {
  if (width > span - 2 * margin) return span / 2;
  return Math.min(span - margin - width / 2, Math.max(margin + width / 2, x));
}
