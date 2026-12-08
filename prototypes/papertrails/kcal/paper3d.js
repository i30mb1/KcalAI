// KcalAI: объёмные бумажные поделки для событий — склеены из граней, как настоящие: плоской карточкой такие вещи
// (шар, купол) смотрятся вырезкой из журнала. Грани плоские (у каждого треугольника своя нормаль) — видно сгибы бумаги.
import * as THREE from 'three';

/** Бумажная деталь цвета [color] из геометрии [geo]: грани плоские, отбрасывает тень. */
function piece(materials, geo, color) {
  const g = geo.index ? geo.toNonIndexed() : geo;
  g.computeVertexNormals();
  const m = new THREE.Mesh(g, materials.paper({ color, side: THREE.DoubleSide, variant: 'traveller' }));
  m.castShadow = true;
  return m;
}

/** Профиль оболочки шара: от горловины снизу до макушки (радиус, высота) — капля. */
const ENVELOPE = [[0.07, 0], [0.13, 0.1], [0.27, 0.27], [0.4, 0.48], [0.45, 0.66], [0.43, 0.83], [0.35, 0.98], [0.21, 1.08], [0, 1.12]]
  .map(([r, y]) => new THREE.Vector2(r, y));
const GORES = 12;
const STRIPES = [['#d95b4a', '#fdf8ea'], ['#4c8f5a', '#f4c95a'], ['#86bfe0', '#fdf8ea'], ['#e8759c', '#fdf8ea']];

/**
 * Воздушный шар высотой ~1.5: оболочка из двенадцати клиньев двух цветов (каждый клин — своя деталь), плетёная
 * корзина на четырёх стропах, в корзине — пассажир. flame(k) — горелка: k 0..1, как сильно горит.
 */
export function paperBalloon(materials, seed = Math.random()) {
  const [a, b] = STRIPES[Math.floor(seed * STRIPES.length) % STRIPES.length];
  const group = new THREE.Group();
  const lift = 0.5; // оболочка над корзиной
  for (let i = 0; i < GORES; i++) {
    const gore = piece(materials, new THREE.LatheGeometry(ENVELOPE, 2, (i / GORES) * Math.PI * 2, (Math.PI * 2) / GORES), i % 2 ? a : b);
    gore.position.y = lift;
    group.add(gore);
  }
  // пояс у горловины — третьим цветом, чтобы шар не был просто полосатым мячом
  const skirt = piece(materials, new THREE.CylinderGeometry(0.135, 0.08, 0.1, GORES, 1, true), '#f4c95a');
  skirt.position.y = lift + 0.05;
  group.add(skirt);
  const basket = piece(materials, new THREE.BoxGeometry(0.2, 0.15, 0.2), '#b07a3e');
  basket.position.y = 0.075;
  group.add(basket);
  const rim = piece(materials, new THREE.BoxGeometry(0.23, 0.03, 0.23), '#8a5a2e');
  rim.position.y = 0.15;
  group.add(rim);
  for (const [x, z] of [[1, 1], [1, -1], [-1, 1], [-1, -1]]) { // стропы от углов корзины к горловине
    const rope = piece(materials, new THREE.BoxGeometry(0.008, 0.42, 0.008), '#5d4630');
    rope.position.set(x * 0.085, 0.36, z * 0.085);
    rope.rotation.set(-z * 0.04, 0, x * 0.04);
    group.add(rope);
  }
  const head = piece(materials, new THREE.IcosahedronGeometry(0.055, 0), '#f6d9b8');
  head.position.set(0.03, 0.21, 0.02);
  group.add(head);
  const hat = piece(materials, new THREE.ConeGeometry(0.05, 0.07, 6), a);
  hat.position.set(0.03, 0.28, 0.02);
  group.add(hat);
  // горелка: огонёк из двух конусов, светится сам
  const fire = new THREE.Mesh(new THREE.ConeGeometry(0.035, 0.12, 6), new THREE.MeshBasicMaterial({ color: '#ffb347' }));
  fire.position.y = lift - 0.02;
  group.add(fire);
  const flame = (k) => { fire.visible = k > 0.05; fire.scale.set(0.6 + k * 0.4, 0.3 + k, 0.6 + k * 0.4); };
  flame(0);
  return { group, flame };
}

const KITE = [['#d95b4a', '#f4c95a', '#4c8f5a', '#86bfe0'], ['#e8759c', '#fdf8ea', '#86bfe0', '#f4c95a']];

/**
 * Воздушный змей высотой ~0.75: ромб из четырёх клиньев разного цвета, чуть выгнут по крестовине (как натянутая
 * бумага), сзади реечный крест, внизу хвост на нитке с бантиками. wave(t) — хвост вьётся на ветру.
 */
export function paperKite(materials, seed = Math.random()) {
  const colors = KITE[Math.floor(seed * KITE.length) % KITE.length];
  const group = new THREE.Group();
  const T = [0, 0.32, 0], L = [-0.2, 0.08, 0], R = [0.2, 0.08, 0], B = [0, -0.3, 0], C = [0, 0.08, -0.05];
  const tri = (a, b, c) => { const g = new THREE.BufferGeometry(); g.setAttribute('position', new THREE.Float32BufferAttribute([...a, ...b, ...c], 3)); return g; };
  [[T, L, C], [T, C, R], [L, B, C], [C, B, R]].forEach((f, i) => group.add(piece(materials, tri(...f), colors[i])));
  const spine = piece(materials, new THREE.BoxGeometry(0.012, 0.62, 0.012), '#8a5a2e');
  spine.position.set(0, 0.01, -0.055);
  const spar = piece(materials, new THREE.BoxGeometry(0.4, 0.012, 0.012), '#8a5a2e');
  spar.position.set(0, 0.08, -0.06);
  group.add(spine, spar);
  // хвост: бантики на нитке, каждый следующий запаздывает по волне
  const bows = [];
  for (let i = 0; i < 5; i++) {
    const bow = new THREE.Group();
    for (const s of [1, -1]) {
      const wing = piece(materials, new THREE.ConeGeometry(0.035, 0.06, 4), colors[(i + 1) % 4]);
      wing.rotation.z = s * Math.PI / 2;
      wing.position.x = -s * 0.03;
      bow.add(wing);
    }
    group.add(bow);
    bows.push(bow);
  }
  const knots = bows.map(() => { const k = piece(materials, new THREE.BoxGeometry(0.006, 0.1, 0.006), '#fdf8ea'); group.add(k); return k; });
  const wave = (t) => {
    let px = 0, py = -0.3;
    bows.forEach((bow, i) => {
      const x = Math.sin(t * 3.2 - i * 0.9) * 0.05 * (i + 1), y = -0.3 - (i + 1) * 0.1;
      bow.position.set(x, y, 0);
      bow.rotation.z = Math.sin(t * 3.2 - i * 0.9) * 0.4;
      knots[i].position.set((px + x) / 2, (py + y) / 2, 0);
      knots[i].rotation.z = Math.atan2(x - px, py - y) * -1;
      px = x; py = y;
    });
  };
  wave(0);
  return { group, wave };
}

/**
 * Тучка шириной ~0.9: пухлые гранёные комки, плоская снизу, серо-голубая (дождевая). rain(n) — n капель-слезинок
 * под ней; каждая — { mesh }, падают сами (их двигает событие).
 */
export function paperCloud(materials) {
  const group = new THREE.Group();
  const PUFFS = [[-0.3, 0, 0, 0.2], [-0.1, 0.07, 0.02, 0.26], [0.14, 0.05, -0.02, 0.24], [0.33, -0.01, 0.03, 0.17], [0.02, -0.02, 0.12, 0.2], [-0.05, 0.12, -0.1, 0.2]];
  PUFFS.forEach(([x, y, z, r], i) => {
    const g = new THREE.IcosahedronGeometry(r, 1);
    g.scale(1, 0.82, 0.9);
    const m = piece(materials, g, i % 2 ? '#e4ebf2' : '#cfdae6');
    m.position.set(x, y, z);
    group.add(m);
  });
  const drop = () => {
    const d = new THREE.Group();
    const tip = piece(materials, new THREE.ConeGeometry(0.022, 0.05, 6), '#6fb3e0');
    tip.position.y = 0.03;
    const body = piece(materials, new THREE.IcosahedronGeometry(0.024, 0), '#6fb3e0');
    d.add(tip, body);
    d.traverse((o) => { o.castShadow = false; });
    return d;
  };
  return { group, drop };
}

/**
 * Пикник на пледе: плетёная корзинка с ручкой, пирог и пузатый чайник — объёмные. Ставятся на плед (его печатает
 * атлас событий); open(k) — встают из пледа (0 — лежат, 1 — стоят).
 */
export function paperPicnic(materials) {
  const group = new THREE.Group();
  const at = (m, x, y, z) => { m.position.set(x, y, z); return m; };
  const basket = new THREE.Group();
  basket.add(
    at(piece(materials, new THREE.CylinderGeometry(0.1, 0.085, 0.1, 8), '#b07a3e'), 0, 0.05, 0),
    at(piece(materials, new THREE.CylinderGeometry(0.105, 0.105, 0.02, 8), '#8a5a2e'), 0, 0.1, 0),
    at(piece(materials, new THREE.BoxGeometry(0.16, 0.012, 0.13), '#d95b4a'), 0.01, 0.112, 0.01), // салфетка из-под крышки
  );
  const handle = piece(materials, new THREE.TorusGeometry(0.08, 0.008, 4, 10, Math.PI), '#8a5a2e');
  handle.position.y = 0.1;
  basket.add(handle);
  const pie = new THREE.Group();
  pie.add(
    at(piece(materials, new THREE.CylinderGeometry(0.075, 0.065, 0.035, 10), '#c98a4a'), 0, 0.018, 0),
    at(piece(materials, new THREE.CylinderGeometry(0.06, 0.075, 0.015, 10), '#e7b866'), 0, 0.042, 0),
    at(piece(materials, new THREE.IcosahedronGeometry(0.014, 0), '#b8323a'), 0.02, 0.054, 0),
    at(piece(materials, new THREE.IcosahedronGeometry(0.012, 0), '#b8323a'), -0.025, 0.053, 0.015),
  );
  const teapot = new THREE.Group();
  const pot = new THREE.IcosahedronGeometry(0.075, 1);
  pot.scale(1, 0.85, 1);
  teapot.add(
    at(piece(materials, pot, '#86bfe0'), 0, 0.065, 0),
    at(piece(materials, new THREE.ConeGeometry(0.045, 0.04, 8), '#fdf8ea'), 0, 0.14, 0),
    at(piece(materials, new THREE.IcosahedronGeometry(0.014, 0), '#fdf8ea'), 0, 0.165, 0),
  );
  const spout = at(piece(materials, new THREE.CylinderGeometry(0.01, 0.02, 0.08, 6), '#86bfe0'), 0.08, 0.08, 0);
  spout.rotation.z = -0.8;
  const ear = at(piece(materials, new THREE.TorusGeometry(0.035, 0.009, 4, 8), '#fdf8ea'), -0.075, 0.07, 0);
  teapot.add(spout, ear);
  const things = [[basket, -0.22, -0.14, 0.4], [pie, 0.06, 0.04, 0], [teapot, 0.26, -0.1, -0.5]];
  for (const [m, x, z, ry] of things) { m.position.set(x, 0.006, z); m.rotation.y = ry; group.add(m); }
  const open = (k) => { for (const [m] of things) { m.visible = k > 0.01; m.scale.set(1, Math.max(0.01, k), 1); } };
  open(0);
  return { group, open };
}
