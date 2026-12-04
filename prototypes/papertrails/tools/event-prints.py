"""Рисунки событий прогулки, которые проще нарисовать кодом, чем просить у Gemini: тучка, капля, радуга, плед
пикника — в стиле атласа (бумага с волокном, слои с мягкой тенью, кремовая кайма по контуру).

    python tools/event-prints.py

Пишет art-src/events/cut/<имя>.png; tools/pack-world.py events собирает их с остальными по sprites.json.
"""
from pathlib import Path

import cv2
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'art-src' / 'events' / 'cut'
CREAM = np.array([240, 228, 200], np.float32)


def paper(mask, colour, rng, border=7, shade=0.2):
    """Карточка по маске: кремовая кайма снаружи, печать внутри, волокно, тень каймы внутрь."""
    h, w = mask.shape
    dist = cv2.distanceTransform(mask.astype(np.uint8), cv2.DIST_L2, 5)
    img = np.zeros((h, w, 3), np.float32)
    img[dist > 1.5] = CREAM
    y = np.arange(h, dtype=np.float32)[:, None]
    x = np.arange(w, dtype=np.float32)[None, :]
    fib = rng.standard_normal((h, w)).astype(np.float32) * 0.03 + 0.022 * np.sin(x * 0.11 + np.sin(y * 0.05) * 3)
    col = colour * (1 + fib[..., None])
    col *= (1 - shade + shade * np.clip((dist - border) / 10, 0, 1))[..., None]
    inner = dist > border
    img[inner] = col[inner]
    a = np.clip(dist, 0, 1.5) / 1.5
    return np.dstack([np.clip(img, 0, 255), a * 255])


def over(dst, src):
    """Слой бумаги поверх: src (rgba float) на dst, с мягкой тенью под ним."""
    a = src[..., 3:4] / 255
    sh = cv2.GaussianBlur(src[..., 3], (0, 0), 5) / 255
    sh = np.roll(sh, (5, 3), (0, 1))
    dst[..., :3] *= (1 - 0.22 * sh[..., None])
    dst[..., :3] = dst[..., :3] * (1 - a) + src[..., :3] * a
    dst[..., 3] = np.maximum(dst[..., 3], src[..., 3])
    return dst


def save(rgba, name):
    Image.fromarray(np.clip(rgba, 0, 255).astype(np.uint8), 'RGBA').save(OUT / f'{name}.png')


def cloud(rng, w=520, h=300):
    m = np.zeros((h, w), np.uint8)
    for cx, cy, r in [(140, 190, 80), (240, 140, 105), (350, 165, 90), (420, 205, 65), (90, 225, 55), (260, 215, 85)]:
        cv2.circle(m, (cx, cy), r, 1, -1)
    m[232:, :] = 0  # низ тучки ровный, как отрезан
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8))
    y = np.arange(h, dtype=np.float32)[:, None]
    base = np.array([196, 208, 222], np.float32)
    col = np.broadcast_to(base, (h, w, 3)) * (1.06 - 0.16 * (y / h))[..., None]
    out = paper(m > 0, col, rng, border=8)
    # второй слой — светлая верхушка
    m2 = np.zeros((h, w), np.uint8)
    for cx, cy, r in [(240, 130, 78), (345, 160, 62), (150, 185, 52)]:
        cv2.circle(m2, (cx, cy), r, 1, -1)
    top = paper(m2 > 0, np.broadcast_to(np.array([232, 236, 242], np.float32), (h, w, 3)), rng, border=0, shade=0.12)
    top[..., 3] *= (m2 > 0)
    return over(out, top)


def drop(rng, w=60, h=96):
    m = np.zeros((h, w), np.uint8)
    cv2.circle(m, (w // 2, h - 30), 20, 1, -1)
    pts = np.array([[w // 2, 8], [w // 2 - 19, h - 34], [w // 2 + 19, h - 34]], np.int32)
    cv2.fillPoly(m, [pts], 1)
    return paper(m > 0, np.broadcast_to(np.array([92, 150, 205], np.float32), (h, w, 3)), rng, border=5)


def rainbow(rng, w=1000, h=560):
    """Радуга: дуги — отдельные полоски бумаги, каждая поверх предыдущей, концы — в облачках."""
    out = np.zeros((h, w, 4), np.float32)
    cx, cy = w // 2, h - 70
    colours = [(217, 91, 74), (240, 147, 59), (244, 201, 90), (95, 184, 116), (59, 155, 208), (138, 111, 208)]
    band = 34
    r0 = w // 2 - 90
    for i, c in enumerate(colours):
        m = np.zeros((h, w), np.uint8)
        cv2.ellipse(m, (cx, cy), (r0 - i * band, r0 - i * band - 20), 0, 180, 360, 1, band + 10)
        m[cy + 4:, :] = 0
        layer = paper(m > 0, np.broadcast_to(np.array(c, np.float32), (h, w, 3)), rng, border=4, shade=0.16)
        out = over(out, layer)
    for ex in (cx - r0 + band * 2.5, cx + r0 - band * 2.5):
        m = np.zeros((h, w), np.uint8)
        for dx, dy, r in [(-60, 10, 52), (0, -12, 66), (62, 8, 50), (0, 30, 50)]:
            cv2.circle(m, (int(ex + dx), cy + dy), r, 1, -1)
        m[cy + 56:, :] = 0
        out = over(out, paper(m > 0, np.broadcast_to(np.array([236, 240, 246], np.float32), (h, w, 3)), rng, border=7))
    return out


def blanket(rng, w=620, h=440):
    """Плед пикника сверху: красно-белая клетка, бахрома по коротким краям."""
    m = np.zeros((h, w), np.uint8)
    cv2.rectangle(m, (40, 24), (w - 40, h - 24), 1, -1)
    for x in range(40, w - 40, 18):  # бахрома
        cv2.rectangle(m, (x, 10), (x + 8, 26), 1, -1)
        cv2.rectangle(m, (x, h - 26), (x + 8, h - 10), 1, -1)
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    cell = 62
    a = ((x // cell) % 2).astype(np.float32)
    b = ((y // cell) % 2).astype(np.float32)
    red = np.array([206, 72, 66], np.float32)
    white = np.array([246, 238, 222], np.float32)
    mix = (a + b) / 2  # 0 белое, 0.5 розоватое, 1 красное
    col = white[None, None] * (1 - mix[..., None]) + red[None, None] * mix[..., None]
    wob = 0.03 * np.sin(x * 0.03 + y * 0.02)  # ткань чуть волнится
    col *= (1 + wob[..., None])
    return paper(m > 0, col, rng, border=6, shade=0.14)


if __name__ == '__main__':
    OUT.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(11)
    save(cloud(rng), 'cloud')
    save(drop(rng), 'drop')
    save(rainbow(rng), 'rainbow')
    save(blanket(rng), 'picnic_blanket')
    print('cloud, drop, rainbow, picnic_blanket ->', OUT)
