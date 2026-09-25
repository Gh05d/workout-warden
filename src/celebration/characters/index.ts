// src/celebration/characters/index.ts — the crew registry.
import type {CharacterId} from '../scenes';
import {CAPI} from './capi';
import {MOCHI} from './mochi';
import {NAMI, NAMI_CLOSE} from './nami';
import {TARO} from './taro';
import type {CharacterDef} from './types';

export const CHARACTERS: Readonly<Record<CharacterId, CharacterDef>> = {
  taro: TARO,
  mochi: MOCHI,
  nami: NAMI,
  capi: CAPI,
};

export {CAPI, MOCHI, NAMI, NAMI_CLOSE, TARO};
