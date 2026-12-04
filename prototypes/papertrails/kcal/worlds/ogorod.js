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
 * Грядка: земля и ряд растений по её длине. along — грядка вдоль z (у дороги), иначе вдоль x.
 * @return карточки плитки
 */
function bed(crop, x, z, size, seed, along = false) {
  const R = rng(seed);
  const c = CROPS[crop];
  const soil = SOIL[size], len = SOIL_LEN[size];
  const pieces = [{ s: soil.s, name: 'soil_' + seed, x, z, h: soil.depth, ry: along ? 90 : 0, flat: true, layer: 0 }];
  const n = Math.max(2, Math.floor(len / c.step));
  for (let i = 0; i < n; i++) {
    if (R() < 0.07) continue; // пропуск: тут ещё не взошло
    const t = (i + 0.5) / n - 0.5 + (R() - 0.5) * 0.35 / n;
    const r = R();
    const stage = r < c.stages[0] ? 1 : r < c.stages[0] + c.stages[1] ? 2 : 3;
    const h = c.h * STAGE_H[stage - 1] * (0.88 + R() * 0.24);
    const off = (R() - 0.5) * soil.depth * 0.3 - soil.depth * 0.12; // чуть за серединой: низ растения на земле
    pieces.push({
      s: crop + '_' + stage, name: 'crop_' + crop + '_' + seed + '_' + i,
      x: along ? x + off : x + t * len, z: along ? z + t * len : z + off,
      h, ry: (R() - 0.5) * 24,
    });
  }
  return pieces;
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
      ...bed('beet', 0.05, -0.66, 'long', 31), ...bed('carrot', -0.48, -0.12, 'short', 32),
      ...bed('cabbage', 0.5, -0.08, 'short', 33), ...bed('pumpkin', -0.02, 0.5, 'long', 34),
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
      ...bed('carrot', -0.66, -0.4, 'short', 61, true), ...bed('cabbage', 0.66, -0.38, 'short', 62, true),
      ...bed('beet', -0.66, 0.45, 'short', 63, true), ...bed('carrot', 0.66, 0.47, 'short', 64, true),
    ],
  },
  ogorod_lane_b: {
    ground: 'path_straight',
    pieces: [
      { s: 'sunflowers', name: 'tall_sunflowers', x: -0.66, z: -0.45, h: 0.9, ry: 14, cross: true },
      ...bed('cabbage', 0.66, -0.4, 'short', 71, true),
      ...bed('beet', -0.66, 0.42, 'short', 72, true), ...bed('pumpkin', 0.66, 0.45, 'short', 73, true),
    ],
  },
};
