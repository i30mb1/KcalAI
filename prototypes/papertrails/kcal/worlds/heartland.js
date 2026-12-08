// KcalAI: Поле Зёрнышка (зона полей, вид печати 1) — свои вещи поверх исходных плиток: пекарня с печью и прилавком
// хлеба, ток со снопами и телегой зерна, амбар на сваях с колодцем-журавлём, пугало с караваем. Только в Поле: в
// Осенних полях та же зона, плитки помечены видом (src/core/models.js skin: 1, отбор — src/world/wfc.js).
// Атлас: public/textures/art/worlds/heartland.* из листа ChatGPT art-src/heartland/field-1 (tools/cut-sheet.py,
// tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

const FLAT = { ground_picnic: [0.65, 1.081] };
const flat = (s, x, z, ry = 0) => ({ s, name: s, x, z, h: FLAT[s][0], ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь поля: снопы. */
const SHEAVES = [['wheat_sheaf', 0.3, 1]];
const sheaves = (pieces, seed, opts = {}) => scatter(pieces, seed, SHEAVES, { n: 4, flatLen, ...opts });

const TILES = {
  // пекарня в поле: печь с караваем на лопате, прилавок хлеба, покрывало с обедом
  grain_bakery: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'bread_oven', name: 'tall_bread_oven', x: -0.45, z: -0.4, h: 0.62, ry: 8 },
      { s: 'bakery_stall', name: 'bakery_stall', x: 0.5, z: -0.35, h: 0.62, ry: -10 },
      flat('ground_picnic', 0.05, 0.45, -8),
    ], 6101),
  },
  // ток: снопы рядами, телега с мешками зерна
  grain_stooks: {
    ground: 'meadow',
    pieces: sheaves([
      ...[-0.6, -0.1].flatMap((z, row) => [-0.6, -0.1, 0.4].map((x, k) => ({
        s: 'wheat_sheaf', name: `tall_sheaf_${row}_${k}`, x: x + row * 0.15, z, h: 0.36 + ((row + k) % 3) * 0.04, ry: ((row + k) % 2 ? 1 : -1) * 8,
      }))),
      { s: 'grain_cart', name: 'tall_grain_cart', x: 0.25, z: 0.5, h: 0.42, ry: -6 },
    ], 6111, { n: 2 }),
  },
  // амбар на сваях и колодец-журавль
  grain_granary: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'granary', name: 'tall_granary', x: -0.4, z: -0.4, h: 0.9, ry: 6 },
      { s: 'sweep_well', name: 'tall_sweep_well', x: 0.5, z: 0.05, h: 0.66, ry: -12 },
    ], 6121),
  },
  // пугало с караваем стережёт снопы
  grain_scarecrow: {
    ground: 'meadow',
    pieces: sheaves([
      { s: 'bread_scarecrow', name: 'tall_bread_scarecrow', x: 0, z: -0.2, h: 0.72, ry: 0 },
      { s: 'wheat_sheaf', name: 'tall_sheaf', x: -0.55, z: 0.25, h: 0.38, ry: 10 },
      { s: 'wheat_sheaf', name: 'tall_sheaf_b', x: 0.55, z: 0.35, h: 0.36, ry: -8 },
    ], 6131, { n: 3 }),
  },
};

// Поле крупное (подсолнухи ростом с дерево): свои вещи в 1.4 раза выше нарисованного, лежачие — как есть.
export const HEARTLAND_TILES = finishTiles(TILES, { grow: (p) => (p.flat ? p : { ...p, h: p.h * 1.4 }) });
