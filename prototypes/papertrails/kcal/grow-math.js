// KcalAI: овощи растут от шагов. Впереди героя грядки стоят ростками, к его приходу поднимаются в полный рост, позади
// остаются спелыми: мир отвечает на саму ходьбу. Растёт всё, что посажено рядами (карточки crop_* плиток мира дня,
// кроме разбросанной мелочи crop_fill_*); рост — множитель высоты карточки (src/world/world.js cardFix).
// z мира убывает на север — туда идёт дорога дня.

/** Высота ростка — доля от полного роста. */
export const SPROUT = 0.32;
/** Сколько единиц мира до героя: ближе NEAR — выросло, дальше FAR — росток (клетка — 2 единицы). */
const NEAR = 1.5;
const FAR = 8;
/** Ступенек роста: плитка пересобирается, только когда её рост перешёл на следующую. */
const STEPS = 24;

/**
 * Рост грядки на z = [cellZ], когда граница выросшего (frontier) на z = [frontZ]: от SPROUT до 1, ступеньками.
 */
export function growthAt(cellZ, frontZ) {
  const ahead = frontZ - cellZ;
  if (ahead <= NEAR) return 1;
  if (ahead >= FAR) return SPROUT;
  const t = Math.round((1 - (ahead - NEAR) / (FAR - NEAR)) * STEPS) / STEPS;
  return SPROUT + (1 - SPROUT) * t * t * (3 - 2 * t);
}

/**
 * Граница выросшего: самое северное место, куда дошёл герой. [jump] — героя перенесли (старт, демо): граница там же.
 */
export function frontier(prev, heroZ, jump) {
  return jump ? heroZ : Math.min(prev, heroZ);
}
