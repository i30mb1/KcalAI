// KcalAI: миры дня — у каждого свой атлас (public/textures/art/worlds/<мир>.webp/.json) и свои плитки, собранные
// кодом (kcal/worlds/cards.js). Атлас грузится, только если мир сегодня в дороге; его пиксели встают в лист видов
// (kcal/skins.js), плитки — в загрузчик до создания мира.
import { MODELS } from '../../src/core/models.js';
import { BIOMES } from '../../src/core/biomes.js';
import { buildTile } from './cards.js';
import { OGOROD_TILES } from './ogorod.js';
import { DESERT_TILES } from './desert.js';
import { SNOW_TILES } from './snow.js';
import { HEARTLAND_TILES } from './heartland.js';
import { BLOSSOM_TILES } from './blossom.js';
import { PINEWOOD_TILES } from './pinewood.js';

/** Мир по зоне (src/core/biomes.js): плитки — по MODELS[id].kcal. */
export const WORLDS = { ogorod: { tiles: OGOROD_TILES }, desert: { tiles: DESERT_TILES }, snow: { tiles: SNOW_TILES }, heartland: { tiles: HEARTLAND_TILES }, blossom: { tiles: BLOSSOM_TILES }, pinewood: { tiles: PINEWOOD_TILES } };

const base = new URL('../../public/textures/art/worlds/', import.meta.url);

/** Атласы миров зон [biomeIndexes] (номера в BIOMES): [{ key, meta, data, width, height }]. */
export async function loadWorldSheets(biomeIndexes) {
  const keys = [...new Set(biomeIndexes.map((b) => BIOMES[b]))].filter((k) => WORLDS[k]);
  return Promise.all(keys.map(async (key) => {
    const [meta, img] = await Promise.all([
      fetch(new URL(key + '.json', base)).then((r) => r.json()),
      fetch(new URL(key + '.webp', base)).then((r) => r.blob()).then((b) => createImageBitmap(b, { premultiplyAlpha: 'none', colorSpaceConversion: 'none' })),
    ]);
    const cv = document.createElement('canvas'); cv.width = img.width; cv.height = img.height;
    const g = cv.getContext('2d', { willReadFrequently: true });
    g.drawImage(img, 0, 0);
    const data = new Uint8Array(g.getImageData(0, 0, img.width, img.height).data.buffer);
    bleed(data, img.width, img.height, 6);
    return { key, meta, data, width: img.width, height: img.height };
  }));
}

/**
 * Холст отдаёт под полной прозрачностью чёрный цвет (растяжка цвета из файла теряется), а печать карточки берёт цвет
 * и за краем рисунка: волной от края цвет соседей растягивается в прозрачное на [n] пикселей.
 */
function bleed(d, w, h, n) {
  const filled = new Uint8Array(w * h);
  let front = [];
  for (let i = 0; i < w * h; i++) if (d[i * 4 + 3] > 0) filled[i] = 1;
  const nb = (i, f) => { const x = i % w; if (x > 0) f(i - 1); if (x < w - 1) f(i + 1); if (i >= w) f(i - w); if (i < w * (h - 1)) f(i + w); };
  for (let i = 0; i < w * h; i++) if (!filled[i]) { let near = false; nb(i, (j) => { if (filled[j] === 1) near = true; }); if (near) front.push(i); }
  for (let pass = 0; pass < n && front.length; pass++) {
    for (const i of front) {
      let r = 0, g = 0, b = 0, k = 0;
      nb(i, (j) => { if (filled[j] === 1) { r += d[j * 4]; g += d[j * 4 + 1]; b += d[j * 4 + 2]; k++; } });
      if (k) { d[i * 4] = r / k; d[i * 4 + 1] = g / k; d[i * 4 + 2] = b / k; }
    }
    for (const i of front) filled[i] = 1;
    const next = [];
    for (const i of front) nb(i, (j) => { if (filled[j] === 0) { filled[j] = 2; next.push(j); } });
    front = next;
  }
}

/** Собрать плитки загруженных миров в загрузчик. at — места атласов в листе видов (buildSkins().at). */
export function installWorldTiles(assets, sheets, at) {
  for (const s of sheets) {
    const tiles = WORLDS[s.key].tiles;
    for (const id of Object.keys(MODELS)) {
      if (MODELS[id].kcal !== s.key) continue;
      try { assets.setTilePrototype(id, buildTile(id, tiles[id], s.meta, at[s.key], assets, s.key)); } catch (err) { console.warn('[kcal] плитка', id, err); }
    }
    // комнаты кукольных домиков печатаются атласом огорода
  }
}
