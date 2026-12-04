// KcalAI: мир «Огород» — бумажные грядки в стиле атласа: земля грядки лежит плоской печатью (tools/soil-bed.py),
// на ней поштучно стоят растения — каждое своя карточка, своей стадии роста (росток, молодое, спелое), с разбросом
// места, размера и поворота, где-то пропуск. Высокие — шалаш фасоли, помидоры на кольях, кукуруза, подсолнухи.
// Дома, колодцы и мельницы огорода — обычные плитки атласа (src/core/models.js, вес ogorod).
// Атлас: public/textures/art/worlds/ogorod.* из листов art-src/ogorod/ (tools/cut-sheet.py, tools/pack-world.py).
//
// Координаты в клетке 2x2: x вправо (восток), z вниз (юг, к камере); h — высота карточки, ry — поворот (градусы).
// Имена crop_* не загораживают дорогу (src/world/world.js LOW_RX / SOFT_RX), высокие — загораживают по высоте.

/** Повторяемый случайный ряд: плитка — прототип, её экземпляры одинаковы, разнообразие — от вариантов плиток. */
function rng(seed) {
  let s = seed >>> 0;
  return () => { s = (s + 0x6d2b79f5) >>> 0; let t = s; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}

/** Растение: высота спелого, шаг посадки, доли стадий [росток, молодое, спелое]. */
const CROPS = {
  carrot: { h: 0.4, step: 0.15, stages: [0.12, 0.3, 0.58] },
  beet: { h: 0.38, step: 0.17, stages: [0.12, 0.3, 0.58] },
  cabbage: { h: 0.26, step: 0.21, stages: [0.1, 0.3, 0.6] },
  pumpkin: { h: 0.3, step: 0.34, stages: [0.1, 0.3, 0.6] },
};
const STAGE_H = [0.36, 0.68, 1];
const SOIL = { long: { s: 'soil_long', depth: 0.2 }, short: { s: 'soil_short', depth: 0.22 } };
const SOIL_LEN = { long: 0.2 * 720 / 150, short: 0.22 * 420 / 140 };

/**
 * Грядка: земля и ряд растений по её длине. ang — поворот грядки (градусы, 90 — вдоль z, у дороги).
 * @return карточки плитки
 */
function bed(crop, x, z, size, seed, ang = 0) {
  const R = rng(seed);
  const c = CROPS[crop];
  const soil = SOIL[size], len = SOIL_LEN[size];
  const a = ang * Math.PI / 180;
  const dx = Math.cos(a), dz = -Math.sin(a), nx = Math.sin(a), nz = Math.cos(a); // вдоль грядки и к её переднему краю
  const pieces = [{ s: soil.s, name: 'soil_' + seed, x, z, h: soil.depth, ry: ang, flat: true, layer: 0 }];
  const n = Math.max(2, Math.floor(len / c.step));
  for (let i = 0; i < n; i++) {
    if (R() < 0.07) continue; // пропуск: тут ещё не взошло
    const t = ((i + 0.5) / n - 0.5 + (R() - 0.5) * 0.35 / n) * len;
    const r = R();
    const stage = r < c.stages[0] ? 1 : r < c.stages[0] + c.stages[1] ? 2 : 3;
    const h = c.h * STAGE_H[stage - 1] * (0.88 + R() * 0.24);
    const off = (R() - 0.5) * soil.depth * 0.3 - soil.depth * 0.12; // чуть за серединой: низ растения на земле
    pieces.push({ s: crop + '_' + stage, name: 'crop_' + crop + '_' + seed + '_' + i, x: x + t * dx + off * nx, z: z + t * dz + off * nz, h, ry: (R() - 0.5) * 24 });
  }
  return pieces;
}

/** Плетень: секции подряд от (x, z) под углом ang, n штук. */
function fence(x, z, ang, n, seed) {
  const R = rng(seed), a = ang * Math.PI / 180, w = 0.24 * 316 / 215 * 0.96; // секции чуть внахлёст
  return Array.from({ length: n }, (_, i) => ({ s: 'wattle_fence', name: 'fence_' + seed + '_' + i, x: x + Math.cos(a) * w * i, z: z - Math.sin(a) * w * i, h: 0.24, ry: ang + (R() - 0.5) * 6 }));
}

export const OGOROD_TILES = {
  // открытые грядки рядами: по ним видно, что это огород
  ogorod_beds: {
    ground: 'meadow',
    pieces: [
      ...bed('carrot', -0.02, -0.68, 'long', 11), ...bed('beet', 0.06, -0.22, 'long', 12),
      ...bed('cabbage', -0.05, 0.24, 'long', 13), ...bed('carrot', 0.04, 0.7, 'long', 14),
    ],
  },
  ogorod_beds_b: {
    ground: 'meadow',
    pieces: [
      ...bed('cabbage', -0.5, -0.66, 'short', 21), ...bed('beet', 0.48, -0.6, 'short', 22),
      ...bed('pumpkin', 0.0, -0.08, 'long', 23),
      ...bed('carrot', -0.46, 0.5, 'short', 24), ...bed('cabbage', 0.5, 0.56, 'short', 25),
    ],
  },
  ogorod_beds_c: {
    ground: 'meadow',
    pieces: [
      ...bed('beet', 0.05, -0.64, 'long', 31, 8), ...bed('carrot', -0.5, -0.1, 'short', 32, -14),
      ...bed('cabbage', 0.48, -0.04, 'short', 33, 12), ...bed('pumpkin', -0.02, 0.52, 'long', 34, -6),
    ],
  },
  // высокое: шалаш фасоли, помидоры, кукуруза, подсолнухи — за ними низкая грядка
  ogorod_patch: {
    ground: 'meadow',
    pieces: [
      { s: 'corn', name: 'tall_corn', x: -0.5, z: -0.5, h: 0.95, ry: 10, cross: true },
      { s: 'sunflowers', name: 'tall_sunflowers', x: 0.45, z: -0.55, h: 1.0, ry: -12, cross: true },
      { s: 'tomato_stakes', name: 'tall_tomato', x: 0.05, z: 0.02, h: 0.68, ry: -6 },
      ...bed('pumpkin', 0.0, 0.62, 'long', 41),
    ],
  },
  ogorod_patch_b: {
    ground: 'meadow',
    pieces: [
      { s: 'bean_teepee', name: 'tall_bean', x: 0.0, z: -0.5, h: 0.95, ry: 0, cross: true },
      { s: 'corn', name: 'tall_corn', x: -0.62, z: 0.05, h: 0.85, ry: 14, cross: true },
      { s: 'tomato_stakes', name: 'tall_tomato', x: 0.6, z: 0.0, h: 0.62, ry: -14 },
      ...bed('beet', -0.4, 0.62, 'short', 51), ...bed('carrot', 0.45, 0.66, 'short', 52),
    ],
  },
  // дорога между грядками: дорога север-юг по середине (x = 0), грядки вдоль неё по сторонам
  ogorod_lane: {
    ground: 'path_straight',
    pieces: [
      ...bed('carrot', -0.66, -0.4, 'short', 61, 90), ...bed('cabbage', 0.66, -0.38, 'short', 62, 90),
      ...bed('beet', -0.66, 0.45, 'short', 63, 90), ...bed('carrot', 0.66, 0.47, 'short', 64, 90),
    ],
  },
  ogorod_lane_b: {
    ground: 'path_straight',
    pieces: [
      { s: 'sunflowers', name: 'tall_sunflowers', x: -0.66, z: -0.45, h: 0.9, ry: 14, cross: true },
      ...bed('cabbage', 0.66, -0.4, 'short', 71, 90),
      ...bed('beet', -0.66, 0.42, 'short', 72, 90), ...bed('pumpkin', 0.66, 0.45, 'short', 73, 90),
    ],
  },
  // двор: сарай, компост, тачка с урожаем, плетень спереди
  ogorod_yard: {
    ground: 'meadow',
    pieces: [
      { s: 'shed', name: 'tall_shed', x: -0.4, z: -0.55, h: 0.85, ry: 12, cross: true },
      { s: 'compost', name: 'crate_compost', x: 0.45, z: -0.6, h: 0.34, ry: -10 },
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: 0.35, z: 0.0, h: 0.34, ry: -16 },
      { s: 'harvest', name: 'crate_harvest', x: -0.45, z: 0.08, h: 0.3, ry: 14 },
      ...bed('cabbage', 0.25, 0.42, 'short', 81, 6),
      ...fence(-0.85, 0.82, 0, 5, 82),
    ],
  },
  // пугало посреди грядок
  ogorod_scarecrow: {
    ground: 'meadow',
    pieces: [
      { s: 'scarecrow', name: 'tall_scarecrow', x: 0.05, z: -0.05, h: 0.9, ry: -6 },
      ...bed('carrot', -0.48, -0.62, 'short', 91, 10), ...bed('beet', 0.5, -0.6, 'short', 92, -12),
      ...bed('cabbage', -0.55, 0.45, 'short', 93, -8), ...bed('carrot', 0.52, 0.5, 'short', 94, 14),
    ],
  },
  // теплица и колодец, перед ними грядка тыкв
  ogorod_greenhouse: {
    ground: 'meadow',
    pieces: [
      { s: 'greenhouse', name: 'tall_greenhouse', x: -0.3, z: -0.5, h: 0.7, ry: 8 },
      { s: 'well', name: 'well_stone', x: 0.6, z: -0.25, h: 0.6, ry: -14 },
      ...bed('pumpkin', -0.15, 0.48, 'long', 101, -4),
    ],
  },
  // дорога мимо урожая: тачка и ящик у дороги, пугало над грядкой
  ogorod_lane_c: {
    ground: 'path_straight',
    pieces: [
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: -0.66, z: -0.35, h: 0.3, ry: 16 },
      { s: 'harvest', name: 'crate_harvest', x: -0.7, z: 0.55, h: 0.28, ry: 18 },
      { s: 'scarecrow', name: 'tall_scarecrow', x: 0.68, z: -0.45, h: 0.8, ry: -10 },
      ...bed('beet', 0.66, 0.45, 'short', 112, 90),
    ],
  },
};
