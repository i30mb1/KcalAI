"""Вырезает предметы из листа Gemini (фетровые предметы на кремовом фоне) в отдельные PNG с прозрачностью.

    python tools/cut-sheet.py art-src/ogorod/sheet-6.jpg

Пишет art-src/<мир>/cut/<лист>-<N>.png (N — по порядку: сверху вниз, слева направо) и <лист>-index.png — лист с
номерами поверх, чтобы назвать предметы в art-src/<мир>/sprites.json.

Фон — цвет углов листа. Предмет — связная область, заметно отличная от фона; кремовая кайма предмета чуть теплее фона,
поэтому порог низкий, а мелкий шум убирают замыкание и заливка дыр.
"""
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageDraw

DIFF = 9          # отличие от фона (макс. по каналам), с которого пиксель — предмет
MIN_AREA = 2500   # меньше — пылинка, не предмет


def cut(path):
    path = Path(path)
    rgb = np.asarray(Image.open(path).convert('RGB')).astype(np.int16)
    h, w, _ = rgb.shape
    corners = np.concatenate([rgb[:8, :8].reshape(-1, 3), rgb[:8, -8:].reshape(-1, 3), rgb[-8:, :8].reshape(-1, 3), rgb[-8:, -8:].reshape(-1, 3)])
    bg = np.median(corners, axis=0)
    diff = np.abs(rgb - bg).max(axis=2)
    mask = (diff > DIFF).astype(np.uint8)
    mask = cv2.morphologyEx(mask, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    mask = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9)))
    n, lab, stats, _ = cv2.connectedComponentsWithStats(mask, 8)
    items = [i for i in range(1, n) if stats[i, cv2.CC_STAT_AREA] >= MIN_AREA]
    # порядок: ряды по центру по вертикали, в ряду — слева направо
    cy = {i: stats[i, 1] + stats[i, 3] / 2 for i in items}
    items.sort(key=lambda i: cy[i])
    rows, row = [], []
    for i in items:
        if row and cy[i] - cy[row[0]] > h * 0.2:
            rows.append(row); row = []
        row.append(i)
    if row: rows.append(row)
    items = [i for r in rows for i in sorted(r, key=lambda i: stats[i, 0])]

    out = path.parent / 'cut'
    out.mkdir(exist_ok=True)
    src = np.asarray(Image.open(path).convert('RGB'))
    index = Image.open(path).convert('RGB')
    draw = ImageDraw.Draw(index)
    for k, i in enumerate(items, 1):
        x, y, bw, bh = stats[i, :4]
        m = (lab == i).astype(np.uint8)
        # дыры внутри предмета (фон между деталями) — тоже предмет: заливка снаружи
        ff = np.zeros((h + 2, w + 2), np.uint8)
        outside = m.copy()
        cv2.floodFill(outside, ff, (0, 0), 2)
        m = np.where(outside == 2, 0, 1).astype(np.uint8)
        # мягкий край: альфа из размытого края маски, внутри — непрозрачно
        a = cv2.GaussianBlur(m.astype(np.float32), (3, 3), 0.8)
        a = np.clip((a - 0.15) / 0.7, 0, 1)
        pad = 2
        x0, y0, x1, y1 = max(0, x - pad), max(0, y - pad), min(w, x + bw + pad), min(h, y + bh + pad)
        rgba = np.dstack([src[y0:y1, x0:x1], (a[y0:y1, x0:x1] * 255).astype(np.uint8)])
        Image.fromarray(rgba, 'RGBA').save(out / f'{path.stem}-{k}.png')
        draw.rectangle([x, y, x + bw, y + bh], outline=(255, 0, 0), width=2)
        draw.text((x + 6, y + 4), str(k), fill=(255, 0, 0))
    index.save(out / f'{path.stem}-index.png')
    print(path.name, len(items), 'предметов')


if __name__ == '__main__':
    for p in sys.argv[1:]:
        cut(p)
