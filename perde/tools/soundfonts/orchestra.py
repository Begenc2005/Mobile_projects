#!/usr/bin/env python3
"""Builds bowed strings, woodwinds and brass that can be held for as long as one likes.

    python3 orchestra.py SOURCES OUT_DIR [name...]

SOURCES holds a clone of github.com/sgossner/VSCO-2-CE (CC0) in vsco/.
"""
import os
import re
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
from scipy.signal import butter, resample_poly, sosfilt

import sf
from build import encode
from pianos import DIM, SHINE, G, db, find, read

RATE = 44100
CREDIT = 'VSCO 2 Community Edition, Versilian Studios, CC0'


def pitch_error(x, key, wide=1.6):
    """Cents above the key, by the harmonics together, so that a weak fundamental does not matter."""
    m = x.mean(axis=1)
    m = m[len(m) // 4:][:int(1.6 * RATE)]
    n = 1 << 18
    size = np.sqrt(np.abs(np.fft.rfft(m * np.hanning(len(m)), n)))
    f = np.fft.rfftfreq(n, 1 / RATE)
    hz = 440 * 2 ** ((key - 69) / 12)
    cents = np.arange(-wide * 100, wide * 100 + 1, 2)
    score = np.zeros(len(cents))
    for h in range(1, 7):
        if hz * h < 9000:
            score += np.interp(hz * h * 2 ** (cents / 1200), f, size)
    return float(cents[np.argmax(np.convolve(score, np.hanning(27), 'same'))])


def steady(x, seconds=0.35):
    """Evens out the slow swell of a bow or a breath, but not the attack."""
    n = int(seconds * RATE)
    power = np.convolve((x ** 2).mean(axis=1), np.hanning(n) / np.hanning(n).sum(), 'same')
    level = np.sqrt(np.maximum(power, 1e-10))
    rest = np.median(level[int(0.8 * RATE):-int(0.6 * RATE)])
    gain = np.clip(rest / level, 0.4, 2.5)
    t = np.arange(len(x)) / RATE
    ramp = np.clip((t - 0.25) / 0.5, 0, 1)
    # Up to there only what sticks out is pressed down, or lifted a little where it hesitates.
    gain = np.where(t < 0.75, np.minimum(gain, 1 + 1.5 * np.clip(t / 0.75, 0, 1)), gain)
    ramp = np.where(gain < 1, np.maximum(ramp, 0.8 * np.clip(t / 0.05, 0, 1)), np.maximum(ramp, 0.6 * np.clip(t / 0.1, 0, 1)))
    return x * (1 + (gain - 1) * ramp)[:, None].astype(np.float32)


def looped(x, longest):
    """Cuts a note so that its middle repeats: the end is melted into what comes before the start."""
    fade = int(0.32 * RATE)
    last = min(len(x) - int(0.45 * RATE), int(longest * RATE))
    m = x.mean(axis=1)
    window = 4096
    best = (-1.0, 0, 0)
    for end in range(last - int(0.5 * RATE), last, int(0.09 * RATE)):
        want = m[end - window:end]
        area = m[int(0.35 * RATE) + fade - window:end - int(1.3 * RATE)]
        if len(area) <= window:
            continue
        n = 1 << int(np.ceil(np.log2(len(area) + window)))
        cross = np.fft.irfft(np.fft.rfft(area, n) * np.conj(np.fft.rfft(want, n)), n)[:len(area) - window]
        total = np.concatenate([[0], np.cumsum(area.astype(np.float64) ** 2)])
        size = np.sqrt((total[window:] - total[:-window])[:len(cross)] * (want ** 2).sum()) + 1e-9
        i = int(np.argmax(cross / size))
        best = max(best, (float(cross[i] / size[i]), int(0.35 * RATE) + fade + i, end))
    match, start, end = best
    a, b = x[end - fade:end], x[start - fade:start]
    t = np.linspace(0, 1, fade)
    rho = np.clip((a * b).sum() / np.sqrt((a ** 2).sum() * (b ** 2).sum() + 1e-12), -0.5, 1)
    out, into = np.cos(t * np.pi / 2), np.sin(t * np.pi / 2)
    level = 1 / np.sqrt(1 + 2 * out * into * rho)  # keeps the loudness however alike the two are
    y = x[:end].copy()
    y[-fade:] = a * (out * level)[:, None] + b * (into * level)[:, None]
    pad = np.concatenate([x[start:end], x[start:end]])[:512]  # what the decoder may ask for behind the end
    return np.concatenate([y, pad]).astype(np.float32), start, end, match


def prepare(job):
    key, layer, path, o = job
    x = sosfilt(butter(2, max(30, 220 * 2 ** ((key - 69) / 12) * 0.6), 'high', fs=RATE, output='sos'),
                read(path, RATE), axis=0).astype(np.float32)
    cents = pitch_error(x, key)
    size = np.sqrt(np.convolve((x ** 2).mean(axis=1), np.ones(441) / 441, 'same'))
    onset = int(np.argmax(size > np.percentile(size, 80) * o['bite']))
    x = steady(x[max(0, onset):])
    ramp = int(o.get('ramp', 0.012) * RATE)
    x[:ramp] *= (np.sin(np.linspace(0, np.pi / 2, ramp)) ** 2)[:, None]
    middle, side = x.mean(axis=1), (x[:, 0] - x[:, 1]) * 0.5 * o.get('width', 1.0)
    y, start, end, match = looped(np.stack([middle + side, middle - side], axis=1), o.get('longest', 4.2))
    body = y[int(0.3 * RATE):end]
    loud = np.sqrt((body ** 2).mean() * 0.4 + (body.mean(axis=1) ** 2).mean() * 0.6)
    print(f'    {key} {layer} {os.path.basename(path)[:34]:34} {cents:+4.0f} cents, loop {(end - start) / RATE:.1f} s, alike {match:.2f}, '
          f'to -6 dB in {np.argmax(size[onset:] > np.percentile(size, 80) * 0.5) / RATE * 1000:.0f} ms')
    return key, layer, y / loud, start, end, cents, np.abs(y).max() / loud


def pack(item):
    name, y, start, end, key, cents, quality = item
    return name, encode(y, RATE, quality), start, end, RATE, key, int(np.clip(-cents, -99, 99)), 0, 1


def build(name, notes, out, curve, **o):
    with ProcessPoolExecutor(2) as pool:
        loaded = list(pool.map(prepare, [(k, l, p, o) for k, l, p in sorted(notes)]))
    gain = {i: 10 ** ((-20 + float(np.interp(n[0], *curve))) / 20) for i, n in enumerate(loaded)}
    top = max(n[6] * gain[i] for i, n in enumerate(loaded))
    scale = min(1.0, 0.97 / top)
    with ProcessPoolExecutor(2) as pool:
        samples = list(pool.map(pack, [(f'{n[0]}v{n[1]}', n[2] * gain[i] * scale, n[3], n[4], n[0], n[5], o.get('quality', 2.5))
                                       for i, n in enumerate(loaded)]))
    layers = sorted({n[1] for n in loaded})
    zones = []
    for layer in layers:
        keys = sorted((n[0], i) for i, n in enumerate(loaded) if n[1] == layer)
        for j, (key, i) in enumerate(keys):
            low = 0 if j == 0 else (keys[j - 1][0] + key) // 2 + 1
            high = 127 if j + 1 == len(keys) else (key + keys[j + 1][0]) // 2
            velocities = (0, 127) if len(layers) == 1 else ((0, 84), (85, 127))[layer]
            zones.append([(G['keyRange'], low | high << 8), (G['velRange'], velocities[0] | velocities[1] << 8),
                          (DIM, -40 if layer == 0 else 0), (SHINE, 15 if len(layers) == 1 else 0),
                          (G['releaseVolEnv'], int(1200 * np.log2(o['release']))),
                          (G['sampleModes'], 1), (G['sampleID'], i)])
    sf.write(out, name, CREDIT, [[(G['instrument'], 0)]], [(name, zones)], samples)
    print(f'  {os.path.basename(out)}: {os.path.getsize(out) / 1e6:.1f} MB, headroom scale {scale:.2f}')


def main():
    src, out, *only = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    root = src + '/vsco/'

    def files(folder, regex, octave, layers, keys=(0, 127)):
        seen, kept = set(), []
        for k, l, p in find(f'{root}{folder}/*.wav', regex, octave):
            if (k, l) not in seen and l in layers and keys[0] <= k <= keys[1]:
                seen.add((k, l))
                kept.append((k, layers.index(l), p))
        return kept

    cello = 'Strings/Cello Section/susvib', r'susvib_([A-G]#?)(\d)_v(\d)', 2, ['1', '3']
    viola = 'Strings/Viola Section/susvib', r'susvib_([A-G]#?)(\d)_v(\d)', 2, ['1', '2']
    violin = 'Strings/Violin Section/susVib', r'susVib_([A-G]#?)(\d)_v(\d)', 2, ['1', '2']
    flat = ([0, 127], [0, 0])
    instruments = {
        'strings': lambda p: build('Strings', files(*cello, keys=(0, 52)) + files(*viola, keys=(53, 63)) + files(*violin, keys=(64, 127)),
                                   p, ([36, 60, 84, 100], [0, 0, -1, -4]), bite=0.4, ramp=0.07, release=0.45),
        'cello': lambda p: build('Cello', files(*cello), p, ([36, 60, 84, 100], [0, 0, -2, -5]), bite=0.45, ramp=0.03, release=0.3, width=0.7),
        'violin': lambda p: build('Violin', files('Strings/Solo Violin/Arco Vib', r'Vib_([A-G]#?)(\d)_(p|f)', 1, ['p', 'f']),
                                  p, ([55, 72, 90, 105], [0, 0, -2, -6]), bite=0.5, ramp=0.03, release=0.22),
        'flute': lambda p: build('Flute', files('Woodwinds/Flute/susvib', r'susvib_([A-G]#?)(\d)_v(\d)', 2, ['1']),
                                 p, ([60, 78, 96], [0, 0, -4]), bite=0.3, release=0.18),
        'clarinet': lambda p: build('Clarinet', files('Woodwinds/Clarinet/susLong', r'Long_([A-G]#?)(\d)_v(\d)', 2, ['1', '3']),
                                    p, ([50, 72, 96], [0, 0, -4]), bite=0.3, release=0.16),
        'horn': lambda p: build('French Horn', files('Brass/F Horn/sus', r'sus_([A-G]#?)(\d)_v(\d)', 2, ['1', '3']),
                                p, ([36, 60, 84], [0, 0, -2]), bite=0.3, release=0.25),
        'trumpet': lambda p: build('Trumpet', files('Brass/Trumpet/susvib', r'susvib_([A-G]#?)(\d)_v(\d)', 2, ['1', '2']),
                                   p, ([53, 72, 90], [0, 0, -3]), bite=0.3, release=0.18),
    }
    for name, make in instruments.items():
        if not only or name in only:
            print(name)
            make(os.path.join(out, name + '.sf3'))


if __name__ == '__main__':
    main()
