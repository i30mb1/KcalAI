// Проба мира «Огород» из объёмных войлочных моделей (картинка Gemini → Hunyuan3D, art-src/ogorod/3d/). Одинаковые вещи —
// один InstancedMesh на все копии; на экране — кадры в секунду, вызовы отрисовки и треугольники (проверка на телефоне).
import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { mergeGeometries } from 'three/addons/utils/BufferGeometryUtils.js';

const Q = new URLSearchParams(location.search);
const NIGHT = Q.has('night'), LITE = Q.has('lite'), STILL = Q.has('still');
const DENSITY = Number(Q.get('n') || 1);

const renderer = new THREE.WebGLRenderer({ antialias: LITE });
renderer.setPixelRatio(Math.min(devicePixelRatio, LITE ? 1.5 : 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = NIGHT ? 1.2 : 1.0;
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.shadowMap.enabled = !LITE;
renderer.info.autoReset = false;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;
document.body.appendChild(renderer.domElement);

const scene = new THREE.Scene();
const HAZE = new THREE.Color(NIGHT ? '#26315c' : '#f1c486');
scene.background = HAZE.clone();
scene.fog = new THREE.Fog(HAZE, 14, 42);
const camera = new THREE.PerspectiveCamera(32, 1, 0.1, 60);

// ---------------------------------------------------------------- случайность с зерном: один и тот же огород
let seed = 11;
const rnd = () => ((seed = (seed * 16807) % 2147483647) - 1) / 2147483646;
const R = (a, b) => a + (b - a) * rnd();

// ---------------------------------------------------------------- войлок земли: волокна на холсте
function feltTexture(base, spots, fibre, size = 512) {
  const cv = document.createElement('canvas'); cv.width = cv.height = size;
  const g = cv.getContext('2d');
  g.fillStyle = base; g.fillRect(0, 0, size, size);
  for (let i = 0; i < 90; i++) { g.fillStyle = spots[i % spots.length]; g.globalAlpha = 0.25; g.beginPath(); g.arc(R(0, size), R(0, size), R(20, 70), 0, 7); g.fill(); }
  g.globalAlpha = 1;
  for (let i = 0; i < 26000; i++) {
    const x = R(0, size), y = R(0, size), a = R(0, 7), l = R(3, 9);
    g.strokeStyle = fibre[i % fibre.length]; g.globalAlpha = R(0.15, 0.45); g.lineWidth = R(0.6, 1.3);
    g.beginPath(); g.moveTo(x, y); g.lineTo(x + Math.cos(a) * l, y + Math.sin(a) * l); g.stroke();
  }
  const t = new THREE.CanvasTexture(cv);
  t.wrapS = t.wrapT = THREE.RepeatWrapping; t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 4;
  return t;
}
const feltMat = (tex, rep) => { const t = tex.clone(); t.repeat.set(rep, rep); t.needsUpdate = true; return new THREE.MeshStandardMaterial({ map: t, roughness: 1 }); };
const GRASS = feltTexture('#7f9c48', ['#6d8a3c', '#93ae58', '#86a24a'], ['#a9c46c', '#5d7a32', '#c3d68a']);
const SOIL = feltTexture('#6a4429', ['#5a381f', '#7a5132'], ['#8b6040', '#4a2d18', '#9a6f4c']);
const PATH = feltTexture('#d8b57c', ['#ccaa70', '#e3c48e'], ['#f2deb4', '#b8925c']);
const WATER = feltTexture('#4d8cbf', ['#427fb2', '#5d9cca'], ['#a7d2ee', '#3a6f9c']);

// ---------------------------------------------------------------- ворсистая кайма для моделей: край светлее, мягче
function fuzz(mat) {
  mat.roughness = 1; mat.metalness = 0;
  mat.onBeforeCompile = (sh) => {
    sh.fragmentShader = sh.fragmentShader.replace('#include <opaque_fragment>',
      'float fz = pow(1.0 - saturate(abs(dot(normal, normalize(vViewPosition)))), 2.5);\n' +
      'outgoingLight += diffuseColor.rgb * fz * 0.35;\n#include <opaque_fragment>');
  };
  return mat;
}

// ---------------------------------------------------------------- модели: высота в мире, утопить в землю (доля), поворот лицом к камере
const MODELS = {
  pumpkin_house: { h: 1.5, yaw: 0 }, cabbage_house: { h: 1.4, yaw: 0 }, onion_house: { h: 2.0, yaw: 0 },
  cabbage: { h: 0.55, yaw: 0 }, carrot: { h: 2.6, sink: 0.35, yaw: 0 }, corn: { h: 2.4, yaw: 0 },
  sunflower: { h: 2.2, yaw: 0 }, fence: { h: 0.5, yaw: 0 },
};
const loader = new GLTFLoader();
const protos = {};
await Promise.all(Object.keys(MODELS).map(async (name) => {
  const g = (await loader.loadAsync(`../art-src/ogorod/3d/${name}_m.glb`)).scene;
  g.updateMatrixWorld(true);
  const parts = [];
  g.traverse((m) => { if (m.isMesh) { const geo = m.geometry.clone(); geo.applyMatrix4(m.matrixWorld); parts.push({ geo, mat: m.material }); } });
  const geo = parts.length > 1 ? mergeGeometries(parts.map((p) => p.geo)) : parts[0].geo;
  geo.computeBoundingBox();
  const b = geo.boundingBox, c = b.getCenter(new THREE.Vector3()), M = MODELS[name];
  const k = M.h / (b.max.y - b.min.y);
  geo.translate(-c.x, -b.min.y - (M.sink || 0) * (b.max.y - b.min.y), -c.z);
  geo.scale(k, k, k);
  geo.rotateY(M.yaw);
  protos[name] = { geo, mat: fuzz(parts[0].mat), list: [] };
}));
const put = (name, x, z, ry = 0, s = 1) => protos[name].list.push({ x, z, ry, s });

// ---------------------------------------------------------------- план огорода: тропа вглубь, ручей поперёк, грядки по бокам
const LEN = 40; // длина участка вдоль тропы (z от 8 до -32)
const pathX = (z) => Math.sin(z * 0.22) * 0.9 + Math.sin(z * 0.07) * 0.6;
function ribbon(fx, w, z0, z1, mat, y) {
  const N = 200, pos = [], uv = [], idx = [];
  for (let i = 0; i <= N; i++) {
    const z = z0 + (z1 - z0) * (i / N), x = fx(z), ww = w * (1 + 0.07 * Math.sin(i * 0.7));
    pos.push(x - ww, y, z, x + ww, y, z); uv.push((x - ww) * 0.5, z * 0.5, (x + ww) * 0.5, z * 0.5);
    if (i) { const a = (i - 1) * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); }
  }
  const g = new THREE.BufferGeometry();
  g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setIndex(idx); g.computeVertexNormals();
  const m = new THREE.Mesh(g, mat); m.receiveShadow = true; scene.add(m); return m;
}
const ground = new THREE.Mesh(new THREE.PlaneGeometry(80, 80).rotateX(-Math.PI / 2), feltMat(GRASS, 18));
ground.receiveShadow = true; scene.add(ground);
const pm = new THREE.MeshStandardMaterial({ map: PATH, roughness: 1, polygonOffset: true, polygonOffsetFactor: -1 }); PATH.repeat.set(1, 1);
ribbon(pathX, 0.55, 9, -34, pm, 0.012);
const STREAM_Z = -3.2;
const streamM = new THREE.MeshStandardMaterial({ map: WATER, roughness: 0.6, polygonOffset: true, polygonOffsetFactor: -2 });
{ // ручей: лента поперёк, по оси x
  const N = 120, pos = [], uv = [], idx = [];
  for (let i = 0; i <= N; i++) { const x = -20 + 40 * (i / N), z = STREAM_Z + Math.sin(x * 0.35) * 0.5, w = 0.55;
    pos.push(x, 0.022, z - w, x, 0.022, z + w); uv.push(x * 0.4, 0, x * 0.4, 0.5);
    if (i) { const a = (i - 1) * 2; idx.push(a, a + 1, a + 2, a + 1, a + 3, a + 2); } }
  const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute(pos, 3)); g.setAttribute('uv', new THREE.Float32BufferAttribute(uv, 2));
  g.setIndex(idx); g.computeVertexNormals(); const m = new THREE.Mesh(g, streamM); m.receiveShadow = true; scene.add(m);
}
{ // мостик из досок
  const wood = new THREE.MeshStandardMaterial({ color: '#d79a68', roughness: 1, map: SOIL });
  const bx = pathX(STREAM_Z), bz = STREAM_Z + Math.sin(bx * 0.35) * 0.5;
  for (let i = 0; i < 8; i++) { const p = new THREE.Mesh(new THREE.BoxGeometry(1.5, 0.07, 0.17), wood); p.position.set(bx + R(-0.04, 0.04), 0.07, bz - 0.6 + i * 0.17); p.rotation.y = R(-0.05, 0.05); p.castShadow = p.receiveShadow = true; scene.add(p); }
}
// грядки: бурый войлок, гребни рядов, в рядах — кочаны или морковь
const soilM = feltMat(SOIL, 2), ridgeGeo = new THREE.CapsuleGeometry(0.09, 1, 4, 10).rotateZ(Math.PI / 2);
const ridges = [];
function bed(cx, cz, w, d, kind) {
  const box = new THREE.Mesh(new THREE.BoxGeometry(w, 0.1, d), soilM); box.position.set(cx, 0.05, cz); box.receiveShadow = true; scene.add(box);
  const rows = Math.max(2, Math.round(d / 0.55));
  for (let r = 0; r < rows; r++) {
    const z = cz - d / 2 + (r + 0.5) * (d / rows);
    ridges.push({ x: cx, z, w: w * 0.92 });
    const step = kind === 'carrot' ? 0.5 : 0.62;
    for (let x = cx - w / 2 + step / 2; x < cx + w / 2 - step / 3; x += step) {
      if (kind === 'cabbage') put('cabbage', x + R(-0.05, 0.05), z, R(0, 6), R(0.85, 1.15));
      else put('carrot', x + R(-0.05, 0.05), z, R(0, 6), R(0.22, 0.3));
    }
  }
  // плетень вдоль ближнего края грядки
  for (let x = cx - w / 2 + 0.45; x < cx + w / 2; x += 0.9) put('fence', x, cz + d / 2 + 0.15, 0, 1);
}
seed = 11;
for (let z = 5; z > -LEN + 8; z -= R(3.2, 4.6) / Math.sqrt(DENSITY)) {
  if (Math.abs(z - STREAM_Z) < 1.6) continue;
  for (const side of [-1, 1]) {
    const px = pathX(z), edge = px + side * 1.1;
    const r = rnd();
    if (r < 0.32) bed(edge + side * 1.6, z, 2.6, R(1.4, 2.2), rnd() < 0.55 ? 'cabbage' : 'carrot');
    else if (r < 0.5) put(['pumpkin_house', 'cabbage_house', 'onion_house'][Math.floor(rnd() * 3)], edge + side * R(1.1, 1.6), z, side * R(-0.9, -0.4) + (side < 0 ? 0.6 : -0.6), R(0.95, 1.15));
    else if (r < 0.66) put('cabbage', edge + side * R(1.0, 1.5), z, R(0, 6), R(2.2, 2.8)); // капуста-великан
    else if (r < 0.8) for (let k = 0; k < 3; k++) put('carrot', edge + side * R(0.9, 2.2), z + R(-0.8, 0.8), R(0, 6), R(0.9, 1.2)); // морковь-пальмы
    else for (let k = 0; k < 4; k++) put('sunflower', edge + side * R(1.0, 2.4), z + R(-1, 1), R(-0.4, 0.4), R(0.85, 1.15));
    // у края тропы: низкие кочаны, ростки-морковки и плетень
    for (let k = 0; k < 4 * DENSITY; k++) { const zz = z + R(-1.8, 1.8), xx = pathX(zz) + side * R(0.75, 1.0); rnd() < 0.5 ? put('cabbage', xx, zz, R(0, 6), R(0.7, 1.0)) : put('carrot', xx, zz, R(0, 6), R(0.2, 0.28)); }
    // дальний ряд: стена кукурузы и подсолнухов
    for (let k = 0; k < 3 * DENSITY; k++) put(rnd() < 0.65 ? 'corn' : 'sunflower', px + side * R(4.2, 6.5), z + R(-1.8, 1.8), R(0, 6), R(0.9, 1.25));
  }
}
// у ручья — пара больших кочанов и тыквенный дом, как в кадре-цели
put('cabbage', pathX(-1.6) - 2.2, -1.4, 0.4, 2.6);
put('pumpkin_house', pathX(-5) + 2.3, -5.2, -0.5, 1.15);
{ const g = mergeGeometries(ridges.map((r) => ridgeGeo.clone().scale(r.w, 0.55, 1).translate(r.x, 0.13, r.z)));
  const m = new THREE.Mesh(g, feltMat(SOIL, 3)); m.receiveShadow = true; scene.add(m); }

// ---------------------------------------------------------------- инстансы
let triangles = 0;
const _m4 = new THREE.Matrix4(), _q = new THREE.Quaternion(), _y = new THREE.Vector3(0, 1, 0);
for (const [name, p] of Object.entries(protos)) {
  if (!p.list.length) continue;
  const im = new THREE.InstancedMesh(p.geo, p.mat, p.list.length);
  p.list.forEach((o, i) => im.setMatrixAt(i, _m4.compose(new THREE.Vector3(o.x, 0, o.z), _q.setFromAxisAngle(_y, o.ry), new THREE.Vector3(o.s, o.s, o.s))));
  im.castShadow = im.receiveShadow = true;
  im.computeBoundingSphere();
  scene.add(im);
  triangles += (p.geo.index ? p.geo.index.count : p.geo.attributes.position.count) / 3 * p.list.length;
}
const count = Object.values(protos).reduce((s, p) => s + p.list.length, 0);

// ---------------------------------------------------------------- свет: контровое низкое солнце, тёплая заливка
const sun = new THREE.DirectionalLight(NIGHT ? '#93a8ff' : '#ffbf72', NIGHT ? 0.6 : 3.2);
sun.castShadow = !LITE;
sun.shadow.mapSize.set(2048, 2048);
Object.assign(sun.shadow.camera, { left: -8, right: 8, top: 8, bottom: -8, near: 0.5, far: 40 });
sun.shadow.bias = -0.0005; sun.shadow.normalBias = 0.03; sun.shadow.radius = 4;
scene.add(sun, sun.target);
scene.add(new THREE.HemisphereLight(NIGHT ? '#4053a0' : '#ffe3b8', NIGHT ? '#151a2a' : '#5b6a30', NIGHT ? 0.5 : 1.25));
const fill = new THREE.DirectionalLight(NIGHT ? '#3c4f99' : '#ffe9cf', NIGHT ? 0.3 : 0.7); fill.position.set(2, 3, 10); scene.add(fill);

// ---------------------------------------------------------------- размытие края кадра (миниатюра) и тёплая дымка сверху
const rt = new THREE.WebGLRenderTarget(1, 1, { samples: 4, type: THREE.HalfFloatType });
const rtA = new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType }), rtB = rtA.clone();
const quadCam = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
const vs = 'varying vec2 vUv; void main(){ vUv = uv; gl_Position = vec4(position.xy, 0., 1.); }';
const blurMat = new THREE.ShaderMaterial({ uniforms: { t: { value: null }, dir: { value: new THREE.Vector2() } }, vertexShader: vs,
  fragmentShader: `uniform sampler2D t; uniform vec2 dir; varying vec2 vUv;
    void main(){ float k = smoothstep(0.1, 0.45, abs(vUv.y - 0.42)); vec4 s = vec4(0.); float ws = 0.;
      for (int i = -6; i <= 6; i++) { float w = exp(-float(i*i) / 14.); s += texture2D(t, vUv + dir * float(i) * k * 2.0) * w; ws += w; }
      gl_FragColor = s / ws; }` });
const finalMat = new THREE.ShaderMaterial({ uniforms: { t: { value: null }, haze: { value: new THREE.Color(NIGHT ? '#34407a' : '#ffcf8a') } }, vertexShader: vs,
  fragmentShader: `uniform sampler2D t; uniform vec3 haze; varying vec2 vUv;
    void main(){ vec3 c = texture2D(t, vUv).rgb; c += haze * 0.18 * smoothstep(0.45, 1.0, vUv.y);
      c *= mix(0.7, 1.0, smoothstep(1.2, 0.4, length(vUv - vec2(0.5, 0.45)))); gl_FragColor = vec4(c, 1.);
#include <colorspace_fragment>
    }` });
for (const t of [rt, rtA, rtB]) t.texture.colorSpace = THREE.LinearSRGBColorSpace;
const quad = new THREE.Mesh(new THREE.PlaneGeometry(2, 2)); const quadScene = new THREE.Scene(); quadScene.add(quad);
function draw() {
  if (LITE) { renderer.setRenderTarget(null); renderer.render(scene, camera); return; }
  renderer.setRenderTarget(rt); renderer.render(scene, camera);
  quad.material = blurMat;
  blurMat.uniforms.t.value = rt.texture; blurMat.uniforms.dir.value.set(1 / rt.width, 0); renderer.setRenderTarget(rtA); renderer.render(quadScene, quadCam);
  blurMat.uniforms.t.value = rtA.texture; blurMat.uniforms.dir.value.set(0, 1 / rt.height); renderer.setRenderTarget(rtB); renderer.render(quadScene, quadCam);
  quad.material = finalMat; finalMat.uniforms.t.value = rtB.texture; renderer.setRenderTarget(null); renderer.render(quadScene, quadCam);
}
function resize() {
  renderer.setSize(innerWidth, innerHeight, false);
  const pr = renderer.getPixelRatio();
  for (const t of [rt, rtA, rtB]) t.setSize(innerWidth * pr, innerHeight * pr);
  camera.aspect = innerWidth / innerHeight;
  camera.fov = camera.aspect < 1 ? 48 : 32; // в портрете шире, чтобы огород влез
  camera.updateProjectionMatrix();
}
addEventListener('resize', resize); resize();

// ---------------------------------------------------------------- камера идёт по тропе; счётчик кадров
const hud = document.getElementById('hud');
let frames = 0, last = performance.now(), fps = 0;
const t0 = performance.now();
renderer.setAnimationLoop(() => {
  const t = (performance.now() - t0) / 1000;
  const z = STILL ? 2 : 6 - ((t * 0.45) % (LEN - 14));
  const cx = pathX(z), fz = z - 4.5;
  camera.position.set(cx + 0.2, 2.3, z + 3.4);
  camera.lookAt(pathX(fz), 0.4, fz);
  sun.position.set(cx - 5, NIGHT ? 7 : 3.5, z - 12); sun.target.position.set(cx, 0, z - 3);
  renderer.info.reset();
  draw();
  frames++;
  const now = performance.now();
  if (now - last > 500) {
    fps = Math.round(frames * 1000 / (now - last)); frames = 0; last = now;
    hud.textContent = `${fps} к/с · вещей ${count} · треуг. ${(triangles / 1e6).toFixed(2)} млн · вызовов ${renderer.info.render.calls}${LITE ? ' · lite' : ''}`;
  }
});
