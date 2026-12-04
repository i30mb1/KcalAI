// KcalAI: рисунки событий прогулки (kcal/events.js, kcal/story.js) — бумажные карточки из своего атласа
// (art-src/events/ -> tools/pack-world.py events -> public/textures/art/worlds/events.*), в стиле атласа мира, а не
// объёмные фигуры. Карточка встаёт из земли на петле, как всё в книжке, и ложится обратно.
import * as THREE from 'three';

const base = new URL('../public/textures/art/worlds/', import.meta.url);

/** Атлас событий: { meta, texture } или null, пока не загружен (события тогда ждут). */
let art = null;
let loading = null;

export function loadEventArt() {
  if (!loading) {
    loading = Promise.all([
      fetch(new URL('events.json', base)).then((r) => r.json()),
      new THREE.TextureLoader().loadAsync(new URL('events.webp', base).href),
    ]).then(([meta, texture]) => {
      texture.colorSpace = THREE.SRGBColorSpace;
      texture.anisotropy = 4;
      art = { meta, texture };
      return art;
    }).catch((err) => { console.warn('[kcal] рисунки событий', err); return null; });
  }
  return loading;
}

export const eventArtReady = () => art !== null;

/** Есть ли в атласе все рисунки names (событие без своих рисунков не случается). */
export const hasEventArt = (...names) => art !== null && names.every((n) => art.meta.sprites[n]);

const geoCache = new Map();

/** Плоскость под рисунок name высотой h: низ посередине в начале координат (петля), лицом к +z. */
function geometry(name, h) {
  const key = name + '|' + h;
  if (geoCache.has(key)) return geoCache.get(key);
  const s = art.meta.sprites[name];
  if (!s) throw new Error('нет рисунка события ' + name);
  const [W, H] = art.meta.size;
  const [x, y, w, hh] = s.rect;
  const width = h * w / hh;
  const g = new THREE.PlaneGeometry(width, h).toNonIndexed();
  g.translate(0, h / 2, 0);
  const uv = g.getAttribute('uv');
  for (let i = 0; i < uv.count; i++) uv.setXY(i, (x + uv.getX(i) * w) / W, 1 - (y + (1 - uv.getY(i)) * hh) / H);
  g.computeVertexNormals();
  geoCache.set(key, g);
  return g;
}

/**
 * Карточка name высотой h (мировые единицы) на петле: group — петля у земли, card — сама карточка. open(k) — 0
 * лежит, 1 стоит (чуть откинута назад: камера смотрит сверху).
 * @param flat true — печать лежит на земле (плед пикника), open не нужен
 */
export function eventCard(materials, name, h, { flat = false, lean = 0.3, shadow = true } = {}) {
  const mat = materials.paper({ map: art.texture, alphaTest: 0.5, side: THREE.DoubleSide, variant: 'kcal-sign' });
  const card = new THREE.Mesh(geometry(name, h), mat);
  card.castShadow = shadow;
  card.receiveShadow = true;
  const hinge = new THREE.Group();
  hinge.add(card);
  const up = -lean;
  const open = (k) => { hinge.rotation.x = flat ? -Math.PI / 2 : -Math.PI / 2 + (Math.PI / 2 + up) * Math.min(1, Math.max(0, k)); };
  open(flat ? 1 : 0);
  const [, , w, hh] = art.meta.sprites[name].rect;
  return { group: hinge, card, open, width: h * w / hh };
}
