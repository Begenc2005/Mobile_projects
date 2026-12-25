#!/usr/bin/env python3
"""Builds the six acoustic pianos from free multi-sampled recordings.

    python3 pianos.py SOURCES OUT_DIR [name...]

SOURCES holds clones of these repositories:
    SalamanderGrandPiano  github.com/sfzinstruments/SalamanderGrandPiano  (CC BY 3.0)
    VCSL                  github.com/sgossner/VCSL                        (CC0)
    old-piano-FB          github.com/freepats/old-piano-FB                (CC0)

Besides what a SoundFont can say, the files use generators the format leaves unused:
    14  1 = the zone is the damper falling back, played when a note ends
    18  treble shelf in tenths of a decibel at the softest velocity of the zone
    19  the same at the hardest velocity; together they join the layers without a seam
    20  how much quieter the damper gets per second of holding, tenths of a decibel
"""
import glob
import os
import re
import sys
from concurrent.futures import ProcessPoolExecutor

import numpy as np
import soundfile
from scipy.ndimage import gaussian_filter1d
from scipy.signal import butter, istft, resample_poly, sosfilt, stft

import sf
from build import NAMES, encode

G = sf.GEN
ON_RELEASE, DIM, SHINE, RELEASE_DECAY = 14, 18, 19, 20
LENGTHS = ([21, 33, 45, 57, 66, 75, 84, 93, 102, 108], [12.5, 12, 11, 9.5, 8, 6, 4, 2.5, 1.7, 1.3])
SOFT_DECIBELS = 5.0


def db(x):
    return 20 * np.log10(np.maximum(x, 1e-9))


def rate_of(key):
    # The bass has nothing to say above 14 kHz; a lower rate there saves memory.
    return 32000 if key < 45 else 44100


def read(path, rate):
    x, source = soundfile.read(path, always_2d=True, dtype='float32')
    if x.shape[1] == 1:
        x = np.repeat(x, 2, axis=1)
    if source != rate:
        g = np.gcd(source, rate)
        x = resample_poly(x, rate // g, source // g, axis=0).astype(np.float32)
    return x


def denoise(x, rate, depth_db=14):
    """Lowers steady hiss, learned from the quietest moments of the recording."""
    out = np.empty_like(x)
    for c in range(x.shape[1]):
        f, _, s = stft(x[:, c], rate, nperseg=2048, noverlap=1536)
        size = np.abs(s)
        noise = np.percentile(size[:, size.shape[1] // 2:], 25, axis=1, keepdims=True) * 1.5
        noise = np.minimum(noise, np.median(noise[f > 5000]) * 6)  # keep what is still ringing
        gain = np.sqrt(np.maximum(1 - (noise / np.maximum(size, 1e-9)) ** 2, 0))
        gain = np.maximum(gaussian_filter1d(gain, 1.5, axis=1), 10 ** (-depth_db / 20))
        _, y = istft(s * gain, rate, nperseg=2048, noverlap=1536)
        out[:, c] = y[:len(x)] if len(y) >= len(x) else np.pad(y, (0, len(x) - len(y)))
    return out


def out_of_tune(x, rate, key):
    """How many cents a recording is sharp of its key, from the partial nearest to a fundamental."""
    m = x.mean(axis=1)[int(0.05 * rate):][:rate]
    n = 1 << 18
    size = np.abs(np.fft.rfft(m * np.hanning(len(m)), n))
    f = np.fft.rfftfreq(n, 1 / rate)
    best = (0, 0)
    for octave in (0, 1):  # deep notes hardly have a fundamental
        want = 440 * 2 ** ((key + 12 * octave - 69) / 12)
        near = np.nonzero((f > want * 2 ** (-0.95 / 12)) & (f < want * 2 ** (0.95 / 12)))[0]
        i = near[np.argmax(size[near])]
        best = max(best, (size[i], 1200 * np.log2(f[i] / want)))
    return best[1]


def prepare(job):
    """One recorded note, trimmed to its onset, with measurements to balance it by."""
    key, layer, path, o = job
    rate = rate_of(key)
    x = read(path, rate)
    if o.get('loops'):
        x = o['loops'](path, x, rate, key)
    if o.get('denoise'):
        x = denoise(x, rate)
    if o.get('felt'):
        # Hammers through a strip of felt: no edge on the attack, the overtones wrapped away.
        x = sosfilt(butter(1, 1900, fs=rate, output='sos'), x, axis=0)
        x = sosfilt(butter(2, 5000, fs=rate, output='sos'), x, axis=0).astype(np.float32)
    if o.get('presence'):
        high = sosfilt(butter(1, 2000, 'high', fs=rate, output='sos'), x, axis=0)
        x = x + high * (10 ** (o['presence'] / 20) - 1)
    x = sosfilt(butter(2, 24, 'high', fs=rate, output='sos'), x, axis=0).astype(np.float32)
    size = np.abs(x).max(axis=1)
    onset = int(np.argmax(size > size.max() * 0.025))
    x = x[max(0, onset - int(0.0012 * rate)):]
    width = o.get('width', 1.0)
    middle, side = x.mean(axis=1), (x[:, 0] - x[:, 1]) * 0.5 * width
    x = np.stack([middle + side, middle - side], axis=1)

    seconds = float(np.interp(key, *o.get('lengths', LENGTHS))) * (0.8 if layer == 0 else 1.0) * o.get('length', 1.0)
    window = int(0.1 * rate)
    level = np.sqrt((x[:len(x) // window * window] ** 2).reshape(-1, window * 2).mean(axis=1))
    faint = np.nonzero(level < level.max() * 10 ** (-60 / 20))[0]
    end = min(len(x), int(seconds * rate), (faint[0] + 1) * window if len(faint) else len(x))
    x = x[:end]
    n = int(end * 0.38)
    x[-n:] *= (np.cos(np.linspace(0, np.pi, n)) * 0.5 + 0.5)[:, None] ** 1.3
    ramp = int((0.007 if o.get('felt') else 0.0008) * rate)
    x[:ramp] *= np.linspace(0, 1, ramp)[:, None]

    head = x[:int(0.42 * rate)]
    # Half the phones have one speaker: judge a note by how it sounds there as well.
    loud = np.sqrt((head ** 2).mean() * 0.4 + (head.mean(axis=1) ** 2).mean() * 0.6)
    high = sosfilt(butter(1, 1800, 'high', fs=rate, output='sos'), head, axis=0)
    cents = -out_of_tune(x, rate, key) if o.get('tune') else o.get('cents', 0)
    return key, layer, rate, x, loud, db(np.sqrt((high ** 2).mean())) - db(loud), int(round(cents))


def damper(job):
    key, path, o = job
    rate = 32000
    x = read(path, rate)
    size = np.abs(x).max(axis=1)
    onset = int(np.argmax(size > size.max() * 0.1))
    x = x[max(0, onset - int(0.004 * rate)):][:int(0.9 * rate)]
    if o.get('felt'):
        x = sosfilt(butter(1, 1800, fs=rate, output='sos'), x, axis=0).astype(np.float32)
    n = int(len(x) * 0.6)
    x[-n:] *= (np.cos(np.linspace(0, np.pi, n)) * 0.5 + 0.5)[:, None]
    ramp = int(0.003 * rate)
    x[:ramp] *= np.linspace(0, 1, ramp)[:, None]
    return key, x / np.sqrt((x[:int(0.2 * rate)] ** 2).mean())


def pack(item):
    name, x, rate, key, quality, cents = item
    return name, encode(x, rate, quality), 0, 0, rate, key, cents, 0, 1


# How loud each key is next to its neighbours on a well-regulated concert grand, in decibels.
CURVE = ([21, 28, 36, 48, 60, 72, 84, 96, 108], [-2.5, -0.5, 0, 0, 0, -0.5, -2.5, -5.5, -9])


def build(name, credit, notes, dampers, velocities, out, **o):
    with ProcessPoolExecutor(2) as pool:
        loaded = list(pool.map(prepare, [(k, l, p, o) for k, l, p in sorted(notes)], chunksize=4))
        released = list(pool.map(damper, [(k, p, o) for k, p in sorted(dampers)], chunksize=4))
    layers = sorted({n[1] for n in loaded})
    # Every key follows one smooth loudness curve; a little of its own character stays.
    target = {id(n): float(np.interp(n[0], *o.get('curve', CURVE))) for n in loaded}
    bright = {}
    for layer in layers:
        mine = [n for n in loaded if n[1] == layer]
        keys = np.array([n[0] for n in mine])
        shine = np.array([n[5] for n in mine])
        middle = np.median([db(n[4]) for n in mine if 40 <= n[0] <= 84])
        print(f'  layer {layer}: {len(mine)} keys, unevenness '
              f'{np.std([db(n[4]) - middle - target[id(n)] for n in mine]):.1f} dB')
        for k in range(21, 109):
            w = np.exp(-0.5 * ((keys - k) / 6) ** 2)
            bright[layer, k] = float((shine * w).sum() / w.sum())
        for n in mine:
            off = db(n[4]) - middle - target[id(n)]
            target[id(n)] += float(np.clip(off, -1.5, 1.5)) * 0.25
    gains = [10 ** ((-22 + target[id(n)]) / 20) / n[4] for n in loaded]
    top = max(np.abs(n[3]).max() * g for n, g in zip(loaded, gains))
    scale = min(1.0, 0.97 / top)
    print(f'  headroom scale {scale:.2f}, {sum(len(n[3]) / n[2] for n in loaded):.0f} s of audio')

    items = [(f'{n[0]}v{n[1]}', n[3] * g * scale, n[2], n[0], o.get('quality', 3.2), n[6])
             for n, g in zip(loaded, gains)]
    for key, x in released:
        level = -22 + np.interp(key, [21, 60, 100], [-19, -25, -31]) + o.get('damper', 0)
        items.append((f'{key}rel', x * 10 ** (level / 20) * scale, 32000, key, 1.5, 0))
    with ProcessPoolExecutor(2) as pool:
        samples = list(pool.map(pack, items, chunksize=4))

    def spans(keys):
        for i, key in enumerate(keys):
            low = 0 if i == 0 else (keys[i - 1] + key) // 2 + 1
            yield key, low, 127 if i == len(keys) - 1 else (key + keys[i + 1]) // 2

    zones = []
    index = {(n[0], n[1]): i for i, n in enumerate(loaded)}
    for layer in layers:
        lo, hi = velocities[layer]
        for key, low, high in spans(sorted(k for k, l in index if l == layer)):
            here = bright[layer, min(max(key, 21), 108)]
            k = min(max(key, 21), 108)
            dim = (bright[layer - 1, k] - here) / 2 if layer else -o.get('dim', SOFT_DECIBELS)
            shine = (bright[layer + 1, k] - here) / 2 if layer + 1 in layers else o.get('shine', 1.5)
            damped = o.get('release')
            for a, b, release in ([(low, high, damped)] if damped else
                                  [(low, min(high, 89), 0.40 - 0.0020 * key), (max(low, 90), high, 3.0)]):
                if a <= b:
                    zones.append([
                        (G['keyRange'], a | b << 8), (G['velRange'], lo | hi << 8),
                        (DIM, int(np.clip(dim, -7, 3) * 10)), (SHINE, int(np.clip(shine, -3, 7) * 10)),
                        (G['releaseVolEnv'], int(1200 * np.log2(release / 0.6))),
                        (G['sampleID'], index[key, layer])])
    for i, (key, low, high) in enumerate(spans([k for k, _ in released])):
        if low <= 89:  # the top strings have no dampers
            zones.append([(G['keyRange'], low | min(high, 89) << 8), (ON_RELEASE, 1),
                          (RELEASE_DECAY, 70), (G['sampleID'], len(loaded) + i)])
    sf.write(out, name, credit, [[(G['instrument'], 0)]], [(name, zones)], samples)
    print(f'  {os.path.basename(out)}: {os.path.getsize(out) / 1e6:.1f} MB')


def find(pattern, regex, octave, order='nol'):
    """Files with their key and layer; `order` says which group is the note, octave and layer."""
    found = []
    for path in sorted(glob.glob(pattern)):
        m = re.search(regex, os.path.basename(path))
        if m:
            g = dict(zip(order, m.groups()))
            found.append((NAMES[g['n']] + 12 * (int(g['o']) + octave), g.get('l', ''), path))
    return found


def main():
    src, out, *only = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    zithers = os.path.join(src, 'VCSL/Chordophones/Zithers')
    ivy = 'Versilian Community Sample Library, Versilian Studios and Ivy Audio, CC0'

    def layered(files, names):
        return [(k, names.index(l), p) for k, l, p in files if l in names and 20 < k < 109]

    def thin(files, step):
        kept = []
        for f in sorted(files):
            if not kept or f[0] - kept[-1][0] >= step:
                kept.append(f)
        return kept

    salamander = find(f'{src}/SalamanderGrandPiano/Samples/*.flac', r'^([A-G]#?)(\d)v(\d+)\.', 1)
    strings = find(f'{src}/SalamanderGrandPiano/Samples/harmL*.flac', r'L([A-G]#?)(\d)\.', 1, 'no')
    steinway = find(f'{zithers}/Grand Piano, Steinway B/Sus/*.wav', r'Close_([A-G]#?)(-?\d)_vl(\d)', 1)
    steinway_off = find(f'{zithers}/Grand Piano, Steinway B/Rel/*vl3*.wav', r'Close_([A-G]#?)(-?\d)_', 1, 'no')
    kawai = find(f'{zithers}/Grand Piano, Kawai/Sustains/*.wav', r'sus_([A-G]#?)(-?\d)_v(\d)', 2)
    kawai_off = find(f'{zithers}/Grand Piano, Kawai/Releases/*v3*.wav', r'rel_([A-G]#?)(-?\d)_', 2, 'no')
    knight = find(f'{zithers}/Upright Piano, Knight/Sustains/*.wav', r'_vl(\d)_rr1_([A-G]#?)(-?\d)', 2, 'lno')
    knight_off = find(f'{zithers}/Upright Piano, Knight/Releases/*.wav', r'rr1_([A-G]#?)(-?\d)', 2, 'no')
    saloon = find(f'{src}/old-piano-FB/samples/*.flac', r'^([A-G]#?)(\d)\.', 1, 'no')

    def off(files, step=5):
        return [(k, p) for k, _, p in thin([f for f in files if 20 < f[0] < 92], step)]

    pianos = {
        'concert_grand': lambda path: build(
            'Concert Grand', 'Salamander Grand Piano V3 (Yamaha C5), Alexander Holm, CC BY 3.0',
            layered(salamander, ['3', '7', '10', '13', '16']), off(strings),
            [(1, 34), (35, 62), (63, 86), (87, 109), (110, 127)], path, width=0.75, length=0.92, presence=4.5),
        'golden_grand': lambda path: build(
            'Golden Grand', 'Steinway B. ' + ivy, layered(steinway, ['2', '3', '4']),
            off(steinway_off), [(1, 52), (53, 94), (95, 127)], path, width=0.8),
        'velvet_grand': lambda path: build(
            'Velvet Grand', 'Kawai grand. ' + ivy, layered(kawai, ['2', '3', '4']),
            off(kawai_off), [(1, 50), (51, 92), (93, 127)], path, width=0.8),
        'upright': lambda path: build(
            'Upright', 'Knight upright, Simon Dalzell. ' + ivy, layered(knight, ['1', '2']),
            off(knight_off), [(1, 66), (67, 127)], path, denoise=True, damper=3, dim=6, shine=3, width=0.8, presence=4),
        'felt': lambda path: build(
            'Felt Piano', 'Knight upright, Simon Dalzell. ' + ivy,
            [(k, 0, p) for k, l, p in knight if l == '1' and 20 < k < 109], off(knight_off),
            [(1, 127)], path, denoise=True, felt=True, damper=7, dim=4, shine=4, width=0.7),
        'saloon': lambda path: build(
            'Saloon Piano', 'Old Piano FB (Francis Bacon), Piotr Barcz and FreePats, CC0',
            thin([(k, 0, p) for k, _, p in saloon if 20 < k < 109], 2), off(knight_off),
            [(1, 127)], path, damper=2, dim=9, shine=2, cents=-10),
    }
    for name, make in pianos.items():
        if not only or name in only:
            print(name)
            make(os.path.join(out, name + '.sf3'))


if __name__ == '__main__':
    main()
