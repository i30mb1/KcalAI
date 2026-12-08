// KcalAI: общее для рецептов миров дня (ogorod.js, desert.js, …): повторяемый случайный ряд, разброс мелочи по
// свободной земле плитки, мягкие бугры рельефа и подъём вещей на них.
//
// Координаты в клетке 2x2: x вправо (восток), z вниз (юг, к камере); h — высота карточки, ry — поворот (градусы).

/** Повторяемый случайный ряд: плитка — прототип, её экземпляры одинаковы, разнообразие — от вариантов плиток. */
export function rng(seed) {
  let s = seed >>> 0;
  return () => { s = (s + 0x6d2b79f5) >>> 0; let t = s; t = Math.imul(t ^ (t >>> 15), t | 1); t ^= t + Math.imul(t ^ (t >>> 7), t | 61); return ((t ^ (t >>> 14)) >>> 0) / 4294967296; };
}

/** На дороге ли точка: arms — рукава от середины к краям ('NS' — с севера на юг), w — полуширина. */
export function onPath(arms, x, z, w) {
  if (!arms) return false;
  if (Math.hypot(x, z) < w) return true;
  return (arms.includes('N') && z < 0 && Math.abs(x) < w) || (arms.includes('S') && z > 0 && Math.abs(x) < w)
    || (arms.includes('E') && x > 0 && Math.abs(z) < w) || (arms.includes('W') && x < 0 && Math.abs(z) < w);
}

/**
 * Разбросать мелочь set = [[место, высота, доля], …] по свободной земле: n штук мимо вещей pieces, дороги (arms) и
 * эллипса keepOut = [x, z, rx, rz] (вода). Высота — h * grow с разбросом. flatLen(p) — длина лежачей печати.
 * Имена crop_fill_* — у каждой клетки свой набор (src/world/world.js varyFor), копии одной плитки не одинаковы.
 */
export function scatter(pieces, seed, set, { n = 20, arms = '', keepOut = null, grow = 1, flatLen = (p) => p.w || p.h } = {}) {
  const R = rng(seed * 7 + 3);
  const busy = pieces.map((p) => p.wall
    ? { x: p.x, z: p.z, a: (p.ry || 0) * Math.PI / 180, hl: p.wall / 2 + 0.02, hd: 0.07 }
    : p.flat
    ? { x: p.x, z: p.z, a: (p.ry || 0) * Math.PI / 180, hl: flatLen(p) / 2 + 0.05, hd: p.h / 2 + 0.06 }
    : { x: p.x, z: p.z, r: p.house ? Math.max(0.5, p.h * 1.15) : Math.max(0.1, p.h * (p.cross ? 0.5 : 0.35)) });
  const free = (x, z, r) => busy.every((b) => {
    if (b.r !== undefined) return Math.hypot(x - b.x, z - b.z) > b.r + r;
    const dx = x - b.x, dz = z - b.z, c = Math.cos(b.a), sn = Math.sin(b.a);
    const u = dx * c - dz * sn, w = dx * sn + dz * c; // вдоль печати (cos a, -sin a) и поперёк
    return Math.abs(u) > b.hl + r || Math.abs(w) > b.hd + r;
  });
  const total = set.reduce((a, g) => a + g[2], 0);
  const out = [];
  for (let k = 0, tries = 0; k < n && tries < n * 20; tries++) {
    const x = (R() * 2 - 1) * 0.94, z = (R() * 2 - 1) * 0.94;
    if (onPath(arms, x, z, 0.36)) continue;
    if (keepOut && Math.hypot((x - keepOut[0]) / keepOut[2], (z - keepOut[1]) / keepOut[3]) < 1) continue;
    let t = R() * total, f = set[0];
    for (const g of set) { t -= g[2]; if (t <= 0) { f = g; break; } }
    const h = f[1] * grow * (0.85 + R() * 0.3), r = h * 0.4;
    if (!free(x, z, r)) continue;
    busy.push({ x, z, r: r * 0.8 });
    out.push({ s: f[0], name: 'crop_fill_' + seed + '_' + k, x, z, h, ry: (R() - 0.5) * 30 });
    k++;
  }
  return pieces.concat(out);
}

/**
 * Высота бугра b = { x, z, rx, rz, a (поворот, рад), height, inner } в точке (x, z): плавно от вершины к краю; с inner —
 * вал-кольцо (вокруг пруда): ноль внутри доли inner, гребень посередине между ней и краем.
 */
export function bumpHeight(b, x, z) {
  const c = Math.cos(b.a || 0), s = Math.sin(b.a || 0), dx = x - b.x, dz = z - b.z;
  const q = Math.hypot((dx * c - dz * s) / b.rx, (dx * s + dz * c) / b.rz);
  if (q >= 1) return 0;
  if (!b.inner) return b.height * (Math.cos(q * Math.PI) + 1) / 2;
  return q <= b.inner ? 0 : b.height * (1 - Math.cos(2 * Math.PI * (q - b.inner) / (1 - b.inner))) / 2;
}
/** Высота земли плитки с буграми bumps: выше из бугров. */
export const groundHeight = (bumps, x, z) => bumps.reduce((h, b) => Math.max(h, bumpHeight(b, x, z)), 0);

/**
 * Бугры открытой плитки (без дорог, домов и оград): от нуля до трёх разной величины, вытянутые и повёрнутые —
 * одинаковые бросались в глаза (07.12); мимо лежачих печатей (их на склоне не положить). tall — во сколько раз выше
 * (барханы пустыни выше травяных бугров).
 */
function bumpsOf(id, t, tall) {
  if (t.bumps) return t.bumps;
  if (t.ground !== 'meadow' || t.pieces.some((p) => p.house || p.wall || p.sails)) return [];
  let seed = 0;
  for (const ch of id) seed = (seed * 31 + ch.charCodeAt(0)) % 100000;
  const R = rng(seed + 17), out = [];
  const r = R(), n = r < 0.2 ? 0 : r < 0.6 ? 1 : r < 0.88 ? 2 : 3;
  const flats = t.pieces.filter((p) => p.flat);
  for (let k = 0, tries = 0; k < n && tries < 30; tries++) {
    const big = R();
    const b = { x: (R() - 0.5) * 1.1, z: (R() - 0.5) * 1.1, rx: 0.3 + big * 0.5, rz: 0.22 + R() * 0.3 + big * 0.1, a: (R() - 0.5) * 1.4, height: (0.1 + big * 0.22 + R() * 0.06) * tall };
    // печать — не только середина: край тоже (пруд под бугром виден одной кромкой, 08.12)
    if (flats.some((p) => [[0, 0], ...Array.from({ length: 12 }, (_, i) => [Math.cos(i * Math.PI / 6), Math.sin(i * Math.PI / 6)])]
      .some(([u, v]) => bumpHeight(b, p.x + u * p.h * 0.75, p.z + v * p.h * 0.6) > 0.005))) continue;
    out.push(b); k++;
  }
  return out;
}
const lift = (bumps, p) => (p.house || p.flat || !bumps.length ? p : { ...p, y: (p.y || 0) + groundHeight(bumps, p.x, p.z) });

/** Готовые плитки мира из рецептов TILES: вещи — через grow(p), бугры — первыми деталями, вещи стоят на них. */
export function finishTiles(TILES, { grow = (p) => p, tall = 1 } = {}) {
  return Object.fromEntries(Object.entries(TILES).map(([id, t]) => {
    const bumps = bumpsOf(id, t, tall);
    const pieces = t.pieces.map(grow).map((p) => lift(bumps, p));
    return [id, { ...t, pieces: [...bumps.map((b, k) => ({ s: 'bump', name: `bump_${k}`, x: b.x, z: b.z, h: 0.001, layer: 0, bump: b })), ...pieces] }];
  }));
}
