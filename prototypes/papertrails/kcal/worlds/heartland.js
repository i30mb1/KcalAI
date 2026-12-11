// KcalAI: Поле Зёрнышка (зона полей, вид печати 1) — свои вещи поверх исходных плиток: пекарня с печью и прилавком
// хлеба, ток со снопами и телегой зерна, амбар на сваях с колодцем-журавлём, стог и тюки, пугало с караваем. Печь, тюки,
// стог и мешки — объёмные (kcal/worlds/solids.js). Только в Поле: в
// Осенних полях та же зона, плитки помечены видом (src/core/models.js skin: 1, отбор — src/world/wfc.js). Осенним полям
// (вид 0) — свои плитки fall_* из одних объёмных поделок: тыквенная бахча, двор с колодцем.
// Атлас: public/textures/art/worlds/heartland.* из листа ChatGPT art-src/heartland/field-1 (tools/cut-sheet.py,
// tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

const FLAT = { ground_picnic: [0.65, 1.081] };
const flat = (s, x, z, ry = 0) => ({ s, name: s, x, z, h: FLAT[s][0], ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь поля: снопы. */
const SHEAVES = [['p3_stook', 0.3, 2], ['p3_bale', 0.16, 1]];
const sheaves = (pieces, seed, opts = {}) => scatter(pieces, seed, SHEAVES, { n: 4, flatLen, ...opts });

const TILES = {
  // пекарня в поле: печь с караваем на лопате, прилавок хлеба, покрывало с обедом
  grain_bakery: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'p3_oven', name: 'tall_bread_oven', x: -0.45, z: -0.4, h: 0.42, ry: 20 },
      { s: 'bakery_stall', name: 'bakery_stall', x: 0.5, z: -0.35, h: 0.62, ry: -10 },
      flat('ground_picnic', 0.05, 0.45, -8),
    ], 6101),
  },
  // ток: снопы рядами, телега с мешками зерна
  grain_stooks: {
    ground: 'meadow',
    pieces: sheaves([
      ...[-0.6, -0.1].flatMap((z, row) => [-0.6, -0.1, 0.4].map((x, k) => ({
        s: 'p3_stook', name: `tall_sheaf_${row}_${k}`, x: x + row * 0.15, z, h: 0.36 + ((row + k) % 3) * 0.04, ry: ((row + k) % 2 ? 1 : -1) * 8,
      }))),
      { s: 'grain_cart', name: 'tall_grain_cart', x: 0.25, z: 0.5, h: 0.42, ry: -6 },
      { s: 'p3_sacks', name: 'sacks', x: -0.45, z: 0.5, h: 0.18, ry: 15 },
    ], 6111, { n: 2 }),
  },
  // амбар на сваях и колодец-журавль
  grain_granary: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'granary', name: 'tall_granary', x: -0.4, z: -0.4, h: 0.9, ry: 6 },
      { s: 'sweep_well', name: 'tall_sweep_well', x: 0.5, z: 0.05, h: 0.66, ry: -12 },
      { s: 'p3_haystack', name: 'tall_haystack', x: -0.35, z: 0.5, h: 0.36, ry: 0 },
      { s: 'p3_bale', name: 'bale', x: 0.1, z: 0.55, h: 0.17, ry: 30 },
      { s: 'p3_bale', name: 'bale_b', x: 0.35, z: 0.65, h: 0.16, ry: -20 },
    ], 6121),
  },
  // пугало с караваем стережёт снопы
  grain_scarecrow: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'bread_scarecrow', name: 'tall_bread_scarecrow', x: 0, z: -0.2, h: 0.72, ry: 0 },
      { s: 'p3_stook', name: 'tall_sheaf', x: -0.55, z: 0.25, h: 0.38, ry: 10 },
      { s: 'p3_stook', name: 'tall_sheaf_b', x: 0.55, z: 0.35, h: 0.36, ry: -8 },
    ], 6131, { n: 3 }),
  },
  // ветряная мельница: крылья крутит ветер, у порога мешки и телега с зерном
  grain_mill: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'p3_windmill', name: 'tall_windmill', x: -0.1, z: -0.35, h: 0.95, ry: -8 },
      { s: 'p3_sacks', name: 'sacks', x: 0.55, z: 0.3, h: 0.18, ry: 15 },
      { s: 'grain_cart', name: 'tall_grain_cart', x: -0.55, z: 0.5, h: 0.4, ry: 8 },
    ], 6171, { n: 3 }),
  },
  // обочины дороги героя: снопы рядком и тюки
  grain_lane: {
    ground: 'path_straight',
    pieces: sheaves([
      ...[-0.6, -0.1, 0.4].map((z, k) => ({ s: 'p3_stook', name: `tall_sheaf_${k}`, x: -0.66 - (k % 2) * 0.1, z, h: 0.34 + (k % 2) * 0.05, ry: (k % 2 ? 1 : -1) * 8 })),
      { s: 'p3_bale', name: 'bale', x: 0.6, z: -0.45, h: 0.17, ry: 25 },
      { s: 'p3_bale', name: 'bale_b', x: 0.75, z: -0.2, h: 0.16, ry: -15 },
      { s: 'p3_sacks', name: 'sacks', x: 0.62, z: 0.5, h: 0.18, ry: -12 },
    ], 6141, { n: 2, arms: 'NS' }),
  },
  // телега с зерном у дороги, мешки напротив
  grain_lane_b: {
    ground: 'path_straight',
    pieces: sheaves([
      { s: 'grain_cart', name: 'tall_grain_cart', x: 0.68, z: -0.3, h: 0.4, ry: -8 },
      { s: 'p3_sacks', name: 'sacks', x: -0.6, z: -0.5, h: 0.18, ry: 15 },
      { s: 'p3_stook', name: 'tall_sheaf', x: -0.7, z: 0.35, h: 0.36, ry: 10 },
      { s: 'p3_bale', name: 'bale', x: 0.62, z: 0.55, h: 0.16, ry: 30 },
    ], 6151, { n: 2, arms: 'NS' }),
  },
  // стог и тюки сена
  grain_lane_c: {
    ground: 'path_straight',
    pieces: sheaves([
      { s: 'p3_haystack', name: 'tall_haystack', x: -0.68, z: -0.35, h: 0.36, ry: 0 },
      { s: 'p3_bale', name: 'bale', x: -0.6, z: 0.4, h: 0.17, ry: -20 },
      { s: 'p3_stook', name: 'tall_sheaf', x: 0.66, z: -0.5, h: 0.36, ry: -8 },
      { s: 'p3_stook', name: 'tall_sheaf_b', x: 0.72, z: 0.1, h: 0.4, ry: 8 },
      { s: 'p3_sacks', name: 'sacks', x: 0.6, z: 0.62, h: 0.16, ry: 20 },
    ], 6161, { n: 1, arms: 'NS' }),
  },
  // --- Осенние поля (вид печати 0): объёмные поделки, атлас не нужен
  // обочины дороги героя: тыквы рядком, ворох листьев
  fall_lane: {
    ground: 'path_straight',
    pieces: [
      ...[-0.6, -0.2, 0.2].map((z, k) => ({ s: 'p3_pumpkin', name: `pumpkin_${k}`, x: -0.6 - (k % 2) * 0.14, z, h: 0.13 + (k % 3) * 0.025, ry: k * 37 })),
      { s: 'p3_leafpile', name: 'leafpile', x: 0.62, z: -0.4, h: 0.14, ry: 0, seed: 3 },
      { s: 'p3_applebox', name: 'apple_box', x: 0.65, z: 0.4, h: 0.19, ry: -12 },
      { s: 'p3_leafpile', name: 'leafpile_b', x: -0.62, z: 0.62, h: 0.11, ry: 0, seed: 7 },
    ],
  },
  // стог и тюки, тыква у обочины
  fall_lane_b: {
    ground: 'path_straight',
    pieces: [
      { s: 'p3_haystack', name: 'tall_haystack', x: 0.68, z: -0.4, h: 0.36, ry: 0 },
      { s: 'p3_bale', name: 'bale', x: -0.6, z: -0.35, h: 0.16, ry: 25 },
      { s: 'p3_bale', name: 'bale_b', x: -0.76, z: -0.08, h: 0.15, ry: -15 },
      { s: 'p3_pumpkin', name: 'pumpkin', x: 0.58, z: 0.45, h: 0.16, ry: 40 },
      { s: 'p3_pumpkin', name: 'pumpkin_b', x: 0.76, z: 0.6, h: 0.12, ry: 90 },
      { s: 'p3_leafpile', name: 'leafpile', x: -0.62, z: 0.55, h: 0.13, ry: 0, seed: 4 },
    ],
  },
  // ящики яблок у дороги, листья по обе стороны
  fall_lane_c: {
    ground: 'path_straight',
    pieces: [
      { s: 'p3_applebox', name: 'apple_box', x: -0.6, z: -0.45, h: 0.2, ry: 12 },
      { s: 'p3_applebox', name: 'apple_box_b', x: -0.78, z: -0.15, h: 0.18, ry: 40 },
      { s: 'p3_leafpile', name: 'leafpile', x: -0.62, z: 0.5, h: 0.14, ry: 0, seed: 6 },
      { s: 'p3_leafpile', name: 'leafpile_b', x: 0.66, z: -0.5, h: 0.12, ry: 0, seed: 8 },
      { s: 'p3_pumpkin', name: 'pumpkin', x: 0.6, z: 0.1, h: 0.15, ry: 30 },
      { s: 'p3_bale', name: 'bale', x: 0.66, z: 0.6, h: 0.16, ry: -25 },
    ],
  },
  // тыквенная бахча рядами, стог на краю
  fall_pumpkins: {
    ground: 'meadow',
    pieces: [
      ...[-0.55, -0.1, 0.35].flatMap((z, row) => [-0.55, 0, 0.5].map((x, k) => ({
        s: 'p3_pumpkin', name: `pumpkin_${row}_${k}`, x: x + (row % 2) * 0.12, z, h: 0.12 + ((row * 3 + k) % 3) * 0.025, ry: (row * 3 + k) * 37,
      }))),
      { s: 'p3_haystack', name: 'tall_haystack', x: 0.6, z: 0.65, h: 0.34, ry: 0 },
    ],
  },
  // двор с колодцем: тыквы у сруба, тюки сена
  fall_well: {
    ground: 'meadow',
    pieces: [
      { s: 'p3_well', name: 'tall_well', x: -0.2, z: -0.25, h: 0.5, ry: 10 },
      { s: 'p3_pumpkin', name: 'pumpkin', x: 0.3, z: 0.05, h: 0.16, ry: 20 },
      { s: 'p3_pumpkin', name: 'pumpkin_b', x: 0.45, z: 0.2, h: 0.12, ry: 70 },
      { s: 'p3_bale', name: 'bale', x: -0.45, z: 0.45, h: 0.16, ry: 25 },
      { s: 'p3_bale', name: 'bale_b', x: -0.15, z: 0.6, h: 0.15, ry: -15 },
      { s: 'p3_haystack', name: 'tall_haystack', x: 0.55, z: -0.5, h: 0.36, ry: 0 },
      { s: 'p3_leafpile', name: 'leafpile', x: 0.1, z: 0.55, h: 0.12, ry: 0, seed: 1 },
    ],
  },
  // красный амбар с силосной башней, во дворе тыквы и ящик яблок
  fall_barn: {
    ground: 'meadow',
    pieces: [
      { s: 'p3_barn', name: 'tall_barn', x: -0.1, z: -0.35, h: 0.64, ry: 5 },
      { s: 'p3_pumpkin', name: 'pumpkin', x: -0.6, z: 0.4, h: 0.16, ry: 20 },
      { s: 'p3_pumpkin', name: 'pumpkin_b', x: -0.4, z: 0.55, h: 0.12, ry: 70 },
      { s: 'p3_applebox', name: 'apple_box', x: 0.5, z: 0.4, h: 0.19, ry: -14 },
      { s: 'p3_leafpile', name: 'leafpile', x: 0.1, z: 0.6, h: 0.12, ry: 0, seed: 9 },
    ],
  },
  // сбор урожая: ящики яблок, вороха листьев, тыквы
  fall_harvest: {
    ground: 'meadow',
    pieces: [
      { s: 'p3_applebox', name: 'apple_box', x: -0.35, z: -0.35, h: 0.2, ry: 12 },
      { s: 'p3_applebox', name: 'apple_box_b', x: -0.55, z: 0.0, h: 0.18, ry: 40 },
      { s: 'p3_applebox', name: 'apple_box_c', x: 0.15, z: -0.4, h: 0.19, ry: -10 },
      { s: 'p3_leafpile', name: 'leafpile', x: 0.45, z: 0.2, h: 0.14, ry: 0, seed: 2 },
      { s: 'p3_leafpile', name: 'leafpile_b', x: -0.4, z: 0.45, h: 0.12, ry: 0, seed: 5 },
      { s: 'p3_pumpkin', name: 'pumpkin', x: 0.05, z: 0.15, h: 0.15, ry: 30 },
      { s: 'p3_pumpkin', name: 'pumpkin_b', x: 0.6, z: -0.45, h: 0.12, ry: 80 },
    ],
  },
};

// Поле крупное (подсолнухи ростом с дерево): свои вещи в 1.4 раза выше нарисованного, лежачие — как есть.
export const HEARTLAND_TILES = finishTiles(TILES, { grow: (p) => (p.flat ? p : { ...p, h: p.h * 1.4 }) });
