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
import { laneX } from './lane.js';
import { clearSpot } from './friends-math.js';
import { TTT_STEPS, movesDue, pickMove, winner } from './ttt-math.js';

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

  // ---- крестики-нолики: партия идёт по ходу на каждые TTT_STEPS шагов (kcal/ttt-math.js) ----
  /** Клетка поля: крупно — на телефоне значки должно быть видно издалека. */
  const CELL3 = 0.23;
  /** Между партиями — передышка шагов (~250 м), чтобы игра не шла без конца. */
  const TTT_REST = 350;
  const game = {
    board: Array(9).fill(null), turn: 'x', start: null, made: 0,
    reset() { this.over = true; },
    over: false,
  };
  /** Шаги дня: следующий ход положен? Партия кончилась — новая через передышку. */
  const tttDue = (walking) => {
    const steps = window.KcalWalk && window.KcalWalk.steps;
    if (!walking || !Number.isFinite(steps)) return false;
    if (game.start === null || steps < game.start - TTT_REST) game.start = steps; // первый раз — или день сменился
    if (game.over) {
      Object.assign(game, { board: Array(9).fill(null), turn: Math.random() < 0.5 ? 'x' : 'o', made: 0, over: false, start: steps + TTT_REST });
      return false;
    }
    return movesDue(game.start, steps, TTT_STEPS) > game.made;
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
    /**
     * Ход в крестики-нолики: у дороги впереди встаёт бумажное поле со всеми прошлыми ходами, тот, чей ход, бежит к нему
     * и ставит свой значок (Масло — ✕, Яйцо — ○), второй смотрит рядом; потом оба догоняют героя, поле ложится.
     */
    ttt() {
      const mark = game.turn;
      const index = mark === 'x' ? 0 : 1;
      const cell = pickMove(game.board, mark);
      if (game.made === 0) banner('Масло и Яйцо играют в крестики-нолики!');
      const board = tttBoard(game.board);
      pt.traveller.model.getWorldPosition(at);
      // поле — на ту обочину, где просторнее (меньше пришлось сдвигать к тропе)
      const AHEAD = 3.2; // герой подходит к полю, как раз когда ставят значок
      const mid = laneX(at.z - AHEAD, pt.wfc.seed);
      const [side, spot] = [-1, 1].map((sd) => [sd, freeAt(mid + sd * 1.05, at.z - AHEAD, 0.5)])
        .sort((a, b) => Math.abs(b[1].x - mid) - Math.abs(a[1].x - mid) || Math.random() - 0.5)[0];
      board.group.position.set(spot.x, at.y, spot.z);
      const cellAt = (i) => new THREE.Vector3(spot.x + ((i % 3) - 1) * CELL3, at.y, spot.z + (Math.floor(i / 3) - 1) * CELL3);
      let placed = false;
      let result = null;
      scenelet(7, board.group, (f, i, dt, t) => {
        if (i === 0) {
          board.group.scale.y = Math.min(1, t / 0.4) * Math.min(1, Math.max(0.01, (7 - t) / 0.5));
          if (!placed && t > 2.6) {
            placed = true;
            game.board[cell] = mark;
            game.made++;
            game.turn = mark === 'x' ? 'o' : 'x';
            board.put(cell, mark, true);
            result = winner(game.board);
            if (result) {
              banner(result === 'draw' ? 'Ничья! Ещё партию?' : `${NAMES[mark === 'x' ? 0 : 1]} выиграло!`);
              if (result !== 'draw') board.line(result.line);
              game.reset();
            }
          }
          board.pop(dt);
        }
        const mover = i === index;
        // к полю: тот, чей ход, — к своей клетке, второй — сбоку, смотреть; с 4.4 с — назад к герою
        const there = t < 4.4;
        const near = mover ? cellAt(cell).add(new THREE.Vector3(0, 0, 0.28)) : new THREE.Vector3(spot.x - side * 0.55, at.y, spot.z + 0.15);
        const ok = freeAt(near.x, near.z, 0.1);
        const goal = there ? new THREE.Vector3(ok.x, at.y, ok.z) : behind((i ? 1 : -1) * 0.25, 0.6);
        ease(f, goal, dt, there ? Math.PI + (mover ? 0 : side * 0.6) : 0);
        const won = result && result !== 'draw' && (result.mark === 'x' ? 0 : 1) === i;
        const lost = result && result !== 'draw' && !won;
        const moving = f.root.position.distanceTo(goal) > 0.05;
        f.body.position.y = moving ? Math.abs(Math.sin(t * 14 + i)) * 0.03
          : won ? Math.abs(Math.sin(t * 9)) * 0.1
          : mover && t > 2.3 && t < 2.9 ? Math.sin(((t - 2.3) / 0.6) * Math.PI) * 0.06 : 0;
        f.body.rotation.x = lost && t > 2.8 && t < 4.4 ? 0.35 : mover && t > 2.3 && t < 2.9 ? 0.4 : 0;
        if (moving) gait(f, t * 14 + i, 1);
      }, '');
      return true;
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
    enter(forced || stage(walking, stopped));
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
    if (tttDue(walking)) { play('ttt'); return; }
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
