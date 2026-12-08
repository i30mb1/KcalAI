import test from 'node:test';
import assert from 'node:assert/strict';
import { REACTIONS, reactPose } from './react-math.js';

const NEUTRAL = { armL: 0, armR: 0, hop: 0, squash: 1, yaw: 0, lean: 0 };
const near = (a, b, eps = 1e-6) => Math.abs(a - b) < eps;
const isNeutral = (p) => near(p.armL, 0) && near(p.armR, 0) && near(p.hop, 0) && near(p.squash, 1) && near(p.lean, 0) && near(Math.cos(p.yaw), 1);

test('в начале и после конца реакции поза обычная', () => {
  for (const kind of Object.keys(REACTIONS)) {
    assert.ok(isNeutral(reactPose(kind, 0)), `${kind} в начале`);
    assert.ok(isNeutral(reactPose(kind, REACTIONS[kind] + 0.5)), `${kind} после конца`);
  }
});

test('без реакции или с незнакомой — обычная поза', () => {
  assert.deepEqual(reactPose(null, 0.4), NEUTRAL);
  assert.deepEqual(reactPose('танцует', 0.4), NEUTRAL);
});

test('машет — поднята одна рука и она качается', () => {
  const d = REACTIONS.wave;
  const a = reactPose('wave', d * 0.4), b = reactPose('wave', d * 0.45);
  assert.ok(a.armL < -1.8, 'рука поднята');
  assert.equal(a.armR, 0);
  assert.notEqual(a.armL, b.armL);
});

test('подпрыгивает — над землёй и никогда не под ней', () => {
  let top = 0;
  for (let t = 0; t <= REACTIONS.jump; t += 0.01) { const p = reactPose('jump', t); assert.ok(p.hop >= 0); top = Math.max(top, p.hop); }
  assert.ok(top > 0.08);
});

test('прячется — приседает и закрывается обеими руками', () => {
  const p = reactPose('duck', REACTIONS.duck / 2);
  assert.ok(p.squash < 0.9);
  assert.ok(p.armL < -2 && p.armR < -2);
});

test('кружится — за реакцию ровно один оборот', () => {
  const d = REACTIONS.spin;
  assert.ok(near(reactPose('spin', d).yaw, Math.PI * 2) || near(reactPose('spin', d).yaw, 0));
  assert.ok(Math.abs(reactPose('spin', d / 2).yaw - Math.PI) < 0.3);
});

test('у каждого события своя реакция или явное «никак»', async () => {
  const { EVENTS, WORLD_EVENTS } = await import('./events-math.js');
  const { REACT_TO } = await import('./react-math.js');
  for (const e of [...EVENTS, ...Object.values(WORLD_EVENTS).flat()]) {
    assert.ok(e in REACT_TO, `нет реакции на ${e}`);
    const r = REACT_TO[e];
    if (r === null) continue;
    assert.ok(r[0] in REACTIONS, `${e} — незнакомая реакция ${r[0]}`);
    assert.ok(r[1] >= 0);
  }
});
