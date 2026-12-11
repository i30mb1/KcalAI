import test from 'node:test';
import assert from 'node:assert/strict';
import { MODELS } from '../src/core/models.js';
import { BIOME_INDEX, setScenes, modelInDay } from '../src/core/biomes.js';
import { SCENES } from './scenes.js';

// Страница мира печатает плитки заранее, по два листа на плитку: печатать надо только то, что сегодня встретится,
// иначе плитки других дней занимают память и вытесняют сегодняшние за предел листов.
const today = (scene) => {
  setScenes([{ biome: BIOME_INDEX[scene.biome], skin: scene.skin }]);
  return Object.keys(MODELS).filter((id) => modelInDay(MODELS[id]));
};
const scene = (id) => SCENES.find((sc) => sc.id === id);

test('в Огороде печатаются дороги и грядки — без плиток других миров', () => {
  const ids = today(scene('ogorod'));
  for (const id of ['meadow', 'path_straight', 'bridge', 'ogorod_lane', 'ogorod_barn']) assert.ok(ids.includes(id), id);
  for (const id of ['bloom_lane', 'grain_lane', 'milk_dairy', 'deep_pines', 'meadow_flowers']) assert.ok(!ids.includes(id), id);
});

test('Поле Зёрнышка и Осенние поля — одна зона — а плитки у каждого свои', () => {
  const field = today(scene('field'));
  const autumn = today(scene('autumn'));
  assert.ok(field.includes('grain_lane') && !field.includes('fall_lane'));
  assert.ok(autumn.includes('fall_lane') && !autumn.includes('grain_lane'));
  assert.ok(field.includes('forest') && autumn.includes('forest'));
});

for (const sc of SCENES) {
  test(`${sc.label} — плиток дня не больше половины всех`, () => {
    const n = today(sc).length;
    assert.ok(n <= Object.keys(MODELS).length / 2, `плиток дня: ${n}`);
  });
}

test('демо со всеми мирами печатает все плитки', () => {
  setScenes(SCENES.map((sc) => ({ biome: BIOME_INDEX[sc.biome], skin: sc.skin })));
  assert.equal(Object.keys(MODELS).filter((id) => modelInDay(MODELS[id])).length, Object.keys(MODELS).length);
});
