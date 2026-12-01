import test from 'node:test';
import assert from 'node:assert/strict';
import { armSoundUnlock } from './sound-unlock.js';

// В странице дневника холст мира не ловит касаний (pointer-events: none) и клавиши — для поля ввода, так что свой
// «первый жест» прогулки не наступает никогда. Звук включает любой жест на странице.
function fakeAudio() {
  return { unlocks: 0, unlock() { this.unlocks++; } };
}

test('звук включается сразу — страница могла уже получить жест до прогулки', () => {
  const audio = fakeAudio();
  armSoundUnlock(new EventTarget(), audio);
  assert.equal(audio.unlocks, 1);
});

for (const type of ['pointerdown', 'keydown', 'touchend']) {
  test(`${type} где угодно на странице включает звук`, () => {
    const page = new EventTarget();
    const audio = fakeAudio();
    armSoundUnlock(page, audio);
    page.dispatchEvent(new Event(type));
    assert.equal(audio.unlocks, 2);
  });
}

test('после первого жеста страница больше не слушается', () => {
  const page = new EventTarget();
  const audio = fakeAudio();
  armSoundUnlock(page, audio);
  page.dispatchEvent(new Event('pointerdown'));
  page.dispatchEvent(new Event('keydown'));
  page.dispatchEvent(new Event('pointerdown'));
  assert.equal(audio.unlocks, 2);
});
