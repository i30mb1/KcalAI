// KcalAI: Пустыня — свои вещи поверх исходных плиток зоны (кактусы, шатры, колодцы атласа остаются): оазис с прудом,
// пальмами и водяным колесом, базар с чайханой и специями, бахча с арбузами и дынями, двор глиняного дома с тандыром,
// караван верблюдов, сад инжира и граната. Тандыр, арбузы и дыни — объёмные (kcal/worlds/solids.js). Песок — мягкими барханами (бугры kit.js выше травяных).
// Атлас: public/textures/art/worlds/desert.* из листов art-src/desert/ (tools/cut-sheet.py, tools/pack-world.py).
import { scatter, finishTiles } from './kit.js';

/** Высота и ширина/высота лежачих печатей. */
const FLAT = { ground_oasis: [0.9, 1.207], ground_carpet: [0.5, 1.466] };
const flat = (s, x, z, ry = 0, scale = 1) => ({ s, name: s, x, z, h: FLAT[s][0] * scale, ry, flat: true, layer: 0 });
const flatLen = (p) => p.h * FLAT[p.s][1];

/** Мелочь песка: корзины дынь, кустики бахчи. */
const SAND = [['melon_basket', 0.2, 1], ['melon_patch', 0.16, 2], ['p3_watermelon', 0.15, 2], ['p3_melon', 0.11, 1], ['p3_jug', 0.2, 1]];
const sand = (pieces, seed, opts = {}) => scatter(pieces, seed, SAND, { n: 6, flatLen, ...opts });

const TILES = {
  // глинобитный дом с куполом и полосатым навесом, пальма у стены
  sands_house: {
    ground: 'meadow',
    pieces: sand([
      { s: 'p3_adobe', name: 'tall_adobe', x: -0.15, z: -0.35, h: 0.78, ry: 6 },
      { s: 'date_palm', name: 'tall_date_palm', x: 0.68, z: -0.4, h: 1.0, ry: -10 },
      { s: 'p3_jug', name: 'jug', x: 0.5, z: 0.5, h: 0.28, ry: 0 },
    ], 4171, { n: 4 }),
  },
  // юрта кочевника, перед ней тандыр
  sands_yurt: {
    ground: 'meadow',
    pieces: sand([
      { s: 'p3_yurt', name: 'tall_yurt', x: -0.15, z: -0.3, h: 0.5, ry: -8 },
      { s: 'p3_tandoor', name: 'tall_tandoor', x: 0.6, z: 0.35, h: 0.38, ry: 0 },
    ], 4181, { n: 4 }),
  },
  // оазис: пруд в низине, пальмы над водой, водяное колесо черпает воду
  sands_oasis: {
    ground: 'meadow',
    bumps: [{ x: 0, z: 0.05, rx: 0.95, rz: 0.78, height: 0.16, inner: 0.62 }],
    pieces: sand([
      flat('ground_oasis', 0, 0.05),
      { s: 'date_palm', name: 'tall_date_palm', x: -0.55, z: -0.45, h: 1.15, ry: 8 },
      { s: 'date_palm', name: 'tall_date_palm_b', x: 0.62, z: -0.3, h: 0.95, ry: -12 },
      { s: 'water_wheel', name: 'tall_water_wheel', x: 0.55, z: 0.55, h: 0.62, ry: -18 },
      { s: 'fig_tree', name: 'tall_fig', x: -0.7, z: 0.6, h: 0.6, ry: 14 },
    ], 4101, { keepOut: [0, 0.05, 0.62, 0.5] }),
  },
  // базар: чайхана и лавка специй, ковёр с подушками перед ними, флажки над головой
  sands_bazaar: {
    ground: 'meadow',
    pieces: sand([
      { s: 'tea_stall', name: 'tea_stall', x: -0.5, z: -0.35, h: 0.62, ry: 10 },
      { s: 'spice_stall', name: 'spice_stall', x: 0.5, z: -0.3, h: 0.6, ry: -10 },
      { s: 'flag_line', name: 'tall_flag_line', x: 0, z: -0.75, h: 0.55, ry: 0 },
      flat('ground_carpet', -0.1, 0.35, 8),
      { s: 'melon_basket', name: 'melon_basket', x: 0.6, z: 0.45, h: 0.22, ry: -14 },
      { s: 'p3_tandoor', name: 'tandoor', x: -0.65, z: 0.5, h: 0.42, ry: 12 },
    ], 4111),
  },
  // бахча: ряды арбузов и дынь, сушилка кураги на краю
  sands_bakhcha: {
    ground: 'meadow',
    pieces: sand([
      ...[-0.6, -0.15, 0.35].flatMap((z, row) => [-0.62, -0.05, 0.55].map((x, k) => ({
        s: 'melon_patch', name: `crop_melon_${row}_${k}`, x: x + (row % 2) * 0.12, z, h: 0.2 + ((row * 3 + k) % 3) * 0.04, ry: ((row + k) % 2 ? 1 : -1) * 10,
      }))),
      { s: 'p3_watermelon', name: 'watermelon', x: -0.32, z: -0.38, h: 0.16, ry: 20 },
      { s: 'p3_watermelon', name: 'watermelon_b', x: 0.28, z: 0.1, h: 0.15, ry: -30 },
      { s: 'p3_melon', name: 'melon', x: -0.3, z: 0.12, h: 0.12, ry: 50 },
      { s: 'apricot_rack', name: 'tall_apricot_rack', x: 0.55, z: 0.68, h: 0.38, ry: -8 },
      { s: 'melon_basket', name: 'melon_basket', x: -0.5, z: 0.7, h: 0.2, ry: 10 },
    ], 4121, { n: 3 }),
  },
  // двор глиняного дома: тандыр с лепёшками, гранат, сушилка
  sands_yard: {
    ground: 'meadow',
    pieces: sand([
      { s: 'adobe', name: 'tall_adobe', x: -0.25, z: -0.4, h: 0.72, ry: 6 },
      { s: 'p3_tandoor', name: 'tandoor', x: 0.55, z: -0.1, h: 0.42, ry: -14 },
      { s: 'pomegranate', name: 'tall_pomegranate', x: 0.6, z: -0.62, h: 0.62, ry: -6 },
      { s: 'apricot_rack', name: 'tall_apricot_rack', x: -0.55, z: 0.45, h: 0.36, ry: 12 },
    ], 4131),
  },
  // караван: верблюды друг за другом идут к воротам
  sands_caravan: {
    ground: 'meadow',
    pieces: sand([
      { s: 'sand_gate', name: 'tall_sand_gate', x: 0.5, z: -0.5, h: 0.95, ry: -10 },
      { s: 'caravan_camel', name: 'tall_camel', x: -0.1, z: -0.05, h: 0.48, ry: 4 },
      { s: 'caravan_camel', name: 'tall_camel_b', x: -0.62, z: 0.2, h: 0.44, ry: 8 },
      { s: 'caravan_camel', name: 'tall_camel_c', x: 0.45, z: 0.4, h: 0.46, ry: -4 },
    ], 4141),
  },
  // обочины дороги героя: кувшины рядком, арбузы напротив
  sands_lane: {
    ground: 'path_straight',
    pieces: sand([
      ...[-0.55, -0.28, 0.0].map((z, k) => ({ s: 'p3_jug', name: `jug_${k}`, x: -0.6 - (k % 2) * 0.13, z, h: 0.2 + (k % 2) * 0.05, ry: k * 40 })),
      { s: 'p3_watermelon', name: 'watermelon', x: 0.6, z: -0.4, h: 0.16, ry: 20 },
      { s: 'p3_watermelon', name: 'watermelon_b', x: 0.76, z: -0.18, h: 0.14, ry: -30 },
      { s: 'melon_basket', name: 'melon_basket', x: 0.62, z: 0.5, h: 0.22, ry: -14 },
    ], 4161, { n: 2, arms: 'NS' }),
  },
  // финиковая пальма над дорогой, корзина дынь в тени
  sands_lane_b: {
    ground: 'path_straight',
    pieces: sand([
      { s: 'date_palm', name: 'tall_date_palm', x: -0.7, z: -0.4, h: 1.0, ry: 8 },
      { s: 'melon_basket', name: 'melon_basket', x: -0.58, z: 0.35, h: 0.2, ry: 10 },
      { s: 'p3_melon', name: 'melon', x: 0.6, z: -0.45, h: 0.12, ry: 50 },
      { s: 'p3_jug', name: 'jug', x: 0.64, z: 0.4, h: 0.24, ry: -20 },
    ], 4171, { n: 2, arms: 'NS' }),
  },
  // сушилка кураги у дороги, гранат напротив
  sands_lane_c: {
    ground: 'path_straight',
    pieces: sand([
      { s: 'apricot_rack', name: 'tall_apricot_rack', x: 0.68, z: -0.35, h: 0.38, ry: -8 },
      { s: 'pomegranate', name: 'tall_pomegranate', x: -0.7, z: 0.3, h: 0.6, ry: 10 },
      { s: 'p3_jug', name: 'jug', x: -0.6, z: -0.5, h: 0.22, ry: 30 },
      { s: 'p3_watermelon', name: 'watermelon', x: 0.6, z: 0.5, h: 0.15, ry: 60 },
    ], 4181, { n: 2, arms: 'NS' }),
  },
  // сад: финики, инжир и гранат
  sands_garden: {
    ground: 'meadow',
    pieces: sand([
      { s: 'date_palm', name: 'tall_date_palm', x: -0.5, z: -0.5, h: 1.05, ry: 6 },
      { s: 'fig_tree', name: 'tall_fig', x: 0.45, z: -0.45, h: 0.62, ry: -8 },
      { s: 'pomegranate', name: 'tall_pomegranate', x: -0.4, z: 0.4, h: 0.6, ry: 10 },
      { s: 'date_palm', name: 'tall_date_palm_b', x: 0.55, z: 0.5, h: 0.9, ry: -14 },
    ], 4151),
  },
};

export const DESERT_TILES = finishTiles(TILES, { tall: 1.5 });
