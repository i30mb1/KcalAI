// Проба: огород из настоящих объёмных войлочных фигур, собранных кодом (не картинки). Войлок — это простые пухлые
// формы + материал (ворс, мягкий отблеск) + свет (контровое солнце, дымка, размытие). Цель — target-2.jpg.
import * as THREE from 'three';
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js';

const Q = new URLSearchParams(location.search);
const NIGHT = Q.has('night');
const STILL = Q.has('still');

// ---------------------------------------------------------------- рендер
const renderer = new THREE.WebGLRenderer({ antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = NIGHT ? 1.1 : 1.05;
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
document.body.appendChild(renderer.domElement);

const scene = new THREE.Scene();
const SKY = NIGHT ? new THREE.Color('#1b2448') : new THREE.Color('#f0c48a');
scene.background = SKY;
scene.fog = new THREE.Fog(NIGHT ? '#1e2a50' : '#eec08a', 7, 24);
const camera = new THREE.PerspectiveCamera(30, 1, 0.1, 80);

// ---------------------------------------------------------------- войлок
let seed = 7;
const rnd = () => ((seed = (seed * 16807) % 2147483647) - 1) / 2147483646;
const R = (a, b) => a + (b - a) * rnd();

/** Ворс: короткие светлые и тёмные волоски вразнобой -> карта нормалей (мелкая шершавость) и карта тона. */
function fibreMaps() {
  const S = 512;
  const cv = document.createElement('canvas'); cv.width = cv.height = S;
  const g = cv.getContext('2d');
  g.fillStyle = '#808080'; g.fillRect(0, 0, S, S);
  for (let i = 0; i < 26000; i++) {
    const x = R(0, S), y = R(0, S), a = R(0, Math.PI * 2), l = R(3, 11);
    const v = R(0, 1) < 0.5 ? R(40, 110) : R(150, 225);
    g.strokeStyle = `rgba(${v},${v},${v},${R(0.15, 0.5)})`; g.lineWidth = R(0.5, 1.3);
    g.beginPath(); g.moveTo(x, y); g.lineTo(x + Math.cos(a) * l, y + Math.sin(a) * l); g.stroke();
  }
  const src = g.getImageData(0, 0, S, S).data;
  const h = (x, y) => src[(((y + S) % S) * S + ((x + S) % S)) * 4] / 255;
  const nrm = new Uint8Array(S * S * 4);
  for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) {
    const dx = (h(x + 1, y) - h(x - 1, y)) * 2.2, dy = (h(x, y + 1) - h(x, y - 1)) * 2.2;
    const L = Math.hypot(dx, dy, 1), i = (y * S + x) * 4;
    nrm[i] = (-dx / L * 0.5 + 0.5) * 255; nrm[i + 1] = (-dy / L * 0.5 + 0.5) * 255; nrm[i + 2] = (1 / L * 0.5 + 0.5) * 255; nrm[i + 3] = 255;
  }
  const normal = new THREE.DataTexture(nrm, S, S); normal.wrapS = normal.wrapT = THREE.RepeatWrapping; normal.generateMipmaps = true;
  normal.minFilter = THREE.LinearMipmapLinearFilter; normal.needsUpdate = true;
  const cc = document.createElement('canvas'); cc.width = cc.height = S;
  const q = cc.getContext('2d'); q.fillStyle = '#e6e6e6'; q.fillRect(0, 0, S, S);
  for (let i = 0; i < 260; i++) { const r = R(10, 40); const v = R(205, 255); q.fillStyle = `rgba(${v},${v},${v},0.35)`; q.beginPath(); q.arc(R(0, S), R(0, S), r, 0, 7); q.fill(); }
  for (let i = 0; i < 30000; i++) {
    const x = R(0, S), y = R(0, S), a = R(0, Math.PI * 2), l = R(3, 10), v = R(0, 1) < 0.5 ? R(160, 200) : R(235, 255);
    q.strokeStyle = `rgba(${v},${v},${v},${R(0.2, 0.6)})`; q.lineWidth = R(0.6, 1.4);
    q.beginPath(); q.moveTo(x, y); q.lineTo(x + Math.cos(a) * l, y + Math.sin(a) * l); q.stroke();
  }
  const mottle = new THREE.CanvasTexture(cc); mottle.wrapS = mottle.wrapT = THREE.RepeatWrapping; mottle.colorSpace = THREE.SRGBColorSpace;
  const tone = new THREE.CanvasTexture(cv); tone.wrapS = tone.wrapT = THREE.RepeatWrapping; tone.colorSpace = THREE.NoColorSpace;
  return { normal, tone, mottle };
}
const FIB = fibreMaps();

const mats = new Map();
/** Войлок цвета [hex]: шероховатый, с мягким отблеском ворса по краю (sheen) и мелкой шершавостью. */
function felt(hex, opts = {}) {
  const key = hex + JSON.stringify(opts);
  if (mats.has(key)) return mats.get(key);
  const c = new THREE.Color(hex);
  const m = new THREE.MeshPhysicalMaterial({
    color: c, roughness: 0.92, metalness: 0,
    sheen: 1, sheenRoughness: 0.45, sheenColor: c.clone().lerp(new THREE.Color('#fff4dc'), 0.55),
    map: FIB.mottle, normalMap: FIB.normal, normalScale: new THREE.Vector2(1.3, 1.3),
    roughnessMap: FIB.tone, side: opts.side || THREE.FrontSide,
    emissive: opts.glow ? new THREE.Color(opts.glow) : new THREE.Color(0), emissiveIntensity: opts.glow ? (NIGHT ? 3.2 : 1.2) : 0,
  });
  // ворсистая кайма: волоски по силуэту ловят свет — край фигуры светлее и мягче (так читается войлок)
  m.onBeforeCompile = (sh) => {
    sh.fragmentShader = sh.fragmentShader.replace('#include <opaque_fragment>',
      'float fz = pow(1.0 - saturate(abs(dot(normal, normalize(vViewPosition)))), 2.2);\n' +
      'outgoingLight = mix(outgoingLight, diffuseColor.rgb * 0.55 + outgoingLight * 0.6, fz * 0.55);\n' +
      '#include <opaque_fragment>');
  };
  mats.set(key, m);
  return m;
}
/** Мировые координаты ворса: один размер волокна на всех фигурах (repeat по размеру фигуры). */
function fuzzUV(geo, scale = 1.4) {
  const p = geo.attributes.position, n = geo.attributes.normal;
  const uv = new Float32Array(p.count * 2);
  for (let i = 0; i < p.count; i++) {
    const ax = Math.abs(n.getX(i)), ay = Math.abs(n.getY(i));
    const [u, v] = ax > 0.6 ? [p.getZ(i), p.getY(i)] : ay > 0.6 ? [p.getX(i), p.getZ(i)] : [p.getX(i) + p.getZ(i), p.getY(i)];
    uv[i * 2] = u * scale; uv[i * 2 + 1] = v * scale;
  }
  geo.setAttribute('uv', new THREE.BufferAttribute(uv, 2));
  return geo;
}
function mesh(geo, mat, parent, shadow = true) {
  if (!geo.attributes.normal) geo.computeVertexNormals();
  fuzzUV(geo);
  const m = new THREE.Mesh(geo, mat);
  m.castShadow = shadow; m.receiveShadow = true;
  if (parent) parent.add(m);
  return m;
}
/** Пухлая лепёшка по контуру (дверь, окно, лист, заплатка): выдавленная фигура со скруглённым краем. */
function puffShape(shape, depth, bevel) {
  const g = new THREE.ExtrudeGeometry(shape, { depth, bevelEnabled: true, bevelThickness: bevel, bevelSize: bevel, bevelSegments: 4, curveSegments: 24 });
  g.translate(0, 0, -depth / 2);
  return g;
}
function blob(r, n, wob, s = 0) {
  const sh = new THREE.Shape();
  for (let i = 0; i <= 48; i++) {
    const a = (i / 48) * Math.PI * 2;
    const k = 1 + wob * (Math.sin(a * n + s) * 0.6 + Math.sin(a * (n + 3) + s * 2) * 0.4);
    const x = Math.cos(a) * r * k, y = Math.sin(a) * r * k;
    i ? sh.lineTo(x, y) : sh.moveTo(x, y);
  }
  return sh;
}
/** Стёжки: короткие кремовые палочки вдоль кривой. */
function stitches(curve, n, parent, color = '#f6e7c8', len = 0.035, r = 0.006) {
  const g = new THREE.CapsuleGeometry(r, len, 2, 6);
  const m = new THREE.InstancedMesh(g, felt(color), n);
  const q = new THREE.Quaternion(), up = new THREE.Vector3(0, 1, 0), M = new THREE.Matrix4();
  for (let i = 0; i < n; i++) {
    const t = (i + 0.5) / n, p = curve.getPointAt(t), d = curve.getTangentAt(t);
    q.setFromUnitVectors(up, d);
    m.setMatrixAt(i, M.compose(p, q, new THREE.Vector3(1, 1, 1)));
  }
  m.castShadow = false; m.receiveShadow = true;
  parent.add(m);
  return m;
}

// ---------------------------------------------------------------- фигуры
/** Тыква: шар с дольками, примятая сверху ямкой; дольки прошиты. */
function pumpkin(r, color = '#e8792b', ribs = 9) {
  const grp = new THREE.Group();
  const g = new THREE.SphereGeometry(r, 72, 40);
  const p = g.attributes.position, v = new THREE.Vector3();
  for (let i = 0; i < p.count; i++) {
    v.fromBufferAttribute(p, i);
    const th = Math.atan2(v.z, v.x), lat = v.y / r;
    const rib = 1 - 0.07 * Math.pow(Math.abs(Math.cos(th * ribs / 2)), 0.6) * (1 - lat * lat);
    v.x *= rib; v.z *= rib; v.y *= 0.78;
    if (lat > 0.75) v.y -= (lat - 0.75) * r * 0.9; // ямка у хвостика
    p.setXYZ(i, v.x, v.y, v.z);
  }
  g.computeVertexNormals();
  mesh(g, felt(color), grp).position.y = r * 0.74;
  for (let k = 0; k < ribs; k++) { // швы между дольками
    const th = (k / ribs) * Math.PI * 2 + Math.PI / ribs;
    const pts = [];
    for (let j = 1; j < 14; j++) {
      const lat = -0.92 + (j / 14) * 1.62, c = Math.sqrt(1 - lat * lat) * r * 0.94;
      pts.push(new THREE.Vector3(Math.cos(th) * c, r * 0.74 + lat * r * 0.78, Math.sin(th) * c));
    }
    stitches(new THREE.CatmullRomCurve3(pts), 16, grp, '#f3b46a', 0.03, 0.005);
  }
  const stem = mesh(new THREE.CylinderGeometry(r * 0.07, r * 0.11, r * 0.32, 10), felt('#6b7a35'), grp);
  stem.position.y = r * 1.42; stem.rotation.z = 0.25;
  return grp;
}
/** Тыквенный домик: тыква, круглая дверь, тёплые окна, труба. */
function pumpkinHouse(r) {
  const h = pumpkin(r);
  const door = new THREE.Shape(); door.moveTo(-0.22, 0); door.lineTo(-0.22, 0.32); door.absarc(0, 0.32, 0.22, Math.PI, 0, true); door.lineTo(0.22, 0); door.lineTo(-0.22, 0);
  const dm = mesh(puffShape(door, 0.03, 0.025).scale(r, r, r), felt('#3f86a0'), h);
  dm.position.set(0, r * 0.02, r * 0.93); dm.rotation.x = -0.05;
  const knob = mesh(new THREE.SphereGeometry(r * 0.025, 10, 8), felt('#e9c25a'), dm); knob.position.set(r * 0.12, r * 0.25, 0.03);
  for (const [x, y] of [[-0.45, 0.62], [0.45, 0.62]]) {
    const frame = mesh(puffShape(blob(0.13, 4, 0.03), 0.02, 0.02).scale(r, r, r), felt('#6b4a2b'), h);
    const a = Math.asin(x * 0.9);
    frame.position.set(Math.sin(a) * r * 0.95, r * y, Math.cos(a) * r * 0.86); frame.rotation.y = a;
    const pane = mesh(puffShape(blob(0.095, 4, 0.03), 0.02, 0.012).scale(r, r, r), felt('#ffd88a', { glow: '#ffb347' }), frame, false);
    pane.position.z = 0.03;
  }
  const ch = mesh(new THREE.CylinderGeometry(r * 0.09, r * 0.11, r * 0.4, 12), felt('#8c5a3a'), h);
  ch.position.set(r * 0.42, r * 1.28, -r * 0.2);
  return h;
}
/** Кочан капусты: плотная сердцевина и раскрытые листья-чашки, прожилки стежками. */
function cabbage(r) {
  const grp = new THREE.Group();
  mesh(new THREE.SphereGeometry(r * 0.62, 40, 24), felt('#b9d77e'), grp).position.y = r * 0.6;
  const n = 9;
  for (let i = 0; i < n; i++) {
    const a = (i / n) * Math.PI * 2 + R(-0.1, 0.1);
    const lg = new THREE.SphereGeometry(r * R(0.78, 0.95), 24, 16, 0, Math.PI * 0.75, Math.PI * 0.12, Math.PI * 0.5);
    lg.translate(0, 0, 0);
    const lf = mesh(lg, felt(i % 2 ? '#7fae4f' : '#90bd5c', { side: THREE.DoubleSide }), grp);
    lf.position.set(Math.cos(a) * r * 0.12, r * 0.55, Math.sin(a) * r * 0.12);
    lf.rotation.set(R(-0.25, -0.05), -a + Math.PI * 0.35, R(-0.12, 0.12));
    lf.scale.y = 1.15;
  }
  return grp;
}
/** Лист (сердечко или вытянутый) — пухлая лепёшка с центральной жилкой-стежками. */
function leaf(len, wid, color, parent) {
  const s = new THREE.Shape();
  s.moveTo(0, 0); s.bezierCurveTo(wid, len * 0.2, wid * 0.9, len * 0.75, 0, len); s.bezierCurveTo(-wid * 0.9, len * 0.75, -wid, len * 0.2, 0, 0);
  const m = mesh(puffShape(s, 0.006, Math.min(0.012, wid * 0.15)), felt(color, { side: THREE.DoubleSide }), parent);
  stitches(new THREE.LineCurve3(new THREE.Vector3(0, len * 0.08, 0.012), new THREE.Vector3(0, len * 0.85, 0.012)), Math.max(3, Math.round(len * 18)), m, '#d9e8a8', 0.02, 0.004);
  return m;
}
/** Морковь-великан: оранжевый конус с кольцами, торчит из земли, сверху — пучок перистых листьев. */
function carrot(h) {
  const grp = new THREE.Group();
  const prof = [];
  for (let i = 0; i <= 16; i++) { const t = i / 16; prof.push(new THREE.Vector2(h * 0.17 * Math.pow(t, 0.65) * (1 + 0.04 * Math.sin(t * 40)), h * t)); }
  mesh(new THREE.LatheGeometry(prof, 28), felt('#ee7d2a'), grp).position.y = -h * 0.35;
  for (let i = 0; i < 6; i++) {
    const st = new THREE.Group(); grp.add(st);
    st.position.y = h * 0.66; st.rotation.set(R(-0.5, 0.5), (i / 6) * Math.PI * 2, R(-0.6, 0.6));
    mesh(new THREE.CylinderGeometry(0.012, 0.018, h * 0.55, 6), felt('#5e8f35'), st).position.y = h * 0.27;
    for (let k = 0; k < 4; k++) {
      const l = leaf(h * 0.16, h * 0.05, k % 2 ? '#6ea43c' : '#7fb548', st);
      l.position.set(0, h * (0.22 + k * 0.1), 0); l.rotation.z = (k % 2 ? 1 : -1) * 0.9; l.rotation.y = R(-0.4, 0.4);
    }
  }
  return grp;
}
/** Кукуруза: стебель, длинные изогнутые листья-ленты, початки в обёртке. */
function corn(h) {
  const grp = new THREE.Group();
  mesh(new THREE.CylinderGeometry(0.03, 0.045, h, 8), felt('#6f9a3c'), grp).position.y = h / 2;
  for (let i = 0; i < 7; i++) {
    const L = h * R(0.35, 0.5), g = new THREE.PlaneGeometry(0.07, L, 1, 10);
    const p = g.attributes.position;
    for (let k = 0; k < p.count; k++) { const y = p.getY(k) + L / 2; p.setZ(k, -Math.pow(y / L, 2) * L * 0.45); p.setX(k, p.getX(k) * (1 - y / L * 0.7)); p.setY(k, y); }
    g.computeVertexNormals();
    const lf = mesh(g, felt(i % 2 ? '#7aa846' : '#8cba52', { side: THREE.DoubleSide }), grp);
    lf.position.y = h * (0.15 + i * 0.11); lf.rotation.set(-0.5, R(0, Math.PI * 2), 0);
  }
  for (const y of [0.55, 0.72]) {
    const cob = new THREE.Group(); grp.add(cob); cob.position.y = h * y; cob.rotation.set(0.5, R(0, 6), 0.3);
    const cb = mesh(new THREE.CapsuleGeometry(0.05, 0.14, 6, 12), felt('#f2c94c'), cob); cb.position.set(0, 0.1, 0.05);
    for (let k = 0; k < 3; k++) { const l = leaf(0.24, 0.05, '#a8c66a', cob); l.position.set(0, 0, 0.04); l.rotation.set(0, k * 2.1, (k - 1) * 0.35); }
  }
  return grp;
}
/** Подсолнух. */
function sunflower(h) {
  const grp = new THREE.Group();
  mesh(new THREE.CylinderGeometry(0.025, 0.035, h, 8), felt('#6f9a3c'), grp).position.y = h / 2;
  const head = new THREE.Group(); grp.add(head); head.position.set(0, h, 0.04); head.rotation.x = -0.35;
  mesh(new THREE.CylinderGeometry(0.12, 0.12, 0.05, 28), felt('#5b3a1f'), head).rotation.x = Math.PI / 2;
  for (let i = 0; i < 16; i++) {
    const p = mesh(new THREE.CapsuleGeometry(0.035, 0.09, 4, 8), felt('#f5c02f'), head);
    const a = (i / 16) * Math.PI * 2; p.position.set(Math.cos(a) * 0.17, Math.sin(a) * 0.17, -0.01); p.rotation.z = a - Math.PI / 2; p.scale.z = 0.35;
  }
  for (let k = 0; k < 2; k++) { const l = leaf(0.22, 0.09, '#76a442', grp); l.position.set(0, h * (0.35 + k * 0.2), 0); l.rotation.z = k ? 1.1 : -1.1; }
  return grp;
}
/** Жердь с фасолью. */
function beanPole(h) {
  const grp = new THREE.Group();
  mesh(new THREE.CylinderGeometry(0.035, 0.04, h, 10), felt('#8a6440'), grp).position.y = h / 2;
  const pts = []; for (let i = 0; i <= 40; i++) { const t = i / 40; pts.push(new THREE.Vector3(Math.cos(t * 18) * 0.06, t * h * 0.95, Math.sin(t * 18) * 0.06)); }
  const vine = new THREE.CatmullRomCurve3(pts);
  mesh(new THREE.TubeGeometry(vine, 120, 0.012, 6), felt('#5f9a3a'), grp);
  for (let i = 0; i < 9; i++) { const t = (i + 0.5) / 9, p = vine.getPointAt(t); const l = leaf(0.13, 0.07, i % 2 ? '#6fa840' : '#82b84e', grp); l.position.copy(p); l.rotation.set(R(-0.5, 0.5), t * 18, R(0.6, 1.4) * (i % 2 ? 1 : -1)); }
  return grp;
}
/** Герой: зелёное яйцо с ростками, красный ранец, фонарик. */
function hero() {
  const grp = new THREE.Group();
  const body = mesh(new THREE.SphereGeometry(0.2, 32, 24), felt('#5fae7a'), grp); body.scale.set(1, 1.25, 0.95); body.position.y = 0.38;
  for (const x of [-0.07, 0.07]) mesh(new THREE.CapsuleGeometry(0.03, 0.1, 4, 8), felt('#3d8a58'), grp).position.set(x, 0.1, 0);
  const pack = mesh(new THREE.BoxGeometry(0.2, 0.18, 0.08, 3, 3, 3), felt('#d7393a'), grp); pack.position.set(0, 0.38, -0.2);
  for (let i = 0; i < 3; i++) { const l = leaf(0.12, 0.05, '#5aa84a', grp); l.position.set((i - 1) * 0.03, 0.62, 0); l.rotation.z = (i - 1) * 0.5; }
  for (const x of [-0.07, 0.07]) mesh(new THREE.SphereGeometry(0.022, 10, 8), felt('#1d1a17'), grp).position.set(x, 0.44, 0.18);
  const lamp = mesh(new THREE.SphereGeometry(0.035, 12, 10), felt('#ffe2a0', { glow: '#ffb64a' }), grp, false); lamp.position.set(0.2, 0.25, 0.05);
  if (NIGHT) { const pl = new THREE.PointLight('#ffb050', 1.4, 2.2, 2); pl.position.copy(lamp.position); grp.add(pl); }
  return grp;
}
/** Пчела на проволочке. */
function bee() {
  const grp = new THREE.Group();
  const b = mesh(new THREE.CapsuleGeometry(0.035, 0.05, 6, 10), felt('#f2c230'), grp, false); b.rotation.z = Math.PI / 2;
  for (const x of [-0.015, 0.015]) { const s = mesh(new THREE.TorusGeometry(0.037, 0.008, 6, 16), felt('#2b2320'), grp, false); s.rotation.y = Math.PI / 2; s.position.x = x; }
  for (const z of [-1, 1]) { const w = mesh(new THREE.SphereGeometry(0.035, 12, 8), felt('#f4f1ea'), grp, false); w.scale.set(0.6, 0.25, 1); w.position.set(0, 0.04, z * 0.03); }
  return grp;
}

// ---------------------------------------------------------------- сцена
const world = new THREE.Group(); scene.add(world);
// земля: зелёный войлок и заплатки разных зелёных, пришитые стежками
mesh(new THREE.PlaneGeometry(60, 60).rotateX(-Math.PI / 2), felt('#7d9a4a'), world, false);
for (let i = 0; i < 70; i++) {
  const sh = blob(R(0.5, 1.4), Math.round(R(2, 5)), 0.15, R(0, 6));
  const g = puffShape(sh, 0.01, 0.02).rotateX(-Math.PI / 2);
  const m = mesh(g, felt(['#86a650', '#749445', '#93b15a', '#6d8d40'][i % 4]), world, false);
  m.position.set(R(-9, 9), 0.012, R(-14, 5));
}
// тропинка: лента бежевого войлока, по краям стёжки
const pathPts = [];
for (let i = 0; i <= 12; i++) pathPts.push(new THREE.Vector3(Math.sin(i * 0.7) * 0.55 + (i > 6 ? -0.4 : 0), 0.03, 4 - i * 1.5));
const path = new THREE.CatmullRomCurve3(pathPts);
function ribbon(curve, w, color, y, edge) {
  const N = 160, L = [], Rr = [];
  for (let i = 0; i <= N; i++) {
    const p = curve.getPointAt(i / N), d = curve.getTangentAt(i / N), s = new THREE.Vector3(-d.z, 0, d.x).normalize();
    const ww = w * (1 + 0.08 * Math.sin(i * 0.5));
    L.push(p.clone().addScaledVector(s, ww)); Rr.push(p.clone().addScaledVector(s, -ww));
  }
  const sh = new THREE.Shape(); sh.moveTo(L[0].x, -L[0].z);
  for (const p of L) sh.lineTo(p.x, -p.z);
  for (const p of Rr.slice().reverse()) sh.lineTo(p.x, -p.z);
  const g = puffShape(sh, 0.012, 0.02).rotateX(-Math.PI / 2);
  const m = mesh(g, felt(color), world, false); m.position.y = y;
  if (edge) for (const side of [L, Rr]) stitches(new THREE.CatmullRomCurve3(side.map((p) => p.clone().setY(y + 0.035)).filter((_, i) => i % 4 === 0)), 140, world, edge, 0.05, 0.007);
  return m;
}
ribbon(path, 0.42, '#d9b77e', 0.01, '#f5e4c0');
// ручей поперёк тропинки и мостик из досок
const streamPts = []; for (let i = 0; i <= 10; i++) streamPts.push(new THREE.Vector3(-9 + i * 1.8, 0.02, -2.2 + Math.sin(i * 0.9) * 0.5));
const stream = new THREE.CatmullRomCurve3(streamPts);
ribbon(stream, 0.38, '#4f8fbf', 0.005, null);
for (let i = 0; i < 7; i++) {
  const t = i / 7, p = stream.getPointAt(t + 0.05);
  stitches(new THREE.CatmullRomCurve3([p.clone().add(new THREE.Vector3(-0.4, 0.04, R(-0.15, 0.15))), p.clone().add(new THREE.Vector3(0, 0.04, R(-0.15, 0.15))), p.clone().add(new THREE.Vector3(0.4, 0.04, R(-0.15, 0.15)))]), 8, world, '#bfe2f2', 0.05, 0.006);
}
{
  const b = new THREE.Group(); world.add(b);
  const at = path.getPointAt(0.37); b.position.set(at.x, 0.06, -2.2 + Math.sin(5 * 0.9) * 0.0);
  for (let i = 0; i < 6; i++) { const pl = mesh(new THREE.BoxGeometry(1.05, 0.05, 0.15, 4, 1, 2), felt(i % 2 ? '#8b5e3c' : '#9a6a44'), b); pl.position.set(0, 0.03, -0.42 + i * 0.17); pl.rotation.y = R(-0.04, 0.04); }
}
// грядки: бурая земля с бороздами, рядки ростков и морковок
function bed(x, z, w, d, rows, kind) {
  const g = new THREE.Group(); world.add(g); g.position.set(x, 0, z);
  const soil = new THREE.Shape(); soil.moveTo(-w / 2, -d / 2); soil.lineTo(w / 2, -d / 2); soil.lineTo(w / 2, d / 2); soil.lineTo(-w / 2, d / 2); soil.lineTo(-w / 2, -d / 2);
  mesh(puffShape(soil, 0.06, 0.04).rotateX(-Math.PI / 2), felt('#6b4429'), g, false).position.y = 0.04;
  for (let r = 0; r < rows; r++) {
    const zz = -d / 2 + (r + 0.5) * (d / rows);
    const ridge = mesh(new THREE.CapsuleGeometry(0.06, w * 0.9, 4, 10).rotateZ(Math.PI / 2), felt('#7a4f30'), g, false); ridge.position.set(0, 0.11, zz); ridge.scale.y = 0.6;
    for (let k = 0; k < Math.floor(w / 0.32); k++) {
      const xx = -w / 2 + 0.2 + k * 0.32;
      if (kind === 'carrot') { const c = carrot(R(0.45, 0.6)); c.position.set(xx, 0.12, zz); c.rotation.y = R(0, 6); g.add(c); }
      else if (kind === 'cabbage') { const c = cabbage(R(0.16, 0.2)); c.position.set(xx, 0.1, zz); g.add(c); }
      else { const s = new THREE.Group(); s.position.set(xx, 0.13, zz); g.add(s); for (let j = 0; j < 2; j++) { const l = leaf(0.12, 0.06, '#8cc055', s); l.rotation.set(-0.3, j * Math.PI, j ? 0.5 : -0.5); } }
    }
  }
  return g;
}
bed(-2.3, 2.2, 2.4, 1.2, 3, 'carrot');
bed(2.4, 2.4, 2.2, 1.1, 3, 'sprout');
bed(-2.6, -0.6, 2.0, 1.0, 2, 'cabbage');
bed(2.5, -0.4, 2.1, 1.0, 2, 'cabbage');

// крупное: дома-тыквы, капуста с дом, морковь-пальмы, стена кукурузы и подсолнухов, жерди с фасолью
const place = (o, x, z, ry = 0, s = 1) => { o.position.set(x, 0, z); o.rotation.y = ry; o.scale.setScalar(s); world.add(o); return o; };
place(pumpkinHouse(0.8), -1.7, -3.6, 0.4);
place(pumpkinHouse(0.7), 2.3, -1.6, -0.5);
place(cabbage(0.75), -3.3, 1.0, 0.3);
place(cabbage(0.55), 3.6, 1.0, 1.2);
for (const [x, z, h] of [[1.3, -4.4, 1.6], [2.0, -5.1, 1.9], [0.9, -5.6, 1.7], [-3.4, -1.9, 1.5]]) place(carrot(h), x, z, R(0, 6));
for (let i = 0; i < 14; i++) place(corn(R(1.6, 2.2)), -4.6 + i * 0.32 + R(-0.1, 0.1), -6.2 + R(-0.3, 0.3), R(0, 6));
for (let i = 0; i < 7; i++) place(sunflower(R(1.5, 2.1)), -3.4 + i * 0.42, -5.2 + R(-0.2, 0.2), R(-0.3, 0.3));
for (const [x, z] of [[-1.0, 0.9], [3.4, -3.0], [1.1, 1.0]]) place(beanPole(R(1.4, 1.7)), x, z);
// дальние холмы-заплатки на фоне
for (let i = 0; i < 9; i++) {
  const g = puffShape(blob(R(2, 4), 2, 0.08, R(0, 6)), 0.3, 0.2);
  const m = mesh(g, felt(['#6f8c42', '#5f7d3a', '#7a9748'][i % 3]), world, false); m.position.set(-12 + i * 3, -0.8, -14 - R(0, 3)); m.scale.y = 0.6;
}
const H = place(hero(), path.getPointAt(0.33).x, path.getPointAt(0.33).z, Math.PI);
const bees = [];
for (let i = 0; i < 5; i++) { const b = bee(); world.add(b); bees.push({ b, x: R(-3, 3), z: R(-5, 1), y: R(1.0, 1.8), p: R(0, 6) }); }

// ---------------------------------------------------------------- свет
const sun = new THREE.DirectionalLight(NIGHT ? '#9fb4ff' : '#ffc27a', NIGHT ? 0.7 : 3.6);
sun.position.set(-4, NIGHT ? 6 : 3.2, -9); // контровой: из-за сцены, низко
sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048);
Object.assign(sun.shadow.camera, { left: -9, right: 9, top: 9, bottom: -9, near: 0.5, far: 30 });
sun.shadow.radius = 6; sun.shadow.bias = -0.0004; sun.shadow.normalBias = 0.02;
scene.add(sun);
const fill = new THREE.DirectionalLight(NIGHT ? '#3b4f99' : '#ffe3c2', NIGHT ? 0.35 : 0.9); fill.position.set(3, 4, 8); scene.add(fill);
scene.add(new THREE.HemisphereLight(NIGHT ? '#3a4a8a' : '#ffe2b8', NIGHT ? '#1a1a2a' : '#5b6a30', NIGHT ? 0.6 : 1.1));
if (NIGHT) for (const x of [-1.7, 2.3]) { const pl = new THREE.PointLight('#ffa040', 2.5, 4, 2); pl.position.set(x, 0.7, x < 0 ? -2.8 : -0.9); scene.add(pl); }

// ---------------------------------------------------------------- размытие (tilt-shift) и тёплая дымка
const rt = new THREE.WebGLRenderTarget(1, 1, { samples: 4, type: THREE.HalfFloatType });
const rtA = new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType });
const rtB = new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType });
const quadCam = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
const blurMat = new THREE.ShaderMaterial({
  uniforms: { t: { value: null }, dir: { value: new THREE.Vector2() }, focus: { value: 0.47 }, band: { value: 0.12 } },
  vertexShader: 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }',
  fragmentShader: `uniform sampler2D t; uniform vec2 dir; uniform float focus, band; varying vec2 vUv;
    void main(){ float k = smoothstep(band, band + 0.32, abs(vUv.y - focus)); vec4 s = vec4(0.); float ws = 0.;
      for (int i = -8; i <= 8; i++) { float w = exp(-float(i*i) / 22.); s += texture2D(t, vUv + dir * float(i) * k * 1.6) * w; ws += w; }
      gl_FragColor = s / ws; }`,
});
const finalMat = new THREE.ShaderMaterial({
  uniforms: { t: { value: null }, haze: { value: new THREE.Color(NIGHT ? '#3a4a8a' : '#ffcf8a') } },
  vertexShader: 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }',
  fragmentShader: `uniform sampler2D t; uniform vec3 haze; varying vec2 vUv;
    void main(){ vec3 c = texture2D(t, vUv).rgb;
      c += haze * 0.22 * smoothstep(0.35, 1.0, vUv.y);          // тёплое свечение сверху, от солнца
      float v = smoothstep(1.15, 0.35, length(vUv - vec2(0.5, 0.45)));
      c *= mix(0.72, 1.0, v);                                     // виньетка
      gl_FragColor = vec4(c, 1.);
#include <colorspace_fragment>
    }`,
});
const quad = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), blurMat);
const quadScene = new THREE.Scene(); quadScene.add(quad);
function post() {
  renderer.setRenderTarget(rt); renderer.render(scene, camera);
  quad.material = blurMat;
  const w = rt.width, h = rt.height;
  blurMat.uniforms.t.value = rt.texture; blurMat.uniforms.dir.value.set(1 / w, 0); renderer.setRenderTarget(rtA); renderer.render(quadScene, quadCam);
  blurMat.uniforms.t.value = rtA.texture; blurMat.uniforms.dir.value.set(0, 1 / h); renderer.setRenderTarget(rtB); renderer.render(quadScene, quadCam);
  quad.material = finalMat; finalMat.uniforms.t.value = rtB.texture;
  renderer.setRenderTarget(null); renderer.render(quadScene, quadCam);
}
renderer.outputColorSpace = THREE.SRGBColorSpace;
for (const t of [rt, rtA, rtB]) t.texture.colorSpace = THREE.LinearSRGBColorSpace;

function resize() {
  const w = innerWidth, h = innerHeight;
  renderer.setSize(w, h, false);
  const pr = renderer.getPixelRatio();
  for (const t of [rt, rtA, rtB]) t.setSize(w * pr, h * pr);
  camera.aspect = w / h; camera.updateProjectionMatrix();
}
addEventListener('resize', resize); resize();

// ---------------------------------------------------------------- кадр
const clock = new THREE.Clock();
renderer.setAnimationLoop(() => {
  const t = clock.getElapsedTime();
  const a = STILL ? 0 : Math.sin(t * 0.12) * 0.25;
  const hp = H.position;
  camera.position.set(hp.x + Math.sin(a) * 6.2, 2.6, hp.z + Math.cos(a) * 6.2);
  camera.lookAt(hp.x, 0.55, hp.z - 2.2);
  for (const o of bees) o.b.position.set(o.x + Math.sin(t * 0.8 + o.p) * 0.5, o.y + Math.sin(t * 3 + o.p) * 0.06, o.z + Math.cos(t * 0.6 + o.p) * 0.5);
  post();
});
