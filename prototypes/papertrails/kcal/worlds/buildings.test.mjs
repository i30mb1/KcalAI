import test from 'node:test';
import assert from 'node:assert/strict';
import { MODELS } from '../../src/core/models.js';
import { HEARTLAND_TILES } from './heartland.js';
import { SNOW_TILES } from './snow.js';
import { BLOSSOM_TILES } from './blossom.js';
import { DESERT_TILES } from './desert.js';
import { PINEWOOD_TILES } from './pinewood.js';

// В каждом мире дня стоит своя объёмная постройка (kcal/worlds/buildings.js) — склеенная из бумаги, а не карточка.
const BUILDINGS = [
  { label: 'Поле Зёрнышка', id: 'grain_mill', solid: 'p3_windmill', biome: 'heartland', skin: 1, tiles: HEARTLAND_TILES },
  { label: 'Осенние поля', id: 'fall_barn', solid: 'p3_barn', biome: 'heartland', skin: 0, tiles: HEARTLAND_TILES },
  { label: 'Молочный край', id: 'milk_chalet', solid: 'p3_chalet', biome: 'snow', tiles: SNOW_TILES },
  { label: 'Молочный край', id: 'milk_igloo', solid: 'p3_igloo', biome: 'snow', tiles: SNOW_TILES },
  { label: 'Цветущий сад', id: 'bloom_cottage', solid: 'p3_cottage', biome: 'blossom', tiles: BLOSSOM_TILES },
  { label: 'Пустыня', id: 'sands_house', solid: 'p3_adobe', biome: 'desert', tiles: DESERT_TILES },
  { label: 'Пустыня', id: 'sands_yurt', solid: 'p3_yurt', biome: 'desert', tiles: DESERT_TILES },
  { label: 'Хвойный лес', id: 'pine_forester', solid: 'p3_logcabin', biome: 'pinewood', tiles: PINEWOOD_TILES },
];

for (const b of BUILDINGS) {
  test(`${b.label} — постройка ${b.id} объёмная и стоит не на дороге`, () => {
    const m = MODELS[b.id];
    assert.ok(m, 'плитки нет в MODELS');
    assert.equal(m.kcal, b.biome);
    assert.equal(m.skin, b.skin);
    assert.deepEqual(m.rotations, [0], 'фасад смотрит на камеру');
    assert.ok(m.biomes[b.biome] > 0);
    const recipe = b.tiles[b.id];
    assert.ok(recipe, 'нет рецепта');
    const house = recipe.pieces.find((p) => p.s === b.solid);
    assert.ok(house, `в рецепте нет ${b.solid}`);
    assert.ok(house.h >= 0.4, 'постройка не мельче мелочи двора');
    const names = recipe.pieces.filter((p) => !p.bump).map((p) => p.name);
    assert.equal(new Set(names).size, names.length, 'имена вещей повторяются');
  });
}

// Одинаковые дома парой бок о бок смотрятся штамповкой: дом одной краски — примета места, по одному на округу.
test('домик сада и сруб лесника не стоят парой', () => {
  for (const id of ['bloom_cottage', 'pine_forester']) assert.ok(MODELS[id].tags.includes('landmark'), id);
});
