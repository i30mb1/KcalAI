"""Печать земли грядки для мира «Огород»: плоская полоса вскопанной земли с бороздами, в стиле атласа (бумага с
волокном, мягкая тень слоёв, кремовая кайма). Лежит на земле плитки, растения стоят на ней поштучно.

    python tools/soil-bed.py

Пишет art-src/ogorod/cut/soil-1.png, soil-2.png (длинная и короткая) — их берёт tools/pack-world.py по sprites.json.
"""
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'art-src' / 'ogorod' / 'cut'

SOIL = np.array([104, 66, 38], np.float32)
RIDGE = np.array([132, 88, 52], np.float32)
GROOVE = np.array([74, 45, 26], np.float32)
CREAM = np.array([240, 228, 200], np.float32)


def rounded(h, w, r):
    m = np.zeros((h, w), np.uint8)
    cv2.rectangle(m, (r, 0), (w - 1 - r, h - 1), 1, -1)
    cv2.rectangle(m, (0, r), (w - 1, h - 1 - r), 1, -1)
    for cx, cy in ((r, r), (w - 1 - r, r), (r, h - 1 - r), (w - 1 - r, h - 1 - r)):
        cv2.circle(m, (cx, cy), r, 1, -1)
    return m


def bed(w, h, ridges, seed):
    rng = np.random.default_rng(seed)
    border = 7
    # неровный край: скруглённый прямоугольник, края чуть волнистые
    m = 4  # поле вокруг: край карточки внутри картинки, кайма видна по всему контуру
    full = np.zeros((h, w), np.float32)
    full[m:h - m, m:w - m] = rounded(h - 2 * m, w - 2 * m, (h - 2 * m) // 3)
    noise = cv2.GaussianBlur(rng.standard_normal((h, w)).astype(np.float32), (0, 0), 9) * 18
    dist = cv2.distanceTransform((full > 0).astype(np.uint8), cv2.DIST_L2, 5) + noise * 0.25
    outer = dist > 1.5
    inner = dist > border
    img = np.zeros((h, w, 3), np.float32)
    img[outer] = CREAM
    # борозды: гребни вдоль длины (по x), поперёк — профиль косинуса
    y = np.arange(h, dtype=np.float32)[:, None]
    x = np.arange(w, dtype=np.float32)[None, :]
    wob = np.sin(x * 0.021 + seed) * 2.5 + np.sin(x * 0.067 + seed * 2) * 1.2
    t = ((y - border + wob) / max(1, h - 2 * border)) * ridges
    c = 0.5 - 0.5 * np.cos(2 * np.pi * t)  # 0 — канавка, 1 — гребень
    prof = np.clip((c - 0.28) / 0.2, 0, 1)   # гребень — отдельная полоска бумаги с чётким краем
    light = np.clip((np.sin(2 * np.pi * t + 0.9) - 0.55) / 0.45, 0, 1) * prof  # блик на верхней кромке гребня
    col = GROOVE[None, None] * (1 - prof[..., None]) + RIDGE[None, None] * prof[..., None]
    col = col + (np.array([160, 112, 70], np.float32) - col) * light[..., None] * 0.6
    # комья: тёмные и светлые пятнышки
    clods = cv2.GaussianBlur(rng.standard_normal((h, w)).astype(np.float32), (0, 0), 2.2)
    col *= (1 + np.clip(clods, -2, 2)[..., None] * 0.07)
    # волокно бумаги
    fib = rng.standard_normal((h, w)).astype(np.float32) * 0.035 + 0.03 * np.sin(x * 0.11 + np.sin(y * 0.05) * 3)
    col *= (1 + fib[..., None])
    # тень от каймы внутрь — слой земли «под» каймой
    shade = np.clip((dist - border) / 10, 0, 1)
    col *= (0.78 + 0.22 * shade[..., None])
    img[inner] = col[inner]
    a = np.clip(dist, 0, 1.5) / 1.5
    rgba = np.dstack([np.clip(img, 0, 255), a * 255]).astype(np.uint8)
    return Image.fromarray(rgba, 'RGBA')


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    bed(720, 150, 3, 1).save(OUT / 'soil-1.png')
    bed(420, 140, 3, 2).save(OUT / 'soil-2.png')
    print('soil-1, soil-2 ->', OUT)
