// KcalAI: плитки мира дня собираются кодом — не из tiles.glb. Каждая плитка — земля (`base`, взята у исходной плитки
// с теми же гнёздами: луг, дорога) и стоячие карточки, вырезанные по контуру своего рисунка из атласа мира
// (tools/pack-world.py). Устройство — как у плиток из Blender: петля (`hinge`, foldAngle, delay, layer) с карточкой,
// у высоких — крестовина из двух половинок (_xf, _xb), которые складываются к карточке (src/world/fold.js).
//
// Печать карточки — из листа видов (kcal/skins.js): координаты печати сдвинуты на +2 по u, это метка «лист видов
// напрямую» для шейдера плиток (src/world/world.js). Торец карточки — цвет `tone` места.
import * as THREE from 'three';
import { buildHouse } from './house.js';
import { buildBump } from './terrain.js';
import { buildSolid, isSolid } from './solids.js';
import { biomeTintUniforms } from '../../src/world/book.js';
import { BIOME_INDEX } from '../../src/core/biomes.js';
import { MODELS } from '../../src/core/models.js';

const T = 0.016;        // толщина карточки (как в tiles.glb)
const FIBRE = 2.6;      // волокно бумаги: координаты uv на единицу мира
const LAYER_STEP = 0.004;
const MAX_LAYER = 5;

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

/** Карточка мельницы с крыльями sails = { s, h, v } (середина крыльев — на доле v высоты башни) на 0.024 перед ней. */
function withSails(tower, piece, world, at) {
  const sp = world.sprites[piece.sails.s];
  if (!sp) throw new Error('нет места ' + piece.sails.s);
  const sails = cardGeometry(sp, at, piece.sails.h).geometry;
  sails.translate(0, piece.sails.v * piece.h - piece.sails.h / 2, 0.024);
  const g = new THREE.BufferGeometry();
  const n0 = tower.getAttribute('position').count;
  for (const name of ['position', 'normal', 'uv', 'uv1', 'color']) {
    const a = tower.getAttribute(name), b = sails.getAttribute(name);
    const arr = new Float32Array(a.array.length + b.array.length);
    arr.set(a.array); arr.set(b.array, a.array.length);
    g.setAttribute(name, new THREE.BufferAttribute(arr, a.itemSize));
  }
  g.setIndex([...tower.getIndex().array, ...Array.from(sails.getIndex().array, (i) => i + n0)]);
  g.computeBoundingBox(); g.computeBoundingSphere();
  return g;
}

const _m = new THREE.Matrix4();
/** Половинка крестовины: местная x — вверх, y — от середины карточки вбок, z — толщина (так её складывает fold.js). */
function halfQuaternion(sign) {
  // x -> +Y (вверх), y -> sign * +Z родителя, z = x × y
  const X = new THREE.Vector3(0, 1, 0), Y = new THREE.Vector3(0, 0, sign), Z = new THREE.Vector3().crossVectors(X, Y);
  return new THREE.Quaternion().setFromRotationMatrix(_m.makeBasis(X, Y, Z));
}

/**
 * Петля с карточкой. piece: { s: место, name, x, z, h, ry (градусы), cross, back (true — ложится назад), layer, delay,
 * flat, y, w }. flat — карточка лежит на земле (печать земли: грядка), h — её глубина, x/z — середина (мир ставит лежачую
 * карточку серединой на петлю); не складывается. y — над землёй (растения на грядке-коробе), w — ширина вместо
 * пропорции рисунка (доска растянута на длину короба).
 */
function flap(piece, world, at, material) {
  const sprite = world.sprites[piece.s];
  if (!sprite) throw new Error('нет места ' + piece.s);
  const hinge = new THREE.Object3D();
  hinge.name = piece.name;
  const lay = piece.back ? -1 : 1;
  hinge.userData = { hinge: true, foldAngle: piece.flat ? 0 : lay * (Math.PI / 2 - 0.012), delay: piece.delay, layer: piece.layer };
  // слои сложенных карточек: выше — мельче. Слоёв в плитке огорода десятки, а петля стоящей карточки на высоте слоя —
  // без потолка мелочь повисла бы над землёй (50 слоёв * 0.004 = 0.2); лёжа мелкие карточки почти не перекрываются.
  hinge.position.set(piece.x, LAYER_STEP * (Math.min(piece.layer, MAX_LAYER) + 1) + (piece.y || 0), piece.z);
  // лёжа: сначала положить лицом вверх (x), потом повернуть (y)
  if (piece.flat) hinge.rotation.set(-Math.PI / 2, THREE.MathUtils.degToRad(piece.ry || 0), 0, 'YXZ');
  else hinge.rotation.y = THREE.MathUtils.degToRad(piece.ry || 0);
  const { geometry, width } = cardGeometry(sprite, at, piece.h, piece.w ? (u, v) => [(u - 0.5) * piece.w, v * piece.h] : undefined);
  const card = new THREE.Mesh(piece.sails ? withSails(geometry, piece, world, at) : geometry, material);
  // крылья мельницы — слой перед карточкой: мир отделяет его по имени и крутит ветром (src/world/world.js spinSplit)
  card.name = piece.name + (piece.sails ? '__mill' : '_card');
  hinge.add(card);
  if (piece.cross) {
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
/**
 * Цвет земли страницы зоны biome (biomeTint ground) для вершинного цвета c: бугор рельефа — вещь плитки, а видно его
 * должно цветом земли; зональный тон на бугор не ложится (метка в terrain.js), поэтому цвет — сразу готовый.
 */
// Бугор без печати светлее земли, у которой печать травы темнит цвет: на травяных страницах темнее, чем на песке и
// снегу (подобрано по скриншотам 08.12). Плитка только одного вида печати (MODELS[id].skin) — по виду: печать Осенних
// полей (heartland, вид 0) темнее Поля.
const BUMP_SHADE = { heartland: 0.8, 'heartland:0': 0.56, blossom: 0.78, pinewood: 0.82 };
function groundColor(c, biome, skin) {
  const b = BIOME_INDEX[biome];
  if (b === undefined) return c;
  const g = biomeTintUniforms('ground').rows, k = BUMP_SHADE[`${biome}:${skin}`] ?? BUMP_SHADE[biome] ?? 0.9; // чуть темнее: верх бугра освещён ярче страницы
  return [0, 1, 2].map((i) => Math.min(1, Math.max(0, (g[b * 3 + i].x * c[0] + g[b * 3 + i].y * c[1] + g[b * 3 + i].z * c[2] + g[b * 3 + i].w) * k)));
}

export function buildTile(id, recipe, world, at, assets, biome) {
  const src = assets.getTilePrototype(recipe.ground);
  const base = src.getObjectByName('base');
  const root = new THREE.Group();
  root.name = id;
  root.userData.model = id;
  const b = base.clone(true);
  b.name = 'base';
  root.add(b);
  const material = assets.materials.paper;
  // цвет земли плитки (её углы): в него — бугры рельефа (kcal/worlds/terrain.js)
  const gc = b.geometry.getAttribute('color'), tint = groundColor(gc ? [gc.getX(0), gc.getY(0), gc.getZ(0)] : [0.5, 0.49, 0.25], biome, MODELS[id] && MODELS[id].skin);
  // раньше встают большие (delay ближе к 1), сверху в сложенном виде — мелкие (layer больше)
  const pieces = recipe.pieces.map((p, i) => ({ ...p, name: p.name || p.s + '_' + i }));
  const order = pieces.slice().sort((a, b2) => b2.h - a.h);
  order.forEach((p, i) => { p.layer = p.layer ?? i; p.delay = p.delay ?? (order.length > 1 ? 1 - i / (order.length - 1) : 1); });
  for (const p of pieces) {
    const ly = LAYER_STEP * (Math.min(p.layer, MAX_LAYER) + 1);
    const fs = p.house ? buildHouse(p, world, at, material, ly) : p.bump ? buildBump(p, material, ly, tint)
      : isSolid(p.s) ? buildSolid(p, material, ly) : [flap(p, world, at, material)];
    for (const f of fs) {
      f.traverse((o) => { if (o.isMesh) { o.castShadow = true; o.receiveShadow = true; } });
      root.add(f);
    }
  }
  root.updateMatrixWorld(true);
  return root;
}
