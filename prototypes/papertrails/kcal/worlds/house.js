// KcalAI: свой дом мира дня — коробка из бумажных карточек атласа мира, как раскладной домик в книжке: фасад с
// дверью, задняя стена, боковые стены с фронтонами, два ската крыши. Каждая стена — своя петля у земли и ложится
// наружу (фасад — к камере, задняя — назад, боковые — вбок); скаты крыши — на петлях фасада и ложатся с ним в одну
// плоскость. Имена — как у домов tiles.glb (src/world/world.js HOUSE_RX: дом растёт целиком).
//
// Размеры — от рисунков: высота стены у карниза h, ширина фасада — по его пропорции, глубина и наклон крыши — по
// боковой стене (карниз — там, где её контур перестаёт быть прямоугольным).
import * as THREE from 'three';
import { cardGeometry } from './cards.js';

const OVERHANG = 0.05; // свес крыши за стены

/** Доля высоты боковой стены до карниза: самая высокая точка контура у её левого и правого края. */
function eaveShare(outline) {
  let u0 = 1, u1 = 0;
  for (const [u] of outline) { u0 = Math.min(u0, u); u1 = Math.max(u1, u); }
  let e = 0;
  for (const [u, v] of outline) if (u - u0 < 0.04 || u1 - u < 0.04) e = Math.max(e, v);
  return Math.min(0.92, Math.max(0.3, e));
}

function hingeOf(name, foldAngle, piece) {
  const h = new THREE.Object3D();
  h.name = name;
  h.userData = { hinge: true, foldAngle, delay: piece.delay, layer: piece.layer };
  return h;
}

function card(name, geometry, material) {
  const m = new THREE.Mesh(geometry, material);
  m.name = name + '_card';
  m.castShadow = true;
  m.receiveShadow = true;
  return m;
}

/**
 * Дом piece = { house: 'cottage_a', front, side, back, roof (места атласа), x, z (середина), h (высота стены),
 * ry (градусы), d (глубина), rise (высота фронтона над карнизом) }: петли верхнего
 * уровня плитки.
 */
export function buildHouse(piece, world, at, material, layerY) {
  const S = (n) => { const s = world.sprites[n]; if (!s) throw new Error('нет места ' + n); return s; };
  const fs = S(piece.front), ss = S(piece.side), bs = S(piece.back), rs = S(piece.roof);
  const H = piece.h;
  const w = H * fs.rect[2] / fs.rect[3];
  const e = eaveShare(ss.outline);
  // высота боковой стены до конька и глубина — по рисунку; rise и d задают их сами (двухэтажный дом: стена у
  // карниза высокая, а фронтон рисунка — как у одноэтажного), тогда боковая стена тянется по-разному ниже и выше карниза
  const rise = piece.rise ?? H / e - H;
  const hs = H + rise;
  const d = piece.d ?? hs * ss.rect[2] / ss.rect[3];
  const pitch = Math.atan2(rise, d / 2);
  const slope = Math.hypot(rise, d / 2) + OVERHANG;
  const base = piece.house;
  const y0 = layerY;
  const ry = THREE.MathUtils.degToRad(piece.ry || 0);
  const flat = Math.PI / 2 - 0.012;
  const parts = [];
  // система дома: x вдоль фасада, z к камере, середина — (piece.x, piece.z)
  const place = (hinge, lx, lz, turn) => {
    const c = Math.cos(ry), s = Math.sin(ry);
    hinge.position.set(piece.x + lx * c + lz * s, y0, piece.z - lx * s + lz * c);
    hinge.rotation.y = ry + turn;
    parts.push(hinge);
  };

  // фасад: петля у земли спереди, ложится к камере
  const front = hingeOf(base + '_front', flat, piece);
  front.add(card(base + '_front_1', cardGeometry(fs, at, H).geometry, material));
  place(front, 0, d / 2, 0);

  // скаты крыши — на фасаде: передний от карниза вверх-назад, задний от конька вниз-назад; сложенные — в плоскости фасада
  const a = Math.PI / 2 - pitch;
  const roofF = hingeOf(base + '_roof_f', a, piece);
  roofF.position.set(0, H, 0.004);
  roofF.rotation.x = -a;
  const W = w + 2 * OVERHANG;
  const roofGeo = () => cardGeometry(rs, at, slope, (u, v) => [(u - 0.5) * W, v * slope]).geometry;
  roofF.add(card(base + '_roof_f_1', roofGeo(), material));
  const roofB = hingeOf(base + '_roof_b', 2 * pitch, piece);
  roofB.position.set(0, slope - OVERHANG, 0);
  roofB.rotation.x = -2 * pitch;
  roofB.add(card(base + '_roof_b_1', roofGeo(), material));
  roofF.add(roofB);
  front.add(roofF);

  // задняя стена: ложится назад
  const back = hingeOf(base + '_back', flat, piece);
  back.add(card(base + '_back_1', cardGeometry(bs, at, H, (u, v) => [(u - 0.5) * w, v * H]).geometry, material)); // во всю ширину фасада
  place(back, 0, -d / 2, Math.PI);

  // боковые стены с фронтонами: ложатся вбок наружу
  for (const [side, turn] of [['l', -Math.PI / 2], ['r', Math.PI / 2]]) {
    const wall = hingeOf(base + '_wall_' + side, flat, piece);
    const sideMap = (u, v) => [(u - 0.5) * d, v <= e ? v / e * H : H + (v - e) / (1 - e) * rise];
    wall.add(card(base + '_wall_' + side + '_1', cardGeometry(ss, at, hs, sideMap).geometry, material));
    place(wall, side === 'l' ? -w / 2 : w / 2, 0, turn);
  }

  return parts;
}
