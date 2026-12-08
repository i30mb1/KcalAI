// KcalAI: как Зёрнышко отзывается на событие прогулки (kcal/events.js, kcal/world-events.js) — поверх шага
// (src/player/traveller.js). Машет рукой (корова, шар, журавли), подпрыгивает (колобок, кроты, посылка), прячется —
// приседает и закрывается руками (пчёлы, вихрь, шишки, дождик), кружится от радости (лепестки, снег, листопад).

/** Реакции и их длительность, секунды. */
export const REACTIONS = { wave: 1.6, jump: 0.9, duck: 1.8, spin: 1.0 };

/**
 * На что как: [реакция, через сколько секунд — когда событие подойдёт к герою]. null — само событие отвечает
 * (посылку и ягоды герой находит сам, тогда и радуется).
 */
export const REACT_TO = {
  gift: null, berries: null, birds: ['wave', 1.5], balloon: ['wave', 3], dance: ['spin', 0.3], rainbow: ['wave', 2],
  butterflies: ['spin', 2], ducks: ['wave', 4], kite: ['jump', 1], rain: ['duck', 2.5],
  loaf: ['jump', 4], cow: ['wave', 4], snowfall: ['spin', 2], bees: ['duck', 2], petals: ['spin', 1.5], whirl: ['duck', 3],
  fireflies: ['wave', 2], moles: ['jump', 1.5], leaves: ['spin', 1.5], cranes: ['wave', 3],
};

const NEUTRAL = Object.freeze({ armL: 0, armR: 0, hop: 0, squash: 1, yaw: 0, lean: 0 });
const smooth = (k) => k * k * (3 - 2 * k);
/** Плавно входит за [edge] с и так же выходит к концу [d]. */
const envelope = (t, d, edge) => smooth(Math.max(0, Math.min(1, t / edge, (d - t) / edge)));

/**
 * Добавка к позе героя на [t] секунде реакции [kind]: armL/armR — поворот рук на петле (минус — вверх, вперёд),
 * hop — подскок, squash — сжатие по высоте, yaw — поворот вокруг себя, lean — наклон. Вне реакции — обычная поза.
 */
export function reactPose(kind, t) {
  const d = REACTIONS[kind];
  if (!d || t <= 0 || t >= d) return { ...NEUTRAL };
  const p = { ...NEUTRAL };
  if (kind === 'wave') {
    const e = envelope(t, d, 0.25);
    p.armL = (-2.4 + 0.35 * Math.sin(t * 14)) * e;
  } else if (kind === 'jump') {
    const h = Math.abs(Math.sin((2 * Math.PI * t) / d)); // два подскока
    p.hop = 0.12 * h;
    p.armL = p.armR = -1.2 * h;
    p.squash = 1 + 0.06 * h;
  } else if (kind === 'duck') {
    const e = envelope(t, d, 0.2);
    p.squash = 1 - 0.22 * e;
    p.armL = p.armR = -2.6 * e;
    p.lean = 0.12 * e;
  } else if (kind === 'spin') {
    p.yaw = 2 * Math.PI * smooth(t / d);
    p.hop = 0.05 * Math.sin((Math.PI * t) / d);
  }
  return p;
}
