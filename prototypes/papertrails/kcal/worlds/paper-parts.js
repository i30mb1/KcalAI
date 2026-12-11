// KcalAI: детали объёмных бумажных поделок (kcal/worlds/solids.js, buildings.js) — плоские грани цветной бумаги:
// у каждой грани своя нормаль (видно сгибы), цвет — в вершинах.
import * as THREE from 'three';

export const TAU = Math.PI * 2;

/** Деталь цвета color из геометрии geo: без индексов, нормали граней, наружу. */
export function paint(geo, color) {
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
export function outward(g) {
  const p = g.getAttribute('position'), nr = g.getAttribute('normal');
  let s = 0;
  for (let i = 0; i < p.count; i++) s += nr.getX(i) * p.getX(i) + nr.getZ(i) * p.getZ(i);
  if (s >= 0) return g;
  const a = p.array;
  for (let i = 0; i < p.count; i += 3) for (let k = 0; k < 3; k++) { const t = a[(i + 1) * 3 + k]; a[(i + 1) * 3 + k] = a[(i + 2) * 3 + k]; a[(i + 2) * 3 + k] = t; }
  g.computeVertexNormals();
  return g;
}

export const at = (g, x = 0, y = 0, z = 0, ry = 0, rx = 0, rz = 0) => {
  if (rx) g.rotateX(rx);
  if (rz) g.rotateZ(rz);
  if (ry) g.rotateY(ry);
  return g.translate(x, y, z);
};

/** Тело вращения по профилю [[r, y]...] снизу вверх; colors — клинья по очереди (тыква, арбуз, шатёр). */
export function lathe(profile, segs, colors, phi = 0) {
  const pts = profile.map(([r, y]) => new THREE.Vector2(Math.max(r, 0.0001), y));
  const cs = Array.isArray(colors) ? colors : [colors];
  if (cs.length === 1) return [outward(paint(new THREE.LatheGeometry(pts, segs, phi), cs[0]))];
  return Array.from({ length: segs }, (_, i) => outward(paint(new THREE.LatheGeometry(pts, 1, phi + (i / segs) * TAU, TAU / segs), cs[i % cs.length])));
}
/** Пояса тела вращения разными цветами: bands = [[профиль, цвет]...]. */
export const bands = (list, segs) => list.flatMap(([p, c]) => lathe(p, segs, c));
export const box = (w, h, d, color) => paint(new THREE.BoxGeometry(w, h, d), color);
export const cyl = (rt, rb, h, segs, color) => paint(new THREE.CylinderGeometry(rt, rb, h, segs), color);
export const cone = (r, h, segs, color) => paint(new THREE.ConeGeometry(r, h, segs), color);
export const ball = (r, color, detail = 0) => paint(new THREE.IcosahedronGeometry(r, detail), color);
