// KcalAI: сюжеты прогулки, как в мультике. Дорожка решает, чем заняты друзья (story-math.js): идут — шагают следом;
// постояли — привал: костёр, чай, хлеб с сыром; стоят долго — дремлют; пошли — вскочили и догоняют. Рядом домик —
// кто-то прыжками забегает в гости и возвращается с гостинцем. И по месту: у пруда рыбачат, в снегу играют в
// снежки, в поле устраивают пикник, в лесу пугаются. Только мир: в дневник ничего не пишется.
import * as THREE from 'three';
import { campStories, nearestHouse, pickStory, placeStories, stage, walkStories } from './story-math.js';
import { biomeAt } from '../src/core/biomes.js';
import { banner } from './events.js';
import { eventCard, hasEventArt } from './event-art.js';
import { gait } from './friends.js';
import { paperPicnic } from './paper3d.js';
import { STEP_UNITS, laneX } from './lane.js';
import { clearSpot } from './friends-math.js';
import { TTT_STEPS, matchAt, movesDue, pickMove, playedToday, winner } from './ttt-math.js';

const TREATS = ['с пирожком', 'с баранками', 'с банкой мёда', 'с горстью орехов', 'с куском пирога', 'с яблоком'];
const NAMES = ['Масло', 'Яйцо'];
/** Сколько ждать до следующего сюжета по месту и как долго сидят в гостях, секунды. */
const STORY_PAUSE = 20;
const VISIT_INSIDE = 6;
const HOP_SPEED = 1.7;
/** Чем занят Зёрнышко, пока стоит, и сколько секунд. */
const ACTS = { wave: 3.4, look: 3.2, hop: 1.4, stretch: 2.6, spin: 1.2 };

const pick = (list) => list[Math.floor(Math.random() * list.length)];

function start(pt, materials, friends) {
  const hero = pt.traveller.model;
  let scene = hero;
  while (scene.parent) scene = scene.parent;
  const mesh = (geo, color, x = 0, y = 0, z = 0, extra = {}) => {
    const g = geo.index ? geo.toNonIndexed() : geo;
    g.computeVertexNormals();
    const m = new THREE.Mesh(g, materials.paper({ color, side: THREE.DoubleSide, variant: 'traveller', ...extra }));
    m.position.set(x, y, z);
    m.castShadow = true;
    return m;
  };
  const glow = (color, strength) => ({ emissive: color, emissiveIntensity: strength, fibre: 'none', vary: false });

  // ---- стоянка: поленья крестом, камни, три языка пламени, чашки, хлеб и сыр ----
  const camp = new THREE.Group();
  for (const turn of [0.6, -0.6]) {
    const log = mesh(new THREE.CylinderGeometry(0.035, 0.035, 0.34, 6), '#8a5a33', 0, 0.04, 0);
    log.rotation.set(0, turn, Math.PI / 2);
    camp.add(log);
  }
  for (let i = 0; i < 7; i++) {
    const a = (i / 7) * Math.PI * 2;
    camp.add(mesh(new THREE.IcosahedronGeometry(0.04, 0), '#b9b3a4', Math.cos(a) * 0.19, 0.025, Math.sin(a) * 0.19));
  }
  const flames = [['#ff8d1a', 0.09, 0.24, 0], ['#ffc34d', 0.055, 0.17, 0.03], ['#e8512f', 0.05, 0.13, -0.06]].map(([color, r, h, x]) => {
    const flame = mesh(new THREE.ConeGeometry(r, h, 5), color, x, 0.06 + h / 2, 0, glow(color, 1.5));
    camp.add(flame);
    return { flame, h };
  });
  const steam = [];
  for (const sx of [-1, 1]) {
    camp.add(mesh(new THREE.CylinderGeometry(0.045, 0.035, 0.07, 8), '#fdf8ea', sx * 0.37, 0.035, 0.16));
    camp.add(mesh(new THREE.TorusGeometry(0.022, 0.007, 5, 8), '#fdf8ea', sx * 0.425, 0.04, 0.16));
    const puff = mesh(new THREE.IcosahedronGeometry(0.022, 0), '#ffffff', sx * 0.37, 0.12, 0.16);
    camp.add(puff);
    steam.push(puff);
  }
  camp.add(mesh(new THREE.SphereGeometry(0.08, 8, 5, 0, Math.PI * 2, 0, Math.PI / 2), '#d99a4e', -0.05, 0.005, 0.27));
  camp.add(mesh(new THREE.CylinderGeometry(0.075, 0.075, 0.055, 3), '#f4c95a', 0.11, 0.03, 0.28));
  camp.visible = false;
  scene.add(camp);

  // ---- убранство вокруг: коврик, чурбачки, фонарики на нитке и палатка там, где ей есть место ----
  const rug = mesh(new THREE.CylinderGeometry(0.95, 0.95, 0.006, 24), '#d95b4a', 0, 0.004, 0.05);
  const rugIn = mesh(new THREE.CylinderGeometry(0.78, 0.78, 0.007, 24), '#fdf8ea', 0, 0.006, 0.05);
  rug.scale.set(1, 1, 0.62);
  rugIn.scale.set(1, 1, 0.6);
  rug.castShadow = false;
  rugIn.castShadow = false;
  camp.add(rug, rugIn);
  for (const sx of [-1, 1]) {
    camp.add(mesh(new THREE.CylinderGeometry(0.13, 0.15, 0.07, 9), '#a8743f', sx * 0.62, 0.035, 0.08));
    camp.add(mesh(new THREE.CylinderGeometry(0.018, 0.022, 0.8, 5), '#8a5a33', sx * 1.0, 0.4, -0.28));
  }
  const bulbs = [];
  for (let i = 0; i <= 8; i++) {
    const k = i / 8;
    const color = ['#ffd76a', '#ff8d6a', '#9ad9ff'][i % 3];
    const bulb = mesh(new THREE.IcosahedronGeometry(0.035, 0), color, -1 + 2 * k, 0.8 - Math.sin(k * Math.PI) * 0.16, -0.28, glow(color, 1.2));
    camp.add(bulb);
    bulbs.push(bulb);
  }
  const tent = new THREE.Group();
  const canvasRoof = mesh(new THREE.ConeGeometry(0.46, 0.6, 4), '#e8894a', 0, 0.3, 0);
  canvasRoof.rotation.y = Math.PI / 4;
  const door = mesh(new THREE.ConeGeometry(0.15, 0.32, 3), '#5a3a22', 0, 0.16, 0.3);
  door.scale.z = 0.25;
  const pennant = mesh(new THREE.BoxGeometry(0.16, 0.08, 0.008), '#4c8f5a', 0.09, 0.68, 0);
  tent.add(canvasRoof, door, pennant, mesh(new THREE.CylinderGeometry(0.008, 0.008, 0.16, 4), '#8a5a33', 0, 0.66, 0));
  camp.add(tent);
  const TENT_PAINT = ['#e8894a', '#4c8f5a', '#3b7bb8', '#d95b4a', '#e8759c'];
  /** Каждая стоянка чуть другая; палатка — с той стороны, где свободно, а негде — без неё. */
  const decorate = () => {
    canvasRoof.material = materials.paper({ color: pick(TENT_PAINT), side: THREE.DoubleSide, variant: 'traveller' });
    const free = (x) => pt.world.clearance(camp.position.x + x, camp.position.z - 0.5) > 0.25;
    const side = [-1.55, 1.55].filter(free);
    tent.visible = side.length > 0;
    if (tent.visible) tent.position.set(pick(side), 0, -0.5);
  };

  // ---- «z-z-z» над дремлющими ----
  const letterZ = () => {
    const z = new THREE.Group();
    // Тёмно-голубые и крупные: на снегу кремовых не видно.
    z.scale.setScalar(1.5);
    z.add(mesh(new THREE.BoxGeometry(0.09, 0.018, 0.012), '#3f6f99', 0, 0.036, 0));
    z.add(mesh(new THREE.BoxGeometry(0.09, 0.018, 0.012), '#3f6f99', 0, -0.036, 0));
    const slant = mesh(new THREE.BoxGeometry(0.105, 0.018, 0.012), '#3f6f99');
    slant.rotation.z = 0.68;
    z.add(slant);
    z.visible = false;
    scene.add(z);
    return z;
  };
  const sleeps = friends.map(letterZ);

  const at = new THREE.Vector3();
  let now = 'walk';
  let stopped = 0;
  let visit = null;
  let nextStory = 6;
  let lastStory = null;
  /** Идущий сюжет по месту: чем убрать за ним реквизит. */
  let story = null;
  let forced = null;
  let clock = 0;

  const hasCell = (cx, cz, test) => {
    const cell = pt.world.tileAt(cx, cz);
    return Boolean(cell && test(cell));
  };
  const isHouse = (cx, cz) => hasCell(cx, cz, (cell) => cell.tags && cell.tags.includes('house'));
  const isPond = (cx, cz) => hasCell(cx, cz, (cell) => cell.tileId === 'pond');
  const near = (test) => {
    pt.traveller.model.getWorldPosition(at);
    return nearestHouse(at, test);
  };

  const stop = () => {
    if (story) story();
    story = null;
    visit = null;
    friends.forEach((f) => {
      f.root.visible = true;
      f.body.rotation.x = 0;
      f.script = null;
      stand(f);
    });
    // Сюжет кончился посреди привала — все снова у костра, а не кучей на нём.
    if (now !== 'walk') friends.forEach((f, i) => { f.script = sit(i, now === 'doze'); });
  };

  /** Сидя ножки подбирают под себя: торчащие вперёд выглядели некрасиво. Фигурка садится на землю. */
  const SEAT = -0.092;
  const tuck = (f) => {
    for (const leg of f.legs) leg.visible = false;
  };
  const stand = (f) => {
    for (const leg of f.legs) {
      leg.visible = true;
      leg.rotation.x = 0;
      leg.position.y = 0.1;
    }
  };
  /** Свободное место для [r] у точки (x, z): в кусте или заборе — сдвинуто к середине тропы (friends-math.js). */
  const freeAt = (x, z, r) => clearSpot({ x, z }, (zz) => laneX(zz, pt.wfc.seed), pt.world.clearance, r);
  /** Точка рядом с героем, на тропе позади: туда ставят сценки на двоих. Никогда не внутри вещи. */
  const behind = (dx, dz, r = 0.12) => {
    pt.traveller.model.getWorldPosition(at);
    const p = freeAt(laneX(at.z + dz, pt.wfc.seed) + dx, at.z + dz, r);
    return new THREE.Vector3(p.x, at.y, p.z);
  };
  const ease = (f, target, dt, turn) => {
    f.root.position.lerp(target, 1 - Math.exp(-4 * dt));
    f.root.rotation.y += (turn - f.root.rotation.y) * (1 - Math.exp(-5 * dt));
    stand(f);
  };

  /** Сидит у костра (или спит): ножки вперёд, чуть покачивается. */
  const sit = (index, asleep) => (dt) => {
    const f = friends[index];
    const side = index ? 1 : -1;
    const p = f.root.position;
    const k = 1 - Math.exp(-3 * dt);
    p.x += (camp.position.x + side * 0.62 - p.x) * k;
    p.z += (camp.position.z + 0.08 - p.z) * k;
    p.y = camp.position.y;
    f.root.rotation.y += (-side * 0.55 - f.root.rotation.y) * k;
    f.body.position.y = SEAT + Math.sin(clock * (asleep ? 1.2 : 2.4) + index * 2) * 0.006;
    f.body.rotation.z = asleep ? side * -0.28 : Math.sin(clock * 1.1 + index * 3) * 0.06;
    tuck(f);
  };

  const enter = (next) => {
    if (next === now) return;
    const was = now;
    now = 'walk';
    stop();
    now = next;
    if (next === 'walk') {
      camp.visible = false;
      sleeps.forEach((z) => { z.visible = false; });
      banner('Пошли дальше!');
      return;
    }
    if (was === 'walk') {
      pt.traveller.model.getWorldPosition(at);
      camp.position.set(laneX(at.z + 0.85, pt.wfc.seed), at.y, at.z + 0.85);
      decorate();
      camp.visible = true;
    }
    friends.forEach((f, i) => { f.script = sit(i, next === 'doze'); });
    banner(next === 'camp' ? 'Привал: чай у костра' : 'Задремали у костра…');
  };

  /** Один из друзей прыжками — туда, побыть там и обратно с добычей. */
  const errand = (spot, { gone, going, back: returned, there }) => {
    const index = Math.floor(Math.random() * friends.length);
    const f = friends[index];
    const from = f.root.position.clone();
    const goal = new THREE.Vector3(spot.x, from.y, spot.z);
    const duration = Math.max(0.8, from.distanceTo(goal) / HOP_SPEED);
    let t = 0;
    let arrived = false;
    let props = null;
    visit = index;
    banner(going(NAMES[index]));
    const drop = () => {
      if (props) scene.remove(props);
      props = null;
    };
    story = drop;
    f.script = (dt) => {
      t += dt;
      const returning = t > duration + VISIT_INSIDE;
      if (!returning && t >= duration) {
        if (!arrived && there) props = there(goal);
        arrived = true;
        if (gone) f.root.visible = false;
        else {
          f.body.position.y = SEAT;
          tuck(f);
        }
        return;
      }
      if (returning && arrived) {
        arrived = false;
        drop();
        f.root.visible = true;
        banner(returned(NAMES[index]));
      }
      const done = Math.min(1, returning ? (t - duration - VISIT_INSIDE) / duration : t / duration);
      // Обратно — к герою, где он сейчас.
      const a = returning ? goal : from;
      const b = returning ? behind(0, 0.55) : goal;
      const was = f.root.position.clone();
      f.root.position.lerpVectors(a, b, done);
      f.root.rotation.y = Math.atan2(f.root.position.x - was.x, f.root.position.z - was.z) || f.root.rotation.y;
      // Бежит трусцой: чуть клонится вперёд и переваливается.
      const step = t * 15;
      gait(f, step, 1);
      f.body.position.y = Math.abs(Math.sin(step)) * 0.035;
      f.body.rotation.x = 0.16;
      f.body.rotation.z = Math.sin(step) * 0.1;
      if (returning && done >= 1) stop();
      if (done >= 1) f.body.rotation.x = 0;
    };
  };

  /** Сценка на двоих на [seconds]: [play] ставит друзей и реквизит каждый кадр. */
  const scenelet = (seconds, props, play, ending) => {
    let t = 0;
    if (props) scene.add(props);
    story = () => {
      if (props) scene.remove(props);
    };
    friends.forEach((f, i) => {
      f.script = (dt) => {
        if (i === 0) t += dt;
        play(f, i, dt, t);
        if (i === friends.length - 1 && t > seconds) {
          stop();
          if (ending) banner(ending);
        }
      };
    });
  };

  // ---- крестики-нолики раз в день (kcal/ttt-math.js): на полпути к цели у дороги стоит поле, подходят — все
  // сворачивают к нему, друзья садятся играть, ход через каждые TTT_STEPS шагов; партия кончилась — идут дальше ----
  /** Клетка поля: крупно — на телефоне значки должно быть видно издалека. */
  const CELL3 = 0.23;
  /** Издалека ли видно поле, пока подходишь (единиц мира). */
  const MATCH_SEEN = 14;
  /** Сколько длится ход: встать, подойти к клетке, поставить, вернуться. И сколько радуются в конце. */
  const MOVE_SECONDS = 3;
  const CHEER_SECONDS = 4.5;
  const today = () => { const d = new Date(); return `${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`; };
  /** Поле у дороги и партия на нём; null — сегодня ещё не близко (или уже сыграли). */
  let match = null;
  /** Место сегодня уже искали (не нашли — не искать каждый кадр). */
  let tried = false;
  /**
   * Поставить поле у дороги около z: на полянку сбоку (ищет чуть впереди и позади, где просторно), а нет её — прямо
   * на дороге. Друзья садятся за полем лицом к камере, Зёрнышко встаёт перед полем спиной к ней.
   */
  const placeMatch = (z) => {
    // поле, места друзей позади и место Зёрнышка впереди — на сухом и свободном (clearance <= 0 — вода, стена)
    const C = pt.world.clearance;
    // Зёрнышко — сбоку перед полем, по диагонали: прямо перед ним заслонял бы клетки
    const heroAt = (x, zz) => [0.5, -0.5].map((dx) => ({ x: x + dx, z: zz + 0.4 })).find((h) => C(h.x, h.z) >= 0.15);
    const fits = (x, zz, r) => C(x, zz) >= r && C(x - 0.24, zz - 0.5) >= 0.12 && C(x + 0.24, zz - 0.5) >= 0.12 && heroAt(x, zz);
    let spot = null;
    for (const [sides, r] of [[Math.random() < 0.5 ? [-1, 1] : [1, -1], 0.6], [[0], 0.05]]) { // сбоку, иначе — на дороге
      for (const dz of [0, -1, -2, 1, -3, 2, -4, -5]) {
        const zz = z + dz;
        for (const sd of sides) {
          const x = laneX(zz, pt.wfc.seed) + sd * 1.15;
          if (!spot && fits(x, zz, r)) spot = { x, z: zz };
        }
      }
    }
    if (!spot) return; // ни полянки, ни сухой дороги рядом — сегодня без игры здесь
    const y = pt.traveller.position.y;
    const board = tttBoard([]);
    board.group.position.set(spot.x, y, spot.z);
    scene.add(board.group);
    const seat = (i) => new THREE.Vector3(spot.x + (i ? 0.24 : -0.24), y, spot.z - 0.5);
    match = {
      board, spot, z: spot.z, cells: Array(9).fill(null), turn: Math.random() < 0.5 ? 'x' : 'o',
      on: false, start: 0, made: 0, move: null, result: null, cheer: 0, seat,
      cellAt: (i) => new THREE.Vector3(spot.x + ((i % 3) - 1) * CELL3, y, spot.z + (Math.floor(i / 3) - 1) * CELL3),
      hold: heroAt(spot.x, spot.z),
    };
  };
  const dropMatch = () => {
    if (match) scene.remove(match.board.group);
    match = null;
  };
  /** Друг за полем: сидит на своём месте или (чей ход) — к клетке, ставит значок и назад. */
  const matchFriend = (i) => (dt) => {
    const f = friends[i];
    const m = match;
    if (!m) return;
    const mine = m.move && m.move.who === i;
    const k = mine ? m.move.t / MOVE_SECONDS : 0;
    const seat = m.seat(i);
    const goal = mine && k > 0.1 && k < 0.75 ? m.cellAt(m.move.cell).add(new THREE.Vector3(0, 0, -0.17)) : seat;
    const faceBoard = 0; // лицом к камере (она на юге), поле — перед ними
    const p = f.root.position;
    const near = p.distanceTo(goal) < 0.04;
    p.lerp(goal, 1 - Math.exp(-6 * dt));
    f.root.rotation.y += (faceBoard - f.root.rotation.y) * (1 - Math.exp(-6 * dt));
    const won = m.result && m.result !== 'draw' && (m.result.mark === 'x' ? 0 : 1) === i;
    const lost = m.result && m.result !== 'draw' && !won;
    const seated = !mine && near && !won;
    if (seated) {
      f.body.position.y = SEAT + Math.sin(clock * 2 + i * 2) * 0.006;
      tuck(f);
    } else {
      stand(f);
      f.body.position.y = won ? Math.abs(Math.sin(clock * 9)) * 0.1 : near ? 0 : Math.abs(Math.sin(clock * 14 + i)) * 0.03;
      if (!near) gait(f, clock * 14 + i, 1);
    }
    // ставит значок — наклоняется к полю; проиграл — вешает голову; ход соперника — тянется посмотреть
    f.body.rotation.x = mine && k > 0.35 && k < 0.6 ? 0.45 : lost ? 0.35 : 0;
    f.body.rotation.z = seated && m.move && !mine ? Math.sin(clock * 3) * 0.08 : 0;
  };
  /** Каждый кадр: поставить поле на подходе, начать партию, вести ходы по шагам, отпустить всех дальше. */
  const matchTick = (dt, walking) => {
    const S = window.KcalWalk;
    const steps = S && S.steps;
    if (!Number.isFinite(steps)) return;
    pt.traveller.model.getWorldPosition(at);
    if (!match) {
      if (playedToday(localStorage, today())) return;
      const z = -matchAt(S.goal) * STEP_UNITS;
      if (at.z > z && at.z - z < MATCH_SEEN && !tried) { tried = true; placeMatch(z); }
      return;
    }
    const m = match;
    if (m.done) { if (at.z < m.z - MATCH_SEEN) dropMatch(); return; } // поле с партией остаётся позади, пока видно
    if (!m.on) {
      if (at.z < m.z - 3) { dropMatch(); return; } // прошли мимо (открыли прогулку уже за полем)
      if (!walking || at.z > m.z + 1.1 || story || visit !== null) return;
      // подошли: все сворачивают к полю
      m.on = true;
      m.start = steps;
      window.KcalHold = m.hold;
      story = () => {}; // занято: другие сценки ждут, привал не начинается
      friends.forEach((f, i) => { f.script = matchFriend(i); });
      banner('Масло и Яйцо зовут сыграть в крестики-нолики!');
      if (pt.traveller.react) pt.traveller.react('wave');
      return;
    }
    m.board.pop(dt);
    if (m.result) {
      m.cheer += dt;
      if (m.cheer > CHEER_SECONDS) {
        playedToday(localStorage, today(), true);
        window.KcalHold = null;
        story = null;
        friends.forEach((f) => { f.script = null; f.body.rotation.x = 0; stand(f); });
        banner('Пошли дальше!');
        m.done = true;
      }
      return;
    }
    if (!m.move && movesDue(m.start, steps, TTT_STEPS) > m.made) {
      m.move = { who: m.turn === 'x' ? 0 : 1, mark: m.turn, cell: pickMove(m.cells, m.turn), t: 0, put: false };
    }
    if (!m.move) return;
    m.move.t += dt;
    if (!m.move.put && m.move.t > MOVE_SECONDS * 0.45) {
      const { cell, mark } = m.move;
      m.move.put = true;
      m.cells[cell] = mark;
      m.made++;
      m.turn = mark === 'x' ? 'o' : 'x';
      m.board.put(cell, mark, true);
      m.result = winner(m.cells);
      if (m.result) {
        banner(m.result === 'draw' ? 'Ничья! Хорошо сыграли.' : `${NAMES[m.result.mark === 'x' ? 0 : 1]} выиграло!`);
        if (m.result !== 'draw') m.board.line(m.result.line);
        if (pt.traveller.react) pt.traveller.react(m.result === 'draw' ? 'spin' : 'jump');
      }
    }
    if (m.move.t > MOVE_SECONDS) m.move = null;
  };
  /** Бумажное поле 3×3 с ходами [board]: put — поставить значок (с прыжком), line — зачеркнуть победную тройку. */
  const tttBoard = (cells) => {
    const group = new THREE.Group();
    const S = CELL3 / 0.17; // нарисовано под клетку 0.17
    group.scale.set(S, 1, S);
    group.add(mesh(new THREE.BoxGeometry(0.56, 0.012, 0.56), '#f5ecd8', 0, 0.006, 0));
    for (const k of [-1, 1]) {
      group.add(mesh(new THREE.BoxGeometry(0.014, 0.016, 0.5), '#6f4a2c', k * 0.085, 0.012, 0));
      group.add(mesh(new THREE.BoxGeometry(0.5, 0.016, 0.014), '#6f4a2c', 0, 0.012, k * 0.085));
    }
    const popping = [];
    const at3 = (i) => [((i % 3) - 1) * 0.17, (Math.floor(i / 3) - 1) * 0.17];
    const put = (i, mark, jump) => {
      const [x, z] = at3(i);
      const g = new THREE.Group();
      if (mark === 'x') {
        for (const a of [0.785, -0.785]) { const bar = mesh(new THREE.BoxGeometry(0.12, 0.035, 0.03), '#d95b4a'); bar.rotation.y = a; g.add(bar); }
      } else {
        const ring = mesh(new THREE.TorusGeometry(0.045, 0.016, 6, 14), '#4f86c0');
        ring.rotation.x = Math.PI / 2;
        g.add(ring);
      }
      g.position.set(x, 0.03, z);
      group.add(g);
      if (jump) { g.scale.setScalar(0.01); popping.push({ g, t: 0 }); }
    };
    cells.forEach((m, i) => { if (m) put(i, m, false); });
    const pop = (dt) => {
      for (const p of popping) {
        p.t = Math.min(1, p.t + dt * 3);
        p.g.scale.setScalar(Math.max(0.01, p.t) * (1 + Math.sin(p.t * Math.PI) * 0.4));
        p.g.position.y = 0.03 + Math.sin(p.t * Math.PI) * 0.12;
      }
    };
    const line = ([a, , c]) => {
      const [x0, z0] = at3(a), [x1, z1] = at3(c);
      const bar = mesh(new THREE.BoxGeometry(Math.hypot(x1 - x0, z1 - z0) + 0.12, 0.012, 0.02), '#3a2a1a', (x0 + x1) / 2, 0.06, (z0 + z1) / 2);
      bar.rotation.y = -Math.atan2(z1 - z0, x1 - x0);
      group.add(bar);
    };
    return { group, put, pop, line };
  };

  const STORIES = {
    race() {
      banner('Догонялки!');
      scenelet(7, null, (f, i, dt, t) => {
        // Забегают вперёд героя по разным краям тропы и возвращаются.
        const side = i ? 1 : -1;
        const run = Math.sin(Math.min(1, t / 7) * Math.PI);
        ease(f, behind(side * 0.4, 0.7 - run * (i ? 2.6 : 3.2)), dt, t < 3.5 ? Math.PI : 0);
        f.body.position.y = Math.abs(Math.sin(t * 15 + i)) * 0.035;
        gait(f, t * 15 + i, 1);
      }, `${pick(NAMES)} победило!`);
      return true;
    },
    leapfrog() {
      banner('Чехарда!');
      scenelet(6, null, (f, i, dt, t) => {
        // По очереди перепрыгивают друг через друга.
        const turn = Math.floor(t / 1) % 2;
        const k = t % 1;
        const jumps = turn === i;
        const from = jumps ? 1.15 : 0.55;
        const to = jumps ? 0.55 : 1.15;
        f.root.position.copy(behind(0, from + (to - from) * k));
        f.root.rotation.y = Math.PI;
        // Перелёт ровно над макушкой друга, не выше.
        f.body.position.y = jumps ? Math.sin(k * Math.PI) * 0.4 : -0.05 * Math.sin(k * Math.PI);
        for (const leg of f.legs) leg.rotation.x = jumps ? -0.25 : 0;
      }, 'Напрыгались.');
      return true;
    },
    visit() {
      const house = near(isHouse);
      if (!house) return false;
      errand({ x: house.x, z: house.z + 0.55 }, {
        gone: true,
        going: (name) => `${name} заглянуло в гости`,
        back: (name) => `${name} вернулось ${pick(TREATS)}!`,
      });
      return true;
    },
    fishing() {
      const pond = near(isPond);
      if (!pond) return false;
      errand({ x: pond.x, z: pond.z + 0.65 }, {
        going: (name) => `${name} пошло на рыбалку`,
        back: (name) => `${name} вернулось ${pick(['с карасём', 'с пескарём', 'со старым сапогом', 'с золотой рыбкой'])}!`,
        there: (spot) => {
          const rod = new THREE.Group();
          const stick = mesh(new THREE.CylinderGeometry(0.01, 0.012, 0.6, 5), '#8a5a33', 0, 0.35, -0.2);
          stick.rotation.x = -0.9;
          rod.add(stick);
          rod.add(mesh(new THREE.BoxGeometry(0.004, 0.42, 0.004), '#fdf8ea', 0, 0.28, -0.44));
          rod.add(mesh(new THREE.IcosahedronGeometry(0.03, 0), '#d95b4a', 0, 0.07, -0.44));
          rod.position.copy(spot);
          scene.add(rod);
          return rod;
        },
      });
      return true;
    },
    snowball() {
      const ball = mesh(new THREE.IcosahedronGeometry(0.06, 0), '#ffffff');
      banner('Снежки!');
      scenelet(7, ball, (f, i, dt, t) => {
        const side = i ? 1 : -1;
        ease(f, behind(side * 0.55, 0.7), dt, -side * 1.4);
        // Кидают по очереди: снежок летит дугой, получивший подпрыгивает.
        const k = (t / 1.1) % 1;
        const from = Math.floor(t / 1.1) % 2 ? 1 : -1;
        f.body.position.y = side !== from && k > 0.85 ? Math.sin(((k - 0.85) / 0.15) * Math.PI) * 0.08 : 0;
        f.body.rotation.z = side === from && k < 0.2 ? from * 0.5 : 0;
        if (i === 0) {
          const spot = behind(0, 0.7);
          ball.position.set(spot.x + from * 0.5 * (1 - 2 * k), spot.y + 0.3 + Math.sin(k * Math.PI) * 0.35, spot.z);
        }
      }, 'Ничья! Все в снегу.');
      return true;
    },
    picnic() {
      if (!hasEventArt('picnic_blanket')) return false;
      // плед лежит печатью атласа событий, на нём встают объёмные корзинка, пирог и чайник (kcal/paper3d.js)
      const spread = new THREE.Group();
      const cloth = eventCard(materials, 'picnic_blanket', 0.8, { flat: true, shadow: false });
      cloth.group.position.y = 0.004;
      spread.add(cloth.group);
      const food = paperPicnic(materials);
      spread.add(food.group);
      spread.position.copy(behind(0.95, 0.1, 0.5)); // сбоку от дороги, рядом с героем — не под лентой внизу экрана; плед — не в кустах
      banner('Пикник!');
      scenelet(12, spread, (f, i, dt, t) => {
        if (i === 0) food.open(Math.min(1, Math.max(0, (t - 0.3) / 0.6)) * Math.min(1, Math.max(0, (11.6 - t) / 0.4)));
        const side = i ? 1 : -1;
        ease(f, new THREE.Vector3(spread.position.x + side * 0.55, spread.position.y, spread.position.z), dt, -side * 0.55);
        f.body.position.y = SEAT + Math.abs(Math.sin(t * 5 + i * 2)) * 0.012;
        f.body.rotation.z = Math.sin(t * 1.3 + i * 3) * 0.07;
        tuck(f);
      }, 'Вкусно посидели.');
      return true;
    },
    /** Для проверки: поле — прямо сейчас впереди, игра начнётся, когда герой до него дойдёт. */
    ttt() {
      dropMatch();
      tried = true;
      pt.traveller.model.getWorldPosition(at);
      placeMatch(at.z - 2.5);
      return false;
    },
    scare() {
      banner('Ой! Что там в лесу?');
      scenelet(6, null, (f, i, dt, t) => {
        // Яйцо прячется за героя и дрожит, потом выглядывает; Масло озирается.
        const hides = i === 1;
        const aside = hides ? (t > 3.5 ? 0.3 : 0) : -0.4;
        ease(f, behind(aside, hides ? 0.28 : 0.65), dt, hides ? Math.PI : Math.sin(t * 3) * 1.2);
        f.body.position.y = 0;
        f.body.rotation.z = hides && t < 3.5 ? Math.sin(t * 40) * 0.08 : 0;
      }, pick(['Это всего лишь шишка.', 'Фух, это ёжик.', 'Это эхо!']));
      return true;
    },
  };

  /** Что здесь и сейчас можно: на ходу — только то, что не требует отставать. */
  const here = (walking) => {
    pt.traveller.model.getWorldPosition(at);
    const biome = biomeAt(pt.wfc.seed, Math.round(at.x / 2), Math.round(at.z / 2));
    if (walking) return walkStories({ biome });
    const house = Boolean(nearestHouse(at, isHouse));
    const all = placeStories({ biome, house, pond: Boolean(nearestHouse(at, isPond)) });
    // Стоя годятся и догонялки: в пустом месте иначе нечего делать.
    const standing = [...all, 'race', 'leapfrog'];
    return now === 'camp' ? campStories(standing) : standing;
  };
  const play = (name) => {
    if (!name || !STORIES[name]()) return false;
    lastStory = name;
    return true;
  };

  // ---- Зёрнышко: стоя не столбом ----
  // Походкой фигурки занимается мир (traveller.js, через свои шарниры); здесь крутится только она целиком и сами ручки.
  const part = (name) => hero.getObjectByName(name);
  const armL = part('arm_l');
  const armR = part('arm_r');
  const legs = [part('leg_l'), part('leg_r')];
  let act = null;
  let actAt = 0;
  let nextAct = 3;
  let lastAct = null;
  const heroPose = (dt, walking) => {
    // Куда стремится поза; плавно — чтобы не дёргался, когда занятие сменяется.
    let turn = 0;
    let lift = 0;
    let tilt = 0;
    let left = 0;
    let right = 0;
    const sitting = !walking && now !== 'walk';
    if (walking) {
      act = null;
      nextAct = 4;
    } else if (sitting) {
      // На привале садится лицом к огню — а значит, и к тебе.
      act = null;
      turn = Math.PI;
      lift = -0.13;
      tilt = now === 'doze' ? 0.22 : Math.sin(clock * 1.1) * 0.05;
      if (now === 'camp') left = Math.max(0, Math.sin(clock * 0.9)) * 1.1; // подносит кружку
    } else if (act) {
      actAt += dt;
      const k = actAt / ACTS[act];
      if (act === 'wave') {
        turn = Math.PI;
        if (k > 0.2 && k < 0.85) left = 2.4 + Math.sin(actAt * 13) * 0.45;
      } else if (act === 'look') {
        turn = Math.sin(k * Math.PI * 2) * 1.2;
      } else if (act === 'hop') {
        lift = Math.abs(Math.sin(k * Math.PI * 2)) * 0.12;
      } else if (act === 'stretch') {
        left = Math.sin(Math.min(1, k) * Math.PI) * 2.7;
        right = -left;
        tilt = Math.sin(k * Math.PI * 2) * 0.1;
      } else {
        turn = k * Math.PI * 2;
        lift = Math.sin(k * Math.PI) * 0.08;
      }
      if (k >= 1) {
        act = null;
        nextAct = 3 + Math.random() * 5;
      }
    } else {
      nextAct -= dt;
      if (nextAct <= 0) {
        act = pickStory(Object.keys(ACTS), lastAct);
        lastAct = act;
        actAt = 0;
      }
    }
    const k = 1 - Math.exp(-9 * dt);
    // Кружение крутится ровно, остальное догоняет по кратчайшей дуге.
    if (act === 'spin') hero.rotation.y = turn;
    else hero.rotation.y += Math.atan2(Math.sin(turn - hero.rotation.y), Math.cos(turn - hero.rotation.y)) * k;
    hero.position.y += (lift - hero.position.y) * k;
    hero.rotation.z += (tilt - hero.rotation.z) * k;
    if (armL) armL.rotation.z += (left - armL.rotation.z) * k;
    if (armR) armR.rotation.z += (right - armR.rotation.z) * k;
    for (const leg of legs) if (leg) leg.visible = !sitting;
  };

  let last = performance.now();
  const frame = (time) => {
    requestAnimationFrame(frame);
    const dt = Math.min(0.05, (time - last) / 1000);
    last = time;
    if (document.hidden || !document.body.classList.contains('walking')) return;
    clock += dt;
    const speed = (window.KcalTune && window.KcalTune.speed) ?? (window.KcalWalk && window.KcalWalk.vis) ?? 0;
    const walking = speed > 0.3;
    stopped = walking ? 0 : stopped + dt;
    if (walking) forced = null;
    matchTick(dt, walking);
    if (!(match && match.on && !match.done)) enter(forced || stage(walking, stopped));
    heroPose(dt, walking);

    flames.forEach(({ flame, h }, i) => {
      const s = 1 + Math.sin(clock * 13 + i * 2.1) * 0.18 + Math.sin(clock * 7 + i) * 0.1;
      flame.scale.set(1, s, 1);
      flame.position.y = 0.06 + (h * s) / 2;
      flame.rotation.y += dt * 2;
    });
    bulbs.forEach((bulb, i) => bulb.scale.setScalar(1 + Math.sin(clock * 3 + i * 1.7) * 0.18));
    steam.forEach((puff, i) => {
      const t = (clock * 0.6 + i * 0.5) % 1;
      puff.position.y = 0.1 + t * 0.22;
      puff.scale.setScalar(1 - t * 0.8);
    });
    sleeps.forEach((z, i) => {
      z.visible = now === 'doze' && visit !== i;
      const t = (clock * 0.35 + i * 0.45) % 1;
      const p = friends[i].root.position;
      z.position.set(p.x + 0.1 + t * 0.18, p.y + 0.55 + t * 0.4, p.z);
      z.scale.setScalar(0.9 + t);
    });

    if (story || visit !== null || now === 'doze') return;
    nextStory -= dt;
    if (nextStory <= 0) nextStory = play(pickStory(here(walking), lastStory)) ? STORY_PAUSE : 10;
  };
  requestAnimationFrame(frame);

  /** Для проверки: начать привал или дрёму сразу, разыграть сюжет по имени. */
  window.KcalStory = {
    set: (name) => { forced = name; },
    act: (name) => {
      act = name;
      actAt = 0;
    },
    play: (name) => {
      stop();
      return play(name);
    },
    here: () => here(false),
  };
}

const wait = setInterval(() => {
  if (!window.__pt || !window.__ptPaper || !window.KcalFriends) return;
  clearInterval(wait);
  start(window.__pt, window.__ptPaper, window.KcalFriends.list);
}, 300);
