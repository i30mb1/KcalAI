// KcalAI: свои события мира дня (какие где — events-math.js WORLD_EVENTS). Всё объёмное, из граней цветной бумаги, как
// воздушный шар (kcal/paper3d.js): атлас событий не нужен. Каждое уходит само — за край кадра или обратно в землю —
// и не заслоняет героя: идёт впереди по дороге, летает над ним или кружит поодаль.
import * as THREE from 'three';
import { laneX } from './lane.js';
import { TILE_SIZE } from '../src/core/config.js';

const TAU = Math.PI * 2;
const ease = (k) => k * k * (3 - 2 * k);

/**
 * События мира: { loaf, cow, snowfall, bees, petals, whirl, fireflies, moles, leaves, cranes } — каждое (walking).
 * ctx: { pt, mesh(geo, color, x, y, z), run(object, step), edge(side, y, z), hero() — позиция героя, banner(text) }.
 */
export function worldHappenings({ pt, mesh, run, edge, hero, banner }) {
  const group = (...parts) => { const g = new THREE.Group(); for (const p of parts) g.add(p); return g; };
  const box = (w, h, d, color, x, y, z) => mesh(new THREE.BoxGeometry(w, h, d), color, x, y, z);
  const ball = (r, color, x, y, z, detail = 1) => mesh(new THREE.IcosahedronGeometry(r, detail), color, x, y, z);
  const glow = (r, color) => new THREE.Mesh(new THREE.IcosahedronGeometry(r, 1), new THREE.MeshBasicMaterial({ color, transparent: true }));
  const leaf = (w, h, color) => mesh(new THREE.CircleGeometry(0.5, 5).scale(w, h, 1), color);

  /** Ряд клеток поперёк дороги на глубине z сухой: ни реки, ни моста, ни пруда рядом с дорогой (по воде не ходят). */
  const dry = (z) => {
    const cz = Math.round(z / TILE_SIZE), cx = Math.round(laneX(z, pt.wfc.seed) / TILE_SIZE);
    for (const r of pt.world.activeTiles().values()) {
      if (r.cz !== cz || Math.abs(r.cx - cx) > 3) continue;
      if (/^(river|bridge)/.test(r.model) || (r.cell && r.cell.tags && r.cell.tags.includes('water'))) return false;
    }
    return true;
  };
  /**
   * Через дорогу впереди (не ближе [ahead]; кто ходит по земле — там, где сухо, а летящему [overWater] всё равно): от
   * края кадра до другого края, [speed] в секунду.
   */
  const across = (obj, ahead, speed, step, maxT = 30, overWater = false) => {
    const at = hero();
    let a = ahead;
    while (!overWater && a < ahead + 5 && !dry(at.z - a)) a += 0.5;
    ahead = a;
    const z = at.z - ahead;
    const dir = Math.random() < 0.5 ? 1 : -1;
    const from = (edge(-dir, 0.3, -ahead) + 0.8) * -dir;
    const to = (edge(dir, 0.3, -ahead) + 0.8) * dir;
    obj.position.set(at.x + from, at.y, z);
    obj.rotation.y = dir > 0 ? 0 : Math.PI;
    let x = from;
    run(obj, (dt, t) => {
      const near = Math.abs(obj.position.x - laneX(obj.position.z, pt.wfc.seed)) < 1.5;
      x += dir * speed * (near ? 0.6 : 1) * dt; // на самой дороге — степенно, чтобы успели разглядеть
      obj.position.x = hero().x + x;
      step && step(obj, t, dir);
      return (dir > 0 ? x < to : x > to) && t < maxT;
    });
  };

  /** Рой вокруг героя: n штук make(i), кружат [life] с; влетают из-за края и разлетаются. */
  const swarm = (n, make, life, { r0 = 0.5, r1 = 1.4, h0 = 0.4, h1 = 1.4, speed = 1, wobble } = {}) => {
    const g = new THREE.Group();
    const away = edge(1, 1, 0);
    const items = Array.from({ length: n }, (_, i) => {
      const m = make(i);
      g.add(m);
      return { m, i, a: Math.random() * TAU, r: r0 + Math.random() * (r1 - r0), h: h0 + Math.random() * (h1 - h0), s: 0.7 + Math.random() * 0.6 };
    });
    run(g, (dt, t) => {
      const at = hero();
      const out = Math.max(0, 1 - t / 2.5, (t - (life - 2.5)) / 2.5);
      for (const b of items) {
        const a = b.a + t * speed * b.s;
        const far = b.r + out * out * away;
        b.m.position.set(at.x + Math.cos(a) * far, at.y + b.h + Math.sin(t * 3 + b.i) * 0.12, at.z + Math.sin(a) * far * 0.7);
        b.m.rotation.y = -a;
        wobble && wobble(b.m, t, b.i);
      }
      return t < life;
    });
  };

  /** Сыплется сверху вокруг героя: n штук make(i), летят вниз со скоростью [fall] и сносом ветром [wind]. */
  const fallFrom = (n, make, life, { fall = 0.5, wind = 0, spin = 1, w = 5, d = 4, top = 3 } = {}) => {
    const g = new THREE.Group();
    const items = Array.from({ length: n }, (_, i) => {
      const m = make(i);
      g.add(m);
      return { m, x: (Math.random() - 0.5) * w, y: Math.random() * top, z: (Math.random() - 0.6) * d, s: 0.6 + Math.random() * 0.8, i };
    });
    run(g, (dt, t) => {
      const at = hero();
      const fade = Math.min(1, t / 1.5, Math.max(0, (life - t) / 2)); // не сыплется разом: с края времени — реже
      for (const b of items) {
        b.y -= fall * b.s * dt;
        b.x += (wind + Math.sin(t * 1.3 + b.i) * 0.25) * dt;
        if (b.y < 0) { b.y = top; b.x = (Math.random() - 0.5) * w - wind * 2; }
        if (b.x > w / 2) b.x -= w; else if (b.x < -w / 2) b.x += w;
        b.m.position.set(at.x + b.x, at.y + b.y, at.z + b.z);
        b.m.rotation.x += spin * b.s * dt; b.m.rotation.z += spin * 0.7 * dt;
        b.m.visible = (b.i / n) < fade;
      }
      return t < life;
    });
  };

  // ------------------------------------------------------------------ герои событий
  /** Колобок: румяный шар с глазками и улыбкой. */
  const kolobok = () => {
    const body = ball(0.2, '#e3a64a', 0, 0, 0);
    const face = group(ball(0.026, '#3a2618', -0.07, 0.05, 0.18, 0), ball(0.026, '#3a2618', 0.07, 0.05, 0.18, 0),
      box(0.1, 0.02, 0.02, '#a3442c', 0, -0.06, 0.19), ball(0.035, '#e8836a', -0.13, -0.02, 0.14, 0), ball(0.035, '#e8836a', 0.13, -0.02, 0.14, 0));
    const roll = group(body, face);
    roll.position.y = 0.2;
    const obj = group(roll);
    obj.name = 'kolobok';
    return { obj, roll };
  };

  /** Корова в шарфе: тело и голова из граней, пятна кругами; ноги шагают, голова кивает, колокольчик качается. */
  const cow = () => {
    const W = '#f6f1e6', B = '#2f2a26', P = '#f2b8b8';
    const spot = (r, x, y, z, ry, rx = 0) => { const m = mesh(new THREE.CircleGeometry(r, 7), B, x, y, z); m.rotation.set(rx, ry, 0); return m; };
    const hull = ball(0.15, W, 0, 0, 0);
    hull.scale.set(1.75, 1, 0.95);
    const body = group(hull, spot(0.07, -0.08, 0.03, 0.142, 0), spot(0.05, 0.12, -0.02, 0.138, 0), spot(0.065, 0.02, 0.02, -0.142, Math.PI),
      spot(0.06, -0.05, 0.15, 0, 0, -Math.PI / 2), ball(0.04, P, -0.02, -0.13, 0, 0));
    body.position.y = 0.36;
    const skull = ball(0.085, W, 0.07, 0, 0);
    skull.scale.set(1.1, 1, 0.9);
    const muzzle = ball(0.055, P, 0.15, -0.035, 0);
    muzzle.scale.set(0.8, 0.75, 1.1);
    const ear = (z) => { const e = mesh(new THREE.CircleGeometry(0.035, 6), W, 0.05, 0.05, z); e.scale.set(1.6, 0.8, 1); e.rotation.x = Math.PI / 2; return e; };
    const head = group(skull, muzzle, ball(0.012, B, 0.13, 0.03, 0.055, 0), ball(0.012, B, 0.13, 0.03, -0.055, 0),
      mesh(new THREE.ConeGeometry(0.016, 0.06, 5), '#efe3c4', 0.06, 0.09, 0.04), mesh(new THREE.ConeGeometry(0.016, 0.06, 5), '#efe3c4', 0.06, 0.09, -0.04),
      ear(0.1), ear(-0.1));
    head.position.set(0.27, 0.46, 0);
    const scarf = mesh(new THREE.TorusGeometry(0.075, 0.025, 5, 10), '#c8463b', 0.22, 0.4, 0);
    scarf.rotation.y = Math.PI / 2;
    const bell = ball(0.03, '#e8b93a', 0.25, 0.32, 0, 0);
    const legs = [[-0.15, -0.07], [-0.15, 0.07], [0.15, -0.07], [0.15, 0.07]].map(([x, z]) => {
      const leg = group(mesh(new THREE.CylinderGeometry(0.028, 0.025, 0.24, 6), W, 0, -0.12, 0), mesh(new THREE.CylinderGeometry(0.03, 0.032, 0.04, 6), B, 0, -0.245, 0));
      leg.position.set(x, 0.27, z);
      return leg;
    });
    const tail = group(mesh(new THREE.CylinderGeometry(0.008, 0.008, 0.18, 4), W, 0, -0.09, 0), ball(0.022, B, 0, -0.18, 0, 0));
    tail.position.set(-0.26, 0.42, 0);
    return { obj: group(body, head, scarf, bell, tail, ...legs), head, legs, bell, tail };
  };

  /** Пчела: полосатое брюшко, прозрачные крылышки. */
  const bee = () => {
    const b = ball(0.05, '#f0c53c', 0, 0, 0);
    b.scale.set(1.4, 1, 1);
    const band = mesh(new THREE.CylinderGeometry(0.051, 0.051, 0.025, 8), '#2f2a26', 0, 0, 0);
    band.rotation.z = Math.PI / 2;
    const band2 = band.clone(); band2.position.x = 0.04; band2.scale.setScalar(0.85);
    const wingL = mesh(new THREE.CircleGeometry(0.045, 6), '#f4f6f8', 0, 0.05, 0.03);
    const wingR = mesh(new THREE.CircleGeometry(0.045, 6), '#f4f6f8', 0, 0.05, -0.03);
    wingL.rotation.x = -1.2; wingR.rotation.x = 1.2;
    const g = group(b, band, band2, wingL, wingR);
    g.userData.wings = [wingL, wingR];
    return g;
  };

  /** Крот: бархатная спинка, розовый нос, лапки — выглядывает из кочки. */
  const mole = () => {
    const body = ball(0.15, '#5a4636', 0, 0, 0);
    body.scale.set(1, 1.15, 0.95);
    const g = group(body, ball(0.045, '#f0a0a8', 0, 0.03, 0.135, 0), ball(0.018, '#151010', -0.055, 0.095, 0.115, 0), ball(0.018, '#151010', 0.055, 0.095, 0.115, 0),
      box(0.07, 0.025, 0.05, '#f0a0a8', -0.11, -0.05, 0.09), box(0.07, 0.025, 0.05, '#f0a0a8', 0.11, -0.05, 0.09));
    const pop = group(g);
    const hill = mesh(new THREE.SphereGeometry(0.23, 10, 5, 0, TAU, 0, Math.PI / 2), '#7a5a3e', 0, 0, 0);
    hill.scale.y = 0.55;
    return { obj: group(hill, pop), pop, hill };
  };

  /** Журавль: серое тело, длинная шея вперёд, красная шапочка, крылья машут. */
  const crane = () => {
    const body = ball(0.09, '#c9ccd0', 0, 0, 0);
    body.scale.set(1.8, 0.8, 0.9);
    const neck = box(0.22, 0.025, 0.025, '#3a3a3e', 0.24, 0.02, 0);
    const head = group(ball(0.03, '#f4f4f2', 0.36, 0.02, 0, 0), ball(0.015, '#c8463b', 0.37, 0.05, 0, 0), box(0.06, 0.012, 0.012, '#6b6b5a', 0.41, 0.015, 0));
    const legs = box(0.22, 0.012, 0.012, '#3a3a3e', -0.25, -0.02, 0);
    const wing = (s) => { const w = mesh(new THREE.PlaneGeometry(0.22, 0.32), '#d8dadd', 0, 0, 0); w.geometry.translate(0, 0.16 * s, 0); w.rotation.x = s * Math.PI / 2; return w; };
    const wl = wing(1), wr = wing(-1);
    const g = group(body, neck, head, legs, wl, wr);
    g.userData.wings = [wl, wr];
    return g;
  };

  const PETAL = ['#f3b6c6', '#f7cfd9', '#ec98ae', '#fbe3e8'];
  const LEAF = ['#d9632f', '#e8973a', '#c8463b', '#f0c050', '#a8502c'];
  const SAND = ['#b07a3e', '#8a5a2e', '#f6ead0', '#c98a4a', '#6f4a2c']; // темнее песка: на песке вихрь должен быть виден

  return {
    loaf() {
      // Катится по дороге навстречу (по дороге — всегда сухо), перед героем сворачивает и укатывается за край кадра.
      const k = kolobok();
      banner('Колобок покатился по дороге!');
      const at = hero();
      const dir = Math.random() < 0.5 ? 1 : -1;
      const away = edge(dir, 0.3, -1.4) + 1;
      // где свернуть: ближайший к герою сухой ряд впереди, иначе — сразу за ним (по воде колобок не катится)
      const turns = [1.3, 1.6, 1.9, 2.2, 2.5, 2.8, 3.1, 3.4, -0.9, -1.2];
      const turn = turns.find((a) => dry(at.z - a)) ?? 1.4;
      let z = at.z - Math.max(6.5, turn + 4), side = 0, spin = 0;
      k.obj.position.set(laneX(z, pt.wfc.seed), at.y, z);
      run(k.obj, (dt, t) => {
        const p = hero();
        // герой идёт — ряд под колобком меняется: сворачивает, только когда под ним правда сухо
        if (!side && (p.z - z > turn || (p.z - z > -1.6 && !dry(z)))) { z += 1.1 * dt; spin += dt * 5; } else { side += dir * 1.3 * dt; spin -= dir * 1.3 * dt / 0.2; }
        k.obj.position.set(laneX(z, pt.wfc.seed) + side, p.y, z);
        // навстречу — переваливается с боку на бок, в сторону — катится колесом; лицо всё время к камере
        k.roll.rotation.set(0, 0, side ? spin : Math.sin(spin) * 0.35);
        k.roll.position.y = 0.2 + Math.abs(Math.sin(t * 5)) * 0.08;
        return Math.abs(side) < away && t < 30;
      });
    },
    cow() {
      const c = cow();
      banner('Корова отвязалась — гуляет сама по себе!');
      across(c.obj, 2.4, 0.55, (obj, t) => {
        const s = Math.sin(t * 6);
        c.legs.forEach((leg, i) => { leg.rotation.z = (i % 2 ? s : -s) * 0.35; });
        c.head.rotation.z = Math.sin(t * 3) * 0.08 - (Math.sin(t * 0.7) > 0.8 ? 0.35 : 0); // то и дело тянется к траве
        c.bell.position.x = 0.25 + Math.sin(t * 6) * 0.015;
        c.tail.rotation.x = Math.sin(t * 4) * 0.4;
        obj.position.y = Math.abs(s) * 0.015;
      }, 45);
    },
    snowfall() {
      banner('Зефирный снегопад!');
      fallFrom(46, (i) => ball(0.03 + (i % 4) * 0.012, i % 5 ? '#fbf7f0' : '#f6dfe6', 0, 0, 0, 0), 13, { fall: 0.45, wind: 0.15, spin: 0.6 });
    },
    bees() {
      banner('Пчёлы закружили — пахнет мёдом!');
      swarm(9, () => bee(), 12, { r0: 0.5, r1: 1.2, h0: 0.5, h1: 1.1, speed: 2.2, wobble: (m, t, i) => { for (const w of m.userData.wings) w.rotation.y = Math.sin(t * 40 + i) * 0.6; m.position.y += Math.sin(t * 11 + i) * 0.05; } });
    },
    petals() {
      banner('Лепестковый ветер!');
      fallFrom(70, (i) => leaf(0.13, 0.09, PETAL[i % PETAL.length]), 10, { fall: 0.35, wind: -0.9, spin: 3, w: 6 });
    },
    whirl() {
      banner('Песчаный вихрь!');
      const g = new THREE.Group();
      g.name = 'whirl';
      const bits = Array.from({ length: 90 }, (_, i) => {
        const m = leaf(0.12 + (i % 3) * 0.04, 0.08, SAND[i % SAND.length]);
        g.add(m);
        return { m, h: (i / 90) * 2.2, a: Math.random() * TAU, s: 3 + Math.random() * 2 };
      });
      across(g, 2.2, 1.2, (obj, t) => {
        for (const b of bits) {
          const r = 0.08 + b.h * 0.3; // воронка шире кверху
          const a = b.a + t * b.s;
          b.m.position.set(Math.cos(a) * r, b.h + Math.sin(t * 2 + b.a) * 0.05, Math.sin(a) * r);
          b.m.rotation.set(t * b.s, a, t);
        }
        obj.rotation.y = 0;
      }, 30, true);
    },
    fireflies() {
      // светлячков видно только в темноте; днём в лесу с елей сыплются шишки
      if (!(pt.daynight && pt.daynight.night)) {
        banner('С ёлок посыпались шишки!');
        fallFrom(26, (i) => mesh(new THREE.ConeGeometry(0.05, 0.13, 6), i % 3 ? '#8a5a2e' : '#a8703c', 0, 0, 0), 9, { fall: 1.4, spin: 2.5, w: 4, d: 3, top: 2.6 });
        return { react: ['duck', 1] }; // от шишек прячутся, а светлячкам машут
      }
      banner('Светлячки зажглись!');
      swarm(22, () => glow(0.022, '#fff1a0'), 14, { r0: 0.6, r1: 2.2, h0: 0.2, h1: 1.5, speed: 0.4, wobble: (m, t, i) => { m.material.opacity = 0.35 + 0.65 * Math.max(0, Math.sin(t * 2.2 + i * 1.7)); } });
    },
    moles() {
      banner('Кроты выглядывают!');
      const at = hero();
      // по сухим рядам впереди, у обочины
      const rows = [];
      for (let a = 1.4; a < 7 && rows.length < 4; a += 0.9) if (dry(at.z - a)) rows.push(a);
      for (let i = 0; i < rows.length; i++) {
        const m = mole();
        const z = at.z - rows[i];
        const side = i % 2 ? 1 : -1;
        m.obj.position.set(laneX(z, pt.wfc.seed) + side * (0.7 + (i % 3) * 0.15), at.y, z);
        const t0 = i * 0.8;
        run(m.obj, (dt, t) => {
          const k = t - t0;
          const hillK = ease(Math.min(1, Math.max(0, k / 0.4), Math.max(0, (9 - k) / 0.5)));
          m.hill.scale.set(hillK, 0.55 * hillK, hillK);
          // выглядывает два раза, смотрит по сторонам, прячется
          const up = Math.max(0, Math.sin(Math.min(1, Math.max(0, (k - 0.6) / 3.6)) * Math.PI * 2));
          m.pop.position.y = -0.16 + up * 0.27;
          m.pop.visible = k > 0.5 && k < 8.5;
          m.pop.rotation.y = Math.sin(k * 3) * 0.5 * up;
          return k < 9.6;
        });
      }
    },
    leaves() {
      banner('Листопадный вихрь!');
      swarm(46, (i) => leaf(0.17, 0.11, LEAF[i % LEAF.length]), 11, { r0: 0.7, r1: 1.8, h0: 0.1, h1: 1.7, speed: 1.6, wobble: (m, t, i) => { m.rotation.x = t * 3 + i; m.rotation.z = t * 2; } });
    },
    cranes() {
      banner('Журавли летят на юг');
      const at = hero();
      const flock = new THREE.Group();
      const birds = Array.from({ length: 7 }, (_, i) => {
        const c = crane();
        const row = Math.ceil(i / 2), side = i % 2 ? 1 : -1;
        c.position.set(-row * 0.45, 0, side * row * 0.35);
        flock.add(c);
        return c;
      });
      const from = edge(-1, 2.2, -2) + 1.5, to = edge(1, 2.2, -2) + 1.5;
      let x = -from;
      flock.position.set(at.x + x, at.y + 2.2, at.z - 2);
      run(flock, (dt, t) => {
        const p = hero();
        x += 1.1 * dt;
        flock.position.set(p.x + x, p.y + 2.2 + Math.sin(t * 0.8) * 0.1, p.z - 2);
        birds.forEach((b, i) => { const s = Math.sin(t * 4 + i * 0.6) * 0.7; b.userData.wings[0].rotation.x = Math.PI / 2 - s; b.userData.wings[1].rotation.x = -Math.PI / 2 + s; });
        return x < to;
      });
    },
  };
}
