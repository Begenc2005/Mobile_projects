#!/usr/bin/env python3
"""Paints every scene to pictures, for phones older than Android 13 and for slow ones.

    pip install skia-python pillow
    python3 render.py            # from anywhere; writes core-ui/src/main/assets/scenes

Runs the very same shader sources as the app. A few moments of each scene are kept; the app melts
them into each other. Three widths cover upright, game and wide stages.
"""
import glob
import io
import os
import re
import struct

import skia
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
UI = os.path.join(HERE, '../../core-ui/src/main/kotlin/tm/perde/core/ui/')
OUT = os.path.join(HERE, '../../core-ui/src/main/assets/scenes')
HEIGHT = 300
ASPECTS = {'a': 2.0, 'b': 3.5, 'c': 5.4}
# Moments and the seconds between them, as in ScenePictures.kt.
MOMENTS = {'ConcertHall': (3, 2.5), 'Aurora': (5, 2.5), 'Karakum': (1, 6), 'Sakura': (3, 3), 'Ocean': (5, 1.2),
           'EnchantedForest': (3, 4), 'RainyWindow': (4, 1.6), 'Cosmic': (2, 6), 'Ember': (6, 0.24),
           'NeonNight': (4, 1.5), 'ClassicWood': (3, 0.7), 'MinimalWhite': (2, 8)}


def rgb(h):
    h = int(h, 16)
    return [(h >> 16 & 255) / 255, (h >> 8 & 255) / 255, (h & 255) / 255, 1.0]


def palettes():
    text = open(UI + 'theme/PerdeColors.kt').read()
    base, found = {}, {}
    for m in re.finditer(r'(?:private val base|val (\w+)) = (?:base\.copy|PerdeColors)\((.*?)\n\)', text, re.S):
        own = dict(re.findall(r'(\w+) = Color\(0x\w\w(\w{6})\)', m[2]))
        if not m[1]:
            base = own
            found['ConcertHall'] = own
        else:
            found[m[1]] = {**base, **own}
    return found


def source(path):
    return re.search(r'= """\n(.*?)"""', open(path).read(), re.S)[1].replace('layout(color) ', '')


def main():
    os.makedirs(OUT, exist_ok=True)
    common = source(UI + 'stage/SceneShaders.kt')
    colors = palettes()
    total = 0
    for path in sorted(glob.glob(UI + 'stage/scenes/*Scene.kt')):
        name = os.path.basename(path)[:-len('Scene.kt')]
        effect = skia.RuntimeEffect.MakeForShader(common + source(path))
        c = colors[name]
        count, gap = MOMENTS[name]
        for key, aspect in ASPECTS.items():
            w = int(HEIGHT * aspect)
            for n in range(count):
                values = [w, HEIGHT, 20 + n * gap, 0.3] + [0, 60, 0] * 8
                for k in ('sceneDark', 'sceneBody', 'sceneLight', 'glowLow', 'glowMid', 'sceneAccent'):
                    values += rgb(c.get(k) or c['glowHigh'])
                data = skia.Data.MakeWithCopy(struct.pack(f'{len(values)}f', *map(float, values)))
                surface = skia.Surface(w, HEIGHT)
                surface.getCanvas().drawPaint(skia.Paint(Shader=effect.makeShader(data)))
                png = bytes(surface.makeImageSnapshot().encodeToData())
                file = f'{OUT}/{name}-{key}{n}.webp'
                Image.open(io.BytesIO(png)).convert('RGB').save(file, quality=74, method=6)
                total += os.path.getsize(file)
        print(name)
    print(f'{total / 1e6:.1f} MB')


if __name__ == '__main__':
    main()
