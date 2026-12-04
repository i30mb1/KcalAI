"""Штакетник без калитки для заборов огорода: из калитки листа house-1 (art-src/ogorod/cut/house-1-12.png) вырезана
калитка, левая и правая части сшиты в одну панель. Запускать после tools/cut-sheet.py art-src/ogorod/house-1.jpg.

    python tools/picket.py
"""
from pathlib import Path

from PIL import Image

CUT = Path(__file__).resolve().parent.parent / 'art-src' / 'ogorod' / 'cut'
GATE = (108, 207)  # калитка по x в house-1-12.png

if __name__ == '__main__':
    src = Image.open(CUT / 'house-1-12.png').convert('RGBA')
    w, h = src.size
    left, right = src.crop((0, 0, GATE[0], h)), src.crop((GATE[1], 0, w, h))
    out = Image.new('RGBA', (left.width + right.width, h))
    out.paste(left, (0, 0))
    out.paste(right, (left.width, 0))
    out.save(CUT / 'picket-1.png')
    print('picket-1.png', out.size)
