import test from 'node:test';
import assert from 'node:assert/strict';
import { MODELS } from '../../src/core/models.js';
import { BIOME_INDEX, setScenes } from '../../src/core/biomes.js';
import { createWFC } from '../../src/world/wfc.js';
import { laneShift } from '../lane.js';
import { HEARTLAND_TILES } from './heartland.js';
import { SNOW_TILES } from './snow.js';
import { BLOSSOM_TILES } from './blossom.js';
import { DESERT_TILES } from './desert.js';
import { PINEWOOD_TILES } from './pinewood.js';

// Дорогу героя обступают вещи мира дня, а не одни и те же кусты и заборчик исходного атласа столбиком.
const WORLDS = [
  { label: 'Поле Зёрнышка', biome: 'heartland', skin: 1, tiles: HEARTLAND_TILES },
  { label: 'Осенние поля', biome: 'heartland', skin: 0, tiles: HEARTLAND_TILES },
  { label: 'Молочный край', biome: 'snow', skin: 2, tiles: SNOW_TILES },
  { label: 'Цветущий сад', biome: 'blossom', skin: 0, tiles: BLOSSOM_TILES },
  { label: 'Пустыня', biome: 'desert', skin: 0, tiles: DESERT_TILES },
  { label: 'Хвойный лес', biome: 'pinewood', skin: 0, tiles: PINEWOOD_TILES },
];
/** Полуширина дороги — та же, мимо которой разбрасывается мелочь (kcal/worlds/kit.js scatter). */
const ROAD = 0.36;
const ROWS = 400;

/** Свои плитки дороги мира: прямая север-юг, вид печати — свой или любой. */
function ownLanes(w) {
  return Object.keys(MODELS).filter((id) => {
    const m = MODELS[id];
    const s = m.sockets;
    return m.kcal === w.biome && (m.skin === undefined || m.skin === w.skin)
      && s.n === 'path' && s.s === 'path' && s.e === 'grass' && s.w === 'grass';
  });
}

for (const w of WORLDS) {
  test(`${w.label} — у дороги три своих обочины и вещи не стоят на пути героя`, () => {
    const lanes = ownLanes(w);
    assert.ok(lanes.length >= 3, `своих плиток дороги: ${lanes.length}`);
    for (const id of lanes) {
      const recipe = w.tiles[id];
      assert.ok(recipe, `нет рецепта ${id}`);
      assert.equal(recipe.ground, 'path_straight');
      assert.deepEqual(MODELS[id].rotations, [0]);
      const things = recipe.pieces.filter((p) => !p.bump);
      assert.ok(things.length >= 4, `${id}: у дороги пусто`);
      for (const p of things) assert.ok(Math.abs(p.x) >= ROAD, `${id}: ${p.name} стоит на дороге`);
      assert.equal(new Set(things.map((p) => p.name)).size, things.length, `${id}: имена вещей повторяются`);
    }
  });

  test(`${w.label} — дорога героя идёт мимо своих обочин и одна и та же не стоит подряд`, () => {
    setScenes([{ biome: BIOME_INDEX[w.biome], skin: w.skin }]);
    const lanes = new Set(ownLanes(w));
    const wfc = createWFC({ seed: 7 });
    let straight = 0, own = 0, twins = 0, prev = '';
    for (let z = 0; z >= -ROWS; z--) {
      const model = wfc.get(laneShift(z, 7), z).model;
      if (model === 'path_straight' || lanes.has(model)) straight++;
      if (lanes.has(model)) { own++; if (model === prev) twins++; }
      prev = model;
    }
    assert.ok(own >= straight * 0.6, `своих обочин ${own} из ${straight} прямых клеток дороги`);
    assert.ok(twins <= own * 0.04, `одинаковых подряд: ${twins} из ${own}`);
  });
}
