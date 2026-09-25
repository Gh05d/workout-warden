import {
  INK,
  circle,
  dots,
  ellipse,
  fill,
  ink,
  line,
  polygon,
  rect,
  star4,
  sfxCenter,
  star5,
} from '../src/celebration/shapes';

describe('path builders', () => {
  it('builds an ellipse from two half arcs', () => {
    expect(ellipse(10, 20, 5, 3)).toBe(
      'M15 20 A5 3 0 1 0 5 20 A5 3 0 1 0 15 20 Z',
    );
  });
  it('rotates the ellipse start point with the arc rotation', () => {
    expect(ellipse(0, 0, 10, 5, 90)).toBe(
      'M0 10 A10 5 90 1 0 0 -10 A10 5 90 1 0 0 10 Z',
    );
  });
  it('builds a circle as a round ellipse', () => {
    expect(circle(1, 2, 3)).toBe(ellipse(1, 2, 3, 3));
  });
  it('builds sharp and rounded rects', () => {
    expect(rect(0, 0, 10, 5)).toBe('M0 0H10V5H0Z');
    expect(rect(0, 0, 10, 10, 2)).toBe(
      'M2 0H8A2 2 0 0 1 10 2V8A2 2 0 0 1 8 10H2A2 2 0 0 1 0 8V2A2 2 0 0 1 2 0Z',
    );
  });
  it('clamps the corner radius to half the short side', () => {
    expect(rect(0, 0, 10, 4, 9)).toBe(rect(0, 0, 10, 4, 2));
  });
  it('builds polygons', () => {
    expect(
      polygon([
        [0, 0],
        [1, 0],
        [1, 1],
      ]),
    ).toBe('M0 0L1 0L1 1Z');
  });
  it('lays halftone dots on a grid offset by half a step', () => {
    const d = dots(0, 0, 20, 20, 10, 2);
    expect(d.match(/M/g)).toHaveLength(4);
    expect(d.startsWith(circle(5, 5, 2))).toBe(true);
  });
  it('scales stars around their centre', () => {
    expect(star4(0, 0, 1).startsWith('M0 -10L')).toBe(true);
    expect(star4(10, 10, 2).startsWith('M10 -10L')).toBe(true);
    expect(star5(0, 0, 1).match(/L/g)).toHaveLength(9);
  });
  it('never emits NaN', () => {
    expect(ellipse(1 / 3, 2 / 3, 1, 1, 33)).not.toMatch(/NaN/);
  });
});

describe('shape factories', () => {
  it('ink = filled shape with a 4px ink outline', () => {
    expect(ink('M0 0Z', '#FF0000')).toEqual({
      d: 'M0 0Z',
      fill: '#FF0000',
      stroke: INK,
      sw: 4,
      join: 'round',
    });
  });
  it('fill = fill only', () => {
    expect(fill('M0 0Z', '#00FF00', 0.5)).toEqual({
      d: 'M0 0Z',
      fill: '#00FF00',
      opacity: 0.5,
    });
  });
  it('line = round-capped stroke', () => {
    expect(line('M0 0L1 1', INK, 3)).toEqual({
      d: 'M0 0L1 1',
      stroke: INK,
      sw: 3,
      cap: 'round',
      join: 'round',
    });
  });
});

describe('sfxCenter', () => {
  it('keeps a word that fits where it was placed', () => {
    expect(sfxCenter(120, 100)).toBe(120);
  });
  it('pushes a long word left of centre back inside the canvas', () => {
    // サイコー!! is ~166 units wide at size 36; Nami places SFX at x=66.
    expect(sfxCenter(66, 166)).toBe(12 + 83);
  });
  it('pushes a word off the right edge back inside', () => {
    expect(sfxCenter(230, 100)).toBe(240 - 12 - 50);
  });
  it('centres a word wider than the usable span', () => {
    expect(sfxCenter(66, 230)).toBe(120);
  });
});
