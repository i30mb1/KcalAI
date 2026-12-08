// KcalAI: миры прогулки — по одному на день: семь миров, семь дней недели. Мир — зона (src/core/biomes.js) и вид её
// печати (skins.js); вся дневная дорога идёт по миру этого дня.
import { BIOME_INDEX } from '../src/core/biomes.js';

/** Миры по дням недели, с понедельника. skin — вид печати (skins.js): 1 — Поле, 2 — Молочный край. */
export const SCENES = [
  { id: 'field', label: 'Поле Зёрнышка', short: 'Поле', biome: 'heartland', skin: 1 },
  { id: 'dairy', label: 'Молочный край', short: 'Молоко', biome: 'snow', skin: 2 },
  { id: 'blossom', label: 'Цветущий сад', short: 'Сад', biome: 'blossom', skin: 0 },
  { id: 'desert', label: 'Пустыня', short: 'Пустыня', biome: 'desert', skin: 0 },
  { id: 'pinewood', label: 'Хвойный лес', short: 'Лес', biome: 'pinewood', skin: 0 },
  { id: 'ogorod', label: 'Огород', short: 'Огород', biome: 'ogorod', skin: 0 },
  { id: 'autumn', label: 'Осенние поля', short: 'Осень', biome: 'heartland', skin: 0 },
];

/** Мир дня [date]: по дню недели в часовом поясе телефона. */
export function sceneOfDay(date) {
  return SCENES[(date.getDay() + 6) % 7];
}

const GOAL_KEY = 'kcal.walk.goal';
const DEFAULT_GOAL = 8000;

/**
 * Цель шагов, по которой строится дорога дня: от телефона (window.KcalWalk), пока он не назвал — последняя
 * известная этому браузеру.
 */
export function dayGoal() {
  const live = (window.KcalWalk && window.KcalWalk.goal) || 0;
  try {
    if (live > 0) localStorage.setItem(GOAL_KEY, String(live));
    return live || Number(localStorage.getItem(GOAL_KEY)) || DEFAULT_GOAL;
  } catch {
    return live || DEFAULT_GOAL;
  }
}

/** Дорога сегодняшнего дня — один мир. ?demo — все миры подряд, ?scene=ogorod — выбранный (проверка мира). */
export function todayScenes() {
  const scenes = /[?&]demo/.test(location.search) ? SCENES
    : [SCENES.find((sc) => sc.id === new URLSearchParams(location.search).get('scene')) || sceneOfDay(new Date())];
  return scenes.map((sc) => ({ ...sc, biomeIndex: BIOME_INDEX[sc.biome] }));
}
