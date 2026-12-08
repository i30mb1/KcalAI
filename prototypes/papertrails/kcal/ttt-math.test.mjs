import test from 'node:test';
import assert from 'node:assert/strict';
import { TTT_STEPS, movesDue, pickMove, winner } from './ttt-math.js';

const B = (s) => [...s].map((c) => (c === '.' ? null : c));

test('три в ряд — победа и сама линия', () => {
  assert.deepEqual(winner(B('xxx' + 'oo.' + '...')), { mark: 'x', line: [0, 1, 2] });
  assert.deepEqual(winner(B('o..' + 'xo.' + 'x.o')), { mark: 'o', line: [0, 4, 8] });
});

test('поле заполнено без линии — ничья', () => {
  assert.equal(winner(B('xox' + 'xoo' + 'oxx')), 'draw');
});

test('игра идёт — победителя нет', () => {
  assert.equal(winner(B('x..' + '.o.' + '...')), null);
});

test('ход — только в свободную клетку', () => {
  for (let k = 0; k < 50; k++) {
    const b = B('xo.' + 'ox.' + '...');
    assert.equal(b[pickMove(b, 'x', Math.random)], null);
  }
});

test('если можно выиграть — выигрывает', () => {
  assert.equal(pickMove(B('xx.' + 'oo.' + '...'), 'x', () => 0.99), 2);
});

test('если соперник вот-вот выиграет — мешает', () => {
  assert.equal(pickMove(B('oo.' + 'x..' + '...'), 'x', () => 0.99), 2);
});

test('иногда ошибается — иначе всегда ничья и смотреть скучно', () => {
  assert.notEqual(pickMove(B('xx.' + 'oo.' + '...'), 'x', () => 0.01), 2);
});

test('ход через каждые 50 метров шагов от начала партии', () => {
  assert.ok(TTT_STEPS >= 60 && TTT_STEPS <= 80);
  assert.equal(movesDue(1000, 1000), 0);
  assert.equal(movesDue(1000, 1000 + TTT_STEPS - 1), 0);
  assert.equal(movesDue(1000, 1000 + TTT_STEPS), 1);
  assert.equal(movesDue(1000, 1000 + 3 * TTT_STEPS + 5), 3);
  assert.equal(movesDue(1000, 900), 0);
});
