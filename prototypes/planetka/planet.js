'use strict';
// Планетка — черновик мира прогулки: мультяшная крошечная планета, всё рисуется кодом (ни одной картинки).
// Герой стоит наверху, планета катится под ним; новые вещи встают из-за горизонта, их порядок задаёт хэш номера
// места — мир бесконечный и не повторяется. Обводка чернилами, плоский цвет и одна тень-полумесяц.

const cv = document.getElementById('c'), ctx = cv.getContext('2d');
const INK = '#3a2734', LW = 2.2;
const TAU = Math.PI * 2;
let W, H, DPR, R, U, CX, CY;

function resize() {
  DPR = Math.min(devicePixelRatio || 1, 2);
  W = innerWidth; H = innerHeight;
  cv.width = Math.round(W * DPR); cv.height = Math.round(H * DPR);
  R = Math.min(W, H) * 0.56;
  U = R / 200; // все вещи рисуются в единицах планеты радиуса 200
  CX = W / 2; CY = H * (W < H ? 0.58 : 0.6) + R;
}
addEventListener('resize', resize); resize();

// ---------- цвет ----------
const lerp = (a, b, t) => a + (b - a) * t;
const hex = (c) => { const n = parseInt(c.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; };
const mix = (a, b, t) => { const A = hex(a), B = hex(b); return '#' + A.map((v, i) => Math.round(lerp(v, B[i], t)).toString(16).padStart(2, '0')).join(''); };
const cache = {};
let NIGHT = 0; // 0 день … 1 ночь: краски мира темнеют и синеют, огни — нет
const tint = (c) => { const q = Math.round(NIGHT * 20); const k = c + q; return cache[k] ||= mix(c, '#272a5c', q / 20 * 0.62); };
const dark = (c) => cache['d' + c] ||= mix(c, '#4a2a5a', 0.3);

// ---------- рисование: обводка, заливка, тень ----------
function part(path, col, sh = 3, raw = false) {
  const c = raw ? col : tint(col);
  path(); ctx.lineWidth = LW * 2; ctx.strokeStyle = INK; ctx.lineJoin = 'round'; ctx.lineCap = 'round'; ctx.stroke();
  ctx.save(); path(); ctx.clip();
  ctx.fillStyle = sh ? dark(c) : c; ctx.fill();
  if (sh) { ctx.translate(-sh, -sh * 0.7); path(); ctx.fillStyle = c; ctx.fill(); }
  ctx.restore();
}
const C = (x, y, r) => () => { ctx.beginPath(); ctx.arc(x, y, r, 0, TAU); };
const E = (x, y, rx, ry, a = 0) => () => { ctx.beginPath(); ctx.ellipse(x, y, rx, ry, a, 0, TAU); };
const RR = (x, y, w, h, r) => () => { ctx.beginPath(); ctx.roundRect(x, y, w, h, r); };
const P = (...p) => () => { ctx.beginPath(); for (let i = 0; i < p.length; i += 2) ctx[i ? 'lineTo' : 'moveTo'](p[i], p[i + 1]); ctx.closePath(); };
const BLOB = (cs) => () => { ctx.beginPath(); for (const [x, y, r] of cs) { ctx.moveTo(x + r, y); ctx.arc(x, y, r, 0, TAU); } };
function line(pts, col, w) { // стебель, жердь: чернильная линия и цвет поверх
  for (const [c, lw] of [[INK, w + LW * 2], [tint(col), w]]) {
    ctx.beginPath(); ctx.moveTo(pts[0], pts[1]);
    if (pts.length === 6) ctx.quadraticCurveTo(pts[2], pts[3], pts[4], pts[5]); else ctx.lineTo(pts[2], pts[3]);
    ctx.strokeStyle = c; ctx.lineWidth = lw; ctx.lineCap = 'round'; ctx.stroke();
  }
}
function tuft(x, y, h, col, n = 3) {
  for (let i = 0; i < n; i++) {
    const a = (i - (n - 1) / 2) * 0.45;
    ctx.save(); ctx.translate(x, y); ctx.rotate(a); part(E(0, -h / 2, h * 0.2, h / 2), col, 1); ctx.restore();
  }
}
let lights = []; // огни кадра: окна, фонарь, глаза кошмаров — рисуются поверх, ночью ярче
function glow(x, y, r, col, k = 1) {
  const p = ctx.getTransform().transformPoint(new DOMPoint(x, y));
  lights.push({ x: p.x / DPR, y: p.y / DPR, r: r * U, col, k });
}

// ---------- вещи на планете (единицы: земля в 0, вверх — минус y) ----------
const WOOD = '#b9774a', LEAF = '#6dbb4a', CREAM = '#fbe6c4', ROOF = '#e65b48';
const ITEMS = {
  tree(r, t) {
    const h = 34 + r(1) * 20, cr = 13 + r(3) * 6;
    part(P(-4, 2, 4, 2, 2.5, -h * 0.7, -2.5, -h * 0.7), '#a8673d', 2);
    ctx.save(); ctx.translate(0, -h * 0.6); ctx.rotate(Math.sin(t * 1.3 + r(2) * 6) * 0.04); ctx.translate(0, h * 0.6);
    part(BLOB([[0, -h, cr], [-cr * 0.8, -h + cr * 0.4, cr * 0.75], [cr * 0.8, -h + cr * 0.45, cr * 0.72], [0, -h - cr * 0.55, cr * 0.7]]), r(4) < 0.5 ? '#6dbb4a' : '#88c950', 5);
    if (r(5) < 0.5) for (let i = 0; i < 4; i++) part(C((r(10 + i) - 0.5) * cr * 1.6, -h + (r(20 + i) - 0.3) * cr, 2.6), '#ff6b5a', 1);
    ctx.restore();
  },
  pine(r) {
    const h = 40 + r(1) * 16;
    part(RR(-3, -8, 6, 10, 1), '#a8673d', 1);
    for (let i = 0; i < 3; i++) { const y = -8 - i * h * 0.26, w = 16 - i * 4; part(P(-w, y, 0, y - h * 0.42, w, y), '#4f9a5a', 4); }
  },
  sunflower(r, t) {
    const h = 34 + r(1) * 14, sw = Math.sin(t * 1.6 + r(2) * 6) * 3;
    line([0, 0, sw * 0.3, -h * 0.5, sw, -h], '#5fb548', 3);
    part(E(-6, -h * 0.4, 6, 2.6, -0.4), LEAF, 1); part(E(6, -h * 0.55, 6, 2.6, 0.4), LEAF, 1);
    ctx.save(); ctx.translate(sw, -h); ctx.rotate(Math.sin(t + r(3) * 5) * 0.15);
    const pet = []; for (let i = 0; i < 10; i++) pet.push([Math.cos(i * TAU / 10) * 7, Math.sin(i * TAU / 10) * 7, 4.2]);
    part(BLOB(pet), '#ffd23f', 2); part(C(0, 0, 5.5), '#8a4b2a', 1.5);
    ctx.restore();
  },
  carrots(r) {
    part(E(0, 0, 22, 6), '#9a5a36', 2);
    for (let i = -1; i <= 1; i++) { tuft(i * 12, -4, 11 + r(i + 5) * 4, '#5fb548'); part(E(i * 12, -3, 3.8, 3), '#f28a30', 1); }
  },
  pumpkin(r) {
    const s = 0.8 + r(1) * 0.5; ctx.save(); ctx.scale(s, s);
    part(E(0, -1, 16, 3), '#5fb548', 0);
    part(E(-6, -9, 8, 9), '#f39a3a', 2); part(E(6, -9, 8, 9), '#f39a3a', 2); part(E(0, -9.5, 7, 10), '#f6a845', 2);
    part(RR(-1.5, -23, 3, 6, 1), '#6b8f3a', 0); part(E(5, -20, 5, 2.4, -0.3), LEAF, 1);
    ctx.restore();
  },
  cabbage(r) {
    const s = 0.85 + r(1) * 0.3; ctx.save(); ctx.scale(s, s);
    part(E(-9, -5, 7, 5, -0.4), '#8ccf6a', 1); part(E(9, -5, 7, 5, 0.4), '#8ccf6a', 1);
    part(C(0, -9, 9.5), '#c4e8a0', 3); part(E(-2, -10, 4.5, 7, 0.3), '#d9f2bd', 0);
    ctx.restore();
  },
  house(r, t) {
    const wall = r(1) < 0.5 ? CREAM : '#f6d2b8', roof = r(2) < 0.5 ? ROOF : '#7e7fd0';
    part(RR(9, -50, 7, 14, 1), '#c45540', 1);
    part(RR(-19, -30, 38, 30, 2), wall, 4);
    part(RR(-13, -17, 10, 17, [5, 5, 0, 0]), WOOD, 2);
    const win = NIGHT > 0.3 ? '#ffd56a' : '#9fd3e6';
    part(RR(4, -24, 10, 10, 2), win, 0, NIGHT > 0.3); line([9, -24, 9, -14], CREAM, 1.2);
    glow(9, -19, 34, '#ffc85a', 1);
    part(P(-25, -27, 0, -48, 25, -27), roof, 4);
    for (let i = 0; i < 3; i++) { // дым из трубы
      const k = (t * 0.35 + i / 3 + r(3)) % 1;
      ctx.globalAlpha = (1 - k) * 0.85; C(12.5 + Math.sin(k * 6) * 3, -54 - k * 26, 3 + k * 5)(); ctx.fillStyle = tint('#f3eef5'); ctx.fill(); ctx.globalAlpha = 1;
    }
  },
  windmill(r, t) {
    part(P(-11, 0, 11, 0, 7, -46, -7, -46), CREAM, 4);
    part(RR(-4, -13, 8, 13, [4, 4, 0, 0]), WOOD, 1);
    part(P(-10, -44, 0, -56, 10, -44), ROOF, 3);
    ctx.save(); ctx.translate(0, -48); ctx.rotate(t * 0.8 + r(1) * 6);
    for (let i = 0; i < 4; i++) { ctx.rotate(TAU / 4); part(RR(-1.5, -30, 3, 30, 1), WOOD, 0); part(RR(1.5, -29, 7, 18, 1), '#fff3dd', 1); }
    part(C(0, 0, 3), '#8a4b2a', 0);
    ctx.restore();
  },
  fence(r) {
    for (const x of [-15, 0, 15]) part(RR(x - 2, -15, 4, 15, [2, 2, 0, 0]), WOOD, 1);
    part(RR(-18, -12, 36, 3, 1.5), '#c98a5a', 0); part(RR(-18, -6, 36, 3, 1.5), '#c98a5a', 0);
    if (r(1) < 0.5) tuft(-9, 0, 8, LEAF);
  },
  mailbox() {
    part(RR(-1.5, -18, 3, 18, 1), WOOD, 0);
    part(RR(-8, -27, 16, 10, [5, 5, 1, 1]), '#5b8fd8', 2); part(RR(6, -32, 2, 8, 1), '#ff6b5a', 0);
  },
  mushroom(r) {
    const s = 0.8 + r(1) * 0.5; ctx.save(); ctx.scale(s, s);
    part(RR(-3, -9, 6, 9, 2), CREAM, 1);
    part(() => { ctx.beginPath(); ctx.ellipse(0, -8, 10, 9, 0, Math.PI, 0); ctx.closePath(); }, '#e8534a', 3);
    part(C(-4, -12, 1.8), '#ffffff', 0); part(C(3, -14, 1.5), '#ffffff', 0);
    ctx.restore();
  },
  rock(r) { part(E(0, -3, 8 + r(1) * 5, 5 + r(2) * 3), '#bdb4cc', 2); },
  flowers(r) {
    const cols = ['#ff7aa2', '#ffd23f', '#9f8cf0', '#ffffff'];
    for (let i = 0; i < 4; i++) {
      const x = (i - 1.5) * 6, h = 8 + r(i + 1) * 8;
      line([x, 0, x, -h], '#5fb548', 1.5); part(C(x, -h, 3), cols[Math.floor(r(i + 9) * 4)], 1);
    }
  },
  grass() { part(P(-6, 1, -4, -7, -1.5, -2, 0.5, -9, 2.5, -2, 5, -6, 7, 1), '#6fbf4a', 1); },
  haystack() {
    part(E(0, -9, 15, 11), '#f2c95c', 3);
    for (const a of [-0.6, 0, 0.6]) line([Math.sin(a) * 9, -15, Math.sin(a) * 12, -3], '#d9a73c', 0.8);
  },
  blocks() { // кубики-игрушки
    const cube = (x, y, col, ch) => {
      part(RR(x, y, 12, 12, 2.5), col, 2);
      ctx.fillStyle = INK; ctx.font = '900 8px system-ui'; ctx.textAlign = 'center'; ctx.fillText(ch, x + 6, y + 9);
    };
    cube(-13, -12, '#ff8c6b', 'К'); cube(1, -12, '#7cc6f0', 'А'); cube(-6, -24, '#ffd45a', 'Л');
  },
  scarecrow(r, t) {
    line([0, 0, 0, -36], WOOD, 2.5); line([-14, -26, 14, -26], WOOD, 2);
    ctx.save(); ctx.translate(0, -26); ctx.rotate(Math.sin(t * 1.2 + r(1) * 5) * 0.05);
    part(P(-11, -4, 11, -4, 8, 10, -8, 10), '#7c9ed8', 3);
    part(C(0, -10, 6), '#f2c95c', 2);
    part(E(0, -15, 11, 2.4), '#a8673d', 0); part(RR(-6, -22, 12, 7, [3, 3, 0, 0]), '#a8673d', 1);
    ctx.restore();
  },
  // дальний ряд: выглядывает из-за горизонта, светлее и площе
  hill(r) { part(E(0, 0, 34 + r(1) * 24, 20 + r(2) * 14), '#a9d87a', 0); },
  farTree(r) {
    const h = 30 + r(1) * 26;
    line([0, 0, 0, -h], '#b38b6b', 3);
    part(BLOB([[0, -h, 12], [-8, -h + 6, 9], [8, -h + 5, 9]]), '#a3d17c', 0);
  },
};
// большие вещи — только на чётных местах, нечётные остаются мелочи: большим хватает места
const BIG = [['house', 3], ['tree', 4], ['pine', 1.5], ['windmill', 1.2], ['scarecrow', 1.2], ['blocks', 1], ['haystack', 1.4], ['sunflower', 3]];
const SMALL = [['carrots', 3], ['pumpkin', 3], ['cabbage', 2.4], ['fence', 2], ['mushroom', 1.4], ['rock', 1.3], ['flowers', 3], ['mailbox', 0.6], ['sunflower', 1.5], [null, 2.2]];
const FAR = [['hill', 2], ['farTree', 3], [null, 1]];

function hash(k, s) {
  let x = Math.imul(k | 0, 0x9e3779b1) ^ Math.imul(s + 1, 0x85ebca6b);
  x ^= x >>> 15; x = Math.imul(x, 0x2c1b3c6d); x ^= x >>> 12; x = Math.imul(x, 0x297a2d39); x ^= x >>> 15;
  return (x >>> 0) / 4294967296;
}
function pick(list, v) {
  const sum = list.reduce((s, [, w]) => s + w, 0);
  let a = v * sum; for (const [n, w] of list) { if ((a -= w) < 0) return n; }
  return list[list.length - 1][0];
}

// ---------- небо ----------
const SKY = [ // верх, середина, низ; ночь; огни
  { sky: ['#7cc5ec', '#b9e3f0', '#fbefd2'], night: 0, name: 'День' },
  { sky: ['#6c5aa8', '#e98aa0', '#ffc48a'], night: 0.35, name: 'Вечер' },
  { sky: ['#16173a', '#2c2a5c', '#4c3f78'], night: 1, name: 'Ночь' },
  { sky: ['#8db3e6', '#f2c6d8', '#ffe3b8'], night: 0.2, name: 'Утро' },
];
const STARS = Array.from({ length: 90 }, (_, i) => [hash(i, 1), hash(i, 2) * 0.7, hash(i, 3)]);
const CLOUDS = Array.from({ length: 7 }, (_, i) => ({ a: (i / 7) * TAU, h: 60 + hash(i, 4) * 160, s: 0.7 + hash(i, 5) * 0.7 }));
const MARES = Array.from({ length: 7 }, (_, i) => ({ a: (i / 6 - 0.5) * 1.5, h: 50 + hash(i, 6) * 70, p: hash(i, 7) * 10 }));

let tod = 0, todTarget = 0; // время суток 0..4 по кругу
function skyState() {
  const i = Math.floor(tod) % 4, j = (i + 1) % 4, f = tod - Math.floor(tod);
  const s = f * f * (3 - 2 * f);
  return { cols: SKY[i].sky.map((c, k) => mix(c, SKY[j].sky[k], s)), night: lerp(SKY[i].night, SKY[j].night, s) };
}
function drawSky(st, t) {
  const g = ctx.createLinearGradient(0, 0, 0, CY - R + 40);
  g.addColorStop(0, st.cols[0]); g.addColorStop(0.55, st.cols[1]); g.addColorStop(1, st.cols[2]);
  ctx.fillStyle = g; ctx.fillRect(0, 0, W, H);
  if (NIGHT > 0.05) for (const [x, y, p] of STARS) {
    ctx.globalAlpha = NIGHT * (0.5 + 0.5 * Math.sin(t * 2 + p * 20));
    ctx.fillStyle = '#fff8dc'; ctx.fillRect(x * W, y * (CY - R), 2, 2);
  }
  ctx.globalAlpha = 1;
  // солнце днём справа, к вечеру садится; ночью слева луна
  const ph = (tod % 4) / 4 * TAU;
  const sun = { x: W * (0.5 + 0.32 * Math.cos(ph - 0.3)), y: (CY - R) * (0.45 - 0.35 * Math.cos(ph)) };
  const moon = { x: W * (0.5 - 0.3 * Math.cos(ph - 0.3)), y: (CY - R) * (0.45 + 0.33 * Math.cos(ph)) };
  for (const [b, col, a] of [[sun, '#fff1b8', 1 - NIGHT], [moon, '#f4f0ff', Math.max(0, NIGHT - 0.5) * 2]]) {
    if (a < 0.03) continue;
    const r = 26 * U;
    const gl = ctx.createRadialGradient(b.x, b.y, r * 0.5, b.x, b.y, r * 5);
    gl.addColorStop(0, col + 'aa'); gl.addColorStop(1, col + '00');
    ctx.globalAlpha = a; ctx.fillStyle = gl; ctx.fillRect(b.x - r * 5, b.y - r * 5, r * 10, r * 10);
    ctx.beginPath(); ctx.arc(b.x, b.y, r, 0, TAU); ctx.fillStyle = col; ctx.fill();
  }
  ctx.globalAlpha = 1;
}
function drawClouds(st, s, dt) {
  const c = mix('#ffffff', st.cols[1], 0.35), sh = mix(c, st.cols[0], 0.35);
  for (const k of CLOUDS) {
    k.a += dt * 0.012;
    const a = k.a - s * 0.4, x = CX + Math.sin(a) * (R + k.h * U), y = CY - Math.cos(a) * (R + k.h * U);
    if (y > CY - R * 0.4 || x < -200 || x > W + 200) continue;
    ctx.save(); ctx.translate(x, y); ctx.scale(U * k.s, U * k.s);
    for (const [col, dy] of [[sh, 4], [c, 0]]) {
      ctx.beginPath(); for (const [px, py, r] of [[-22, 0, 12], [-6, -8, 16], [12, -4, 13], [26, 2, 9], [0, 4, 12]]) { ctx.moveTo(px + r, py + dy); ctx.arc(px, py + dy, r, 0, TAU); }
      ctx.fillStyle = col; ctx.fill();
    }
    ctx.restore();
  }
}

// ---------- планета ----------
function drawPlanet(s) {
  const path = () => {
    ctx.beginPath();
    for (let i = 0; i <= 240; i++) { const a = i / 240 * TAU, r = R + Math.sin((a + s) * 90) * 0.9 * U; ctx.lineTo(CX + Math.sin(a) * r, CY - Math.cos(a) * r); }
  };
  path(); ctx.lineWidth = LW * 2.4 * U; ctx.strokeStyle = INK; ctx.stroke();
  const g = ctx.createRadialGradient(CX - R * 0.3, CY - R * 0.8, R * 0.1, CX, CY, R);
  g.addColorStop(0, tint('#b5e36e')); g.addColorStop(0.6, tint('#86c556')); g.addColorStop(1, tint('#5d9e4a'));
  path(); ctx.fillStyle = g; ctx.fill();
  ctx.save(); path(); ctx.clip();
  // пятна и камешки внутри планеты катятся вместе с ней — по ним видно, что идём
  for (let k = 0; k < 26; k++) {
    const a = k * 0.9 + hash(k, 8) - s, d = R * (0.35 + hash(k, 9) * 0.55);
    const x = CX + Math.sin(a) * d, y = CY - Math.cos(a) * d;
    ctx.beginPath(); ctx.ellipse(x, y, (8 + hash(k, 10) * 16) * U, (5 + hash(k, 11) * 8) * U, a, 0, TAU);
    ctx.fillStyle = tint(k % 3 ? '#77b552' : '#9dd466'); ctx.fill();
  }
  ctx.lineWidth = 7 * U; ctx.strokeStyle = tint('#c8ef86'); ctx.beginPath(); ctx.arc(CX, CY, R - 4 * U, -Math.PI * 0.95, -Math.PI * 0.05); ctx.stroke();
  ctx.restore();
}
function place(theta, lift) {
  ctx.translate(CX, CY); ctx.rotate(theta); ctx.translate(0, -(R + lift * U)); ctx.scale(U, U);
}
const SLOT = 0.12, FAR_SLOT = 0.15;
function drawRow(s, t, far) {
  const step = far ? FAR_SLOT : SLOT;
  const k0 = Math.floor((s - 1.7) / step), k1 = Math.ceil((s + 1.7) / step);
  for (let k = k0; k <= k1; k++) {
    const r = (i) => hash(k, i + (far ? 500 : 0));
    const theta = k * step + (r(90) - 0.5) * step * 0.4 - s;
    const name = far ? pick(FAR, r(0)) : pick(k % 2 ? SMALL : BIG, r(0));
    if (!far && Math.abs(theta) < 0.09 && name) continue; // на месте героя не стоит ничего
    if (name) { ctx.save(); place(theta, far ? -8 : -1); if (r(91) < 0.5 && name !== 'blocks') ctx.scale(-1, 1); ITEMS[name](r, t); ctx.restore(); }
    if (!far && r(92) < 0.55) { ctx.save(); place(theta + step * 0.5, -1); ITEMS.grass(); ctx.restore(); }
  }
}

// ---------- герой и кошмары ----------
function drawHero(t, walking) {
  ctx.save(); place(0, -1); ctx.scale(1.35, 1.35);
  const ph = walking ? t * 9 : 0, bob = walking ? -Math.abs(Math.sin(ph)) * 2 : Math.sin(t * 2) * 0.6;
  part(RR(-7 + Math.sin(ph) * 3, -7, 5, 8, 2), '#3f8f66', 0); part(RR(2 - Math.sin(ph) * 3, -7, 5, 8, 2), '#3f8f66', 0);
  ctx.translate(0, bob);
  tuft(0, -30, 9, '#5fb548', 2);
  part(E(0, -17, 13, 14), '#6cc08b', 4);
  part(E(-4, -21, 3, 3.6), '#fff', 0, true); part(E(5, -21, 3, 3.6), '#fff', 0, true);
  ctx.fillStyle = INK; ctx.beginPath(); ctx.arc(-3, -20.5, 1.6, 0, TAU); ctx.arc(6, -20.5, 1.6, 0, TAU); ctx.fill();
  ctx.fillStyle = tint('#ff9aa6'); ctx.beginPath(); ctx.ellipse(-8, -15, 2.4, 1.4, 0, 0, TAU); ctx.ellipse(9, -15, 2.4, 1.4, 0, 0, TAU); ctx.fill();
  part(RR(-14, -14, 9, 9, 2), '#e14b4b', 2);
  if (NIGHT > 0.25) { // фонарик: ночью герой несёт свет, кошмары его боятся
    line([11, -12, 17, -20], WOOD, 1.4);
    part(RR(14.5, -20, 6, 7, 2), '#ffd56a', 0, true); glow(17.5, -16.5, 70, '#ffd27a', 1.2);
  }
  ctx.restore();
}
function drawMares(t, dt) {
  if (NIGHT < 0.4) return;
  const k = (NIGHT - 0.4) / 0.6;
  for (const m of MARES) {
    m.a += Math.sin(t * 0.3 + m.p) * dt * 0.03;
    const shy = Math.max(0, 0.35 - Math.abs(m.a)) * 120; // фонарь героя отгоняет их вверх
    const h = m.h + shy + Math.sin(t * 1.5 + m.p) * 6;
    const x = CX + Math.sin(m.a) * (R + h * U), y = CY - Math.cos(m.a) * (R + h * U);
    ctx.save(); ctx.translate(x, y); ctx.scale(U * 0.9, U * 0.9); ctx.globalAlpha = k;
    part(() => {
      ctx.beginPath();
      for (let i = 0; i <= 14; i++) { const a = i / 14 * TAU, r = (i % 2 ? 9 : 13) + Math.sin(t * 4 + i + m.p) * 1.2; ctx.lineTo(Math.cos(a) * r, Math.sin(a) * r); }
      ctx.closePath();
    }, '#4b2f6b', 3, true);
    part(E(-4, -2, 2.6, 3.4), '#ffe066', 0, true); part(E(4, -2, 2.6, 3.4), '#ffe066', 0, true);
    glow(0, -2, 22, '#ffe066', 0.5 * k);
    ctx.restore();
  }
  ctx.globalAlpha = 1;
}
function drawLights() {
  const a = Math.max(0, (NIGHT - 0.15) / 0.85);
  if (a <= 0) { lights = []; return; }
  ctx.globalCompositeOperation = 'lighter';
  for (const l of lights) {
    const g = ctx.createRadialGradient(l.x, l.y, 0, l.x, l.y, l.r);
    g.addColorStop(0, l.col + '55'); g.addColorStop(1, l.col + '00');
    ctx.globalAlpha = a * Math.min(1, l.k); ctx.fillStyle = g; ctx.fillRect(l.x - l.r, l.y - l.r, l.r * 2, l.r * 2);
  }
  ctx.globalAlpha = 1; ctx.globalCompositeOperation = 'source-over'; lights = [];
}

// ---------- ход ----------
let walking = false, s = 0, v = 0, last = performance.now(), drag = null;
const go = document.getElementById('go'), timeBtn = document.getElementById('time');
go.onclick = () => { walking = !walking; go.textContent = walking ? 'Стоп' : 'Идти'; };
timeBtn.onclick = () => { todTarget += 1; timeBtn.textContent = SKY[(Math.round(todTarget) + 1) % 4].name; };
cv.onpointerdown = (e) => { drag = e.clientX; cv.setPointerCapture(e.pointerId); };
cv.onpointermove = (e) => { if (drag !== null) { s -= (e.clientX - drag) / R; drag = e.clientX; } };
cv.onpointerup = () => { drag = null; };

function frame(now) {
  const dt = Math.min(0.05, (now - last) / 1000), t = now / 1000; last = now;
  v = lerp(v, walking ? 0.11 : 0, Math.min(1, dt * 3)); s += v * dt;
  tod += (todTarget - tod) * Math.min(1, dt * 1.2);
  const st = skyState(); NIGHT = st.night;
  ctx.setTransform(DPR, 0, 0, DPR, 0, 0);
  drawSky(st, t);
  drawClouds(st, s, dt);
  ctx.save(); drawRow(s, t, true); ctx.restore();
  drawPlanet(s);
  drawRow(s, t, false);
  drawHero(t, v > 0.02);
  drawMares(t, dt);
  ctx.setTransform(DPR, 0, 0, DPR, 0, 0);
  drawLights();
  requestAnimationFrame(frame);
}
requestAnimationFrame(frame);
