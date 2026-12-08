import test from 'node:test';
import assert from 'node:assert/strict';
import { SCENES, sceneOfDay } from './scenes.js';

// Один мир на день: семь миров — семь дней недели, каждый день свой.
test('миров семь — по одному на каждый день недели', () => {
  assert.equal(SCENES.length, 7);
  const week = [7, 8, 9, 10, 11, 12, 13].map((d) => sceneOfDay(new Date(2026, 11, d)).id);
  assert.equal(new Set(week).size, 7);
});

test('понедельник — Поле Зёрнышка, воскресенье — Осенние поля', () => {
  assert.equal(sceneOfDay(new Date(2026, 11, 7, 9)).id, 'field');
  assert.equal(sceneOfDay(new Date(2026, 11, 13, 23, 30)).id, 'autumn');
});

test('та же неделя через месяц — те же миры', () => {
  assert.equal(sceneOfDay(new Date(2027, 0, 5)).id, sceneOfDay(new Date(2026, 11, 8)).id);
});

test('Снега больше нет — его зону держит Молочный край', () => {
  assert.equal(SCENES.some((sc) => sc.id === 'snow'), false);
  assert.equal(SCENES.find((sc) => sc.id === 'dairy').biome, 'snow');
});
