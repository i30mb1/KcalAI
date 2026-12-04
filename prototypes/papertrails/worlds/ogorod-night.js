// Проба «Огород в сумерках» по кадру target-3: вид сверху под углом, огороженные участки с рядами, тропа со стёжками,
// домики со светящимися окнами, фонари, светлячки, войлочная луна. Модели — картинка Gemini → Hunyuan3D (art-src/ogorod/3d).
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js';

const Q = new URLSearchParams(location.search);
const DAY = Q.has('day'), LITE = Q.has('lite'), STILL = Q.has('still');

const renderer = new THREE.WebGLRenderer({ antialias: LITE });
renderer.setPixelRatio(Math.min(devicePixelRatio, LITE ? 1.5 : 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = DAY ? 1.0 : 1.35;
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.shadowMap.enabled = DAY && !LITE;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
renderer.info.autoReset = false;
document.body.appendChild(renderer.domElement);

const scene = new THREE.Scene();
const SKY = new THREE.Color(DAY ? '#f0cf98' : '#101c45');
scene.background = SKY.clone();
scene.fog = new THREE.Fog(DAY ? '#efcf9c' : '#1a2858', 18, 44);
const camera = new THREE.PerspectiveCamera(28, 1, 0.1, 120);

let seed = 5;
const rnd = () => ((seed = (seed * 16807) % 2147483647) - 1) / 2147483646;
const R = (a, b) => a + (b - a) * rnd();
const pick = (a) => a[Math.floor(rnd() * a.length)];

// ---------------------------------------------------------------- войлок земли
function feltTexture(base, spots, fibre, size = 512) {
  const cv = document.createElement('canvas'); cv.width = cv.height = size;
  const g = cv.getContext('2d');
  g.fillStyle = base; g.fillRect(0, 0, size, size);
  for (let i = 0; i < 90; i++) { g.fillStyle = spots[i % spots.length]; g.globalAlpha = 0.3; g.beginPath(); g.arc(R(0, size), R(0, size), R(20, 70), 0, 7); g.fill(); }
  for (let i = 0; i < 28000; i++) {
    const x = R(0, size), y = R(0, size), a = R(0, 7), l = R(3, 9);
    g.strokeStyle = fibre[i % fibre.length]; g.globalAlpha = R(0.12, 0.4); g.lineWidth = R(0.6, 1.3);
    g.beginPath(); g.moveTo(x, y); g.lineTo(x + Math.cos(a) * l, y + Math.sin(a) * l); g.stroke();
  }
  const t = new THREE.CanvasTexture(cv);
  t.wrapS = t.wrapT = THREE.RepeatWrapping; t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 8;
  return t;
}
const tex = (t, rep) => { const c = t.clone(); c.repeat.set(rep, rep); c.needsUpdate = true; return c; };
const GRASS = feltTexture('#4f7a45', ['#43703c', '#5b8650', '#3d6338'], ['#7da26a', '#355a32', '#9bbb84']);
const SOIL = feltTexture('#5a3a24', ['#4c301c', '#68452b'], ['#7d5538', '#3c2414', '#8a6244']);
const PATH = feltTexture('#d9c49c', ['#cdb68c', '#e4d2ad'], ['#f3e6c8', '#b79f78']);
const mat = (map, extra = {}) => new THREE.MeshStandardMaterial({ map, roughness: 1, ...extra });

// ---------------------------------------------------------------- модели
// h — высота в мире; glow — окна/стекло светятся ночью (яркие тёплые пиксели раскраски)
const MODELS = {
  pumpkin_house: { h: 1.35, glow: 1 }, cabbage_house: { h: 1.25, glow: 1 }, onion_house: { h: 1.6, glow: 1 }, leek_house: { h: 1.7, glow: 1 },
  lantern: { h: 0.95, glow: 2, f: 's' }, tree: { h: 2.0 }, sign: { h: 0.55, f: 's' }, barrel: { h: 0.38, f: 's' },
  // мелочь, которой сотни, — лёгкие версии (*_s.glb: 300–800 граней, раскраска 512)
  cabbage: { h: 0.32, f: 's' }, carrot_bed: { h: 0.42, f: 's' }, beet: { h: 0.45, f: 's' }, pumpkin: { h: 0.36, f: 's' }, corn: { h: 1.25, f: 's' }, fence: { h: 0.34, f: 's' },
};
function feltShader(m, glow) {
  m.roughness = 1; m.metalness = 0;
  m.onBeforeCompile = (sh) => {
    sh.uniforms.uGlow = { value: DAY ? 0 : glow };
    sh.fragmentShader = 'uniform float uGlow;\n' + sh.fragmentShader.replace('#include <opaque_fragment>',
      'float fz = pow(1.0 - saturate(abs(dot(normal, normalize(vViewPosition)))), 2.5);\n' +
      'outgoingLight += diffuseColor.rgb * fz * 0.3;\n' +
      // окна: тёплые яркие пиксели раскраски светятся
      'float wl = smoothstep(0.45, 0.65, diffuseColor.g) * smoothstep(0.7, 0.85, diffuseColor.r) * (1.0 - smoothstep(0.45, 0.65, diffuseColor.b));\n' +
      'outgoingLight += vec3(1.0, 0.72, 0.32) * wl * uGlow * 6.0;\n#include <opaque_fragment>');
  };
  return m;
}
const loader = new GLTFLoader();
const protos = {};
await Promise.all(Object.keys(MODELS).map(async (name) => {
  const g = (await loader.loadAsync(`../art-src/ogorod/3d/${name}_${MODELS[name].f || 'm'}.glb`)).scene;
  g.updateMatrixWorld(true);
  const parts = [];
  g.traverse((m) => { if (m.isMesh) { const geo = m.geometry.clone(); geo.applyMatrix4(m.matrixWorld); parts.push({ geo, mat: m.material }); } });
  const geo = parts.length > 1 ? mergeGeometries(parts.map((p) => p.geo)) : parts[0].geo;
  geo.computeBoundingBox();
  const b = geo.boundingBox, c = b.getCenter(new THREE.Vector3()), M = MODELS[name];
  const k = M.h / (b.max.y - b.min.y);
  geo.translate(-c.x, -b.min.y, -c.z); geo.scale(k, k, k);
  protos[name] = { geo, mat: feltShader(parts[0].mat, M.glow || 0), list: [], w: (b.max.x - b.min.x) * k, d: (b.max.z - b.min.z) * k };
}));
const put = (name, x, z, ry = 0, s = 1) => { protos[name].list.push({ x, z, ry, s }); };

// ---------------------------------------------------------------- стёжки: короткие светлые штрихи вдоль линий
const stitchPts = [];
function stitchLine(pts, step = 0.16) {
  for (let i = 1; i < pts.length; i++) {
    const [ax, az] = pts[i - 1], [bx, bz] = pts[i], L = Math.hypot(bx - ax, bz - az), n = Math.max(1, Math.floor(L / step));
    for (let k = 0; k < n; k++) { const t = (k + 0.25) / n; stitchPts.push(ax + (bx - ax) * t, az + (bz - az) * t, Math.atan2(bx - ax, bz - az)); }
  }
}

// ---------------------------------------------------------------- план: тропа петляет вглубь, участки по бокам
const Z0 = 10, Z1 = -40;
const pathX = (z) => Math.sin(z * 0.2) * 1.3 + Math.sin(z * 0.07 + 1) * 0.8;
const ground = new THREE.Mesh(new THREE.PlaneGeometry(120, 120).rotateX(-Math.PI / 2), mat(tex(GRASS, 30)));
ground.receiveShadow = true; scene.add(ground);
// заплатки разных зелёных, пришитые стежками
const patchMats = ['#5a8a4c', '#466f3e', '#62905a', '#3f673b'].map((c) => mat(tex(GRASS, 3), { color: c }));
for (let i = 0; i < 70; i++) {
  const cx = R(-14, 14), cz = R(Z1, Z0), r = R(1.2, 3), n = 7, pts = [];
  const sh = new THREE.Shape();
  for (let k = 0; k <= 24; k++) { const a = k / 24 * Math.PI * 2, rr = r * (1 + 0.18 * Math.sin(a * 3 + i)), x = Math.cos(a) * rr, y = Math.sin(a) * rr * 0.8;
    k ? sh.lineTo(x, y) : sh.moveTo(x, y); pts.push([cx + x, cz - y]); }
  const m = new THREE.Mesh(new THREE.ShapeGeometry(sh).rotateX(-Math.PI / 2), patchMats[i % 4]);
  m.position.set(cx, 0.004 + i * 0.00002, cz); m.receiveShadow = true; scene.add(m);
  stitchLine(pts, 0.22);
}
// тропа: кремовая лента с прошитым краем
{
  const N = 260, pos = [], uv = [], idx = [], L = [], Rr = [];
  for (let i = 0; i <= N; i++) {
    const z = Z0 - (Z0 - Z1) * (i / N), x = pathX(z), w = 0.62 * (1 + 0.06 * Math.sin(i * 0.9));
    pos.push(x - w, 0.03, z, x + w, 0.03, z); uv.push((x - w) * 0.6, z * 0.6, (x + w) * 0.6, z * 0.6);
    L.push([x - w + 0.08, z]); Rr.push([x + w - 0.08, z]);
    if (i) { const a = (i - 1) * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); }
  }
  const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setIndex(idx); g.computeVertexNormals();
  const m = new THREE.Mesh(g, mat(PATH, { emissive: new THREE.Color(DAY ? 0 : '#1c150c'), emissiveIntensity: 1 })); m.receiveShadow = true; scene.add(m);
  stitchLine(L, 0.14); stitchLine(Rr, 0.14);
}
// участок: бурая земля, гребни рядов, ряды овощей, плетень по периметру (проход к тропе)
const soilM = mat(tex(SOIL, 2)), ridgeGeo = new THREE.CapsuleGeometry(0.08, 1, 4, 10).rotateZ(Math.PI / 2), ridges = [];
function fenceLine(x0, z0, x1, z1, gapAt = -1) {
  const L = Math.hypot(x1 - x0, z1 - z0), fw = protos.fence.w * 0.92, n = Math.max(1, Math.round(L / fw)), ry = Math.atan2(-(z1 - z0), x1 - x0);
  for (let i = 0; i < n; i++) { if (i === gapAt) continue; const t = (i + 0.5) / n; put('fence', x0 + (x1 - x0) * t, z0 + (z1 - z0) * t, ry, L / n / fw); }
}
function plot(cx, cz, w, d, kind, side) {
  const box = new THREE.Mesh(new THREE.BoxGeometry(w, 0.08, d), soilM); box.position.set(cx, 0.04, cz); box.receiveShadow = true; scene.add(box);
  const x0 = cx - w / 2, x1 = cx + w / 2, z0 = cz - d / 2, z1 = cz + d / 2;
  if (kind === 'corn') {
    for (let x = x0 + 0.25; x < x1; x += 0.42) for (let z = z0 + 0.25; z < z1; z += 0.42) put('corn', x + R(-0.06, 0.06), z + R(-0.06, 0.06), R(0, 6), R(0.85, 1.15));
  } else {
    const rows = Math.max(2, Math.round(d / 0.5));
    for (let r = 0; r < rows; r++) {
      const z = z0 + (r + 0.5) * (d / rows);
      ridges.push({ x: cx, z, w: w * 0.9 });
      const kindRow = kind === 'mix' ? (r % 2 ? 'beet' : 'carrot_bed') : kind;
      const step = kindRow === 'cabbage' ? 0.42 : kindRow === 'pumpkin' ? 0.55 : 0.34;
      for (let x = x0 + step / 2 + 0.05; x < x1 - step / 3; x += step) put(kindRow, x + R(-0.03, 0.03), z, R(-0.5, 0.5) + (kindRow === 'cabbage' || kindRow === 'pumpkin' ? R(0, 6) : 0), R(0.9, 1.1));
    }
  }
  // плетень: задний и боковые края, передний — с проходом со стороны тропы
  fenceLine(x0, z0 - 0.08, x1, z0 - 0.08);
  fenceLine(x0, z1 + 0.08, x1, z1 + 0.08, side > 0 ? 0 : -2);
  fenceLine(x0 - 0.08, z0, x0 - 0.08, z1);
  fenceLine(x1 + 0.08, z0, x1 + 0.08, z1);
}
const lanterns = [];
seed = 5;
for (let z = Z0 - 2; z > Z1 + 6; z -= R(3.0, 3.8)) {
  const d = R(2.0, 2.8);
  for (const side of [-1, 1]) {
    const px = pathX(z), inner = px + side * 1.05;
    const w = R(2.6, 3.6), cx = inner + side * (w / 2 + 0.15);
    plot(cx, z, w, d, pick(['carrot_bed', 'cabbage', 'mix', 'beet', 'pumpkin', 'corn', 'carrot_bed', 'cabbage']), side);
    // дальше от тропы: дом с двором, дерево, бочка, ещё участок или кукуруза
    const ox = cx + side * (w / 2 + 1.4);
    const r = rnd();
    if (r < 0.6) {
      put(pick(['pumpkin_house', 'cabbage_house', 'onion_house', 'leek_house']), ox, z + R(-0.4, 0.4), side * R(-0.5, -0.15), R(0.95, 1.1));
      if (rnd() < 0.6) put('barrel', ox + side * 0.75, z + R(0.2, 0.6), R(0, 6));
      if (rnd() < 0.5) put('pumpkin', ox - side * 0.6, z + 0.7, R(0, 6), 1.1);
    } else if (r < 0.78) plot(ox + side * 0.9, z, R(2.4, 3.2), d * 0.9, pick(['corn', 'cabbage', 'mix']), side);
    else put('tree', ox + side * R(0, 0.8), z + R(-0.6, 0.6), R(0, 6), R(0.9, 1.2));
    put('tree', ox + side * R(2.6, 4.5), z + R(-1.5, 1.5), R(0, 6), R(0.9, 1.3));
  }
  // фонари вдоль тропы, через раз по сторонам; иногда указатель
  const lz = z + R(0.8, 1.3), ls = lanterns.length % 2 ? 1 : -1, lx = pathX(lz) + ls * 0.82;
  put('lantern', lx, lz, ls > 0 ? Math.PI : 0); lanterns.push([lx + (ls > 0 ? -0.22 : 0.22), lz]);
  if (rnd() < 0.4) put('sign', pathX(z - 1.4) - ls * 0.85, z - 1.4, R(-0.4, 0.4));
}
{ const g = mergeGeometries(ridges.map((r) => ridgeGeo.clone().scale(r.w, 0.5, 1).translate(r.x, 0.1, r.z)));
  const m = new THREE.Mesh(g, mat(tex(SOIL, 3))); m.receiveShadow = true; scene.add(m); }
{ // стёжки одним инстансом
  const n = stitchPts.length / 3, g = new THREE.BoxGeometry(0.018, 0.012, 0.075);
  const im = new THREE.InstancedMesh(g, new THREE.MeshStandardMaterial({ color: '#efe2c4', roughness: 1, emissive: new THREE.Color(DAY ? 0 : '#2a2416') }), n);
  const M = new THREE.Matrix4(), q = new THREE.Quaternion(), up = new THREE.Vector3(0, 1, 0), one = new THREE.Vector3(1, 1, 1);
  for (let i = 0; i < n; i++) im.setMatrixAt(i, M.compose(new THREE.Vector3(stitchPts[i * 3], 0.036, stitchPts[i * 3 + 1]), q.setFromAxisAngle(up, stitchPts[i * 3 + 2]), one));
  scene.add(im);
}

// ---------------------------------------------------------------- инстансы моделей
let triangles = 0;
const _m4 = new THREE.Matrix4(), _q = new THREE.Quaternion(), _y = new THREE.Vector3(0, 1, 0);
const CHUNK = 6;
for (const p of Object.values(protos)) {
  const chunks = new Map();
  for (const o of p.list) { const k = Math.floor(o.z / CHUNK); if (!chunks.has(k)) chunks.set(k, []); chunks.get(k).push(o); }
  for (const list of chunks.values()) {
    const im = new THREE.InstancedMesh(p.geo, p.mat, list.length);
    list.forEach((o, i) => im.setMatrixAt(i, _m4.compose(new THREE.Vector3(o.x, 0, o.z), _q.setFromAxisAngle(_y, o.ry), new THREE.Vector3(o.s, o.s, o.s))));
    im.castShadow = im.receiveShadow = true; im.computeBoundingSphere(); scene.add(im);
  }
  triangles += (p.geo.index ? p.geo.index.count : p.geo.attributes.position.count) / 3 * p.list.length;
}
const count = Object.values(protos).reduce((s, p) => s + p.list.length, 0);

// ---------------------------------------------------------------- ночь: свет фонарей — пятна на земле и ореолы; светлячки; луна и звёзды
function radial(stops, size = 128) {
  const cv = document.createElement('canvas'); cv.width = cv.height = size; const g = cv.getContext('2d');
  const gr = g.createRadialGradient(size / 2, size / 2, 0, size / 2, size / 2, size / 2);
  stops.forEach(([o, c]) => gr.addColorStop(o, c)); g.fillStyle = gr; g.fillRect(0, 0, size, size);
  const t = new THREE.CanvasTexture(cv); t.colorSpace = THREE.SRGBColorSpace; return t;
}
const fireflies = [];
if (!DAY) {
  const poolTex = radial([[0, 'rgba(255,190,100,0.5)'], [0.4, 'rgba(255,160,70,0.18)'], [1, 'rgba(255,140,60,0)']]);
  const haloTex = radial([[0, 'rgba(255,230,170,1)'], [0.2, 'rgba(255,190,100,0.6)'], [1, 'rgba(255,150,60,0)']]);
  const poolM = new THREE.MeshBasicMaterial({ map: poolTex, transparent: true, blending: THREE.AdditiveBlending, depthWrite: false, fog: false });
  const haloM = new THREE.SpriteMaterial({ map: haloTex, blending: THREE.AdditiveBlending, depthWrite: false, fog: false });
  for (const [x, z] of lanterns) {
    const pool = new THREE.Mesh(new THREE.PlaneGeometry(3.2, 3.2).rotateX(-Math.PI / 2), poolM); pool.position.set(x, 0.045, z); scene.add(pool);
    const halo = new THREE.Sprite(haloM); halo.position.set(x, 0.42, z + 0.05); halo.scale.set(0.75, 0.75, 1); scene.add(halo);
  }
  // окна домов: мягкий ореол у дома
  for (const name of ['pumpkin_house', 'cabbage_house', 'onion_house', 'leek_house']) for (const o of protos[name].list) {
    const pool = new THREE.Mesh(new THREE.PlaneGeometry(2.6, 2.6).rotateX(-Math.PI / 2), poolM); pool.position.set(o.x, 0.045, o.z + 0.6); scene.add(pool);
  }
  // светлячки
  const ffTex = radial([[0, 'rgba(255,250,190,1)'], [0.3, 'rgba(230,255,140,0.5)'], [1, 'rgba(200,255,120,0)']], 64);
  const ffM = new THREE.SpriteMaterial({ map: ffTex, blending: THREE.AdditiveBlending, depthWrite: false, fog: false });
  for (let i = 0; i < 160; i++) { const s = new THREE.Sprite(ffM); s.scale.setScalar(R(0.08, 0.14)); scene.add(s);
    fireflies.push({ s, x: R(-8, 8), z: R(Z1 + 4, Z0), y: R(0.25, 1.3), p: R(0, 6), f: R(0.4, 1) }); }
  // небо: войлочный задник со звёздами и луной — едет за камерой, земля упирается в него
  const sc = document.createElement('canvas'); sc.width = 2048; sc.height = 512; const sg = sc.getContext('2d');
  const gr = sg.createLinearGradient(0, 0, 0, 512); gr.addColorStop(0, '#0b1538'); gr.addColorStop(1, '#1d2c5e');
  sg.fillStyle = gr; sg.fillRect(0, 0, 2048, 512);
  for (let i = 0; i < 9000; i++) { const v = R(0, 1) < 0.5 ? 'rgba(255,255,255,0.05)' : 'rgba(0,0,20,0.08)'; sg.strokeStyle = v; sg.lineWidth = 1; const x = R(0, 2048), y = R(0, 512), a = R(0, 7); sg.beginPath(); sg.moveTo(x, y); sg.lineTo(x + Math.cos(a) * 7, y + Math.sin(a) * 7); sg.stroke(); }
  for (let i = 0; i < 160; i++) { // звёздочки-крестики, как вышитые
    const x = R(0, 2048), y = R(10, 430), r = R(2, 5); sg.strokeStyle = 'rgba(255,238,190,0.95)'; sg.lineWidth = R(1.2, 2.2);
    sg.beginPath(); sg.moveTo(x - r, y); sg.lineTo(x + r, y); sg.moveTo(x, y - r); sg.lineTo(x, y + r); sg.stroke(); }
  const skyT = new THREE.CanvasTexture(sc); skyT.colorSpace = THREE.SRGBColorSpace;
  const stars = new THREE.Group(); scene.add(stars);
  const back = new THREE.Mesh(new THREE.PlaneGeometry(140, 35), new THREE.MeshBasicMaterial({ map: skyT, fog: false }));
  back.position.set(0, 17.2, 0); stars.add(back);
  const mc = document.createElement('canvas'); mc.width = mc.height = 256; const mg = mc.getContext('2d');
  mg.fillStyle = '#ece8dc'; mg.beginPath(); mg.arc(128, 128, 120, 0, 7); mg.fill();
  for (let i = 0; i < 9; i++) { mg.fillStyle = 'rgba(165,165,170,0.5)'; mg.beginPath(); mg.arc(R(60, 200), R(60, 200), R(10, 28), 0, 7); mg.fill(); }
  mg.strokeStyle = 'rgba(255,255,255,0.7)'; mg.setLineDash([7, 7]); mg.lineWidth = 3; mg.beginPath(); mg.arc(128, 128, 110, 0, 7); mg.stroke();
  const mt = new THREE.CanvasTexture(mc); mt.colorSpace = THREE.SRGBColorSpace;
  const moon = new THREE.Mesh(new THREE.CircleGeometry(1.5, 48), new THREE.MeshBasicMaterial({ map: mt, fog: false, color: '#b9b4a6' }));
  moon.position.set(9, 2.6, 0.2); stars.add(moon);
  scene.userData.sky = stars;
}

// ---------------------------------------------------------------- свет
const key = new THREE.DirectionalLight(DAY ? '#ffd9a0' : '#8fa4e8', DAY ? 2.8 : 0.9);
key.castShadow = DAY && !LITE; key.shadow.mapSize.set(2048, 2048);
Object.assign(key.shadow.camera, { left: -12, right: 12, top: 12, bottom: -12, near: 0.5, far: 50 }); key.shadow.normalBias = 0.03;
scene.add(key, key.target);
scene.add(new THREE.HemisphereLight(DAY ? '#ffe8c4' : '#4a5fa8', DAY ? '#5b6a30' : '#1b2a24', DAY ? 1.2 : 0.75));
// несколько настоящих тёплых огней у фонарей рядом с камерой — подсветка вещей
const lamps = DAY ? [] : Array.from({ length: LITE ? 2 : 5 }, () => { const l = new THREE.PointLight('#ffb35a', 2.2, 4.5, 1.6); scene.add(l); return l; });

// ---------------------------------------------------------------- после: свечение (bloom), размытие края, виньетка
const W = () => renderer.domElement.width, H = () => renderer.domElement.height;
const rt = new THREE.WebGLRenderTarget(1, 1, { samples: 4, type: THREE.HalfFloatType });
const half = () => new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType });
const rA = half(), rB = half(), sA = half(), sB = half();
const vs = 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }';
const brightM = new THREE.ShaderMaterial({ uniforms: { t: { value: null } }, vertexShader: vs,
  fragmentShader: 'uniform sampler2D t; varying vec2 vUv; void main(){ vec3 c = texture2D(t, vUv).rgb; float l = max(c.r, max(c.g, c.b)); gl_FragColor = vec4(c * smoothstep(0.75, 1.6, l), 1.); }' });
const blurM = new THREE.ShaderMaterial({ uniforms: { t: { value: null }, dir: { value: new THREE.Vector2() } }, vertexShader: vs,
  fragmentShader: 'uniform sampler2D t; uniform vec2 dir; varying vec2 vUv; void main(){ vec4 s = vec4(0.); float ws = 0.; for (int i = -7; i <= 7; i++) { float w = exp(-float(i*i) / 18.); s += texture2D(t, vUv + dir * float(i)) * w; ws += w; } gl_FragColor = s / ws; }' });
const copyM = new THREE.ShaderMaterial({ uniforms: { t: { value: null } }, vertexShader: vs, fragmentShader: 'uniform sampler2D t; varying vec2 vUv; void main(){ gl_FragColor = texture2D(t, vUv); }' });
const finalM = new THREE.ShaderMaterial({ uniforms: { t: { value: null }, soft: { value: null }, bloom: { value: null }, bk: { value: DAY ? 0.25 : 1.1 } }, vertexShader: vs,
  fragmentShader: `uniform sampler2D t, soft, bloom; uniform float bk; varying vec2 vUv;
    void main(){ float k = smoothstep(0.16, 0.5, abs(vUv.y - 0.45));
      vec3 c = mix(texture2D(t, vUv).rgb, texture2D(soft, vUv).rgb, k) + texture2D(bloom, vUv).rgb * bk;
      c *= mix(0.62, 1.0, smoothstep(1.15, 0.35, length(vUv - vec2(0.5, 0.5))));
      gl_FragColor = vec4(c, 1.);
#include <colorspace_fragment>
    }` });
for (const t of [rt, rA, rB, sA, sB]) t.texture.colorSpace = THREE.LinearSRGBColorSpace;
const quad = new THREE.Mesh(new THREE.PlaneGeometry(2, 2)); const qs = new THREE.Scene(); qs.add(quad); const qc = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
const pass = (m, target) => { quad.material = m; renderer.setRenderTarget(target); renderer.render(qs, qc); };
function blur2(src, a, b, px) { blurM.uniforms.t.value = src.texture; blurM.uniforms.dir.value.set(px / a.width, 0); pass(blurM, b);
  blurM.uniforms.t.value = b.texture; blurM.uniforms.dir.value.set(0, px / a.height); pass(blurM, a); }
function draw() {
  if (LITE) { renderer.setRenderTarget(null); renderer.render(scene, camera); return; }
  renderer.setRenderTarget(rt); renderer.render(scene, camera);
  copyM.uniforms.t.value = rt.texture; pass(copyM, sA); blur2(sA, sA, sB, 1.6);
  brightM.uniforms.t.value = rt.texture; pass(brightM, rA); blur2(rA, rA, rB, 2.2); blur2(rA, rA, rB, 4);
  Object.assign(finalM.uniforms, {}); finalM.uniforms.t.value = rt.texture; finalM.uniforms.soft.value = sA.texture; finalM.uniforms.bloom.value = rA.texture;
  pass(finalM, null);
}
function resize() {
  renderer.setSize(innerWidth, innerHeight, false);
  rt.setSize(W(), H()); for (const t of [rA, rB, sA, sB]) t.setSize(W() >> 1, H() >> 1);
  camera.aspect = innerWidth / innerHeight; camera.fov = camera.aspect < 1 ? 46 : 31; camera.updateProjectionMatrix();
}
addEventListener('resize', resize); resize();

// ---------------------------------------------------------------- кадр: камера плывёт над тропой
const hud = document.getElementById('hud');
let frames = 0, last = performance.now();
const t0 = performance.now(), _v = new THREE.Vector3();
renderer.setAnimationLoop(() => {
  const t = (performance.now() - t0) / 1000;
  const tz = STILL ? 0 : 4 - ((t * 0.35) % 34);
  const tx = pathX(tz);
  camera.position.set(tx * 0.6, 6.8, tz + 10.5);
  camera.lookAt(tx * 0.8, 0, tz - 8);
  key.position.set(tx + 6, 12, tz - 8); key.target.position.set(tx, 0, tz);
  if (scene.userData.sky) scene.userData.sky.position.set(camera.position.x, -0.05, tz - 31);
  // ближайшие к центру кадра фонари получают настоящие огни
  if (lamps.length) {
    const near = lanterns.map(([x, z]) => [x, z, (x - tx) ** 2 + (z - tz + 1) ** 2]).sort((a, b) => a[2] - b[2]);
    lamps.forEach((l, i) => { const n = near[i]; if (n) l.position.set(n[0], 0.5, n[1] + 0.1); });
  }
  for (const f of fireflies) {
    const a = t * f.f + f.p;
    f.s.position.set(f.x + Math.sin(a) * 0.6, f.y + Math.sin(a * 2.3) * 0.15, f.z + Math.cos(a * 0.8) * 0.6);
    f.s.material.opacity = 0.5 + 0.5 * Math.sin(a * 3);
  }
  renderer.info.reset();
  draw();
  frames++;
  const now = performance.now();
  if (now - last > 500) {
    hud.textContent = `${Math.round(frames * 1000 / (now - last))} к/с · вещей ${count} · треуг. в кадре ${(renderer.info.render.triangles / 1e6).toFixed(2)} из ${(triangles / 1e6).toFixed(2)} млн · вызовов ${renderer.info.render.calls}`;
    frames = 0; last = now;
  }
});
