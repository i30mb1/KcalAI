// KcalAI: мир «Огород» — фетровые грядки, домики-овощи, сарай и тачка (атлас public/textures/art/worlds/ogorod.*,
// нарезан из листов art-src/ogorod/ скриптами tools/cut-sheet.py и tools/pack-world.py).
//
// Плитка: ground — чью землю взять (гнёзда те же), pieces — карточки. Координаты в клетке 2x2: x вправо (восток),
// z вниз (юг, к камере); h — высота карточки, ry — поворот к камере (градусы), cross — высокое на крестовине.
// Имена карточек: bed/crate/barrel/cart/bench/fence/pots — низкие препятствия (src/world/world.js LOW_RX), остальное —
// высокие. Гнёзда и веса плиток — в src/core/models.js (ogorod_*).

const bed = (s, x, z, ry = 0, h = 0.36) => ({ s, name: 'bed_' + s, x, z, h, ry });

export const OGOROD_TILES = {
  // грядки рядами поперёк клетки: открытая земля, по ним видно, что это огород
  ogorod_beds: {
    ground: 'meadow',
    pieces: [
      bed('carrot_row', -0.5, -0.62, 8), bed('beet_row', 0.45, -0.58, -10),
      bed('cabbage_row', -0.45, 0.02, -6), bed('radish_row', 0.5, 0.06, 12),
      bed('onion_row', -0.5, 0.64, 10), bed('lettuce_row', 0.42, 0.66, -8, 0.3),
    ],
  },
  ogorod_beds_b: {
    ground: 'meadow',
    pieces: [
      bed('strawberry_bed', -0.45, -0.6, -8), bed('cabbage_row', 0.48, -0.62, 10),
      bed('carrot_row', 0.42, 0.0, -12), { s: 'carrot_sign', name: 'sign_carrot', x: -0.62, z: -0.05, h: 0.42, ry: 18 },
      bed('beet_row', -0.42, 0.62, 6), bed('radish_row', 0.5, 0.64, -6),
    ],
  },
  // высокие овощи: тыквы, кабачки, помидоры на колу, перцы, баклажаны, кукуруза
  ogorod_patch: {
    ground: 'meadow',
    pieces: [
      { s: 'corn_stalks', x: -0.5, z: -0.55, h: 0.95, ry: 14 },
      { s: 'tomato_bush', x: 0.5, z: -0.5, h: 0.75, ry: -18 },
      { s: 'pumpkin_patch', x: -0.35, z: 0.35, h: 0.42, ry: -10 },
      { s: 'zucchini', name: 'bed_zucchini', x: 0.5, z: 0.6, h: 0.28, ry: 12 },
      { s: 'pepper_bush', x: 0.6, z: 0.05, h: 0.5, ry: -24 },
    ],
  },
  ogorod_patch_b: {
    ground: 'meadow',
    pieces: [
      { s: 'bean_arch', x: 0.0, z: -0.55, h: 0.9, ry: 0 },
      { s: 'eggplant_bush', x: -0.6, z: 0.05, h: 0.55, ry: 20 },
      { s: 'corn_small', x: 0.6, z: 0.0, h: 0.85, ry: -16 },
      { s: 'potato_plant', name: 'bed_potato', x: -0.2, z: 0.6, h: 0.42, ry: 8 },
      { s: 'potato_sack', x: 0.55, z: 0.65, h: 0.32, ry: -20 },
    ],
  },
  // брокколи-деревья и цветная капуста — роща огорода
  ogorod_orchard: {
    ground: 'meadow',
    pieces: [
      { s: 'broccoli_tree', name: 'tree_broccoli_a', x: -0.45, z: -0.45, h: 1.35, ry: 20, cross: true },
      { s: 'broccoli_tree', name: 'tree_broccoli_b', x: 0.5, z: 0.25, h: 1.15, ry: -25, cross: true },
      { s: 'cauliflower', x: -0.4, z: 0.6, h: 0.55, ry: 10 },
      { s: 'currant_bush', x: 0.55, z: -0.6, h: 0.55, ry: -15 },
    ],
  },
  ogorod_berry: {
    ground: 'meadow',
    pieces: [
      { s: 'currant_bush', x: -0.55, z: -0.5, h: 0.6, ry: 18 },
      { s: 'rhubarb', x: 0.5, z: -0.45, h: 0.6, ry: -14 },
      { s: 'herb_pot', name: 'pots_herb', x: -0.55, z: 0.4, h: 0.34, ry: 10 },
      { s: 'seedling_pots', name: 'pots_seedling', x: -0.15, z: 0.62, h: 0.34, ry: -6 },
      { s: 'cucumber_basket', name: 'crate_cucumber', x: 0.5, z: 0.5, h: 0.28, ry: -18 },
    ],
  },
  // домики-овощи: дом у края, у крыльца — свои мелочи
  ogorod_cottage: {
    ground: 'meadow',
    pieces: [
      { s: 'pumpkin_house', name: 'house_pumpkin', x: -0.15, z: -0.3, h: 0.95, ry: 12, cross: true },
      { s: 'rain_barrel', name: 'barrel_rain', x: 0.65, z: -0.2, h: 0.42, ry: -20 },
      { s: 'gnome', x: 0.45, z: 0.55, h: 0.38, ry: -10 },
      { s: 'watering_can', x: -0.55, z: 0.6, h: 0.26, ry: 16 },
    ],
  },
  ogorod_cottage_b: {
    ground: 'meadow',
    pieces: [
      { s: 'cabbage_house', name: 'house_cabbage', x: 0.15, z: -0.3, h: 0.95, ry: -12, cross: true },
      { s: 'herb_pot', name: 'pots_herb', x: -0.62, z: -0.15, h: 0.32, ry: 18 },
      { s: 'bee_house', x: -0.5, z: 0.55, h: 0.55, ry: 14 },
      { s: 'wattle_fence', name: 'fence_wattle', x: 0.45, z: 0.65, h: 0.3, ry: -8 },
    ],
  },
  ogorod_cottage_c: {
    ground: 'meadow',
    pieces: [
      { s: 'onion_tower', name: 'house_onion', x: -0.45, z: -0.4, h: 1.15, ry: 18, cross: true },
      { s: 'leek_house', name: 'house_leek', x: 0.45, z: 0.1, h: 0.85, ry: -18, cross: true },
      { s: 'tomato_crate', name: 'crate_tomato', x: -0.5, z: 0.6, h: 0.3, ry: 10 },
    ],
  },
  // хозяйственный двор: сарай, компост, тачка с тыквами, мешок, плетень
  ogorod_yard: {
    ground: 'meadow',
    pieces: [
      { s: 'shed', name: 'house_shed', x: 0.2, z: -0.4, h: 0.9, ry: -10, cross: true },
      { s: 'compost_box', name: 'crate_compost', x: -0.6, z: -0.35, h: 0.4, ry: 18 },
      { s: 'wheelbarrow', name: 'cart_wheelbarrow', x: -0.35, z: 0.45, h: 0.34, ry: 14 },
      { s: 'potato_sack', x: 0.55, z: 0.45, h: 0.32, ry: -16 },
      { s: 'wattle_fence', name: 'fence_wattle', x: 0.1, z: 0.8, h: 0.28, ry: 0 },
    ],
  },
  // дорога между грядками: дорога север-юг по середине (x = 0), грядки и мелочи — по сторонам
  ogorod_lane: {
    ground: 'path_straight',
    pieces: [
      bed('carrot_row', -0.62, -0.5, 14, 0.32), bed('cabbage_row', 0.62, -0.45, -14, 0.32),
      { s: 'carrot_sign', name: 'sign_carrot', x: -0.55, z: 0.25, h: 0.42, ry: 20 },
      bed('beet_row', 0.6, 0.45, -12, 0.32),
      { s: 'veg_cart', name: 'cart_veg', x: -0.62, z: 0.7, h: 0.36, ry: 16 },
    ],
  },
  ogorod_lane_b: {
    ground: 'path_straight',
    pieces: [
      { s: 'apple_bench', name: 'bench_apple', x: -0.62, z: -0.4, h: 0.36, ry: 16 },
      { s: 'bee_house', x: 0.62, z: -0.55, h: 0.5, ry: -16 },
      bed('strawberry_bed', 0.62, 0.3, -12, 0.3),
      { s: 'tomato_crate', name: 'crate_tomato', x: -0.6, z: 0.45, h: 0.28, ry: 18 },
      { s: 'cucumber_basket', name: 'crate_cucumber', x: 0.55, z: 0.75, h: 0.26, ry: -10 },
    ],
  },
};
