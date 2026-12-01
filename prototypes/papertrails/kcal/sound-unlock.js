// KcalAI: звук прогулки в странице дневника. Браузер даёт AudioContext заиграть только после жеста человека, а свой
// «первый жест» прогулки (input:first из src/player/controls.js) здесь не наступает: холст мира под страницей не
// ловит касаний, клавиши — для поля ввода. Поэтому звук включает любой жест на странице.
const GESTURES = ['pointerdown', 'keydown', 'touchend'];
// capture: жест доходит сюда, даже если страница его дальше не пускает.
const OPTS = { capture: true };

/** Включить звук сейчас (если страница уже получила жест до прогулки) и на первом жесте где угодно на [page]. */
export function armSoundUnlock(page, audio) {
  audio.unlock();
  const once = () => {
    for (const type of GESTURES) page.removeEventListener(type, once, OPTS);
    audio.unlock();
  };
  for (const type of GESTURES) page.addEventListener(type, once, OPTS);
}
