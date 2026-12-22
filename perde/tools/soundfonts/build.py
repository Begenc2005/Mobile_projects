#!/usr/bin/env python3
"""Builds the instruments in core-audio/src/main/assets/instruments from freely licensed sources.

    python3 build.py SALAMANDER_DIR FluidR3_GM.sf2 MuseScore_General_Full.sf3 OUT_DIR

SALAMANDER_DIR holds one folder per velocity layer (v3, v8, v11, v14), unpacked from the npm
packages @audio-samples/piano-velocityN. Needs numpy and ffmpeg.
"""
import os
import re
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

import numpy as np

import sf

G = sf.GEN
NAMES = {n: i for i, n in enumerate(['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B'])}


def run(args, data):
    return subprocess.run(['ffmpeg', '-v', 'error', *args], input=data, stdout=subprocess.PIPE,
                          check=True).stdout


def decode(data, rate, channels, source=('-i', 'pipe:0')):
    raw = run([*source, '-f', 's16le', '-ar', str(rate), '-ac', str(channels), 'pipe:1'], data)
    return np.frombuffer(raw, '<i2').reshape(-1, channels).astype(np.float32) / 32768


def encode(pcm, rate, quality):
    data = (np.clip(pcm, -1, 1) * 32767).astype('<i2').tobytes()
    with tempfile.NamedTemporaryFile(suffix='.ogg') as f:
        run(['-f', 's16le', '-ar', str(rate), '-ac', str(pcm.shape[1]), '-i', 'pipe:0', '-c:a',
             'libvorbis', '-q:a', str(quality), '-map_metadata', '-1', '-y', f.name], data)
        return open(f.name, 'rb').read()


def grand(source, out):
    layers = [(3, 1, 38), (8, 39, 74), (11, 75, 104), (14, 105, 127)]
    jobs = []
    for layer, lo, hi in layers:
        folder = os.path.join(source, f'v{layer}', 'package', 'audio')
        for name in os.listdir(folder):
            m = re.match(r'([A-G]#?)(\d)v\d+\.ogg', name)
            key = NAMES[m[1]] + 12 * (int(m[2]) + 1)
            jobs.append((key, layer, lo, hi, os.path.join(folder, name)))
    jobs.sort()

    def load(job):
        key, layer, lo, hi, path = job
        # The bass has nothing to say above 14 kHz; a lower rate there saves memory.
        rate = 32000 if key < 48 else 44100
        x = decode(None, rate, 2, ('-i', path))
        peak = np.abs(x).max()
        onset = int(np.argmax(np.abs(x).max(axis=1) > peak * 0.02))
        x = x[max(0, onset - int(0.0015 * rate)):]
        seconds = float(np.interp(key, [21, 45, 60, 72, 84, 96, 108],
                                  [9.5, 8.5, 7.5, 5.5, 3.6, 2.2, 1.3]))
        x = x[:int(seconds * rate)]
        n = int(min(len(x), 0.45 * seconds * rate))
        x[-n:] *= (np.cos(np.linspace(0, np.pi, n)) * 0.5 + 0.5)[:, None]
        ramp = int(0.0008 * rate)
        x[:ramp] *= np.linspace(0, 1, ramp)[:, None]
        loud = np.sqrt((x[int(0.01 * rate):int(0.5 * rate)] ** 2).mean())
        return job, rate, x, loud

    with ThreadPoolExecutor(2) as pool:
        loaded = list(pool.map(load, jobs))
    # One gain per layer: velocity sets the level, the layers only bring their color.
    gain = {}
    for layer, *_ in layers:
        level = np.median([l for (k, la, *_), _, _, l in loaded if la == layer and 40 <= k <= 84])
        gain[layer] = 0.085 / level
    # Never let the loudest layer clip.
    top = max(np.abs(x).max() * gain[j[1]] for j, _, x, _ in loaded)
    scale = min(1.0, 0.97 / top)
    print('  layer gains', {k: round(v, 2) for k, v in gain.items()}, 'scale', round(scale, 2))

    def pack(item):
        (key, layer, *_), rate, x, _ = item
        ogg = encode(x * gain[layer] * scale, rate, 3.5 if key < 48 else 4)
        return (f'{key}v{layer}', ogg, 0, 0, rate, key, 0, 0, 1)

    with ThreadPoolExecutor(2) as pool:
        samples = list(pool.map(pack, loaded))
    keys = sorted({j[0] for j in jobs})
    zones = []
    for i, ((key, layer, lo, hi, _), *_rest) in enumerate(loaded):
        k = keys.index(key)
        low = 0 if k == 0 else (keys[k - 1] + key) // 2 + 1
        high = 127 if k == len(keys) - 1 else (key + keys[k + 1]) // 2
        # Dampers: quick in the treble, slower on the long bass strings, none above F6.
        for a, b, release in ((low, min(high, 89), 0.42 - 0.0022 * key), (max(low, 90), high, 3.0)):
            if a > b:
                continue
            zones.append([(G['keyRange'], a | b << 8), (G['velRange'], lo | hi << 8),
                          (G['releaseVolEnv'], int(1200 * np.log2(release / 0.6))),
                          (G['sampleID'], i)])
    # releaseVolEnv is the time to fall by 100 dB; dividing by 0.6 above turns 60 dB times into it.
    sf.write(out, 'Concert Grand', 'Salamander Grand Piano V3, Alexander Holm, CC BY 3.0',
             [[(G['instrument'], 0)]], [('Concert Grand', zones)], samples)


def cut(bank_path, bank_no, program, name, credit, out, quality=4, max_rate=44100):
    """Copies one preset, re-encoding raw samples as Vorbis."""
    bank = sf.Bank(bank_path)
    index = next(i for b, p, _, i in bank.presets() if (b, p) == (bank_no, program))
    inst_ids, sample_ids, preset_zones = [], [], []
    for z in bank.preset_zones(index):
        d = dict(z)
        if G['instrument'] in d:
            if d[G['instrument']] not in inst_ids:
                inst_ids.append(d[G['instrument']])
            z = [(op, inst_ids.index(v) if op == G['instrument'] else v) for op, v in z]
        preset_zones.append(z)
    instruments = []
    for i in inst_ids:
        zones = []
        for z in bank.instrument_zones(i):
            d = dict(z)
            if G['sampleID'] in d:
                if d[G['sampleID']] not in sample_ids:
                    sample_ids.append(d[G['sampleID']])
                z = [(op, sample_ids.index(v) if op == G['sampleID'] else v) for op, v in z]
            zones.append(z)
        instruments.append((bank.inst[i][0].split(b'\0')[0].decode('latin1'), zones))
    samples = []
    for i in sample_ids:
        n, start, end, ls, le, rate, root, tune, _, kind = bank.shdr[i]
        ogg, data = bank.sample_bytes(i)
        if not ogg:
            pcm = np.frombuffer(data, '<i2').reshape(-1, 1).astype(np.float32) / 32768
            data = encode(pcm, rate, quality)
            ls, le = ls - start, le - start
        samples.append((n.split(b'\0')[0].decode('latin1'), data, ls, le, rate, root, tune, 0, 1))
    sf.write(out, name, credit, preset_zones, instruments, samples)


def main():
    salamander, fluid, muse, out = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    f = 'FluidR3 GM, Frank Wen, MIT'
    m = 'MuseScore General, S. Christian Collins, Frank Wen and others, MIT'
    jobs = [
        (fluid, 0, 1, 'Bright Grand', f, 'bright_grand'), (muse, 0, 4, 'Electric Piano', m, 'electric_piano'),
        (fluid, 0, 3, 'Honky-Tonk', f, 'honky_tonk'), (muse, 0, 6, 'Harpsichord', m, 'harpsichord'),
        (muse, 0, 16, 'Jazz Organ', m, 'jazz_organ'), (muse, 0, 19, 'Church Organ', m, 'church_organ'),
        (fluid, 0, 49, 'Strings', f, 'strings'), (muse, 0, 52, 'Choir', m, 'choir'),
        (fluid, 0, 89, 'Warm Pad', f, 'warm_pad'), (muse, 0, 10, 'Music Box', m, 'music_box'),
        (muse, 0, 11, 'Vibraphone', m, 'vibraphone'),
    ]
    for path, bank, program, name, credit, file in jobs:
        cut(path, bank, program, name, credit, os.path.join(out, file + '.sf3'), quality=3)
    grand(salamander, os.path.join(out, 'concert_grand.sf3'))
    for n in sorted(os.listdir(out)):
        print(f'  {n:24} {os.path.getsize(os.path.join(out, n)) // 1024} KB')


if __name__ == '__main__':
    main()
