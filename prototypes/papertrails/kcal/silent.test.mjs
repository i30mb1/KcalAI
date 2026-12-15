import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';

// Прогулка живёт под страницей дневника, а та открыта на рабочем компьютере: звуков у неё нет совсем (владелец, 15.12.2026).
const SOUND = /AudioContext|new Audio\b|<audio|HTMLAudioElement|speechSynthesis/;

test('прогулка молчит — в её коде нечем издать звук', () => {
  const loud = ['../src/', '../kcal/'].flatMap((dir) => {
    const root = new URL(dir, import.meta.url);
    return readdirSync(root, { recursive: true })
      .map((name) => name.replaceAll('\\', '/'))
      .filter((name) => /\.(js|html)$/.test(name) && SOUND.test(readFileSync(new URL(name, root), 'utf8')))
      .map((name) => dir + name);
  });
  assert.deepEqual(loud, []);
});
