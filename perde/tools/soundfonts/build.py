#!/usr/bin/env python3
"""Builds the instruments in core-audio/src/main/assets/instruments from freely licensed sources.

    python3 build.py FluidR3_GM.sf2 MuseScore_General_Full.sf3 OUT_DIR

The acoustic pianos are made by pianos.py, plucked and struck instruments by world.py. Needs numpy and ffmpeg.
"""
import os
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
    fluid, muse, out = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    f = 'FluidR3 GM, Frank Wen, MIT'
    m = 'MuseScore General, S. Christian Collins, Frank Wen and others, MIT'
    jobs = [
        (muse, 0, 6, 'Harpsichord', m, 'harpsichord'),
        (muse, 0, 16, 'Jazz Organ', m, 'jazz_organ'), (muse, 0, 19, 'Church Organ', m, 'church_organ'),
        (muse, 0, 52, 'Choir', m, 'choir'),
        (fluid, 0, 89, 'Warm Pad', f, 'warm_pad'), (muse, 0, 10, 'Music Box', m, 'music_box'),
        (muse, 0, 8, 'Celesta', m, 'celesta'), (muse, 0, 15, 'Dulcimer', m, 'dulcimer'),
        (muse, 0, 21, 'Accordion', m, 'accordion'),
    ]
    for path, bank, program, name, credit, file in jobs:
        cut(path, bank, program, name, credit, os.path.join(out, file + '.sf3'), quality=3)
    for n in sorted(os.listdir(out)):
        print(f'  {n:24} {os.path.getsize(os.path.join(out, n)) // 1024} KB')


if __name__ == '__main__':
    main()
