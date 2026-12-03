"""Собирает атлас мира из вырезанных предметов: public/textures/art/worlds/<мир>.webp + .json.

    python tools/pack-world.py ogorod

Берёт art-src/<мир>/sprites.json ({имя: файл в cut/}) и пишет формат как у atlas.json: rect [x, y, w, h] в пикселях
листа, outline — контур карточки в долях места (u вправо, v вверх от низа), tone — цвет торца карточки.
"""
import json
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SHEET_W = 2048
PAD = 6  # прозрачное поле вокруг места (растяжка цвета — от тёмных краёв на мипах)


def outline_of(alpha):
    h, w = alpha.shape
    m = (alpha > 127).astype(np.uint8)
    cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    c = max(cs, key=cv2.contourArea)
    eps = 1.2
    while True:
        p = cv2.approxPolyDP(c, eps, True)[:, 0, :]
        if len(p) <= 90:
            break
        eps *= 1.3
    # контур — снаружи пикселей: на полпикселя наружу от центров
    return [[round(float(x + 0.5) / w, 4), round(1 - float(y + 0.5) / h, 4)] for x, y in p]


def bleed(rgba, n):
    """Цвет закрашенного растянут на n пикселей в прозрачное (альфа не меняется)."""
    rgb = rgba[..., :3].astype(np.float32)
    a = (rgba[..., 3] > 0).astype(np.float32)
    acc = rgb * a[..., None]
    w = a.copy()
    k = np.ones((3, 3), np.float32)
    for _ in range(n):
        s = cv2.filter2D(acc, -1, k, borderType=cv2.BORDER_CONSTANT)
        sw = cv2.filter2D(w, -1, k, borderType=cv2.BORDER_CONSTANT)
        fill = (w == 0) & (sw > 0)
        acc[fill] = s[fill] / sw[fill][:, None]
        w[fill] = 1
    out = rgba.copy()
    out[..., :3] = np.clip(acc / np.maximum(w, 1e-6)[..., None] * (w > 0)[..., None], 0, 255).astype(np.uint8)
    return out


def main(world):
    src = ROOT / 'art-src' / world
    names = json.load(open(src / 'sprites.json', encoding='utf-8'))
    items = []
    for name, f in names.items():
        im = np.asarray(Image.open(src / 'cut' / f'{f}.png').convert('RGBA'))
        a = im[..., 3]
        ring = (a > 200) & (cv2.erode((a > 200).astype(np.uint8), np.ones((5, 5), np.uint8)) == 0)
        tone = (im[..., :3][ring].mean(axis=0) * 0.82).astype(int)
        items.append({'name': name, 'px': im, 'outline': outline_of(a), 'tone': '#%02X%02X%02X' % tuple(tone)})
    items.sort(key=lambda it: -it['px'].shape[0])
    cx = cy = row = 0
    for it in items:
        h, w = it['px'].shape[:2]
        if cx + w + PAD * 2 > SHEET_W:
            cx, cy, row = 0, cy + row, 0
        it['x'], it['y'] = cx + PAD, cy + PAD
        cx += w + PAD * 2
        row = max(row, h + PAD * 2)
    H = (cy + row + 15) // 16 * 16
    sheet = np.zeros((H, SHEET_W, 4), np.uint8)
    for it in items:
        h, w = it['px'].shape[:2]
        sheet[it['y']:it['y'] + h, it['x']:it['x'] + w] = it['px']
    sheet = bleed(sheet, PAD)
    out = ROOT / 'public' / 'textures' / 'art' / 'worlds'
    out.mkdir(parents=True, exist_ok=True)
    Image.fromarray(sheet, 'RGBA').save(out / f'{world}.webp', 'WEBP', quality=92, method=6, exact=True)
    meta = {'size': [SHEET_W, H], 'sprites': {it['name']: {'rect': [it['x'], it['y'], it['px'].shape[1], it['px'].shape[0]],
            'outline': it['outline'], 'tone': it['tone']} for it in items}}
    json.dump(meta, open(out / f'{world}.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    print(f'{world}: {len(items)} мест, лист {SHEET_W}x{H}, {(out / f"{world}.webp").stat().st_size // 1024} КБ')


if __name__ == '__main__':
    main(sys.argv[1])
