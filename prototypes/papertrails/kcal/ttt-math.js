// KcalAI: крестики-нолики по дороге (kcal/story.js) — Масло (✕) и Яйцо (○) играют между собой, ход через каждые
// ~50 м шагов: у дороги встаёт поле, тот, чей ход, ставит значок, и идут дальше. Мультик — человек только смотрит.

/** Шагов между ходами: ~50 м при шаге около 0.7 м. */
export const TTT_STEPS = 70;
/** Как часто играющий ошибается: без ошибок у двоих умных всегда ничья. */
const MISTAKE = 0.3;

const LINES = [[0, 1, 2], [3, 4, 5], [6, 7, 8], [0, 3, 6], [1, 4, 7], [2, 5, 8], [0, 4, 8], [2, 4, 6]];

/** Кто выиграл: { mark, line }; поле полное без линии — 'draw'; игра идёт — null. */
export function winner(board) {
  for (const line of LINES) {
    const [a, b, c] = line;
    if (board[a] && board[a] === board[b] && board[a] === board[c]) return { mark: board[a], line };
  }
  return board.every(Boolean) ? 'draw' : null;
}

/** Клетка, которой [mark] закрывает линию (своей — выигрыш, чужой — помеха); нет — -1. */
function finishing(board, mark) {
  for (const [a, b, c] of LINES) {
    const cells = [a, b, c];
    const mine = cells.filter((i) => board[i] === mark).length;
    const empty = cells.filter((i) => !board[i]);
    if (mine === 2 && empty.length === 1) return empty[0];
  }
  return -1;
}

/** Ход [mark] на поле [board]: выиграть, помешать, центр, угол — а иногда ошибиться ([rand] — 0..1). */
export function pickMove(board, mark, rand = Math.random) {
  const free = board.map((c, i) => (c ? -1 : i)).filter((i) => i >= 0);
  const other = mark === 'x' ? 'o' : 'x';
  const pickOf = (list) => list[Math.min(list.length - 1, Math.floor(rand() * list.length))];
  let best = finishing(board, mark);
  if (best < 0) best = finishing(board, other);
  if (best < 0 && !board[4]) best = 4;
  if (best < 0) {
    const corners = [0, 2, 6, 8].filter((i) => !board[i]);
    best = corners.length ? pickOf(corners) : pickOf(free);
  }
  if (rand() < MISTAKE && free.length > 1) return pickOf(free.filter((i) => i !== best));
  return best;
}

/** Сколько ходов уже положено: по одному на каждые TTT_STEPS шагов с начала партии ([start] шагов). */
export function movesDue(start, steps, every = TTT_STEPS) {
  return Math.max(0, Math.floor((steps - start) / every));
}
