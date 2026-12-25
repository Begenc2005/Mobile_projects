#!/usr/bin/env python3
"""Builds plucked, struck and electric instruments from free recordings.

    python3 world.py SOURCES OUT_DIR [name...]

SOURCES holds clones of these repositories:
    VCSL                       github.com/sgossner/VCSL                          (CC0)
    spanish-classical-guitar   github.com/freepats/spanish-classical-guitar      (CC0)
    Discord-SFZ-GM-Bank        github.com/sfzinstruments/Discord-SFZ-GM-Bank     (CC0 parts only)
    jlearman.jRhodes3c         github.com/sfzinstruments/jlearman.jRhodes3c      (CC BY 4.0)
"""
import os
import re
import struct
import sys

import numpy as np

from pianos import build, find

FLAT = ([0, 127], [0, 0])


def smpl_loop(path):
    """Loop points that a WAV-to-FLAC conversion has kept in the header."""
    data = open(path, 'rb').read(300_000)
    at = 4
    while True:
        kind, size = data[at], int.from_bytes(data[at + 1:at + 4], 'big')
        block = data[at + 4:at + 4 + size]
        if kind & 127 == 2 and block[4:8] == b'smpl':
            loop = struct.unpack('<6I', block[48:72])
            return loop[2], loop[3]
        at += 4 + size
        if kind & 128:
            return None


def ring_on(path, x, rate, key):
    """Turns a short looped recording into a whole note that dies away like the first seconds did."""
    loop = smpl_loop(path)
    if loop is None:
        return x
    a, b = (int(round(v * rate / 44100)) for v in (loop[0], loop[1] + 1))
    body = x[a:b]
    want = int(rate * float(np.interp(key, [28, 60, 96], [11, 8, 3.5])))
    if want <= b:
        return x[:want]
    out = np.concatenate([x[:b], np.tile(body, ((want - b) // len(body) + 1, 1))[:want - b]])
    t = np.arange(len(out)) / rate
    # A tine loses about this much per second once it only hums.
    fall = float(np.interp(key, [28, 60, 96], [2.6, 5.0, 12.0]))
    out *= (10 ** (-np.maximum(t - a / rate, 0) * fall / 20))[:, None].astype(np.float32)
    return out


def glass(path, x, rate, key):
    """The steady middle of a rubbed glass, made long enough to hold."""
    middle = x[int(2.0 * rate):int(11.0 * rate)].copy()
    size = np.sqrt(np.convolve((middle ** 2).mean(axis=1), np.ones(rate // 2) / (rate // 2), 'same'))
    middle *= (np.median(size) / np.maximum(size, np.median(size) * 0.25))[:, None] ** 0.7
    n = int(0.35 * rate)
    middle[:n] *= (np.sin(np.linspace(0, np.pi / 2, n)) ** 2)[:, None]
    return middle.astype(np.float32)


def main():
    src, out, *only = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    vcsl = os.path.join(src, 'VCSL')
    credit = 'Versilian Community Sample Library, Versilian Studios, CC0'

    def files(folder, pattern, regex, octave, layers=None, order='nol'):
        found = find(f'{vcsl}/{folder}/{pattern}', regex, octave, order)
        if layers is None:
            seen, kept = set(), []
            for k, _, p in found:
                if k not in seen:
                    seen.add(k)
                    kept.append((k, 0, p))
            return kept
        return [(k, layers.index(l), p) for k, l, p in found if l in layers]

    harp = files('Chordophones/Composite Chordophones/Concert Harp', '*.wav', r'_([A-G]#?)(\d)_(f|mf|mp|p)\d', 1, None)
    harp2 = files('Chordophones/Composite Chordophones/Concert Harp', '*.wav', r'_([A-G]#?)(\d)_(f|mf|mp|p)\d', 1,
                  ['p', 'mp', 'mf', 'f'])
    harp2 = [(k, 1 if l == 3 else 0, p) for k, l, p in harp2]
    stick = files('Chordophones/Composite Chordophones/Strumstick/Finger', '*.wav', r'Main_([A-G]#?)(\d)_vl(\d)', 2, ['1', '2', '3'])
    zither = files('Chordophones/Zithers/Dan Tranh/Normal', '*.wav', r'^([A-G]#?)(\d)_(f|ff|mf)_1', 2, ['mf', 'f', 'ff'])
    thumb = files('Idiophones/Plucked Idiophones/Kalimba, Kenya', '*.wav', r'Spirit_([A-G]#?)(\d)_', 2, None, 'no')
    thumb += [n for n in files('Idiophones/Plucked Idiophones/Kalimba, Tanzania', '*.wav', r'Main_([A-G]#?)(\d)_', 2, None, 'no')
              if n[0] < 58 or n[0] > 84]
    marimba = files('Idiophones/Struck Idiophones/Marimba', '*.wav', r'rigger_([A-G]#?)(\d)_(soft|med|loud)', 2, ['soft', 'med', 'loud'])
    soft = files('Idiophones/Struck Idiophones/Vibraphone/Soft Mallets', '*.wav', r'soft_([A-G]#?)(\d)_v(\d)', 2, ['1', '2'])
    hard = files('Idiophones/Struck Idiophones/Vibraphone/Hard Mallets', '*.wav', r'hard_([A-G]#?)(\d)_v(\d)', 2, ['1', '2', '3'])
    bells = files('Idiophones/Struck Idiophones/Glockenspiel', '*.wav', r'glock_(soft|medium|loud)_([A-G]#?)(\d)', 2,
                  ['soft', 'medium', 'loud'], 'lno')
    chimes = files('Idiophones/Struck Idiophones/Hand Chimes', '*.wav', r'sus_([A-G]#?)(\d)', 2, None, 'no')
    glasses = files('Idiophones/Friction Idiophones/Wine Glasses/Sustains/Slow', '*.wav', r'_([A-G]#?)(\d)_', 2, None, 'no')
    fm = files('Electrophones/TX81Z/FM Piano', '*.wav', r'_([A-G]#?)(\d)_vl(\d)', 1, ['1', '2', '3'])
    guitar = [(k, 0, p) for k, _, p in find(f'{src}/spanish-classical-guitar/samples/*.flac', r'^([A-G]#?)(\d)\.', 1, 'no')]
    bank = f'{src}/Discord-SFZ-GM-Bank/Discord GM/Melodic'
    steel = [(int(re.search(r'GM2_(\d+)_', p).group(1)), 0, p) for p in
             sorted(os.path.join(bank, '026-Acoustic Guitar (steel)', f) for f in os.listdir(f'{bank}/026-Acoustic Guitar (steel)') if f.endswith('.wav'))]
    pizzicato = [(k, 0, p) for k, _, p in find(f'{bank}/046-Pizzicato Strings/*.wav', r'Str_([A-G]#?)(\d)', 2, 'no')]
    # The names of the highest three do not match what they sound.
    pizzicato = [({80: 84, 84: 88, 88: 91}.get(k, k), l, p) for k, l, p in pizzicato]
    rhodes = []
    sfz = open(f'{src}/jlearman.jRhodes3c/jRhodes3c-looped-flac-sfz/_jRhodes-stereo-looped.sfz').read()
    for region in sfz.split('<region>')[1:]:
        o = dict(re.findall(r'(\w+)=(\S+)', region))
        path = f'{src}/jlearman.jRhodes3c/jRhodes3c-looped-flac-sfz/{o["sample"]}'
        key = int(re.search(r'As_(\d+)_', path).group(1))
        first = int(o.get('lovel', 1))
        rhodes.append((key, [i for i, v in enumerate((47, 72, 95, 111, 127)) if first <= v][0], path))
    # The top notes were recorded with fewer layers; what is missing is taken from the next one.
    for key in {k for k, _, _ in rhodes}:
        have = {l: p for k, l, p in rhodes if k == key}
        for layer in range(5):
            if layer not in have:
                near = min(have, key=lambda l: (abs(l - layer), l))
                rhodes.append((key, layer, have[near]))

    two, three = [(1, 78), (79, 127)], [(1, 55), (56, 98), (99, 127)]
    short = lambda *s: ([28, 48, 60, 72, 84, 100], list(s))
    instruments = {
        'electric_piano': lambda p: build(
            'Rhodes', 'jRhodes3c, 1977 Rhodes Mark I, Jeff Learman, CC BY 4.0', rhodes, [],
            [(1, 47), (48, 72), (73, 95), (96, 111), (112, 127)], p, loops=ring_on, curve=([21, 60, 96], [0, 0, -4]),
            lengths=([28, 60, 96], [11, 8, 3.5]), release=0.22, shine=0.5, dim=3, quality=2.5),
        'fm_piano': lambda p: build(
            'Digital Piano', 'Yamaha TX81Z. ' + credit, [n for n in fm if n[0] >= 28], [], three, p,
            lengths=short(9, 8, 6.5, 5, 3.4, 2), release=0.3, curve=([21, 60, 96], [0, 0, -4]), quality=2),
        'harp': lambda p: build(
            'Concert Harp', credit, harp2, [], two, p, tune=True, denoise=True, lengths=short(9, 7.5, 6, 4.5, 3, 1.8),
            release=1.2, curve=([28, 60, 100], [0, 0, -5]), quality=2.8),
        'nylon_guitar': lambda p: build(
            'Nylon Guitar', 'Spanish classical guitar, FreePats, CC0', guitar, [], [(1, 127)], p, tune=True,
            release=0.25, curve=FLAT, dim=6, shine=2.5, lengths=short(9, 6, 5, 3.5, 2, 1.2), quality=3),
        'steel_guitar': lambda p: build(
            'Steel Guitar', 'Martin HD28, Jeff Learman, Discord SFZ GM Bank, CC0', steel, [], [(1, 127)], p, tune=True,
            release=0.25, curve=FLAT, dim=6, shine=2.5, quality=3.5),
        'strumstick': lambda p: build(
            'Strumstick', credit, stick, [], three, p, tune=True, release=0.3, curve=FLAT,
            lengths=short(6, 5.5, 5, 4, 2.6, 1.6), quality=3),
        'zither': lambda p: build(
            'Zither', 'Dan Tranh. ' + credit, zither, [], three, p, tune=True, denoise=True, release=1.4,
            curve=([28, 72, 100], [0, 0, -3]), lengths=short(7, 6, 5, 4, 2.6, 1.8), quality=2.8),
        'kalimba': lambda p: build(
            'Kalimba', credit, thumb, [], [(1, 127)], p, tune=True, release=0.9, curve=FLAT, dim=7, shine=2,
            lengths=short(5, 5, 4.5, 3.5, 2.4, 1.6), quality=3),
        'marimba': lambda p: build(
            'Marimba', credit, marimba, [], three, p, tune=True, denoise=True, release=0.8, curve=([28, 72, 100], [0, 0, -3]),
            lengths=short(4, 3, 2.2, 1.6, 1.1, 0.8), quality=3),
        'vibraphone': lambda p: build(
            'Vibraphone', credit, soft + [(k, 2, q) for k, l, q in hard if l == 1], [], three, p, tune=True, denoise=True,
            release=0.6, curve=([28, 72, 100], [0, 0, -3]), lengths=short(9, 9, 8, 7, 5.5, 4), quality=2),
        'glockenspiel': lambda p: build(
            'Glockenspiel', credit, bells, [], three, p, tune=True, denoise=True, release=1.8, curve=([72, 110], [0, -4]),
            lengths=([79, 110], [5, 2.6]), quality=2.5),
        'chimes': lambda p: build(
            'Hand Chimes', credit, chimes, [], [(1, 127)], p, tune=True, denoise=True, release=1.2, dim=6, shine=2,
            curve=([48, 72, 100], [0, 0, -4]), lengths=short(8, 8, 7, 5.5, 4, 2.6), quality=2),
        'glass': lambda p: build(
            'Glass', 'Wine glasses. ' + credit, glasses, [], [(1, 127)], p, tune=True, loops=glass, release=1.4, dim=4, shine=1,
            curve=FLAT, lengths=short(9, 9, 9, 9, 9, 9), quality=2),
        'pizzicato': lambda p: build(
            'Pizzicato', 'VSCO 2, Versilian Studios, CC0', pizzicato, [], [(1, 127)], p, tune=True, release=0.5,
            curve=([28, 72, 100], [0, 0, -4]), dim=6, shine=2.5, quality=3.2),
    }
    for name, make in instruments.items():
        if not only or name in only:
            print(name)
            make(os.path.join(out, name + '.sf3'))


if __name__ == '__main__':
    main()
