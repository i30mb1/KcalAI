// KcalAI: Хвойный лес — свои вещи поверх исходных плиток зоны (ели, грибная поляна, вышка остаются): избушка лесника,
// лагерь с шатром и костром, бобровый пруд с плотиной, водопад, лось у муравейника, пожарная вышка. Шатёр, костёр,
// бревно, муравейник и мухоморы — объёмные (kcal/worlds/solids.js). Атлас: public/textures/art/worlds/pinewood.* из листа ChatGPT
// art-src/pinewood/pine-1 (tools/cut-sheet.py, tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

const FLAT = { ground_beaver_pond: [0.9, 1.118] };
const flat = (s, x, z, ry = 0) => ({ s, name: s, x, z, h: FLAT[s][0], ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь леса: мухоморы. */
const FOREST = [['p3_toadstool', 0.18, 1]];
const forest = (pieces, seed, opts = {}) => scatter(pieces, seed, FOREST, { n: 3, flatLen, ...opts });

const TILES = {
  // сруб лесника с моховой крышей и каменной трубой, у порога бревно с грибами
  pine_forester: {
    ground: 'meadow',
    pieces: forest([
      { s: 'p3_logcabin', name: 'tall_log_cabin', x: -0.2, z: -0.4, h: 0.82, ry: 6 },
      { s: 'p3_mossylog', name: 'mossy_log', x: 0.4, z: 0.4, h: 0.2, ry: -14 },
    ], 8101),
  },
  // лагерь: шатёр, костёр в кольце камней, бревно-скамья
  pine_camp: {
    ground: 'meadow',
    pieces: forest([
      { s: 'p3_tent', name: 'tall_tent', x: -0.35, z: -0.35, h: 0.6, ry: 20 },
      { s: 'p3_campfire', name: 'campfire', x: 0.2, z: 0.15, h: 0.32, ry: 0 },
      { s: 'p3_mossylog', name: 'mossy_log', x: 0.35, z: 0.6, h: 0.2, ry: 4 },
    ], 8111, { n: 2 }),
  },
  // бобровый пруд: хатка в воде, плотина у края
  pine_beaver: {
    ground: 'meadow',
    pieces: forest([
      flat('ground_beaver_pond', 0, -0.05),
      { s: 'beaver_dam', name: 'beaver_dam', x: 0.3, z: 0.6, h: 0.3, ry: -8 },
    ], 8121, { keepOut: [0, -0.05, 0.55, 0.5] }),
  },
  // водопад со скал
  pine_falls: {
    ground: 'meadow',
    pieces: forest([
      { s: 'waterfall', name: 'tall_waterfall', x: 0, z: -0.3, h: 0.85, ry: 0 },
    ], 8131),
  },
  // лось у муравейника
  pine_moose: {
    ground: 'meadow',
    pieces: forest([
      { s: 'moose', name: 'tall_moose', x: -0.2, z: -0.15, h: 0.62, ry: 8 },
      { s: 'p3_anthill', name: 'anthill', x: 0.45, z: 0.35, h: 0.2, ry: -10 },
    ], 8141),
  },
  // обочины дороги героя: замшелое бревно, мухоморы напротив
  pine_lane: {
    ground: 'path_straight',
    pieces: forest([
      { s: 'p3_mossylog', name: 'mossy_log', x: -0.68, z: -0.3, h: 0.2, ry: 70 },
      { s: 'p3_toadstool', name: 'toadstool', x: 0.58, z: -0.45, h: 0.2, ry: 0 },
      { s: 'p3_toadstool', name: 'toadstool_b', x: 0.72, z: -0.25, h: 0.15, ry: 40 },
      { s: 'p3_toadstool', name: 'toadstool_c', x: 0.6, z: -0.1, h: 0.12, ry: 80 },
      { s: 'p3_anthill', name: 'anthill', x: 0.66, z: 0.55, h: 0.2, ry: -10 },
    ], 8161, { n: 2, arms: 'NS' }),
  },
  // привал у дороги: костёр и бревно-скамья
  pine_lane_b: {
    ground: 'path_straight',
    pieces: forest([
      { s: 'p3_campfire', name: 'campfire', x: 0.66, z: -0.2, h: 0.3, ry: 0 },
      { s: 'p3_mossylog', name: 'mossy_log', x: 0.72, z: 0.35, h: 0.2, ry: 8 },
      { s: 'p3_toadstool', name: 'toadstool', x: -0.6, z: -0.5, h: 0.18, ry: 20 },
      { s: 'p3_toadstool', name: 'toadstool_b', x: -0.74, z: 0.3, h: 0.14, ry: 60 },
    ], 8171, { n: 2, arms: 'NS' }),
  },
  // муравейник под ёлками, бревно поперёк обочины
  pine_lane_c: {
    ground: 'path_straight',
    pieces: forest([
      { s: 'p3_anthill', name: 'anthill', x: -0.64, z: -0.4, h: 0.22, ry: 12 },
      { s: 'p3_mossylog', name: 'mossy_log', x: -0.7, z: 0.45, h: 0.18, ry: -20 },
      { s: 'p3_toadstool', name: 'toadstool', x: 0.6, z: 0.2, h: 0.2, ry: 0 },
      { s: 'p3_toadstool', name: 'toadstool_b', x: 0.76, z: 0.42, h: 0.14, ry: 50 },
    ], 8181, { n: 3, arms: 'NS' }),
  },
  // пожарная вышка над лесом
  pine_lookout: {
    ground: 'meadow',
    pieces: forest([
      { s: 'fire_lookout', name: 'tall_fire_lookout', x: 0, z: -0.3, h: 1.3, ry: 0 },
      { s: 'p3_anthill', name: 'anthill', x: -0.5, z: 0.45, h: 0.18, ry: 12 },
    ], 8151),
  },
};

export const PINEWOOD_TILES = finishTiles(TILES, { tall: 1.2 });
