// KcalAI: плитки мира дня собираются кодом — не из tiles.glb. Каждая плитка — земля (`base`, взята у исходной плитки
// с теми же гнёздами: луг, дорога) и стоячие карточки, вырезанные по контуру своего рисунка из атласа мира
// (tools/pack-world.py). Устройство — как у плиток из Blender: петля (`hinge`, foldAngle, delay, layer) с карточкой,
// у высоких — крестовина из двух половинок (_xf, _xb), которые складываются к карточке (src/world/fold.js).
//
// Печать карточки — из листа видов (kcal/skins.js): координаты печати сдвинуты на +2 по u, это метка «лист видов
// напрямую» для шейдера плиток (src/world/world.js). Торец карточки — цвет `tone` места.
import * as THREE from 'three';

const T = 0.016;        // толщина карточки (как в tiles.glb)
const FIBRE = 2.6;      // волокно бумаги: координаты uv на единицу мира
const LAYER_STEP = 0.004;
/** Карточки-«подушки» (puffGeometry) вместо плоских; ?puff=0 — плоские, для сравнения. */
const PUFF = typeof location === 'undefined' || !/[?&]puff=0/.test(location.search);

/** Многоугольник [[x, y]...] без повторов подряд и с обходом против часовой. */
function ccw(pts) {
  let a = 0;
  for (let i = 0; i < pts.length; i++) { const p = pts[i], q = pts[(i + 1) % pts.length]; a += p[0] * q[1] - q[0] * p[1]; }
  return a < 0 ? pts.slice().reverse() : pts;
}

/** Отрезать от многоугольника часть по одну сторону вертикали u = cut (keep > 0 — правую). */
function clipU(pts, cut, keep) {
  const inside = (p) => (p[0] - cut) * keep >= 0;
  const out = [];
  for (let i = 0; i < pts.length; i++) {
    const p = pts[i], q = pts[(i + 1) % pts.length];
    const pi = inside(p), qi = inside(q);
    if (pi) out.push(p);
    if (pi !== qi) { const t = (cut - p[0]) / (q[0] - p[0]); out.push([cut, p[1] + (q[1] - p[1]) * t]); }
  }
  return out;
}

/**
 * Геометрия карточки: лицо и оборот с печатью, торец цветом места.
 * @param sprite место атласа мира { rect, outline, tone }; at — где его прямоугольник в листе видов { x, y, W, H }
 * @param h высота карточки (единицы мира)
 * @param map (u, v) -> [x, y] в своей системе карточки; по умолчанию x = (u - 0.5) * ширина, y = v * h
 * @param poly контур (доли места), по умолчанию — весь
 */
export function cardGeometry(sprite, at, h, map, poly) {
  const [rx, ry, rw, rh] = sprite.rect;
  const w = h * rw / rh;
  const toXY = map || ((u, v) => [(u - 0.5) * w, v * h]);
  const pts = ccw(poly || sprite.outline);
  const xy = pts.map(([u, v]) => toXY(u, v));
  const tris = THREE.ShapeUtils.triangulateShape(xy.map(([x, y]) => new THREE.Vector2(x, y)), []);
  const pos = [], nrm = [], uv = [], uv1 = [], col = [], idx = [];
  const tone = new THREE.Color(sprite.tone || '#c8b89a');
  const ox = Math.random() * 7, oy = Math.random() * 7;
  const vert = (x, y, z, nx, ny, nz, u1, v1, c) => {
    pos.push(x, y, z); nrm.push(nx, ny, nz); uv.push(ox + (x + z) * FIBRE, oy + y * FIBRE); uv1.push(u1, v1);
    col.push(c.r, c.g, c.b, 1);
    return pos.length / 3 - 1;
  };
  const white = { r: 1, g: 1, b: 1 };
  for (const side of [1, -1]) {
    const base = pos.length / 3;
    for (let i = 0; i < pts.length; i++) {
      const [u, v] = pts[i];
      vert(xy[i][0], xy[i][1], side * T / 2, 0, 0, side, 2 + (at.x + rx + u * rw) / at.W, (at.y + ry + (1 - v) * rh) / at.H, white);
    }
    for (const [a, b, c] of tris) side > 0 ? idx.push(base + a, base + b, base + c) : idx.push(base + a, base + c, base + b);
  }
  // торец: по ребру контура — полоска цвета места (без печати)
  for (let i = 0; i < xy.length; i++) {
    const p = xy[i], q = xy[(i + 1) % xy.length];
    let nx = q[1] - p[1], ny = -(q[0] - p[0]);
    const L = Math.hypot(nx, ny) || 1; nx /= L; ny /= L;
    const a = vert(p[0], p[1], T / 2, nx, ny, 0, -1, -1, tone), b = vert(q[0], q[1], T / 2, nx, ny, 0, -1, -1, tone);
    const c = vert(q[0], q[1], -T / 2, nx, ny, 0, -1, -1, tone), d = vert(p[0], p[1], -T / 2, nx, ny, 0, -1, -1, tone);
    idx.push(a, d, c, a, c, b);
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3));
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setAttribute('uv1', new THREE.Float32BufferAttribute(uv1, 2));
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 4));
  g.setIndex(idx);
  g.computeBoundingBox(); g.computeBoundingSphere();
  return { geometry: g, width: w };
}

/** Расстояние со знаком от точки до контура (внутри > 0). */
function signedDist(px, py, xy) {
  let inside = false, best = Infinity;
  for (let i = 0, j = xy.length - 1; i < xy.length; j = i++) {
    const [ax, ay] = xy[j], [bx, by] = xy[i];
    if ((by > py) !== (ay > py) && px < ((ax - bx) * (py - by)) / (ay - by) + bx) inside = !inside;
    const dx = bx - ax, dy = by - ay, L = dx * dx + dy * dy || 1;
    const t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / L));
    best = Math.min(best, Math.hypot(px - ax - dx * t, py - ay - dy * t));
  }
  return inside ? best : -best;
}

/**
 * Войлочная «подушка»: карточка, надутая по контуру рисунка — толще в середине, к краю сходит на нет, как набитая
 * ватой игрушка. Сетка по прямоугольнику места; силуэт режет прозрачность печати (шейдер), сетка лишь накрывает его.
 * @param depth толщина в середине с каждой стороны (доля ширины)
 */
export function puffGeometry(sprite, at, h, depth = 0.12) {
  const [rx, ry, rw, rh] = sprite.rect;
  const w = h * rw / rh;
  const xy = ccw(sprite.outline).map(([u, v]) => [(u - 0.5) * w, v * h]);
  const N = 30;
  const nx = Math.max(6, Math.round(N * Math.min(1, w / h))), ny = Math.max(6, Math.round(N * Math.min(1, h / w)));
  const cw = w / nx, ch = h / ny;
  const D = depth * Math.min(w, h * 1.2), R = Math.min(w, h) * 0.32;
  const sd = new Float32Array((nx + 1) * (ny + 1));
  for (let j = 0; j <= ny; j++) for (let i = 0; i <= nx; i++) sd[j * (nx + 1) + i] = signedDist(-w / 2 + i * cw, j * ch, xy);
  const pos = [], uv = [], uv1 = [], col = [], idx = [];
  const ox = (rx * 0.37) % 7, oy = (ry * 0.53) % 7;
  const vid = new Int32Array((nx + 1) * (ny + 1) * 2).fill(-1);
  const vert = (i, j, side) => {
    const k = (j * (nx + 1) + i) * 2 + (side > 0 ? 0 : 1);
    if (vid[k] >= 0) return vid[k];
    const x = -w / 2 + i * cw, y = j * ch, d = sd[j * (nx + 1) + i];
    const t = Math.max(0, Math.min(1, d / R));
    const z = side * (T / 2 + D * Math.sqrt(1 - (1 - t) * (1 - t)));
    const u = i / nx, v = j / ny;
    pos.push(x, y, z); uv.push(ox + (x + z) * FIBRE, oy + y * FIBRE);
    uv1.push(2 + (at.x + rx + u * rw) / at.W, (at.y + ry + (1 - v) * rh) / at.H); col.push(1, 1, 1, 1);
    return (vid[k] = pos.length / 3 - 1);
  };
  const reach = -Math.max(cw, ch) * 1.5;
  for (let j = 0; j < ny; j++) for (let i = 0; i < nx; i++) {
    const s = [sd[j * (nx + 1) + i], sd[j * (nx + 1) + i + 1], sd[(j + 1) * (nx + 1) + i], sd[(j + 1) * (nx + 1) + i + 1]];
    if (Math.max(...s) < reach) continue; // клетка целиком снаружи силуэта
    for (const side of [1, -1]) {
      const a = vert(i, j, side), b = vert(i + 1, j, side), c = vert(i, j + 1, side), d = vert(i + 1, j + 1, side);
      side > 0 ? idx.push(a, b, d, a, d, c) : idx.push(a, d, b, a, c, d);
    }
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setAttribute('uv1', new THREE.Float32BufferAttribute(uv1, 2));
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 4));
  g.setIndex(idx);
  g.computeVertexNormals();
  g.computeBoundingBox(); g.computeBoundingSphere();
  return { geometry: g, width: w };
}

const _m = new THREE.Matrix4();
/** Половинка крестовины: местная x — вверх, y — от середины карточки вбок, z — толщина (так её складывает fold.js). */
function halfQuaternion(sign) {
  // x -> +Y (вверх), y -> sign * +Z родителя, z = x × y
  const X = new THREE.Vector3(0, 1, 0), Y = new THREE.Vector3(0, 0, sign), Z = new THREE.Vector3().crossVectors(X, Y);
  return new THREE.Quaternion().setFromRotationMatrix(_m.makeBasis(X, Y, Z));
}

/**
 * Петля с карточкой. piece: { s: место, name, x, z, h, ry (градусы), cross, back (true — ложится назад), layer, delay }.
 */
function flap(piece, world, at, material) {
  const sprite = world.sprites[piece.s];
  if (!sprite) throw new Error('нет места ' + piece.s);
  const hinge = new THREE.Object3D();
  hinge.name = piece.name;
  const lay = piece.back ? -1 : 1;
  hinge.userData = { hinge: true, foldAngle: lay * (Math.PI / 2 - 0.012), delay: piece.delay, layer: piece.layer };
  hinge.position.set(piece.x, LAYER_STEP * (piece.layer + 1), piece.z);
  hinge.rotation.y = THREE.MathUtils.degToRad(piece.ry || 0);
  const { geometry, width } = PUFF && piece.puff !== 0 ? puffGeometry(sprite, at, piece.h, piece.puff) : cardGeometry(sprite, at, piece.h);
  const card = new THREE.Mesh(geometry, material);
  card.name = piece.name + '_card';
  hinge.add(card);
  if (piece.cross && !PUFF) {
    for (const [sign, keep, suffix] of [[1, 1, '_xf'], [-1, -1, '_xb']]) {
      const half = new THREE.Object3D();
      half.name = piece.name + suffix;
      half.userData = { hinge: true, foldAngle: Math.PI / 2, delay: piece.delay, layer: piece.layer };
      half.quaternion.copy(halfQuaternion(sign));
      half.position.set(0, 0, sign * T * 0.575);
      const poly = clipU(sprite.outline, 0.5, keep);
      // u -> вбок от середины, v -> вверх: местная x = высота, y = расстояние от середины
      const hg = cardGeometry(sprite, at, piece.h, (u, v) => [v * piece.h, Math.abs(u - 0.5) * width], poly);
      const m = new THREE.Mesh(hg.geometry, material);
      m.name = half.name + '_card';
      half.add(m);
      hinge.add(half);
    }
  }
  return hinge;
}

/**
 * Прототип плитки мира: земля исходной плитки `ground` и карточки recipe.pieces.
 * @param assets загрузчик (src/assets/loader.js): земля берётся у его прототипа
 */
export function buildTile(id, recipe, world, at, assets) {
  const src = assets.getTilePrototype(recipe.ground);
  const base = src.getObjectByName('base');
  const root = new THREE.Group();
  root.name = id;
  root.userData.model = id;
  const b = base.clone(true);
  b.name = 'base';
  root.add(b);
  const material = assets.materials.paper;
  // раньше встают большие (delay ближе к 1), сверху в сложенном виде — мелкие (layer больше)
  const pieces = recipe.pieces.map((p, i) => ({ ...p, name: p.name || p.s + '_' + i }));
  const order = pieces.slice().sort((a, b2) => b2.h - a.h);
  order.forEach((p, i) => { p.layer = p.layer ?? i; p.delay = p.delay ?? (order.length > 1 ? 1 - i / (order.length - 1) : 1); });
  for (const p of pieces) {
    const f = flap(p, world, at, material);
    f.traverse((o) => { if (o.isMesh) { o.castShadow = true; o.receiveShadow = true; } });
    root.add(f);
  }
  root.updateMatrixWorld(true);
  return root;
}
