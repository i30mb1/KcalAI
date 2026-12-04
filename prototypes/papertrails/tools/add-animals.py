"""Дописывает в лист зверей (public/textures/art/animals.webp + .json) новых зверей из вырезанных кадров.

    python tools/add-animals.py art-src/ogorod/animals.json

Описание — {зверь: {"height": высота кадра ref в мире, "ref": поза, "poses": {поза: "файл в cut/" | [файл, "air"]}}}.
Кадры смотрят вправо (как весь лист), низ кадра — ноги (footY = h), ось — середина. Новые кадры встают полками под
кадрами остальных зверей; повторный запуск перекладывает их заново (лист не растёт).
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ART = ROOT / 'public' / 'textures' / 'art'
PAD = 8
MAX_H = 230  # кадры ужимаются до такой высоты (как в листе: кот ~180 px)


def main(spec_path):
    spec_path = Path(spec_path)
    spec = json.load(open(spec_path, encoding='utf-8'))
    cut = spec_path.parent / 'cut'
    meta = json.load(open(ART / 'animals.json', encoding='utf-8'))
    sheet = np.asarray(Image.open(ART / meta['image']).convert('RGBA'))
    W = meta['size'][0]
    H0 = max(p['y'] + p['h'] for n, a in meta['animals'].items() if n not in spec for p in a['poses'].values())
    frames = []
    for name, a in spec.items():
        for pose, f in a['poses'].items():
            file, air = (f, False) if isinstance(f, str) else (f[0], f[1] == 'air')
            im = Image.open(cut / f'{file}.png').convert('RGBA')
            frames.append({'name': name, 'pose': pose, 'im': im, 'air': air})
    # один масштаб на зверя: кадр ref — не выше MAX_H
    for name, a in spec.items():
        ref = next(f for f in frames if f['name'] == name and f['pose'] == a['ref'])
        k = min(1.0, MAX_H / ref['im'].height)
        for f in frames:
            if f['name'] == name and k < 1:
                f['im'] = f['im'].resize((max(1, round(f['im'].width * k)), max(1, round(f['im'].height * k))), Image.LANCZOS)
    frames.sort(key=lambda f: -f['im'].height)
    x, y, row = 0, H0 + PAD, 0
    for f in frames:
        w, h = f['im'].size
        if x + w + PAD * 2 > W:
            x, y, row = 0, y + row, 0
        f['x'], f['y'] = x + PAD, y + PAD
        x += w + PAD * 2
        row = max(row, h + PAD * 2)
    H = (y + row + 15) // 16 * 16
    out = np.zeros((H, W, 4), np.uint8)
    out[:H0] = sheet[:H0]
    for f in frames:
        w, h = f['im'].size
        out[f['y']:f['y'] + h, f['x']:f['x'] + w] = np.asarray(f['im'])
    for name, a in spec.items():
        ref = next(f for f in frames if f['name'] == name and f['pose'] == a['ref'])
        entry = {'height': a['height'], 'ref': a['ref'], 'unit': round(ref['im'].height / a['height'], 2), 'poses': {}}
        for f in frames:
            if f['name'] != name:
                continue
            w, h = f['im'].size
            p = {'x': f['x'], 'y': f['y'], 'w': w, 'h': h, 'footY': h, 'ax': round(w / 2, 1)}
            if f['air']:
                p['air'] = True
            entry['poses'][f['pose']] = p
        # порядок поз — как в описании: первая поза — стойка по умолчанию (src/life/animals.js)
        entry['poses'] = {p: entry['poses'][p] for p in a['poses']}
        meta['animals'][name] = entry
    meta['size'] = [W, H]
    Image.fromarray(out, 'RGBA').save(ART / meta['image'], 'WEBP', quality=92, method=6, exact=True)
    json.dump(meta, open(ART / 'animals.json', 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
    print(f'animals: +{len(spec)} зверей, {len(frames)} кадров, лист {W}x{H}')


if __name__ == '__main__':
    main(sys.argv[1])
