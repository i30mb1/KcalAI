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
  // избушка лесника, у порога бревно с грибами
  pine_forester: {
    ground: 'meadow',
    pieces: forest([
      { s: 'forest_cabin', name: 'tall_forest_cabin', x: -0.2, z: -0.4, h: 0.8, ry: 6 },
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
