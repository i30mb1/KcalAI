// KcalAI: Молочный край (зона снега, вид печати 2) — свои вещи поверх исходных плиток зоны: двор сыроварни с коровами,
// зимнее пастбище у кормушки, каток с санями молока, сырный рынок с маслобойкой. Снег — мягкими сугробами (бугры kit.js).
// Атлас: public/textures/art/worlds/snow.* из листов art-src/snow/ (tools/cut-sheet.py, tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

const FLAT = { ground_rink: [0.85, 1.596] };
const flat = (s, x, z, ry = 0) => ({ s, name: s, x, z, h: FLAT[s][0], ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь двора: бидоны и маслобойки в снегу. */
const YARD = [['milk_cans', 0.24, 2], ['butter_churn', 0.28, 1]];
const yard = (pieces, seed, opts = {}) => scatter(pieces, seed, YARD, { n: 4, flatLen, ...opts });

const TILES = {
  // двор сыроварни: избушка с сырной вывеской, корова у кормушки, бидоны
  milk_dairy: {
    ground: 'meadow',
    pieces: yard([
      { s: 'cheese_hut', name: 'tall_cheese_hut', x: -0.3, z: -0.45, h: 0.78, ry: 6 },
      { s: 'feed_rack', name: 'tall_feed_rack', x: 0.55, z: -0.3, h: 0.46, ry: -12 },
      { s: 'dairy_cow', name: 'tall_dairy_cow', x: 0.35, z: 0.35, h: 0.42, ry: -6 },
      { s: 'milk_cans', name: 'milk_cans', x: -0.55, z: 0.4, h: 0.26, ry: 10 },
    ], 5101),
  },
  // зимнее пастбище: коровы бродят по сугробам вокруг кормушки
  milk_pasture: {
    ground: 'meadow',
    pieces: yard([
      { s: 'feed_rack', name: 'tall_feed_rack', x: 0, z: -0.35, h: 0.48, ry: 4 },
      { s: 'dairy_cow', name: 'tall_dairy_cow', x: -0.55, z: -0.05, h: 0.42, ry: 10 },
      { s: 'dairy_cow', name: 'tall_dairy_cow_b', x: 0.5, z: 0.15, h: 0.4, ry: -14 },
      { s: 'dairy_cow', name: 'tall_dairy_cow_c', x: -0.15, z: 0.55, h: 0.44, ry: 4 },
    ], 5111, { n: 2 }),
  },
  // каток: лёд печатью, сани с бутылками молока на берегу
  milk_rink: {
    ground: 'meadow',
    pieces: yard([
      flat('ground_rink', 0, -0.05),
      { s: 'milk_sled', name: 'milk_sled', x: 0.55, z: 0.62, h: 0.3, ry: -16 },
      { s: 'milk_cans', name: 'milk_cans', x: -0.62, z: 0.6, h: 0.25, ry: 12 },
    ], 5121, { keepOut: [0, -0.05, 0.75, 0.5] }),
  },
  // сырный рынок: пирамида сыров, маслобойка, сани с молоком
  milk_market: {
    ground: 'meadow',
    pieces: yard([
      { s: 'cheese_stack', name: 'cheese_stack', x: -0.4, z: -0.3, h: 0.34, ry: 8 },
      { s: 'cheese_stack', name: 'cheese_stack_b', x: 0.45, z: -0.45, h: 0.3, ry: -10 },
      { s: 'butter_churn', name: 'butter_churn', x: 0.1, z: 0.1, h: 0.34, ry: 0 },
      { s: 'milk_sled', name: 'milk_sled', x: -0.45, z: 0.5, h: 0.3, ry: 14 },
      { s: 'milk_cans', name: 'milk_cans', x: 0.55, z: 0.45, h: 0.26, ry: -8 },
    ], 5131),
  },
};

export const SNOW_TILES = finishTiles(TILES, { tall: 1.3 });
