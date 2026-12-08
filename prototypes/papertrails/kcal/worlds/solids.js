// KcalAI: объёмные бумажные поделки для плиток мира — всё круглое и коробчатое (фонтан, беседка, тандыр, головки
// сыра, бидоны, стога, тыквы), что карточкой смотрится вырезкой из журнала. Склеены из плоских граней цветной бумаги
// (у каждой грани своя нормаль — видно сгибы), без печати атласа: uv1 = -2 — шейдер плиток (src/world/world.js) берёт
// цвет вершин как есть, зона его не перекрашивает. Встают из земли, как карточки: петля у переднего края, сложенная
// поделка лежит на земле лицом к камере (src/world/fold.js), поэтому вся геометрия — позади петли (z <= 0).
//
// Деталь плитки: { s: 'p3_<поделка>', name, x, z, h (высота), ry (градусы), seed }.
import * as THREE from 'three';

const FIBRE = 2.6;
const TAU = Math.PI * 2;

// ------------------------------------------------------------------ детали
/** Деталь цвета color из геометрии geo: без индексов, нормали граней, наружу. */
function paint(geo, color) {
  const g = geo.index ? geo.toNonIndexed() : geo;
  g.deleteAttribute('uv');
  g.computeVertexNormals();
  const c = new THREE.Color(color);
  const n = g.getAttribute('position').count;
  const col = new Float32Array(n * 4);
  for (let i = 0; i < n; i++) col.set([c.r, c.g, c.b, 1], i * 4);
  g.setAttribute('color', new THREE.BufferAttribute(col, 4));
  return g;
}

/** Повернуть треугольники наружу: у тела вращения нормаль грани смотрит от оси. */
function outward(g) {
  const p = g.getAttribute('position'), nr = g.getAttribute('normal');
  let s = 0;
  for (let i = 0; i < p.count; i++) s += nr.getX(i) * p.getX(i) + nr.getZ(i) * p.getZ(i);
  if (s >= 0) return g;
  const a = p.array;
  for (let i = 0; i < p.count; i += 3) for (let k = 0; k < 3; k++) { const t = a[(i + 1) * 3 + k]; a[(i + 1) * 3 + k] = a[(i + 2) * 3 + k]; a[(i + 2) * 3 + k] = t; }
  g.computeVertexNormals();
  return g;
}

const at = (g, x = 0, y = 0, z = 0, ry = 0, rx = 0, rz = 0) => {
  if (rx) g.rotateX(rx);
  if (rz) g.rotateZ(rz);
  if (ry) g.rotateY(ry);
  return g.translate(x, y, z);
};

/** Тело вращения по профилю [[r, y]...] снизу вверх; colors — клинья по очереди (тыква, арбуз, шатёр). */
function lathe(profile, segs, colors, phi = 0) {
  const pts = profile.map(([r, y]) => new THREE.Vector2(Math.max(r, 0.0001), y));
  const cs = Array.isArray(colors) ? colors : [colors];
  if (cs.length === 1) return [outward(paint(new THREE.LatheGeometry(pts, segs, phi), cs[0]))];
  return Array.from({ length: segs }, (_, i) => outward(paint(new THREE.LatheGeometry(pts, 1, phi + (i / segs) * TAU, TAU / segs), cs[i % cs.length])));
}
/** Пояса тела вращения разными цветами: bands = [[профиль, цвет]...]. */
const bands = (list, segs) => list.flatMap(([p, c]) => lathe(p, segs, c));
const box = (w, h, d, color) => paint(new THREE.BoxGeometry(w, h, d), color);
const cyl = (rt, rb, h, segs, color) => paint(new THREE.CylinderGeometry(rt, rb, h, segs), color);
const cone = (r, h, segs, color) => paint(new THREE.ConeGeometry(r, h, segs), color);
const ball = (r, color, detail = 0) => paint(new THREE.IcosahedronGeometry(r, detail), color);

// ------------------------------------------------------------------ поделки (единицы — как удобно рисовать, высота
// потом приводится к h детали)
const STONE = '#cfc6b4', STONE_D = '#a9a092', WATER = '#8fc7da', WATER_L = '#c6e6ef', WOOD = '#a9754a', WOOD_D = '#6f4a2c';

const SOLIDS = {
  // фонтан: чаша, колонна, верхняя чаша, струя
  p3_fountain: () => [
    ...lathe([[0, 0], [0.5, 0], [0.53, 0.04], [0.52, 0.16], [0.47, 0.17], [0.47, 0.12], [0, 0.12]], 16, STONE),
    at(cyl(0.465, 0.465, 0.01, 16, WATER), 0, 0.125),
    ...lathe([[0, 0.12], [0.07, 0.12], [0.06, 0.3], [0.08, 0.42], [0, 0.42]], 10, STONE_D),
    ...lathe([[0, 0.38], [0.12, 0.39], [0.25, 0.44], [0.27, 0.5], [0, 0.5]], 14, STONE),
    at(cyl(0.24, 0.24, 0.01, 14, WATER), 0, 0.5),
    ...lathe([[0, 0.5], [0.03, 0.5], [0.025, 0.62], [0.05, 0.66], [0, 0.7]], 8, STONE_D),
    at(cone(0.04, 0.12, 6, WATER_L), 0, 0.76),
  ],
  // беседка: восьмиугольный пол, столбы, перила (вход спереди открыт), шатровая крыша с башенкой, розы у столбов
  p3_gazebo: () => {
    const out = [at(cyl(0.5, 0.52, 0.06, 8, '#e8dfcc'), 0, 0.03, 0, Math.PI / 8)];
    for (let i = 0; i < 8; i++) {
      const a = (i / 8) * TAU;
      const x = Math.sin(a) * 0.45, z = Math.cos(a) * 0.45;
      out.push(at(box(0.04, 0.56, 0.04, '#f5f0e4'), x, 0.34, z));
      if (i !== 0) { // перила между столбами i и i+1, кроме входа (к камере)
        const b = ((i + 0.5) / 8) * TAU, L = 2 * 0.45 * Math.sin(Math.PI / 8);
        out.push(at(box(L, 0.03, 0.025, '#f5f0e4'), Math.sin(b) * 0.43, 0.2, Math.cos(b) * 0.43, b));
        out.push(at(box(L, 0.1, 0.01, '#efe6d3'), Math.sin(b) * 0.43, 0.13, Math.cos(b) * 0.43, b));
      }
      if (i % 2) out.push(at(ball(0.05, i % 4 === 1 ? '#d96a7e' : '#e894a6'), x * 1.08, 0.1, z * 1.08), at(ball(0.04, '#6f9a5a'), x * 1.12, 0.05, z * 1.12));
    }
    // крыша шатром: клинья в полоску, с выгибом, башенка с флюгером
    out.push(...lathe([[0.58, 0.6], [0.52, 0.66], [0.36, 0.8], [0.18, 0.94], [0.08, 1.0]], 8, ['#d77d8f', '#f5ece0'], Math.PI / 8));
    out.push(at(cyl(0.08, 0.08, 0.1, 8, '#f5f0e4'), 0, 1.04, 0, Math.PI / 8), at(cone(0.11, 0.14, 8, '#d77d8f'), 0, 1.16, 0, Math.PI / 8));
    return out;
  },
  // улей-колода соломенными поясами, леток
  p3_skep: () => [
    ...bands([
      [[[0, 0], [0.3, 0], [0.31, 0.08]], '#d9ac4f'],
      [[[0.31, 0.08], [0.3, 0.17]], '#c8963c'],
      [[[0.3, 0.17], [0.27, 0.26]], '#d9ac4f'],
      [[[0.27, 0.26], [0.21, 0.34]], '#c8963c'],
      [[[0.21, 0.34], [0.12, 0.4], [0, 0.42]], '#d9ac4f'],
    ], 12),
    at(box(0.1, 0.07, 0.04, '#4a3322'), 0, 0.05, 0.29),
    at(box(0.36, 0.04, 0.36, WOOD), 0, -0.02),
  ],
  // тандыр: глиняный кувшин горлом вверх, тёмное жерло, лепёшка на боку
  p3_tandoor: () => [
    ...lathe([[0, 0], [0.3, 0], [0.35, 0.22], [0.31, 0.46], [0.18, 0.58], [0.16, 0.62], [0, 0.62]], 14, '#cc8d5c'),
    at(cyl(0.13, 0.13, 0.012, 12, '#3f2a1f'), 0, 0.625),
    at(cyl(0.11, 0.11, 0.02, 10, '#e6b977'), 0.0, 0.32, 0.33, 0, Math.PI / 2 - 0.25),
  ],
  // арбуз: полосатые клинья
  p3_watermelon: () => lathe([[0, 0], [0.22, 0.04], [0.3, 0.2], [0.22, 0.36], [0, 0.4]], 12, ['#3d7a3a', '#86b85e']),
  // дыня: жёлтая, вытянутая
  p3_melon: () => lathe([[0, 0], [0.14, 0.04], [0.2, 0.17], [0.14, 0.3], [0, 0.33]], 10, ['#e8c35a', '#d6ad45']).map((g) => g.rotateZ(Math.PI / 2).translate(0.165, 0.15, 0)),
  // тыква: рёбра двумя оттенками, хвостик
  p3_pumpkin: () => [
    ...lathe([[0, 0.02], [0.2, 0], [0.32, 0.1], [0.34, 0.22], [0.27, 0.34], [0.1, 0.38], [0, 0.35]], 10, ['#ea842e', '#bf5a1a']),
    at(cyl(0.025, 0.035, 0.1, 6, '#6b8a3a'), 0.01, 0.4, 0, 0, 0, 0.2),
  ],
  // головки сыра горкой: корка, светлый верх
  p3_cheese: () => {
    const wheel = (r, h, x, y, z) => [at(cyl(r, r, h, 14, '#e9b744'), x, y + h / 2, z), at(cyl(r * 0.97, r * 0.97, 0.01, 14, '#f6d77a'), x, y + h + 0.003, z)];
    return [...wheel(0.3, 0.14, -0.14, 0, 0), ...wheel(0.26, 0.13, 0.22, 0, 0.12), ...wheel(0.24, 0.12, 0.0, 0.14, 0.02), ...wheel(0.17, 0.1, 0.02, 0.26, 0.02)];
  },
  // бидон молока: жесть, ручки, крышка
  p3_milkcan: () => [
    ...bands([
      [[[0, 0], [0.15, 0], [0.16, 0.04], [0.16, 0.36]], '#c9cfd4'],
      [[[0.16, 0.36], [0.16, 0.4]], '#9ea8b1'],
      [[[0.16, 0.4], [0.09, 0.5], [0.08, 0.58]], '#c9cfd4'],
      [[[0.08, 0.58], [0.105, 0.59], [0.105, 0.64], [0, 0.65]], '#8d97a1'],
    ], 12),
    at(box(0.04, 0.08, 0.02, '#8d97a1'), 0.17, 0.33, 0), at(box(0.04, 0.08, 0.02, '#8d97a1'), -0.17, 0.33, 0),
  ],
  // маслобойка: бочонок с обручами, мутовка
  p3_churn: () => [
    ...bands([
      [[[0, 0], [0.17, 0], [0.165, 0.08]], WOOD],
      [[[0.165, 0.08], [0.163, 0.11]], WOOD_D],
      [[[0.163, 0.11], [0.13, 0.4]], WOOD],
      [[[0.13, 0.4], [0.127, 0.43]], WOOD_D],
      [[[0.127, 0.43], [0.12, 0.5], [0, 0.5]], '#c08a58'],
    ], 12),
    at(cyl(0.015, 0.015, 0.3, 6, '#d9b98c'), 0, 0.64), at(box(0.1, 0.015, 0.015, '#d9b98c'), 0, 0.79),
  ],
  // круглый тюк сена на боку
  p3_bale: () => [at(cyl(0.22, 0.22, 0.34, 14, '#dcbb57'), 0, 0.22, 0, 0, 0, Math.PI / 2)],
  // стог: копна сена с жердью
  p3_haystack: () => [
    ...lathe([[0, 0], [0.24, 0], [0.26, 0.14], [0.24, 0.34], [0.17, 0.52], [0.08, 0.64], [0, 0.68]], 12, ['#dcbb57', '#cfab48']),
    at(cyl(0.012, 0.012, 0.22, 5, WOOD_D), 0, 0.74),
  ],
  // мешки с зерном: завязаны сверху
  p3_sacks: () => {
    const sack = (x, z, s, ry) => [
      ...lathe([[0, 0], [0.13, 0], [0.16, 0.1], [0.14, 0.24], [0.06, 0.3], [0.04, 0.32]], 8, '#d8c39a').map((g) => at(g.scale(s, s, s), x, 0, z, ry)),
      at(cyl(0.05 * s, 0.04 * s, 0.06 * s, 6, '#9c7a4c'), x, 0.34 * s, z),
    ];
    return [...sack(-0.15, 0, 1, 0.2), ...sack(0.16, 0.04, 0.92, -0.4), ...sack(0.0, -0.18, 0.85, 0.8)];
  },
  // хлебная печь: каменное основание, купол, тёмное устье с караваем, труба
  p3_oven: () => [
    at(cyl(0.42, 0.44, 0.16, 12, STONE_D), 0, 0.08),
    ...lathe([[0, 0.16], [0.38, 0.16], [0.37, 0.3], [0.3, 0.45], [0.17, 0.55], [0, 0.58]], 12, '#e4cfaa'),
    at(box(0.24, 0.18, 0.12, '#c77a54'), 0, 0.28, 0.32), at(box(0.17, 0.12, 0.05, '#3a281e'), 0, 0.26, 0.39),
    at(ball(0.06, '#d99a4a', 1).scale(1.2, 0.7, 1), 0, 0.22, 0.38),
    at(box(0.1, 0.18, 0.1, '#b9654a'), 0.12, 0.6, -0.12),
  ],
  // колодец: каменный сруб, два столба, двускатная крыша, ведро
  p3_well: () => [
    ...lathe([[0, 0], [0.28, 0], [0.29, 0.3], [0.24, 0.3], [0.24, 0.26], [0, 0.26]], 12, STONE_D),
    at(cyl(0.235, 0.235, 0.01, 12, '#3d5868'), 0, 0.26),
    at(box(0.04, 0.6, 0.04, WOOD_D), -0.26, 0.55, 0), at(box(0.04, 0.6, 0.04, WOOD_D), 0.26, 0.55, 0),
    at(box(0.6, 0.02, 0.3, '#9a5b3c'), 0, 0.9, 0.09, 0, 0.6), at(box(0.6, 0.02, 0.3, '#86503a'), 0, 0.9, -0.09, 0, -0.6),
    at(cyl(0.015, 0.015, 0.52, 6, WOOD), 0, 0.72, 0, 0, 0, Math.PI / 2),
    at(cyl(0.06, 0.05, 0.09, 8, WOOD), 0.08, 0.5, 0),
  ],
  // шатёр: полосатый конус с флажком
  p3_tent: () => [
    ...lathe([[0, 0], [0.42, 0], [0.4, 0.06], [0.05, 0.62], [0, 0.64]], 10, ['#d9574a', '#f3ead6']),
    at(box(0.14, 0.24, 0.02, '#4a3322'), 0, 0.12, 0.4),
    at(cyl(0.01, 0.01, 0.16, 5, WOOD_D), 0, 0.72), at(box(0.1, 0.06, 0.005, '#f2c84b'), 0.05, 0.77, 0),
  ],
  // костёр: брёвна шалашом, языки пламени
  p3_campfire: () => {
    const out = [];
    for (let i = 0; i < 5; i++) { const a = (i / 5) * TAU; out.push(at(cyl(0.025, 0.03, 0.34, 6, WOOD_D), Math.sin(a) * 0.08, 0.13, Math.cos(a) * 0.08, 0, Math.cos(a) * 0.5, -Math.sin(a) * 0.5)); }
    for (let i = 0; i < 6; i++) { const a = (i / 6) * TAU; out.push(at(ball(0.05, STONE_D), Math.sin(a) * 0.22, 0.02, Math.cos(a) * 0.22)); }
    out.push(at(cone(0.09, 0.22, 6, '#f08a3a'), 0, 0.12), at(cone(0.05, 0.16, 5, '#f7c85a'), 0.02, 0.12, 0.02));
    return out;
  },
  // мухомор
  p3_toadstool: () => [
    ...lathe([[0, 0], [0.06, 0], [0.05, 0.2], [0.045, 0.24], [0, 0.24]], 8, '#f1e8d6'),
    ...lathe([[0, 0.2], [0.17, 0.2], [0.16, 0.26], [0.1, 0.32], [0, 0.34]], 10, '#d6463b'),
    at(ball(0.025, '#fbf4e4'), 0.08, 0.28, 0.07), at(ball(0.02, '#fbf4e4'), -0.07, 0.3, 0.04), at(ball(0.022, '#fbf4e4'), 0.0, 0.31, -0.09),
  ],
};
export const SOLID_NAMES = Object.keys(SOLIDS);
export const isSolid = (s) => Object.prototype.hasOwnProperty.call(SOLIDS, s);

/** Склеить детали в одну геометрию плитки: цвет вершин, волокно бумаги по сторонам грани, без печати. */
function merge(parts) {
  let n = 0;
  for (const g of parts) n += g.getAttribute('position').count;
  const pos = new Float32Array(n * 3), nrm = new Float32Array(n * 3), col = new Float32Array(n * 4), uv = new Float32Array(n * 2), uv1 = new Float32Array(n * 2);
  let o = 0;
  const ox = Math.random() * 7, oy = Math.random() * 7;
  for (const g of parts) {
    const p = g.getAttribute('position'), nr = g.getAttribute('normal'), c = g.getAttribute('color');
    pos.set(p.array, o * 3); nrm.set(nr.array, o * 3); col.set(c.array, o * 4);
    for (let i = 0; i < p.count; i++) {
      const x = p.getX(i), y = p.getY(i), z = p.getZ(i);
      const flat = Math.abs(nr.getY(i)) > 0.7;
      uv[(o + i) * 2] = ox + (flat ? x : x + z) * FIBRE;
      uv[(o + i) * 2 + 1] = oy + (flat ? z : y) * FIBRE;
      uv1[(o + i) * 2] = -2; uv1[(o + i) * 2 + 1] = -1;
    }
    o += p.count;
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.BufferAttribute(pos, 3));
  g.setAttribute('normal', new THREE.BufferAttribute(nrm, 3));
  g.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
  g.setAttribute('uv1', new THREE.BufferAttribute(uv1, 2));
  g.setAttribute('color', new THREE.BufferAttribute(col, 4));
  return g;
}

/**
 * Поделка детали плитки piece = { s, name, x, z, h, ry, y, layer, delay }: петля у переднего края на высоте слоя
 * layerY, поделка позади неё. Складывается вперёд, как карточка, и лежит на земле, не уходя под неё.
 */
export function buildSolid(piece, material, layerY) {
  const g = merge(SOLIDS[piece.s](piece.seed ?? 0));
  g.computeBoundingBox();
  const b = g.boundingBox;
  const k = piece.h / (b.max.y - b.min.y);
  g.translate(-(b.min.x + b.max.x) / 2, -b.min.y, -b.max.z);
  g.scale(k, k, k);
  g.computeBoundingBox(); g.computeBoundingSphere();
  const half = (b.max.z - b.min.z) * k / 2;
  const ry = THREE.MathUtils.degToRad(piece.ry || 0);
  const h = new THREE.Object3D();
  h.name = piece.name;
  h.userData = { hinge: true, foldAngle: Math.PI / 2 - 0.012, delay: piece.delay, layer: piece.layer };
  h.position.set(piece.x + Math.sin(ry) * half, layerY + (piece.y || 0), piece.z + Math.cos(ry) * half);
  h.rotation.y = ry;
  const m = new THREE.Mesh(g, material);
  m.name = piece.name + '_card';
  h.add(m);
  return [h];
}
