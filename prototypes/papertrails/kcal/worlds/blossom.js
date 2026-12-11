// KcalAI: Цветущий сад (зона цветения) — свои вещи поверх исходных плиток: беседка в розах с чайным столиком, фонтан
// под вишнями, пруд с кувшинками и горбатым мостиком, качели в цветах, вишнёвая роща с ульями. Мелочь — тачки с
// тюльпанами и ульи. Фонтан, беседка и ульи — объёмные (kcal/worlds/solids.js).
// Атлас: public/textures/art/worlds/blossom.* из листа Gemini art-src/blossom/garden-1 (tools/cut-sheet.py,
// tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

const FLAT = { ground_lilypond: [0.82, 1.062] };
const flat = (s, x, z, ry = 0) => ({ s, name: s, x, z, h: FLAT[s][0], ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь сада: тачки с тюльпанами. */
const GARDEN = [['tulip_barrow', 0.3, 2], ['p3_skep', 0.17, 1]];
const garden = (pieces, seed, opts = {}) => scatter(pieces, seed, GARDEN, { n: 2, flatLen, ...opts });

const TILES = {
  // домик под черепицей: ставни, цветы под окном, вишня у стены
  bloom_cottage: {
    ground: 'meadow',
    pieces: garden([
      { s: 'p3_cottage', name: 'tall_cottage', x: -0.2, z: -0.35, h: 0.82, ry: 6, seed: 0 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: 0.68, z: -0.45, h: 0.8, ry: -8 },
    ], 7171),
  },
  // беседка в розах, перед ней чайный столик с тортом
  bloom_gazebo: {
    ground: 'meadow',
    pieces: garden([
      { s: 'p3_gazebo', name: 'tall_gazebo', x: -0.25, z: -0.3, h: 1.0, ry: 6 },
      { s: 'p3_teatable', name: 'tall_tea_table', x: 0.35, z: 0.4, h: 0.48, ry: -10 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: 0.62, z: -0.5, h: 0.8, ry: -8 },
    ], 7101),
  },
  // фонтан под вишнями
  bloom_fountain: {
    ground: 'meadow',
    pieces: garden([
      { s: 'p3_fountain', name: 'tall_fountain', x: 0, z: 0, h: 0.72, ry: 0 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: -0.6, z: -0.5, h: 0.85, ry: 8 },
      { s: 'cherry_blossom', name: 'tall_cherry_b', x: 0.62, z: -0.45, h: 0.75, ry: -10 },
      { s: 'tulip_barrow', name: 'tulip_barrow', x: 0.55, z: 0.55, h: 0.26, ry: -14 },
    ], 7111, { keepOut: [0, 0, 0.45, 0.4] }),
  },
  // пруд с кувшинками, через него горбатый мостик
  bloom_pond: {
    ground: 'meadow',
    pieces: garden([
      flat('ground_lilypond', -0.05, 0),
      { s: 'arch_bridge', name: 'tall_arch_bridge', x: -0.05, z: 0.05, h: 0.32, ry: 0 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: 0.6, z: -0.6, h: 0.72, ry: -6 },
    ], 7121, { keepOut: [-0.05, 0, 0.55, 0.5] }),
  },
  // качели в цветах и столик рядом
  bloom_swing: {
    ground: 'meadow',
    pieces: garden([
      { s: 'garden_swing', name: 'tall_garden_swing', x: -0.3, z: -0.35, h: 0.62, ry: 8 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: 0.5, z: -0.55, h: 0.8, ry: -10 },
      { s: 'p3_teatable', name: 'tall_tea_table', x: 0.4, z: 0.35, h: 0.46, ry: -6 },
    ], 7131),
  },
  // обочины дороги героя: вишнёвая аллея, тачка с тюльпанами
  bloom_lane: {
    ground: 'path_straight',
    pieces: garden([
      { s: 'cherry_blossom', name: 'tall_cherry', x: -0.72, z: -0.45, h: 0.82, ry: 8 },
      { s: 'cherry_blossom', name: 'tall_cherry_b', x: 0.72, z: 0.3, h: 0.74, ry: -10 },
      { s: 'tulip_barrow', name: 'tulip_barrow', x: 0.62, z: -0.5, h: 0.26, ry: -14 },
      { s: 'p3_skep', name: 'skep', x: -0.6, z: 0.5, h: 0.19, ry: 0 },
    ], 7151, { n: 1, arms: 'NS' }),
  },
  // пасека у дороги: ульи рядком
  bloom_lane_b: {
    ground: 'path_straight',
    pieces: garden([
      ...[-0.5, -0.2, 0.1].map((z, k) => ({ s: 'p3_skep', name: `skep_${k}`, x: -0.6 - (k % 2) * 0.14, z, h: 0.18 + (k % 2) * 0.03, ry: k * 30 })),
      { s: 'cherry_blossom', name: 'tall_cherry', x: 0.72, z: -0.4, h: 0.8, ry: -8 },
      { s: 'tulip_barrow', name: 'tulip_barrow', x: 0.62, z: 0.5, h: 0.26, ry: 12 },
    ], 7161, { n: 1, arms: 'NS' }),
  },
  // чайный столик под вишней
  bloom_lane_c: {
    ground: 'path_straight',
    pieces: garden([
      { s: 'p3_teatable', name: 'tall_tea_table', x: 0.68, z: -0.3, h: 0.34, ry: -8 },
      { s: 'cherry_blossom', name: 'tall_cherry', x: -0.72, z: 0.2, h: 0.86, ry: 10 },
      { s: 'tulip_barrow', name: 'tulip_barrow', x: -0.62, z: -0.55, h: 0.26, ry: 16 },
      { s: 'p3_skep', name: 'skep', x: 0.62, z: 0.55, h: 0.18, ry: 20 },
    ], 7171, { n: 1, arms: 'NS' }),
  },
  // вишнёвая роща
  bloom_cherries: {
    ground: 'meadow',
    pieces: garden([
      { s: 'cherry_blossom', name: 'tall_cherry', x: -0.5, z: -0.5, h: 0.9, ry: 6 },
      { s: 'cherry_blossom', name: 'tall_cherry_b', x: 0.45, z: -0.35, h: 0.78, ry: -8 },
      { s: 'cherry_blossom', name: 'tall_cherry_c', x: -0.3, z: 0.45, h: 0.72, ry: 10 },
      { s: 'p3_skep', name: 'skep', x: 0.1, z: 0.05, h: 0.2, ry: 0 },
      { s: 'p3_skep', name: 'skep_b', x: 0.3, z: 0.2, h: 0.18, ry: 30 },
      { s: 'cherry_blossom', name: 'tall_cherry_d', x: 0.6, z: 0.55, h: 0.84, ry: -12 },
    ], 7141, { n: 1 }),
  },
};

export const BLOSSOM_TILES = finishTiles(TILES, { tall: 1.2 });
