import test from 'node:test';
import assert from 'node:assert/strict';
import { EVENTS, WORLD_EVENTS, pickEvent, pause, milestone, offscreen, upcoming } from './events-math.js';

test('одно и то же событие дважды подряд не случается', () => {
  for (const last of EVENTS) for (const r of [0, 0.3, 0.7, 0.999]) assert.notEqual(pickEvent(last, () => r), last);
});

test('выпадают все события', () => {
  const seen = new Set();
  for (let i = 0; i < 100; i++) seen.add(pickEvent(null, () => i / 100));
  assert.deepEqual([...seen].sort(), [...EVENTS].sort());
});

test('у каждого мира дня свои события — и только у него', () => {
  for (const [world, own] of Object.entries(WORLD_EVENTS)) {
    const seen = new Set();
    for (let i = 0; i < 200; i++) seen.add(pickEvent(null, () => i / 200, world));
    for (const e of own) assert.ok(seen.has(e), `${world} без ${e}`);
    for (const [other, theirs] of Object.entries(WORLD_EVENTS)) {
      if (other === world) continue;
      for (const e of theirs) if (!own.includes(e)) assert.ok(!seen.has(e), `${e} из ${other} в ${world}`);
    }
  }
});

test('своё событие мира выпадает чаще общего', () => {
  const count = {};
  for (let i = 0; i < 1000; i++) { const e = pickEvent(null, () => i / 1000, 'dairy'); count[e] = (count[e] || 0) + 1; }
  for (const e of WORLD_EVENTS.dairy) for (const g of EVENTS) assert.ok(count[e] > count[g], `${e} реже ${g}`);
});

test('и своё событие мира дважды подряд не случается', () => {
  for (const [world, own] of Object.entries(WORLD_EVENTS)) for (const last of own) for (const r of [0, 0.5, 0.999]) assert.notEqual(pickEvent(last, () => r, world), last);
});

test('на ходу события чаще, чем стоя', () => {
  assert.equal(pause(true, () => 0), 10);
  assert.equal(pause(true, () => 1), 22);
  assert.equal(pause(false, () => 0), 20);
  assert.equal(pause(false, () => 1), 40);
});

test('тысяча взята на ходу — веха; открыли страницу посреди дня — без салюта задним числом', () => {
  assert.equal(milestone(4990, 5004, 8000), 5000);
  assert.equal(milestone(5004, 5100, 8000), null);
  assert.equal(milestone(-1, 5100, 8000), null);
  assert.equal(milestone(0, 5100, 8000), null);
});

test('цель — своя веха, даже не круглая', () => {
  assert.equal(milestone(7490, 7502, 7500), 'goal');
  assert.equal(milestone(7990, 8001, 8000), 'goal');
});

test('летающее появляется из-за края экрана, а не посреди него', () => {
  // Край кадра (|x| = 1) — в восьми шагах от героя: взять надо чуть дальше него.
  assert.equal(offscreen((d) => d / 8), 10);
  assert.equal(offscreen((d) => -d / 8), 10);
});

test('край не нашёлся — всё равно далеко, а не бесконечно', () => {
  assert.equal(offscreen(() => 0), 30);
});

test('веха встаёт впереди заранее — пока она ещё за краем экрана', () => {
  assert.equal(upcoming(4900, 8000), null);
  assert.deepEqual(upcoming(4945, 8000), { what: 5000, left: 55 });
});

test('впереди ближе цель, чем тысяча — встаёт арка', () => {
  assert.deepEqual(upcoming(7460, 7500), { what: 'goal', left: 40 });
  assert.deepEqual(upcoming(7960, 8000), { what: 'goal', left: 40 });
});

test('шаги ещё не названы — ставить нечего', () => {
  assert.equal(upcoming(-1, 8000), null);
});
