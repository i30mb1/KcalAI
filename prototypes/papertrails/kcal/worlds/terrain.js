// KcalAI: рельеф мира дня — бугры земли, как папье-маше: сетка-подушка цвета земли плитки, края плавно сходят в
// землю (kcal/worlds/kit.js bumpHeight — форма; вещи на бугре стоят на его высоте). С inner — вал-кольцо вокруг
// пруда: вода остаётся внизу, в низине. Бугор не складывается: встаёт с плиткой, как лежачие печати.
import * as THREE from 'three';
import { bumpHeight } from './kit.js';

const RINGS = 14, SEG = 40;

/**
 * Бугор piece = { bump: { rx, rz, a, height, inner }, x, z } цвета земли tint (цвет вершин земли плитки):
 * печати нет (uv1 = -1, как у торца карточки), только волокно бумаги.
 */
export function buildBump(piece, material, layerY, tint) {
  const B = { ...piece.bump, x: 0, z: 0 };
  const c = Math.cos(B.a || 0), s = Math.sin(B.a || 0);
  const q0 = B.inner || 0;
  const pos = [], uv = [], uv1 = [], col = [], idx = [];
  const ox = Math.random() * 7, oy = Math.random() * 7;
  const put = (ex, ez) => {
    const x = ex * c + ez * s, z = -ex * s + ez * c; // эллипс в своих осях -> плитка
    pos.push(x, bumpHeight(B, x, z) + 0.002, z);
    uv.push(ox + x * 2.6, oy + z * 2.6); uv1.push(-2, -1); // -2: без печати и без перекраски зоны (src/world/world.js)
    col.push(tint[0], tint[1], tint[2], 1);
  };
  // кольца от inner (или от вершины) до края
  const first = q0 > 0 ? 0 : 1;
  if (!q0) put(0, 0);
  for (let r = first; r <= RINGS; r++) for (let k = 0; k < SEG; k++) {
    const t = (k / SEG) * Math.PI * 2, q = q0 + (1 - q0) * (r / RINGS);
    put(Math.cos(t) * B.rx * q, Math.sin(t) * B.rz * q);
  }
  const ring = (r, k) => (q0 ? 0 : 1) + (r - first) * SEG + (k % SEG);
  if (!q0) for (let k = 0; k < SEG; k++) idx.push(0, ring(1, k + 1), ring(1, k));
  for (let r = first; r < RINGS; r++) for (let k = 0; k < SEG; k++) {
    const a = ring(r, k), b = ring(r, k + 1), d = ring(r + 1, k + 1), e = ring(r + 1, k);
    idx.push(a, b, d, a, d, e);
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setAttribute('uv1', new THREE.Float32BufferAttribute(uv1, 2));
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 4));
  g.setIndex(idx);
  g.computeVertexNormals();
  g.computeBoundingBox(); g.computeBoundingSphere();
  const h = new THREE.Object3D();
  h.name = piece.name;
  h.userData = { hinge: true, foldAngle: 0, delay: piece.delay, layer: piece.layer };
  h.position.set(piece.x, layerY, piece.z);
  const m = new THREE.Mesh(g, material);
  m.name = piece.name + '_card';
  m.receiveShadow = true;
  h.add(m);
  return [h];
}
