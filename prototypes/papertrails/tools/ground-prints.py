"""Плоские печати земли для мира «Огород» в стиле атласа (бумага с волокном, мягкая тень слоёв, кремовая кайма):
дощатый настил между грядками, лужа, подстилка соломы, камни-ступеньки. Лежат на земле плитки, как земля грядки.

    python tools/ground-prints.py

Пишет art-src/ogorod/cut/ground-*.png — их берёт tools/pack-world.py по sprites.json.
"""
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'art-src' / 'ogorod' / 'cut'
CREAM = np.array([240, 228, 200], np.float32)
M = 6  # поле вокруг: кайма видна по всему контуру


def finish(mask, colour, rng, border=6, shade=0.22):
    """Карточка по маске: кайма, волокно бумаги, тень каймы внутрь. colour — (h, w, 3) цвет печати."""
    h, w = mask.shape
    dist = cv2.distanceTransform(mask.astype(np.uint8), cv2.DIST_L2, 5)
    img = np.zeros((h, w, 3), np.float32)
    img[dist > 1.5] = CREAM
    y = np.arange(h, dtype=np.float32)[:, None]
    x = np.arange(w, dtype=np.float32)[None, :]
    fib = rng.standard_normal((h, w)).astype(np.float32) * 0.03 + 0.025 * np.sin(x * 0.11 + np.sin(y * 0.05) * 3)
    col = colour * (1 + fib[..., None])
    col *= (1 - shade + shade * np.clip((dist - border) / 9, 0, 1))[..., None]
    inner = dist > border
    img[inner] = col[inner]
    a = np.clip(dist, 0, 1.5) / 1.5
    return Image.fromarray(np.dstack([np.clip(img, 0, 255), a * 255]).astype(np.uint8), 'RGBA')


def blob(h, w, rng, rough=10, smooth=0.0):
    """Неровное пятно: эллипс с волнистым краем."""
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    cx, cy, rx, ry = w / 2, h / 2, w / 2 - M - rough, h / 2 - M - rough
    r = np.sqrt(((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2)
    n = cv2.GaussianBlur(rng.standard_normal((h, w)).astype(np.float32), (0, 0), 22)
    n = n / (np.abs(n).max() + 1e-6)
    return (r * 1.22 + n * 0.22 * (1 - smooth)) < 1


def planks(rng, n=9, w=620, h=120):
    """Настил: n досок поперёк, чуть вразнобой, с прожилками и гвоздями."""
    mask = np.zeros((h, w), bool)
    col = np.zeros((h, w, 3), np.float32)
    seam = np.zeros((h, w), np.float32)
    pw = (w - 2 * M) / n
    for i in range(n):
        x0 = int(M + i * pw + 3)
        x1 = int(M + (i + 1) * pw - 3)
        dy0, dy1 = rng.integers(0, 10, 2)
        mask[M + dy0:h - M - dy1, x0:x1] = True
        tone = np.array([168, 118, 72], np.float32) * (0.9 + rng.random() * 0.2)
        yy = np.arange(h, dtype=np.float32)[:, None]
        xx = np.arange(x1 - x0, dtype=np.float32)[None, :]
        grain = 0.08 * np.sin(xx * 0.5 + np.sin(yy * 0.04 + i) * 4) + 0.04 * np.sin(xx * 1.7 + i)
        col[:, x0:x1] = tone * (1 + grain[..., None])
        for ny in (M + dy0 + 16, h - M - dy1 - 16):
            cv2.circle(seam, ((x0 + x1) // 2, ny), 3, 1, -1)
    col *= (1 - 0.5 * seam[..., None])
    # доски — отдельные полоски бумаги: кайма у каждой
    return finish(mask, col, rng, border=5, shade=0.18)


def puddle(rng, w=360, h=200):
    mask = blob(h, w, rng)
    y = np.arange(h, dtype=np.float32)[:, None]
    base = np.array([112, 160, 196], np.float32)
    col = np.broadcast_to(base, (h, w, 3)).copy()
    col *= (0.92 + 0.12 * (y / h))[..., None]
    # блики — светлые полоски
    x = np.arange(w, dtype=np.float32)[None, :]
    glint = ((np.sin(x * 0.05 + y * 0.12) > 0.93) & (y > h * 0.3) & (y < h * 0.6)).astype(np.float32)
    col = col + (np.array([230, 240, 245], np.float32) - col) * glint[..., None] * 0.7
    return finish(mask, col, rng, border=7, shade=0.3)


def straw(rng, w=420, h=200):
    mask = blob(h, w, rng, rough=16)
    col = np.broadcast_to(np.array([214, 178, 96], np.float32), (h, w, 3)).copy()
    canvas = np.zeros((h, w), np.float32)
    for _ in range(420):
        x0, y0 = rng.random() * w, rng.random() * h
        a = rng.random() * np.pi
        ln = 14 + rng.random() * 26
        x1, y1 = x0 + np.cos(a) * ln, y0 + np.sin(a) * ln
        cv2.line(canvas, (int(x0), int(y0)), (int(x1), int(y1)), float(rng.random() * 2 - 1), 2)
    col *= (1 + canvas[..., None] * 0.16)
    return finish(mask, col, rng, border=6, shade=0.2)


def stones(rng, w=520, h=150, n=4):
    """Камни-ступеньки: несколько плоских камней цепочкой."""
    mask = np.zeros((h, w), bool)
    for i in range(n):
        cx = M + 64 + i * (w - 2 * M - 128) / (n - 1) + rng.normal() * 6
        cy = h / 2 + rng.normal() * 10
        rx, ry = 44 + rng.random() * 12, 34 + rng.random() * 10
        cv2.ellipse(mask.view(np.uint8), (int(cx), int(cy)), (int(rx), int(ry)), float(rng.random() * 40 - 20), 0, 360, 1, -1)
    col = np.broadcast_to(np.array([176, 170, 156], np.float32), (h, w, 3)).copy()
    moss = cv2.GaussianBlur(rng.standard_normal((h, w)).astype(np.float32), (0, 0), 6)
    col = col + (np.array([120, 150, 80], np.float32) - col) * np.clip(moss - 0.9, 0, 1)[..., None]
    return finish(mask, col, rng, border=5, shade=0.25)


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(7)
    planks(rng).save(OUT / 'ground-planks.png')
    puddle(rng).save(OUT / 'ground-puddle.png')
    straw(rng).save(OUT / 'ground-straw.png')
    stones(rng).save(OUT / 'ground-stones.png')
    print('ground-* ->', OUT)
