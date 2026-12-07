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
  pumpkin: { h: 0.3, step: 0.25, stages: [0.06, 0.24, 0.7] },
  onion: { h: 0.36, step: 0.13, stages: [0.12, 0.3, 0.58] },
  radish: { h: 0.3, step: 0.15, stages: [0.12, 0.3, 0.58] },
  pea: { h: 0.46, step: 0.17, stages: [0.12, 0.3, 0.58] },
  potato: { h: 0.34, step: 0.2, stages: [0.1, 0.3, 0.6] },
};
const STAGE_H = [0.36, 0.68, 1];
const SOIL = { long: { s: 'soil_long', depth: 0.2 }, short: { s: 'soil_short', depth: 0.22 } };
const SOIL_LEN = { long: 0.2 * 720 / 150, short: 0.22 * 420 / 140 };

/**
 * Грядка: земля и ряд растений по её длине. ang — поворот грядки (градусы; вдоль z не ставить — ряд карточек слипается).
 * @return карточки плитки
 */
function bed(crop, x, z, size, seed, ang = 0) {
  const R = rng(seed);
  const c = CROPS[crop];
  const soil = SOIL[size], len = SOIL_LEN[size];
  const a = ang * Math.PI / 180;
  const dx = Math.cos(a), dz = -Math.sin(a), nx = Math.sin(a), nz = Math.cos(a); // вдоль грядки и к её переднему краю
  const pieces = [{ s: soil.s, name: 'soil_' + seed, x, z, h: soil.depth, ry: ang, flat: true, layer: 0 }];
  const n = Math.max(3, Math.floor(len / c.step));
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


const RAISED_H = 0.07; // высота досок грядки-короба

/**
 * Грядка-короб: та же грядка (bed), поднятая на высоту досок, и четыре доски вокруг — объёмная коробка, а не печать.
 * Передняя доска ложится к камере, задняя — назад, боковые — вбок.
 */
function raised(crop, x, z, size, seed) {
  const len = SOIL_LEN[size] + 0.04, dep = SOIL[size].depth + 0.04;
  const top = bed(crop, x, z, size, seed).map((p) => ({ ...p, y: RAISED_H, ...(p.flat ? { layer: 6 } : {}) }));
  const plank = (name, px, pz, ry, w, back) => ({ s: 'plank', name: `plank_${seed}_${name}`, x: px, z: pz, h: RAISED_H, w, ry, back, layer: 0, wall: w });
  return [
    plank('f', x, z + dep / 2, 0, len, false), plank('b', x, z - dep / 2, 0, len, true),
    plank('l', x - len / 2, z, 90, dep, false), plank('r', x + len / 2, z, -90, dep, false),
    ...top,
  ];
}

/**
 * Пригорок: площадка [x0, x1] × [z0, z1] поднята на H — по краям земляной откос с травой (stone — каменная кладка),
 * сверху клеверная лужайка. hole = [hx0, hz0, hx1, hz1] — яма внутри (пруд): лужайка полосами вокруг неё, у
 * дальнего края ямы виден внутренний берег — мокрая земля с корнями, по бокам короткие откосы. Что стоит на
 * пригорке — с y: H (onTop).
 */
function plateau(x0, z0, x1, z1, H, seed, { stone = false, hole = null } = {}) {
  const S = stone ? 'bank_stone' : 'bank_long';
  const bank = (name, s, px, pz, ry, w, back) => ({ s, name: `bank_${seed}_${name}`, x: px, z: pz, h: H, w, ry, back, layer: 0, wall: w });
  const lawn = (name, ax, az, bx, bz) => ({ s: 'ground_lawn', name: `lawn_${seed}_${name}`, x: (ax + bx) / 2, z: (az + bz) / 2, h: bz - az + 0.03, w: bx - ax + 0.03, flat: true, y: H, layer: 6, crop: 0.12 }); // без каймы: полосы лужайки сходятся
  const cx = (x0 + x1) / 2, cz = (z0 + z1) / 2;
  const out = [
    bank('f', S, cx, z1, 0, x1 - x0, false), bank('b', S, cx, z0, 0, x1 - x0, true),
    bank('l', S, x0, cz, 90, z1 - z0, false), bank('r', S, x1, cz, -90, z1 - z0, false),
  ];
  if (!hole) return [...out, lawn('top', x0, z0, x1, z1)];
  const [hx0, hz0, hx1, hz1] = hole, hz = (hz0 + hz1) / 2;
  return [
    ...out,
    lawn('n', x0, z0, x1, hz0), lawn('s', x0, hz1, x1, z1), lawn('w', x0, hz0, hx0, hz1), lawn('e', hx1, hz0, x1, hz1),
    bank('in_b', 'pond_bank', (hx0 + hx1) / 2, hz0, 0, hx1 - hx0, false),
    bank('in_l', 'bank_short', hx0, hz, -90, hz1 - hz0, false), bank('in_r', 'bank_short', hx1, hz, 90, hz1 - hz0, false),
  ];
}
/** Вещи на пригорке высотой H. */
const onTop = (H, pieces) => pieces.map((p) => ({ ...p, y: (p.y || 0) + H }));
/** Мелочь россыпи (crop_fill_*) на пригорке [x0, z0, x1, z1] — поднять на H, в яме hole и на откосах — убрать. */
function perch(pieces, [x0, z0, x1, z1], H, hole = null) {
  const inside = (p, [a, b, c, d], m) => p.x > a - m && p.x < c + m && p.z > b - m && p.z < d + m;
  return pieces.flatMap((p) => {
    if (!(p.name && p.name.startsWith('crop_fill_'))) return [p];
    if (hole && inside(p, hole, 0.06)) return [];
    if (!inside(p, [x0, z0, x1, z1], 0.06)) return [p];
    if (!inside(p, [x0, z0, x1, z1], -0.06)) return []; // на самом откосе
    return [{ ...p, y: H }];
  });
}

/** Колодец: каменный сруб из четырёх стенок и навес с воротом и ведром над ним. */
function well(x, z, seed) {
  const s = 0.24, h = 0.13;
  const wall = (name, px, pz, ry, back) => ({ s: 'well_wall', name: `wellwall_${seed}_${name}`, x: px, z: pz, h, w: s, ry, back, layer: 0, wall: s });
  return [
    wall('f', x, z + s / 2, 0, false), wall('b', x, z - s / 2, 0, true),
    wall('l', x - s / 2, z, 90, false), wall('r', x + s / 2, z, -90, false),
    { s: 'well_roof', name: `wellroof_${seed}`, x, z: z + 0.01, h: 0.5, ry: 0 },
  ];
}

/** Точка на дороге: рукава arms (N — z < 0, E — x > 0, S — z > 0, W — x < 0) шириной 2w и круг w в середине. */
function onPath(arms, x, z, w) {
  if (!arms) return false;
  if (Math.hypot(x, z) < w) return true;
  return (arms.includes('N') && z < 0 && Math.abs(x) < w) || (arms.includes('S') && z > 0 && Math.abs(x) < w)
    || (arms.includes('E') && x > 0 && Math.abs(z) < w) || (arms.includes('W') && x < 0 && Math.abs(z) < w);
}

/**
 * Поле высокого: ряды карточек-крестов s по всей клетке (подсолнухи, кукуруза) — стеной, с разбросом места,
 * высоты и поворота, где-то пропуск.
 */
function tallField(s, seed, h, rows = 3, cols = 4) {
  const R = rng(seed);
  const out = [];
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      if (R() < 0.1) continue;
      const x = -0.75 + (c + (r % 2) * 0.5) * (1.5 / (cols - 0.5)) + (R() - 0.5) * 0.12;
      const z = -0.7 + r * (1.4 / (rows - 1)) + (R() - 0.5) * 0.12;
      out.push({ s, name: `tall_${s}_${seed}_${r}_${c}`, x, z, h: h * (0.85 + R() * 0.3), ry: (R() - 0.5) * 40, cross: true });
    }
  }
  return out;
}

/** Сад: 5 деревьев вразбежку — яблони, груши, вишни, каждое своей высоты. */
function orchard(seed) {
  const R = rng(seed);
  const kinds = ['apple_tree', 'pear_tree', 'cherry_tree'];
  return [[-0.55, -0.6], [0.2, -0.7], [0.75, -0.25], [-0.75, 0.05], [0.05, -0.05]].map(([x, z], k) => {
    const s = kinds[Math.floor(R() * 3)];
    return { s, name: `tall_${s}_${seed}_${k}`, x: x + (R() - 0.5) * 0.12, z: z + (R() - 0.5) * 0.12, h: 0.78 + R() * 0.25, ry: (R() - 0.5) * 50, cross: true };
  });
}

const FLOWERS = ['dandelion', 'chamomile', 'poppy', 'cornflower', 'grass', 'strawberry'];

/** Плоские печати земли (tools/ground-prints.py): длина при глубине h — по пропорции рисунка. */
const GROUND = { planks: [0.12, 620 / 120], puddle: [0.28, 360 / 200], straw: [0.3, 420 / 200], stones: [0.13, 520 / 150], pond: [0.62, 298 / 167], bridge: [0.2, 297 / 125], clover: [0.22, 272 / 165], lawn: [1, 280 / 271], mud: [0.36, 267 / 255], pondpit: [0.8, 273 / 270], tilled: [0.2, 310 / 124] };
const GROUND_LEN = Object.fromEntries(Object.entries(GROUND).map(([k, [h, r]]) => ['ground_' + k, h * r]));
/** Печать земли kind в (x, z) под углом ang: лежит под всем (слой 0). */
const ground = (kind, x, z, ang = 0, name = '') => ({ s: 'ground_' + kind, name: 'ground_' + kind + name, x, z, h: GROUND[kind][0], ry: ang, flat: true, layer: 0 });

/** Ограды: печать, высота панели, ширина панели. Штакетник — tools/picket.py, калитка — от него же. */
const FENCES = {
  picket: { s: 'picket', h: 0.13, w: 0.13 * 213 / 111 },
  wattle: { s: 'wattle_fence', h: 0.22, w: 0.22 * 316 / 215 },
  stone: { s: 'stone_wall', h: 0.16, w: 0.16 * 637 / 107 },
};
const ARCH = { s: 'rose_arch', h: 0.5, w: 0.5 * 273 / 301 };
const GATE = { s: 'picket_gate', h: 0.13, w: 0.13 * 312 / 111 };

/**
 * Ограда kind от (ax, az) до (bx, bz): панели внахлёст, чтобы отрезок вышел ровно; gate — калитка посередине.
 * Вдоль x панели смотрят в камеру, вдоль z — стоят ребром (ry 90).
 */
function fenceLine(kind, ax, az, bx, bz, seed, gate = false) {
  const F = FENCES[kind], R = rng(seed), out = [];
  const len = Math.hypot(bx - ax, bz - az), ux = (bx - ax) / len, uz = (bz - az) / len;
  const ry = -Math.atan2(uz, ux) * 180 / Math.PI;
  // калитка: штакетная или арка с розами (gate === 'arch') — проход посередине
  const G = gate === 'arch' ? ARCH : GATE;
  const runs = gate ? [[0, (len - G.w) / 2], [(len + G.w) / 2, len]] : [[0, len]];
  if (gate) out.push({ s: G.s, name: `${kind}_gate_${seed}`, x: (ax + bx) / 2, z: (az + bz) / 2, h: G.h, ry, wall: G.w });
  runs.forEach(([t0, t1], r) => {
    if (t1 - t0 < F.w * 0.3) return;
    const n = Math.max(1, Math.ceil((t1 - t0) / (F.w * 0.96)));
    const step = (t1 - t0) / n;
    for (let k = 0; k < n; k++) {
      const t = t0 + step * (k + 0.5);
      out.push({ s: F.s, name: `${kind}_${seed}_${r}_${k}`, x: ax + ux * t, z: az + uz * t, h: F.h * (0.95 + R() * 0.1), ry: ry + (R() - 0.5) * 4, wall: step });
    }
  });
  return out;
}

/** Огороженный участок [x0, x1] × [z0, z1]: калитка в стороне gate ('S' — к камере, 'N', 'E', 'W', '' — без), arch — аркой. */
function enclose(kind, x0, z0, x1, z1, gate, seed, { arch = false } = {}) {
  const g = (side) => gate === side && (arch ? 'arch' : true);
  return [
    ...fenceLine(kind, x0, z0, x1, z0, seed, g('N')),
    ...fenceLine(kind, x0, z1, x1, z1, seed + 1, g('S')),
    ...fenceLine(kind, x0, z0, x0, z1, seed + 2, g('W')),
    ...fenceLine(kind, x1, z0, x1, z1, seed + 3, g('E')),
  ];
}

/** Мелочь огорода: место, высота карточки, доля в разбросе. Дикое — чаще, вещи — реже. */
const FILL = [
  ['grass', 0.17, 5], ['dandelion', 0.18, 3], ['chamomile', 0.2, 3], ['poppy', 0.21, 2], ['weeds', 0.2, 3],
  ['cornflower', 0.2, 2], ['strawberry', 0.11, 2], ['lettuce', 0.12, 1.5], ['mossy_stones', 0.12, 1.5],
  ['mushroom_ring', 0.09, 1], ['watering_can', 0.16, 1], ['bucket', 0.15, 1], ['rake_hoe', 0.3, 0.8],
  ['potato_basket', 0.15, 1], ['bale', 0.17, 0.8], ['seedling_pots', 0.16, 1], ['birdhouse', 0.48, 0.5],
  ['carrot_sign', 0.26, 0.6], ['seed_sack', 0.15, 0.8], ['clay_pots', 0.17, 0.8],
];
const FILL_SUM = FILL.reduce((a, f) => a + f[2], 0);

/**
 * Заполнить свободную землю плитки мелочью: травой, цветами, сорняками, вёдрами, лейками. Кандидатов больше, чем
 * видно: у каждой клетки свой набор (src/world/world.js varyFor — crop_fill_* показывается примерно через раз), так
 * копии одной плитки не одинаковы. arms — рукава дороги от середины к краям ('NS' — с севера на юг): на дороге пусто.
 */
function fill(pieces, seed, { n = 26, arms = '', only = null } = {}) {
  const R = rng(seed * 7 + 3);
  n = Math.round(n * FILL_SHARE);
  const busy = pieces.map((p) => p.wall
    ? { x: p.x, z: p.z, a: (p.ry || 0) * Math.PI / 180, hl: p.wall / 2 + 0.02, hd: 0.07 }
    : p.flat
    ? { x: p.x, z: p.z, a: (p.ry || 0) * Math.PI / 180, hl: (GROUND_LEN[p.s] ?? (p.s === 'soil_long' ? SOIL_LEN.long : SOIL_LEN.short)) / 2 + 0.05, hd: p.h / 2 + 0.06 }
    : { x: p.x, z: p.z, r: p.house ? Math.max(0.5, p.h * 1.15) : Math.max(0.1, p.h * (p.cross ? 0.5 : 0.35)) });
  const free = (x, z, r) => busy.every((b) => {
    if (b.r !== undefined) return Math.hypot(x - b.x, z - b.z) > b.r + r;
    const dx = x - b.x, dz = z - b.z, c = Math.cos(b.a), sn = Math.sin(b.a);
    const u = dx * c - dz * sn, w = dx * sn + dz * c; // вдоль грядки (cos a, -sin a) и поперёк
    return Math.abs(u) > b.hl + r || Math.abs(w) > b.hd + r;
  });
  const out = [];
  for (let k = 0, tries = 0; k < n && tries < n * 20; tries++) {
    const x = (R() * 2 - 1) * 0.94, z = (R() * 2 - 1) * 0.94;
    if (onPath(arms, x, z, 0.36)) continue;
    const set = only ? FILL.filter((g) => only.includes(g[0])) : FILL;
    let t = R() * set.reduce((a, g) => a + g[2], 0), f = set[0];
    for (const g of set) { t -= g[2]; if (t <= 0) { f = g; break; } }
    const h = f[1] * GROW * (0.85 + R() * 0.3), r = h * 0.4;
    if (!free(x, z, r)) continue;
    busy.push({ x, z, r: r * 0.8 });
    out.push({ s: f[0], name: 'crop_fill_' + seed + '_' + k, x, z, h, ry: (R() - 0.5) * 30 });
    k++;
  }
  return pieces.concat(out);
}

// Огород крупнее рисунков: мелочь вырастает до роста героя (иначе поле — конфетти мелких карточек на траве,
// сравнение с исходным миром 07.12); россыпь меж грядок — 0.8 прежней, лугов мало (выбор «гуще», 07.12). Хаты —
// чуть крупнее, чтобы не потеряться среди выросшей капусты; большие ориентиры (h ≥ 0.5) и ограды — как нарисованы.
const GROW = 1.6;
const HOUSE_GROW = 1.25;
const FILL_SHARE = 0.8;
function grown(p) {
  if (p.house) return p.h < 0.45 ? { ...p, h: p.h * HOUSE_GROW } : p;
  if (p.flat || p.wall || p.w || p.h >= 0.5 || (p.name && p.name.startsWith('crop_fill_'))) return p;
  return { ...p, h: p.h * GROW };
}

const POND_H = 0.12, POND_HOLE = [-0.5, -0.44, 0.5, 0.32];
const MILL_H = 0.15, MILL_KNOLL = [-0.62, -0.82, 0.62, 0.14];

const TILES = {
  // открытые грядки рядами: по ним видно, что это огород
  ogorod_beds: {
    ground: 'meadow',
    pieces: fill([
      ground('planks', 0.3, -0.45, 2), ground('planks', -0.35, 0.47, -2, '_b'),
      ...bed('carrot', -0.02, -0.68, 'long', 11), ...bed('onion', 0.06, -0.22, 'long', 12),
      ...bed('cabbage', -0.05, 0.24, 'long', 13), ...bed('potato', 0.04, 0.7, 'long', 14),
    ], 2000),
  },
  ogorod_beds_b: {
    ground: 'meadow',
    pieces: fill([
      ...bed('cabbage', -0.5, -0.66, 'short', 21), ...bed('radish', 0.48, -0.6, 'short', 22),
      ...bed('pumpkin', 0.0, -0.08, 'long', 23),
      ...bed('carrot', -0.46, 0.5, 'short', 24), ...bed('pea', 0.5, 0.56, 'short', 25),
    ], 2013),
  },
  ogorod_beds_c: {
    ground: 'meadow',
    pieces: fill([
      ...bed('beet', 0.05, -0.64, 'long', 31, 8), ...bed('onion', -0.5, -0.1, 'short', 32, -14),
      ...bed('radish', 0.48, -0.04, 'short', 33, 12), ...bed('pumpkin', -0.02, 0.52, 'long', 34, -6),
    ], 2026),
  },
  ogorod_beds_d: {
    ground: 'meadow',
    pieces: fill([
      ground('stones', 0.0, 0.17, 0), ground('puddle', 0.62, -0.38, 10),
      ...bed('pea', -0.02, -0.66, 'long', 36, -4), ...bed('onion', -0.48, -0.12, 'short', 37, 10),
      ...bed('potato', 0.5, -0.1, 'short', 38, -8), ...bed('radish', 0.0, 0.5, 'long', 39, 5),
    ], 2040),
  },
  // высокое: шалаш фасоли, помидоры, кукуруза, подсолнухи — за ними низкая грядка
  ogorod_patch: {
    ground: 'meadow',
    pieces: fill([
      { s: 'corn', name: 'tall_corn', x: -0.5, z: -0.5, h: 0.95, ry: 10, cross: true },
      { s: 'sunflowers', name: 'tall_sunflowers', x: 0.45, z: -0.55, h: 1.0, ry: -12, cross: true },
      { s: 'tomato_stakes', name: 'tall_tomato', x: 0.05, z: 0.02, h: 0.68, ry: -6 },
      ...bed('pumpkin', 0.0, 0.62, 'long', 41),
    ], 2039),
  },
  ogorod_patch_b: {
    ground: 'meadow',
    pieces: fill([
      { s: 'bean_teepee', name: 'tall_bean', x: 0.0, z: -0.5, h: 0.95, ry: 0, cross: true },
      { s: 'corn', name: 'tall_corn', x: -0.62, z: 0.05, h: 0.85, ry: 14, cross: true },
      { s: 'tomato_stakes', name: 'tall_tomato', x: 0.6, z: 0.0, h: 0.62, ry: -14 },
      ...bed('beet', -0.4, 0.62, 'short', 51), ...bed('pea', 0.45, 0.66, 'short', 52),
    ], 2052),
  },
  // поля: подсолнухи и кукуруза стеной — зона высокого (src/world/wfc.js OG_ZONE)
  ogorod_field_sunflower: { ground: 'meadow', pieces: fill(tallField('sunflowers', 151, 0.95), 2301, { n: 14, only: FLOWERS }) },
  ogorod_field_corn: { ground: 'meadow', pieces: fill(tallField('corn', 161, 0.9, 3, 5), 2311, { n: 12, only: ['grass', 'weeds', 'dandelion'] }) },
  // большие гряды одной культуры
  ogorod_field_pumpkin: {
    ground: 'meadow',
    pieces: fill([
      ground('straw', 0.55, 0.0, 4), ground('planks', -0.4, 0.0, 0),
      ...bed('pumpkin', -0.02, -0.72, 'long', 171, 2), ...bed('pumpkin', 0.03, -0.24, 'long', 172, -2),
      ...bed('pumpkin', -0.03, 0.24, 'long', 173, 3), ...bed('pumpkin', 0.02, 0.72, 'long', 174, -1),
    ], 2321, { n: 10, only: ['grass', 'weeds', 'bale', 'potato_basket'] }),
  },
  ogorod_field_potato: {
    ground: 'meadow',
    pieces: fill([
      ...bed('potato', 0.02, -0.72, 'long', 181, -2), ...bed('potato', -0.02, -0.24, 'long', 182, 2),
      ...bed('potato', 0.03, 0.24, 'long', 183, -3), ...bed('potato', -0.02, 0.72, 'long', 184, 1),
    ], 2331, { n: 10, only: ['grass', 'weeds', 'seed_sack', 'rake_hoe', 'bucket'] }),
  },
  // цветочный луг: одни цветы, густо
  ogorod_flowers: { ground: 'meadow', pieces: fill([], 3011, { n: 44, only: FLOWERS }) },
  // сад: деревья рощей (крестовины, как кукуруза), под ними клевер, ульи и скамья — веха среди грядок
  ogorod_orchard: {
    ground: 'meadow',
    pieces: fill([
      ...orchard(2501),
      ground('clover', -0.35, 0.55, 8), ground('clover', 0.5, -0.1, -14, '_b'),
      { s: 'skep', x: 0.72, z: 0.62, h: 0.2, ry: -8 }, { s: 'skep', x: 0.9, z: 0.42, h: 0.18, ry: 6, name: 'skep_b' },
      { s: 'garden_bench', x: -0.2, z: 0.82, h: 0.15, ry: 3 },
    ], 2502, { n: 14 }),
  },
  // пруд: вода печатью, мостки, камыш по берегу, фонарь и скамья — ночью у воды свет
  ogorod_pond: {
    ground: 'meadow',
    // пруд в яме: вокруг — пригорок с откосами, вода ниже лужайки, за водой виден мокрый берег
    pieces: perch(fill([
      ...plateau(-0.88, -0.84, 0.88, 0.78, POND_H, 2504, { hole: POND_HOLE }),
      { s: 'ground_pondpit', name: 'ground_pondpit', x: 0, z: -0.06, h: 0.76, w: 1.02, flat: true, layer: 0 },
      { s: 'reeds', x: -0.42, z: -0.36, h: 0.2, ry: 6 }, { s: 'reeds', x: 0.42, z: -0.34, h: 0.18, ry: -8, name: 'reeds_b' },
      ...onTop(POND_H, [
        { s: 'reeds', x: -0.66, z: -0.1, h: 0.2, ry: 4, name: 'reeds_c' },
        { s: 'lantern', name: 'lantern_lamp', x: -0.7, z: 0.52, h: 0.42, ry: 0 },
        { s: 'garden_bench', x: -0.36, z: 0.56, h: 0.15, ry: -4 }, { s: 'goose', x: 0.28, z: 0.55, h: 0.2, ry: 0 },
      ]),
    ], 2503, { n: 16 }), [-0.88, -0.84, 0.88, 0.78], POND_H, POND_HOLE),
  },
  // птичий двор: курятник за плетнём, солома, гусь, у калитки фонарь
  ogorod_coop: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('wattle', -0.8, -0.78, 0.8, 0.66, 'S', 2600),
      ground('straw', 0.1, 0.05, -6), ground('puddle', -0.45, 0.3, 10),
      { s: 'coop', x: -0.05, z: -0.42, h: 0.46, ry: 0 },
      { s: 'goose', x: 0.45, z: 0.25, h: 0.2, ry: 0 }, { s: 'bale', x: 0.55, z: -0.45, h: 0.17, ry: 8 },
      { s: 'lantern', name: 'lantern_lamp', x: 0.42, z: 0.8, h: 0.42, ry: 0 },
    ], 2504, { n: 10, only: ['grass', 'dandelion', 'chamomile', 'weeds', 'poppy'] }),
  },
  // пасека: ульи рядком за штакетником, вишни в цвету, скамья и клевер
  ogorod_apiary: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('picket', -0.82, -0.72, 0.82, 0.7, 'S', 2610),
      { s: 'cherry_tree', name: 'tall_cherry_ap_a', x: -0.5, z: -0.5, h: 0.85, ry: 20, cross: true },
      { s: 'cherry_tree', name: 'tall_cherry_ap_b', x: 0.5, z: -0.48, h: 0.78, ry: -15, cross: true },
      ...[-0.5, -0.17, 0.17, 0.5].map((x, k) => ({ s: 'skep', name: 'skep_' + k, x, z: -0.02 + (k % 2) * 0.05, h: 0.19 + (k % 2) * 0.02, ry: (k - 1.5) * 4 })),
      ground('clover', -0.35, 0.38, 6), ground('clover', 0.38, 0.36, -10, '_b'),
      { s: 'garden_bench', x: 0.0, z: -0.45, h: 0.15, ry: 0 },
    ], 2611, { n: 12, only: ['chamomile', 'dandelion', 'poppy', 'cornflower', 'grass'] }),
  },
  // огород за забором: три грядки рядами, калитка к дороге
  ogorod_kitchen: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('picket', -0.84, -0.74, 0.84, 0.74, 'S', 2620),
      ...raised('carrot', -0.18, -0.42, 'long', 2621), ...raised('cabbage', -0.18, 0.0, 'long', 2622),
      ...raised('beet', -0.33, 0.4, 'short', 2623), ...well(0.55, -0.35, 2625),
      ground('straw', 0.5, 0.4, 4), { s: 'watering_can', x: 0.62, z: 0.12, h: 0.15, ry: -10 },
    ], 2624, { n: 8, only: ['grass', 'dandelion', 'chamomile', 'weeds', 'poppy'] }),
  },
  // огород за плетнём: четыре грядки (тыквы, картошка, горох, редиска), между ними настил, калитка сбоку
  ogorod_kitchen_b: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('wattle', -0.86, -0.7, 0.86, 0.76, 'E', 2650),
      ...bed('pumpkin', -0.4, -0.38, 'short', 2651, 0), ...bed('potato', 0.4, -0.38, 'short', 2652, 0),
      ...bed('pea', -0.4, 0.38, 'short', 2653, 0), ...bed('radish', 0.4, 0.38, 'short', 2654, 0),
      ground('planks', 0, 0.0, 90),
    ], 2655, { n: 8, only: ['grass', 'dandelion', 'weeds'] }),
  },
  // дворы хат: забор вокруг, дом в глубине, грядки и цветы перед ним, скамья и фонарь у калитки
  ogorod_cottage_a: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('picket', -0.88, -0.86, 0.88, 0.82, 'S', 2630, { arch: true }),
      { house: 'cottage_a', front: 'cottage_a_front', side: 'cottage_a_side', back: 'cottage_a_back', roof: 'cottage_a_roof', x: 0.0, z: -0.42, h: 0.34, ry: 0 },
      ...bed('carrot', -0.42, 0.3, 'short', 191, 0), ...bed('cabbage', 0.42, 0.3, 'short', 192, 0),
      ...FLOWERS.slice(0, 4).map((f, k) => ({ s: f, name: 'flower_' + k, x: -0.72 + k * 0.1, z: -0.12 + (k % 2) * 0.06, h: 0.13 })),
      { s: 'garden_bench', x: 0.55, z: -0.1, h: 0.15, ry: 0 },
      { s: 'lantern', name: 'lantern_lamp', x: 0.3, z: 0.92, h: 0.42, ry: 0 },
    ], 2401, { n: 10, only: ['grass', 'dandelion', 'chamomile', 'weeds', 'poppy'] }),
  },
  ogorod_cottage_b: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('wattle', -0.86, -0.86, 0.86, 0.8, 'S', 2640),
      { house: 'cottage_b', front: 'cottage_b_front', side: 'cottage_b_side', back: 'cottage_b_back', roof: 'cottage_b_roof', x: -0.05, z: -0.42, h: 0.32, ry: 0 },
      ...bed('beet', -0.4, 0.3, 'short', 193, 0), ...bed('onion', 0.42, 0.3, 'short', 194, 0),
      { s: 'clothesline', x: 0.5, z: -0.1, h: 0.3, ry: -4 }, { s: 'firewood', x: -0.62, z: -0.12, h: 0.12, ry: 8 },
      { s: 'lantern', name: 'lantern_lamp', x: -0.3, z: 0.9, h: 0.42, ry: 0 },
    ], 2402, { n: 10, only: ['grass', 'dandelion', 'chamomile', 'weeds', 'poppy'] }),
  },
  // большие ориентиры огорода — их видно издалека (art-src/ogorod/big-1.jpg): по одному на округу
  // двор с амбаром: красный амбар-коробка, силос, стог, загон из плетня с соломой
  ogorod_barn: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('wattle', -0.9, -0.88, 0.9, 0.86, 'S', 2701),
      { house: 'barn', front: 'barn_front', side: 'barn_gable', back: 'barn_back', roof: 'barn_roof', x: -0.22, z: -0.3, h: 0.5, ry: 0 },
      { s: 'silo', x: 0.6, z: -0.55, h: 1.15, ry: -4 },
      { s: 'strawstack', x: 0.58, z: 0.4, h: 0.42, ry: 6 },
      ground('straw', -0.3, 0.55, 4), ground('planks', -0.22, 0.32, 0),
      { s: 'bale', x: -0.7, z: 0.62, h: 0.14, ry: 10 }, { s: 'bucket', x: 0.15, z: 0.6, h: 0.08, ry: 0 },
      { s: 'lantern', name: 'lantern_lamp', x: 0.25, z: 0.95, h: 0.42, ry: 0 },
    ], 2702, { n: 8, only: ['grass', 'dandelion', 'weeds'] }),
  },
  // мельница на пригорке: крылья крутит ветер, у подножия мешки и стог, вокруг подсолнухи
  ogorod_mill: {
    ground: 'meadow',
    // мельница на пригорке с откосами: видна издалека
    pieces: perch(fill([
      ...plateau(...MILL_KNOLL, MILL_H, 2712),
      ...onTop(MILL_H, [
        { s: 'mill_tower', name: 'mill', x: 0, z: -0.38, h: 1.45, ry: 0, sails: { s: 'mill_sails', h: 1.3, v: 0.82 } },
        { s: 'seed_sack', x: 0.32, z: -0.12, h: 0.13, ry: -10 }, { s: 'seed_sack', name: 'seed_sack_2', x: 0.42, z: -0.06, h: 0.11, ry: 12 },
      ]),
      { s: 'strawstack', x: -0.55, z: 0.42, h: 0.28, ry: 0 }, { s: 'wheelbarrow', x: 0.3, z: 0.45, h: 0.14, ry: -20 },
      { s: 'sunflowers', name: 'tall_sunflowers', x: -0.8, z: -0.55, h: 0.8, ry: 10, cross: true },
      { s: 'sunflowers', name: 'tall_sunflowers_2', x: 0.82, z: -0.6, h: 0.75, ry: -12, cross: true },
      ground('stones', 0.0, 0.32, 6),
    ], 2711, { n: 16, only: ['grass', 'dandelion', 'chamomile', 'cornflower', 'poppy'] }), MILL_KNOLL, MILL_H),
  },
  // холмы на краю огорода: два бумажных силуэта и живая изгородь перед ними, у подножия — грязь и цветы
  ogorod_hills: {
    ground: 'meadow',
    pieces: fill([
      { s: 'hill_big', name: 'hill_a', x: -0.2, z: -0.62, h: 0.5, ry: 0 },
      { s: 'hill_small', name: 'hill_b', x: 0.45, z: -0.22, h: 0.32, ry: -6 },
      { s: 'hedgerow', name: 'hedgerow_a', x: -0.3, z: 0.3, h: 0.2, ry: 4 },
      ground('mud', 0.45, 0.55, 12),
    ], 2741, { n: 14, only: ['grass', 'dandelion', 'chamomile', 'poppy', 'cornflower', 'weeds'] }),
  },
  // старый дуб с качелями посреди лужайки: скамейка, цветы, грибы в тени
  ogorod_oak: {
    ground: 'meadow',
    pieces: fill([
      { s: 'oak_swing', x: 0.05, z: -0.35, h: 1.55, ry: 0 },
      { s: 'garden_bench', x: -0.55, z: 0.3, h: 0.15, ry: 14 }, { s: 'mushroom_ring', x: 0.55, z: 0.25, h: 0.1, ry: 0 },
      ground('clover', 0.1, 0.25, -8),
    ], 2721, { n: 18, only: ['grass', 'dandelion', 'chamomile', 'poppy', 'strawberry'] }),
  },
  // усадьба: двухэтажный дом за штакетником, водонапорная башня, бельё, клумбы
  ogorod_farm: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('picket', -0.9, -0.88, 0.9, 0.84, 'S', 2731, { arch: true }),
      { house: 'farmhouse', front: 'farm_front', side: 'farm_gable', back: 'farm_front', roof: 'cottage_b_roof', x: -0.25, z: -0.38, h: 0.62, d: 0.62, rise: 0.26, ry: 0 },
      { s: 'water_tower', x: 0.62, z: -0.55, h: 1.3, ry: -6 },
      { s: 'clothesline', x: 0.5, z: 0.3, h: 0.3, ry: -4 },
      ...FLOWERS.slice(0, 5).map((f, k) => ({ s: f, name: 'flower_' + k, x: -0.75 + k * 0.12, z: 0.12 + (k % 2) * 0.06, h: 0.13 })),
      ...bed('cabbage', -0.35, 0.5, 'short', 2732, 0),
      { s: 'lantern', name: 'lantern_lamp', x: 0.3, z: 0.95, h: 0.42, ry: 0 },
    ], 2733, { n: 8, only: ['grass', 'dandelion', 'chamomile'] }),
  },
  // луг между огородами: только цветы, трава и забытые вещи — свой набор в каждой клетке
  ogorod_meadow: { ground: 'meadow', pieces: fill([ground('puddle', 0.3, 0.2, 14), { s: 'hurdle', x: -0.45, z: -0.4, h: 0.14, ry: 6 }], 3001, { n: 34 }) },
  // дорога между грядками: дорога север-юг по середине (x = 0), короткие грядки по сторонам поперёк взгляда
  ogorod_lane: {
    ground: 'path_straight',
    pieces: fill([
      ...bed('carrot', -0.66, -0.4, 'short', 61, 6), ...bed('cabbage', 0.66, -0.38, 'short', 62, -6),
      ...bed('onion', -0.66, 0.45, 'short', 63, 6), ...bed('carrot', 0.66, 0.47, 'short', 64, -6),
    ], 2065, { arms: 'NS' }),
  },
  ogorod_lane_b: {
    ground: 'path_straight',
    pieces: fill([
      { s: 'sunflowers', name: 'tall_sunflowers', x: -0.66, z: -0.45, h: 0.9, ry: 14, cross: true },
      { s: 'jam_stall', x: 0.55, z: -0.42, h: 0.32, ry: -8 }, // прилавок с вареньем у дороги
      ...bed('beet', -0.66, 0.42, 'short', 72, -6), ...bed('pumpkin', 0.66, 0.45, 'short', 73, 6),
    ], 2078, { arms: 'NS' }),
  },
  // развилки и повороты огорода: свои вещи у дороги вместо общих лавок и указателей исходного атласа
  ogorod_path_corner: {
    ground: 'path_corner', // N-E
    pieces: fill([
      { s: 'carrot_sign', name: 'sign_carrot', x: -0.42, z: 0.38, h: 0.34, ry: 8 },
      ...bed('cabbage', -0.45, -0.62, 'short', 121, 4), ...bed('onion', 0.55, 0.6, 'short', 122, -6),
      { s: 'potato_basket', name: 'crate_potato', x: 0.58, z: -0.55, h: 0.17, ry: -10 },
    ], 2201, { arms: 'NE' }),
  },
  ogorod_path_t: {
    ground: 'path_t', // E-S-W
    pieces: fill([
      { s: 'carrot_sign', name: 'sign_carrot', x: 0.42, z: 0.42, h: 0.34, ry: -8 },
      ...bed('carrot', 0.0, -0.62, 'long', 131, 2),
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: -0.6, z: 0.6, h: 0.3, ry: 14 },
    ], 2211, { arms: 'ESW' }),
  },
  ogorod_path_cross: {
    ground: 'path_cross',
    pieces: fill([
      { s: 'scarecrow', name: 'tall_scarecrow', x: -0.6, z: -0.6, h: 0.75, ry: 6 },
      { s: 'carrot_sign', name: 'sign_carrot', x: 0.42, z: 0.42, h: 0.32, ry: -6 },
      { s: 'harvest', name: 'crate_harvest', x: 0.62, z: -0.6, h: 0.26, ry: -12 },
      { s: 'bale', name: 'bale_straw', x: -0.6, z: 0.6, h: 0.2, ry: 10 },
    ], 2221, { arms: 'NESW', n: 18 }),
  },
  ogorod_path_end: {
    ground: 'path_end', // с юга в середину
    pieces: fill([
      { s: 'birdhouse', name: 'tall_birdhouse', x: 0.0, z: -0.42, h: 0.55, ry: 0 },
      ...bed('pumpkin', -0.05, -0.75, 'long', 141, 0),
      { s: 'watering_can', name: 'crate_can', x: 0.4, z: 0.1, h: 0.17, ry: -14 },
      { s: 'bucket', name: 'crate_bucket', x: -0.38, z: 0.05, h: 0.16, ry: 12 },
    ], 2231, { arms: 'S' }),
  },
  // двор: сарай, компост, тачка с урожаем, плетень спереди
  ogorod_yard: {
    ground: 'meadow',
    pieces: fill([
      ground('straw', 0.38, -0.12, 8), ground('puddle', -0.62, 0.35, -12),
      { s: 'shed', name: 'tall_shed', x: -0.4, z: -0.55, h: 0.85, ry: 12, cross: true },
      { s: 'compost', name: 'crate_compost', x: 0.45, z: -0.6, h: 0.34, ry: -10 },
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: 0.35, z: 0.0, h: 0.34, ry: -16 },
      { s: 'harvest', name: 'crate_harvest', x: -0.45, z: 0.08, h: 0.3, ry: 14 },
      ...bed('cabbage', 0.25, 0.42, 'short', 81, 6),
      ...fenceLine('wattle', -0.85, 0.82, 0.85, 0.82, 82),
    ], 2091),
  },
  // пугало посреди грядок
  ogorod_scarecrow: {
    ground: 'meadow',
    pieces: fill([
      { s: 'scarecrow', name: 'tall_scarecrow', x: 0.05, z: -0.05, h: 0.9, ry: -6 },
      ...bed('carrot', -0.48, -0.62, 'short', 91, 10), ...bed('radish', 0.5, -0.6, 'short', 92, -12),
      ...bed('potato', -0.55, 0.45, 'short', 93, -8), ...bed('carrot', 0.52, 0.5, 'short', 94, 14),
    ], 2104),
  },
  // теплица и колодец, перед ними грядка тыкв
  ogorod_greenhouse: {
    ground: 'meadow',
    pieces: fill([
      ...enclose('stone', -0.86, -0.8, 0.86, 0.76, 'S', 2117),
      { house: 'glasshouse', front: 'gh_wall', side: 'gh_gable', back: 'gh_wall', roof: 'gh_roof', x: -0.2, z: -0.38, h: 0.3, ry: 0 },
      ...well(0.55, -0.4, 2118), ground('stones', 0.3, 0.1, -20),
      ...raised('pumpkin', -0.2, 0.42, 'long', 101), { s: 'firewood', x: 0.6, z: 0.42, h: 0.12, ry: -6 },
    ], 2119, { n: 8, only: ['grass', 'dandelion', 'weeds'] }),
  },
  // дорога мимо урожая: тачка и ящик у дороги, пугало над грядкой
  ogorod_lane_c: {
    ground: 'path_straight',
    pieces: fill([
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: -0.66, z: -0.35, h: 0.3, ry: 16 },
      { s: 'harvest', name: 'crate_harvest', x: -0.7, z: 0.55, h: 0.28, ry: 18 },
      { s: 'scarecrow', name: 'tall_scarecrow', x: 0.68, z: -0.45, h: 0.8, ry: -10 },
      ...bed('beet', 0.66, 0.45, 'short', 112, -6),
    ], 2130, { arms: 'NS' }),
  },
};

export const OGOROD_TILES = Object.fromEntries(Object.entries(TILES).map(([id, t]) => [id, { ...t, pieces: t.pieces.map(grown) }]));
