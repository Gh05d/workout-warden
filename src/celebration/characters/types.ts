// src/celebration/characters/types.ts
import type {Layer} from '../shapes';
import type {SceneBg} from '../scenes';

/** Where and when the katakana SFX slams in (240×240 character space). */
export interface SfxSpec {
  x: number;
  y: number;
  fill: string;
  t0: number;
  size: number;
}

/** A crew member: background scenery (`back`), the sticker-outlined
 * character (`body`), overlays (`front`) — all in 240×240 space. */
export interface CharacterDef {
  bg: SceneBg;
  back: Layer[];
  body: Layer[];
  front: Layer[];
  sfx: SfxSpec;
}
