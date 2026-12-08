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
