import test from 'node:test';
import assert from 'node:assert/strict';
import { SPROUT, growthAt, frontier } from './grow-math.js';

// Овощи на грядках растут от шагов: впереди героя — ростки, к его приходу — выросли, позади — спелые.
// z мира убывает на север: герой идёт от 0 к минусу.

test('позади героя и рядом с ним овощи выросли', () => {
  assert.equal(growthAt(10, 0), 1);
  assert.equal(growthAt(0, 0), 1);
  assert.equal(growthAt(-1, 0), 1);
});

test('далеко впереди — ростки', () => {
  assert.equal(growthAt(-12, 0), SPROUT);
  assert.equal(growthAt(-40, 0), SPROUT);
  assert.ok(SPROUT > 0.2 && SPROUT < 0.5);
});

test('чем ближе герой к грядке — тем выше овощи и рост не откатывается', () => {
  let prev = SPROUT;
  for (let hero = 0; hero >= -20; hero -= 0.05) {
    const g = growthAt(-14, hero);
    assert.ok(g >= prev, `у героя ${hero}: ${g} после ${prev}`);
    prev = g;
  }
  assert.equal(prev, 1);
});

test('рост идёт ступеньками — плитка не пересобирается каждый кадр', () => {
  const seen = new Set();
  for (let hero = 0; hero >= -20; hero -= 0.01) seen.add(growthAt(-14, hero));
  assert.ok(seen.size >= 12 && seen.size <= 33, `ступенек: ${seen.size}`);
});

test('граница выросшего идёт за героем на север и не возвращается на юг', () => {
  assert.equal(frontier(0, -5, false), -5);
  assert.equal(frontier(-5, -2, false), -5);
});

test('после переноса героя граница встаёт там же где он', () => {
  assert.equal(frontier(-500, -20, true), -20);
});
