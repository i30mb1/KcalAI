import test from 'node:test';
import assert from 'node:assert/strict';
import { followPoint, ROAD_HALF } from './friends-math.js';

// Друзья идут гуськом по следам героя и не сходят с тропы: сбоку от неё — лес и заборы.
test('следов нет — прямо позади героя, на тропе', () => {
  assert.deepEqual(followPoint([], { x: 0, z: -10 }, 1), { x: 0, z: -9 });
});

test('по следам: столько, сколько отстают, вдоль пройденного', () => {
  const trail = [{ x: 0, z: -7 }, { x: 0.2, z: -8 }, { x: 0.2, z: -9 }];
  const p = followPoint(trail, { x: 0.2, z: -10 }, 1.5);
  assert.ok(Math.abs(p.z - -8.5) < 1e-9 && Math.abs(p.x - 0.2) < 1e-9, JSON.stringify(p));
});

test('герой обходил что-то стороной — друзья всё равно на тропе', () => {
  assert.equal(followPoint([{ x: 1.4, z: -9 }], { x: 1.4, z: -10 }, 1).x, ROAD_HALF);
  assert.equal(followPoint([], { x: -1.4, z: -10 }, 1).x, -ROAD_HALF);
});

test('дорога повернула — «на тропе» считается от её середины', () => {
  const lane = (z) => (z < -5 ? 2 : 0);
  assert.deepEqual(followPoint([], { x: 2, z: -10 }, 1, lane), { x: 2, z: -9 });
  assert.equal(followPoint([], { x: 0, z: -10 }, 1, lane).x, 2 - ROAD_HALF);
});

test('место свободно — друг встаёт туда же', async () => {
  const { clearSpot } = await import('./friends-math.js');
  assert.deepEqual(clearSpot({ x: 0.8, z: -3 }, () => 0, () => 2, 0.15), { x: 0.8, z: -3 });
});

test('место занято кустом — сдвигается к середине тропы до первого свободного', async () => {
  const { clearSpot } = await import('./friends-math.js');
  // куст справа: всё, что дальше 0.5 от середины тропы, занято
  const p = clearSpot({ x: 1.2, z: -3 }, () => 0, (x) => (x > 0.5 ? 0 : 1), 0.15);
  assert.ok(p.x <= 0.5 && p.x > 0.3, `x = ${p.x}`);
  assert.equal(p.z, -3);
});

test('занято всё до тропы — встаёт на середину тропы', async () => {
  const { clearSpot } = await import('./friends-math.js');
  assert.deepEqual(clearSpot({ x: 1.2, z: -3 }, () => 0.4, () => 0, 0.15), { x: 0.4, z: -3 });
});
