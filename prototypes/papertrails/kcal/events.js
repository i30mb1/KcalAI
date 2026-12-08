// KcalAI: случайные события прогулки — чтобы каждый раз было что-то новое. Когда и что — events-math.js; здесь,
// как это выглядит: посылка на тропе, ягоды, стая птиц, воздушный шар, танец друзей — бумажными карточками атласа
// событий (kcal/event-art.js); свои события мира дня — объёмные (kcal/world-events.js). Каждое — с короткой
// табличкой слева внизу. Ничего не копится и в дневник не пишется: это только мир.
import * as THREE from 'three';
import { milestone, offscreen, pause, pickEvent, upcoming } from './events-math.js';
import { laneX } from './lane.js';
import { goalArt, milestoneArt } from './signs.js';
import { eventArtReady, eventCard, hasEventArt, loadEventArt } from './event-art.js';
import { paperBalloon } from './paper3d.js';
import { worldHappenings } from './world-events.js';
import { REACT_TO } from './react-math.js';
import { WORLD_EVENTS } from './events-math.js';
import { SCENES } from './scenes.js';
import { BIOMES, biomeIndexAt, skinAt } from '../src/core/biomes.js';
import { TILE_SIZE } from '../src/core/config.js';

const FINDS = ['баранка', 'горсть семечек', 'кусочек сыра', 'яблоко', 'пирожок', 'орешек', 'ложка мёда', 'сушка', 'морковка', 'ягодный пряник'];
const PAPER = ['#d95b4a', '#f4c95a', '#4c8f5a', '#86bfe0', '#e8759c', '#fdf8ea'];

const pick = (list) => list[Math.floor(Math.random() * list.length)];

/** Рисунки атласа событий (kcal/event-art.js), без которых событие не случается. */
const ART = {
  gift: ['gift'], berries: ['berries'], birds: ['bird'], balloon: [], rainbow: ['rainbow'],
  butterflies: ['butterfly'], ducks: ['duck', 'duckling'], kite: ['kite'], rain: ['cloud', 'drop'], dance: [],
  // свои события миров — объёмные, рисунков не нужно (kcal/world-events.js)
  ...Object.fromEntries(Object.values(WORLD_EVENTS).flat().map((e) => [e, []])),
};

/** Табличка о событии — поверх мира, мимо кликов, сама гаснет. Одна: новая сменяет прошлую, а не ложится сверху. */
let shown = null;
export function banner(text) {
  if (shown) shown.remove();
  const note = document.createElement('div');
  note.textContent = text;
  note.setAttribute('role', 'status');
  note.style.cssText = 'position:fixed;left:16px;bottom:64px;z-index:2;pointer-events:none;max-width:260px;padding:9px 14px;border-radius:12px;'
    + 'background:#fdf8ea;color:#2c2618;border:2px solid #d9c9a3;box-shadow:0 5px 12px #3d300c55;font:700 14px/1.35 system-ui,sans-serif;'
    + 'transition:opacity .4s,transform .4s;opacity:0;transform:translateY(10px)';
  document.body.appendChild(note);
  shown = note;
  requestAnimationFrame(() => { note.style.opacity = '1'; note.style.transform = 'none'; });
  setTimeout(() => { note.style.opacity = '0'; }, 4200);
  setTimeout(() => note.remove(), 4800);
}

function start(pt, materials) {
  const hero = pt.traveller.model;
  let scene = hero;
  while (scene.parent) scene = scene.parent;
  const mat = (color) => materials.paper({ color, side: THREE.DoubleSide, variant: 'traveller' });
  const mesh = (geo, color, x = 0, y = 0, z = 0) => {
    const g = geo.index ? geo.toNonIndexed() : geo;
    g.computeVertexNormals();
    const m = new THREE.Mesh(g, mat(color));
    m.position.set(x, y, z);
    m.castShadow = true;
    return m;
  };

  /** Идущие сейчас: step(dt, t) возвращает false, когда пора убрать. */
  const live = [];
  const run = (object, step) => {
    scene.add(object);
    live.push({ object, step, t: 0 });
  };
  const at = new THREE.Vector3();
  const eye = new THREE.Vector3();
  /** Сколько вбок от героя до края кадра (side: −1 влево, 1 вправо) на высоте [y] и глубине [z]. */
  const edge = (side, y, z) => {
    pt.traveller.model.getWorldPosition(at);
    return offscreen((d) => eye.set(at.x + side * d, at.y + y, at.z + z).project(pt.follow.camera).x);
  };

  /** Разлетающиеся бумажки. */
  const confetti = (x, y, z) => {
    const group = new THREE.Group();
    const bits = Array.from({ length: 26 }, () => {
      const bit = mesh(new THREE.PlaneGeometry(0.06, 0.09), pick(PAPER), x, y, z);
      group.add(bit);
      return { bit, v: new THREE.Vector3((Math.random() - 0.5) * 2.2, 1.6 + Math.random() * 1.8, (Math.random() - 0.5) * 2.2), spin: 4 + Math.random() * 8 };
    });
    run(group, (dt, t) => {
      for (const b of bits) {
        b.v.y -= 4.5 * dt;
        b.bit.position.addScaledVector(b.v, dt);
        b.bit.position.y = Math.max(y - 0.3, b.bit.position.y);
        b.bit.rotation.x += b.spin * dt;
        b.bit.rotation.z += b.spin * 0.6 * dt;
      }
      return t < 2.2;
    });
  };

  /** Что-то на тропе впереди (карточка события): встаёт, подошли — [found] и ложится; не дошли за минуту — тоже. */
  const waiting = (item, found) => {
    let gone = -1;
    run(item.group, (dt, t) => {
      pt.traveller.model.getWorldPosition(at);
      const near = Math.hypot(item.group.position.x - at.x, item.group.position.z - at.z) < 0.75;
      if (gone < 0 && (near || t > 60)) { gone = t; if (near) found(); }
      item.open(gone < 0 ? ease(Math.min(1, t / 0.6)) : 1 - ease(Math.min(1, (t - gone) / 0.4)));
      return gone < 0 || t - gone < 0.4;
    });
  };

  /** Бумажная карточка события: встаёт из земли на петле за [rise] секунд и в конце ложится обратно. */
  const cardOf = (name, h, opts) => eventCard(materials, name, h, opts);
  const ease = (k) => k * k * (3 - 2 * k);
  /** Встаёт за 0.6 с, в последние 0.6 с из [life] ложится. */
  const popK = (t, life) => ease(Math.min(1, t / 0.6, Math.max(0, (life - t) / 0.6)));

  const happenings = {
    gift(walking) {
      const box = cardOf('gift', 0.42);
      pt.traveller.model.getWorldPosition(at);
      // Стоящий до посылки не дойдёт — тогда она ложится у ног и открывается.
      const z = at.z - (walking ? 3.2 : 0.6);
      box.group.position.set(laneX(z, pt.wfc.seed), at.y, z);
      banner(walking ? 'Впереди посылка!' : 'Смотри, посылка!');
      waiting(box, () => {
        confetti(box.group.position.x, box.group.position.y + 0.3, box.group.position.z);
        banner(`В посылке — ${pick(FINDS)}!`);
        react('jump');
        window.KcalFriends && window.KcalFriends.dance(1.6);
      });
    },
    berries(walking) {
      pt.traveller.model.getWorldPosition(at);
      const z = at.z;
      let got = 0;
      const total = walking ? 5 : 3;
      banner('На тропе ягоды!');
      for (let i = 0; i < total; i++) {
        const berry = cardOf('berries', 0.2);
        const bz = z - (walking ? 2 + i * 0.9 : 0.35 + i * 0.12);
        berry.group.position.set(laneX(bz, pt.wfc.seed) + Math.sin(i * 1.7) * 0.2, 0, bz);
        waiting(berry, () => {
          confetti(berry.group.position.x, berry.group.position.y, berry.group.position.z);
          got += 1;
          if (got === total) { banner('Все ягоды собраны!'); react('jump'); }
        });
      }
    },
    birds() {
      pt.traveller.model.getWorldPosition(at);
      const flock = new THREE.Group();
      const birds = Array.from({ length: 6 }, (_, i) => {
        const b = cardOf('bird', 0.22, { lean: 0.5 });
        b.open(1);
        b.group.position.set(-Math.abs(i - 2.5) * 0.4, Math.random() * 0.25, (i - 2.5) * 0.3);
        flock.add(b.group);
        return b.card;
      });
      const from = -edge(-1, 1.9, -1.2) - 1;
      const to = edge(1, 1.9, -1.2) + 1;
      flock.position.set(at.x + from, at.y + 1.9, at.z - 1.2);
      banner('Стая птиц над дорогой');
      run(flock, (dt, t) => {
        pt.traveller.model.getWorldPosition(at);
        const x = from + 3 * t;
        flock.position.set(at.x + x, at.y + 1.9, at.z - 1.2);
        // взмах: карточка сплющивается и раскрывается по высоте
        birds.forEach((card, i) => { card.scale.y = 0.55 + 0.45 * Math.abs(Math.cos(t * 7 + i)); });
        return x < to;
      });
    },
    balloon() {
      pt.traveller.model.getWorldPosition(at);
      const ball = paperBalloon(materials);
      const from = edge(1, 1.8, -2.4) + 0.9;
      const to = -edge(-1, 1.8, -2.4) - 0.9;
      ball.group.position.set(at.x + from, at.y + 1.2, at.z - 2.4);
      banner('Кто-то летит на воздушном шаре!');
      run(ball.group, (dt, t) => {
        pt.traveller.model.getWorldPosition(at);
        const x = from - 0.9 * t;
        // Плывёт, чуть покачиваясь и поворачиваясь; горелка время от времени пыхает — шар подскакивает.
        const puff = Math.max(0, Math.sin(t * 0.9)) ** 8;
        ball.flame(puff);
        ball.group.position.set(at.x + x, at.y + 1.2 + Math.sin(t * 0.9 - 0.6) * 0.2, at.z - 2.4);
        ball.group.rotation.set(Math.sin(t * 0.7) * 0.04, t * 0.25, Math.sin(t * 0.9) * 0.05);
        return x > to;
      });
    },
    rainbow() {
      pt.traveller.model.getWorldPosition(at);
      const bow = cardOf('rainbow', 3.2, { lean: 0.15, shadow: false });
      bow.group.position.set(at.x, at.y, at.z - 7.5); // далеко впереди, над огородами, не заслоняет героя
      banner('Радуга над дорогой!');
      // Раскрывается из земли, как страница книжки, стоит и складывается обратно.
      run(bow.group, (dt, t) => { pt.traveller.model.getWorldPosition(at); bow.group.position.set(at.x, at.y, at.z - 7.5); bow.open(popK(t, 11)); return t < 11; });
    },
    butterflies() {
      const swarm = new THREE.Group();
      const flies = Array.from({ length: 7 }, (_, i) => {
        const f = cardOf('butterfly', 0.16, { lean: 0.6 });
        f.open(1);
        swarm.add(f.group);
        return { f, a: Math.random() * 6.3, r: 0.4 + Math.random() * 0.9, h: 0.5 + Math.random() * 0.8, i };
      });
      const away = edge(1, 1, 0);
      banner('Бабочки налетели!');
      run(swarm, (dt, t) => {
        pt.traveller.model.getWorldPosition(at);
        for (const b of flies) {
          const a = b.a + t * (0.9 + (b.i % 3) * 0.35);
          // Слетаются из-за края кадра, под конец разлетаются обратно.
          const out = Math.max(0, 1 - t / 3, (t - 11) / 3);
          const far = b.r + out * out * away;
          b.f.group.position.set(at.x + Math.cos(a) * far, at.y + b.h + Math.sin(t * 4 + b.i) * 0.14, at.z + Math.sin(a) * far * 0.7);
          b.f.card.scale.x = 0.25 + 0.75 * Math.abs(Math.cos(t * 9 + b.i)); // крылья хлопают
        }
        return t < 14;
      });
    },
    ducks() {
      pt.traveller.model.getWorldPosition(at);
      const z = at.z - 2.6;
      const family = new THREE.Group();
      const line = [0, 1, 2, 3].map((i) => {
        const d = cardOf(i ? 'duckling' : 'duck', i ? 0.17 : 0.3);
        d.open(1);
        d.group.position.x = -i * 0.3 - (i ? 0.1 : 0);
        family.add(d.group);
        return d;
      });
      const to = at.x + edge(1, 0, -2.6) + 2;
      family.position.set(at.x - edge(-1, 0, -2.6) - 0.5, at.y, z);
      banner('Утиное семейство переходит дорогу');
      run(family, (dt, t) => {
        // Далеко от дороги торопятся, у самой дороги идут степенно.
        const near = Math.abs(family.position.x - laneX(z, pt.wfc.seed)) < 3;
        family.position.x += (near ? 0.55 : 2.2) * dt;
        line.forEach((d, i) => { d.card.rotation.z = Math.sin(t * 9 - i) * 0.12; d.group.position.y = Math.abs(Math.sin(t * 9 - i)) * 0.025; });
        return family.position.x < to && t < 40;
      });
    },
    kite() {
      const kite = cardOf('kite', 0.7, { lean: 0.1, shadow: false });
      kite.open(1);
      const string = mesh(new THREE.BoxGeometry(0.006, 1, 0.006), '#fdf8ea');
      const group = new THREE.Group();
      group.add(kite.group, string);
      const to = new THREE.Vector3();
      const UP = new THREE.Vector3(0, 1, 0);
      banner('Запустили воздушного змея!');
      run(group, (dt, t) => {
        pt.traveller.model.getWorldPosition(at);
        const rise = Math.min(1, t / 2);
        kite.group.position.set(at.x + 1.1 + Math.sin(t * 1.4) * 0.35, at.y + 0.2 + rise * 1.5 + Math.sin(t * 2.3) * 0.12, at.z - 0.6);
        kite.card.rotation.z = Math.sin(t * 1.9) * 0.25;
        to.set(at.x + 0.2, at.y + 0.35, at.z).sub(kite.group.position);
        string.scale.y = to.length();
        string.position.copy(kite.group.position).addScaledVector(to, 0.5);
        string.quaternion.setFromUnitVectors(UP, to.normalize());
        return t < 12;
      });
    },
    rain() {
      const cloud = new THREE.Group();
      const puff = cardOf('cloud', 0.8, { lean: 0.35, shadow: false });
      puff.open(1);
      cloud.add(puff.group);
      const drops = Array.from({ length: 16 }, () => {
        const d = cardOf('drop', 0.1, { lean: 0.35, shadow: false });
        d.open(1);
        d.group.position.set((Math.random() - 0.5) * 1.1, -Math.random() * 1.6, (Math.random() - 0.5) * 0.4);
        cloud.add(d.group);
        return d.group;
      });
      const from = edge(1, 2, 0.2) + 1;
      const to = edge(-1, 2, 0.2) + 1;
      cloud.position.set(at.x + from, at.y + 1.6, at.z + 0.2);
      banner('Тучка увязалась следом');
      run(cloud, (dt, t) => {
        pt.traveller.model.getWorldPosition(at);
        // Приплывает из-за края, поливает и уплывает за другой.
        const away = from * Math.max(0, 1 - t / 3) ** 2 - to * Math.max(0, (t - 10) / 3) ** 2;
        cloud.position.set(at.x + away, at.y + 1.6 + Math.sin(t * 1.5) * 0.05, at.z + 0.2);
        for (const drop of drops) {
          drop.position.y -= 2.2 * dt;
          if (drop.position.y < -1.5) drop.position.y = 0.05;
        }
        return t < 13;
      });
    },
    dance() {
      window.KcalFriends && window.KcalFriends.dance(3.5);
      banner(pick(['Масло пустилось в пляс!', 'Яйцо пританцовывает!', 'Друзья устроили танцы!']));
    },
    ...worldHappenings({ pt, mesh, run, edge, banner, hero: () => pt.traveller.model.getWorldPosition(new THREE.Vector3()) }),
  };

  /** Зёрнышко отзывается (kcal/react-math.js). */
  function react(kind) { if (pt.traveller.react) pt.traveller.react(kind); }
  /** Событие [name] и реакция героя на него — когда оно подойдёт (REACT_TO) или какую вернуло само. */
  const fire = (name, walking) => {
    const out = happenings[name](walking);
    const r = (out && out.react) || REACT_TO[name];
    if (r) setTimeout(() => react(r[0]), r[1] * 1000);
  };

  /** Мир, по которому сейчас идёт герой (id сцены kcal/scenes.js): зона и вид печати клетки под ним. */
  const worldHere = () => {
    pt.traveller.model.getWorldPosition(at);
    const cx = Math.round(at.x / TILE_SIZE), cz = Math.round(at.z / TILE_SIZE);
    const biome = BIOMES[biomeIndexAt(pt.wfc.seed, cx, cz)], skin = skinAt(pt.wfc.seed, cx, cz);
    const sc = SCENES.find((s) => s.biome === biome && s.skin === skin);
    return sc ? sc.id : null;
  };

  /** Картонная фигурка с рисунком [art] стоит на земле: тот же бумажный материал, что и у всего мира. */
  const standee = (art, width, x, z) => {
    const face = new THREE.CanvasTexture(art);
    face.colorSpace = THREE.SRGBColorSpace;
    face.anisotropy = 4;
    const height = (width * art.height) / art.width;
    const geo = new THREE.PlaneGeometry(width, height).toNonIndexed();
    geo.translate(0, height / 2, 0);
    const card = new THREE.Mesh(geo, materials.paper({ map: face, alphaTest: 0.5, side: THREE.DoubleSide, variant: 'kcal-sign' }));
    card.castShadow = true;
    // Чуть откинута назад — камера смотрит сверху.
    card.rotation.x = -0.3;
    const stand = new THREE.Group();
    stand.add(card);
    stand.position.set(x, at.y, z);
    // Стоит, пока рядом: пройденное и оставшееся после переноса по миру убирается.
    run(stand, () => {
      pt.traveller.model.getWorldPosition(at);
      return at.z - z > -9 && at.z - z < 60;
    });
    return { top: stand.position.clone().setY(at.y + height), z };
  };

  /** Веха [what] на дороге в [ahead] единицах впереди: указатель сбоку тропы, цель дня — арка через всю тропу. */
  const raise = (what, ahead) => {
    pt.traveller.model.getWorldPosition(at);
    const z = at.z - ahead;
    const lane = laneX(z, pt.wfc.seed);
    if (what === 'goal') return standee(goalArt(), 2.3, lane, z);
    return standee(milestoneArt(label(what)), 0.95, lane - 0.95, z);
  };
  const label = (steps) => String(steps).replace(/\B(?=(\d{3})+(?!\d))/g, ' ');

  /** Уже стоящие впереди вехи — по тому, что на них. */
  const raised = new Map();
  const lookAhead = (walk) => {
    const next = upcoming(walk.steps, walk.goal);
    if (!next) return;
    const there = raised.get(next.what);
    pt.traveller.model.getWorldPosition(at);
    // Шаг — 0,7 единицы дороги (kcal/autopilot.js).
    if (!there || Math.abs(at.z - there.z) > 60) raised.set(next.what, raise(next.what, next.left * 0.7));
  };

  /** Салют за цель дня: залп за залпом вокруг героя. */
  const salute = () => {
    for (let i = 0; i < 9; i++) {
      setTimeout(() => {
        pt.traveller.model.getWorldPosition(at);
        confetti(at.x + (Math.random() - 0.5) * 4, at.y + 1.2 + Math.random(), at.z - Math.random() * 2.5);
      }, i * 420);
    }
    window.KcalFriends && window.KcalFriends.dance(4);
  };

  const cheer = (what) => {
    // Веха обычно уже стоит впереди; нет — страницу открыли у самой отметки, ставим рядом.
    const there = raised.get(what) || raise(what, 1.2);
    raised.delete(what);
    confetti(there.top.x, there.top.y, there.top.z);
    if (what === 'goal') {
      banner('Цель шагов взята! Салют!');
      salute();
      return;
    }
    banner(`Веха: ${label(what)} шагов!`);
  };

  /** Быстрый шаг — из-под ног летит пыль (или снег). */
  let puffIn = 0;
  const dust = (dt, speed) => {
    puffIn -= dt;
    if (speed < 3.5 || puffIn > 0) return;
    puffIn = Math.max(0.09, 0.5 - speed * 0.06);
    pt.traveller.model.getWorldPosition(at);
    const puff = mesh(new THREE.IcosahedronGeometry(0.05, 0), '#efe9dc', at.x + (Math.random() - 0.5) * 0.3, at.y + 0.04, at.z + 0.2);
    run(puff, (d, t) => {
      puff.position.y += d * 0.18;
      puff.position.z += d * 0.3;
      puff.scale.setScalar(1 + t * 1.6 - t * t * 2.2);
      return t < 0.8;
    });
  };

  let steps = -1;
  let previous = null;
  let wait = 6; // первое — вскоре после открытия, чтобы не ждать
  let last = performance.now();
  const frame = (now) => {
    requestAnimationFrame(frame);
    const dt = Math.min(0.05, (now - last) / 1000);
    last = now;
    for (let i = live.length - 1; i >= 0; i--) {
      const item = live[i];
      item.t += dt;
      if (!item.step(dt, item.t)) {
        scene.remove(item.object);
        live.splice(i, 1);
      }
    }
    // Мир не виден — события не копятся.
    if (document.hidden || !document.body.classList.contains('walking')) return;
    const walk = window.KcalWalk;
    if (walk && walk.steps >= 0) {
      const what = milestone(steps, walk.steps, walk.goal);
      steps = walk.steps;
      if (what) cheer(what);
      lookAhead(walk);
    }
    dust(dt, (window.KcalTune && window.KcalTune.speed) ?? (walk && walk.vis) ?? 0);
    wait -= dt;
    if (wait > 0) return;
    const walking = (window.KcalWalk && window.KcalWalk.vis > 0.3) || false;
    if (!eventArtReady()) return; // рисунки событий ещё грузятся
    // только события, чьи рисунки есть в атласе
    const world = worldHere();
    let next = pickEvent(previous, Math.random, world);
    for (let k = 0; k < 12 && !hasEventArt(...(ART[next] || [])); k++) next = pickEvent(next, Math.random, world);
    if (!hasEventArt(...(ART[next] || []))) { wait = 5; return; }
    previous = next;
    fire(previous, walking);
    wait = pause(walking);
  };
  requestAnimationFrame(frame);
  /** Для проверки: вызвать событие сразу. */
  window.KcalEvents = { cheer, happen: (name) => fire(name, window.KcalWalk && window.KcalWalk.vis > 0.3) };
}

const wait = setInterval(() => {
  if (!window.__pt || !window.__ptPaper) return;
  clearInterval(wait);
  loadEventArt();
  start(window.__pt, window.__ptPaper);
}, 300);
