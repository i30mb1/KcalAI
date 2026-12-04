// KcalAI: кукольный домик — пол комнаты внутри домов атласа. Когда герой рядом, передний скат крыши откидывается
// назад (src/world/fold.js setLid, src/world/world.js W.lid), и сверху видно комнату: спальню с котом, кухню, гостиную,
// кладовую (art-src/ogorod/rooms-1.jpg, места room_1..4 атласа огорода).
//
// Пол — плоская карточка внутри коробки дома у карниза (комната на чердаке: с земли её закрыли бы стены — камера
// смотрит сверху наискось), ребёнок петли фасада (растёт и поворачивается вместе с домом). Пока крыша закрыта, пол
// сжат в точку: дом складывается фасадом, и пол встал бы из него стоймя.
import * as THREE from 'three';
import { MODELS } from '../../src/core/models.js';

const ROOF_RX = /^((?:house|cottage|cabin|manor)(?:_[a-z])?)_roof_f$/;
const ROOMS = ['room_1', 'room_2', 'room_3', 'room_4'];
const INSET = 0.025; // от стен внутрь: пол не просвечивает сквозь стены
const BELOW_EAVES = 0.05; // ниже карниза

const _v = new THREE.Vector3();
const _inv = new THREE.Matrix4();

/** Пол в каждом доме каждой плитки из tiles.glb. world — атлас огорода (meta), at — его место в листе видов. */
export function installRooms(assets, world, at) {
  let n = 0;
  for (const id of Object.keys(MODELS)) {
    if (MODELS[id].kcal) continue;
    let proto;
    try { proto = assets.getTilePrototype(id); } catch { continue; }
    proto.updateMatrixWorld(true);
    const roofs = [];
    proto.traverse((o) => { if (ROOF_RX.test(String(o.name).replace(/^.*__/, ''))) roofs.push(o); });
    for (const roof of roofs) {
      const front = roof.parent;
      const base = ROOF_RX.exec(String(roof.name).replace(/^.*__/, ''))[1];
      const prefix = String(roof.name).includes('__') ? String(roof.name).replace(/__.*$/, '') + '__' : '';
      const room = floorFor(front, roof, world.sprites[ROOMS[(hashStr(id + base) >>> 0) % ROOMS.length]], at, assets);
      if (!room) continue;
      room.name = prefix + base + '_room';
      front.add(room);
      n++;
    }
    proto.updateMatrixWorld(true);
  }
  if (n) console.info(`[kcal] кукольные домики: ${n} комнат`);
}

/** Пол по стенам дома: прямоугольник в плане фасада (вдоль фасада и вглубь), в системе петли фасада. */
function floorFor(front, roof, sprite, at, assets) {
  if (!sprite) return null;
  // точки низа стен и фасада (без крыши) — в системе плитки
  const pts = [];
  let eaves = Infinity; // карниз: самый низкий верх среди стен и фасада (стенки с фронтоном выше)
  front.traverse((o) => {
    if (!o.isMesh || isUnder(o, roof)) return;
    o.geometry.computeBoundingBox();
    const bb = o.geometry.boundingBox.clone().applyMatrix4(o.matrixWorld);
    if (bb.max.y - bb.min.y > 0.25) eaves = Math.min(eaves, bb.max.y);
    const pos = o.geometry.getAttribute('position');
    for (let i = 0; i < pos.count; i++) {
      _v.fromBufferAttribute(pos, i).applyMatrix4(o.matrixWorld);
      if (_v.y < 0.08) pts.push([_v.x, _v.z]);
    }
  });
  if (pts.length < 4 || !Number.isFinite(eaves)) return null;
  const y = eaves - BELOW_EAVES;
  // направление фасада: главная ось точек низа (фасад и задняя стена длиннее боковых — дом шире, чем глубже, и наоборот:
  // оси равноправны, прямоугольник всё равно один)
  let mx = 0, mz = 0;
  for (const [x, z] of pts) { mx += x; mz += z; }
  mx /= pts.length; mz /= pts.length;
  let sxx = 0, sxz = 0, szz = 0;
  for (const [x, z] of pts) { const dx = x - mx, dz = z - mz; sxx += dx * dx; sxz += dx * dz; szz += dz * dz; }
  const ang = 0.5 * Math.atan2(2 * sxz, sxx - szz);
  const ux = Math.cos(ang), uz = Math.sin(ang), nx = -uz, nz = ux;
  let u0 = Infinity, u1 = -Infinity, n0 = Infinity, n1 = -Infinity;
  for (const [x, z] of pts) {
    const u = (x - mx) * ux + (z - mz) * uz, w = (x - mx) * nx + (z - mz) * nz;
    u0 = Math.min(u0, u); u1 = Math.max(u1, u); n0 = Math.min(n0, w); n1 = Math.max(n1, w);
  }
  u0 += INSET; u1 -= INSET; n0 += INSET; n1 -= INSET;
  if (u1 - u0 < 0.05 || n1 - n0 < 0.05) return null;
  // длинная сторона пола — по длинной стороне печати
  const swap = (n1 - n0) > (u1 - u0);
  const corner = (a, b) => new THREE.Vector3(mx + ux * a + nx * b, y, mz + uz * a + nz * b);
  const quad = [corner(u0, n0), corner(u1, n0), corner(u1, n1), corner(u0, n1)];
  const uvq = swap ? [[0, 0], [0, 1], [1, 1], [1, 0]] : [[0, 0], [1, 0], [1, 1], [0, 1]];
  _inv.copy(front.matrixWorld).invert();
  const [rx, ry, rw, rh] = sprite.rect;
  const pos = [], nrm = [], uv = [], uv1 = [], col = [];
  const up = new THREE.Vector3(0, 1, 0).transformDirection(_inv);
  quad.forEach((p, k) => {
    p.applyMatrix4(_inv);
    pos.push(p.x, p.y, p.z); nrm.push(up.x, up.y, up.z); uv.push(p.x * 2.6, p.z * 2.6);
    const [u, v] = uvq[k];
    const e = 0.01; // край печати — кремовая кайма листа: чуть внутрь
    uv1.push(2 + (at.x + rx + (e + u * (1 - 2 * e)) * rw) / at.W, (at.y + ry + (1 - (e + v * (1 - 2 * e))) * rh) / at.H);
    col.push(1, 1, 1, 1);
  });
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3));
  g.setAttribute('normal', new THREE.Float32BufferAttribute(nrm, 3));
  g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setAttribute('uv1', new THREE.Float32BufferAttribute(uv1, 2));
  g.setAttribute('color', new THREE.Float32BufferAttribute(col, 4));
  // лицом вверх с обеих сторон обхода: какой бы ни вышла система петли
  g.setIndex([0, 1, 2, 0, 2, 3, 0, 2, 1, 0, 3, 2]);
  g.computeBoundingBox(); g.computeBoundingSphere();
  const m = new THREE.Mesh(g, assets.materials.paper);
  m.receiveShadow = true;
  m.scale.setScalar(1e-4); // крыша закрыта — пола нет (fold.setLid)
  return m;
}

function isUnder(o, top) {
  for (let p = o; p; p = p.parent) if (p === top) return true;
  return false;
}

function hashStr(s) {
  let h = 2166136261;
  for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
  return h;
}
