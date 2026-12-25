#!/usr/bin/env python3
"""Builds the recorded drum kit: four takes of every drum, on the keys drum * 4 + take.

    python3 drums.py SOURCES OUT_FILE

SOURCES holds MuldjordKit (muldjord.com, CC BY 4.0) in muldjordkit/ and a clone of VCSL (CC0).
"""
import glob
import re
import sys

import numpy as np
from scipy.signal import butter, sosfilt

import sf
from build import encode
from pianos import read

RATE = 44100


def level(x):
    """Loudness of the stroke itself, weighted roughly as the ear does."""
    y = sosfilt(butter(1, 200, 'high', fs=RATE, output='sos'), x[:int(0.12 * RATE)])
    return np.sqrt((y ** 2).mean() + 0.15 * (x[:int(0.12 * RATE)] ** 2).mean())


def stroke(path, seconds, crest, low=30.0):
    x = read(path, RATE).mean(axis=1)
    x = sosfilt(butter(2, low, 'high', fs=RATE, output='sos'), x)
    size = np.abs(x)
    onset = int(np.argmax(size > size.max() * 0.06))
    x = x[max(0, onset - int(0.0008 * RATE)):][:int(seconds * RATE)]
    ramp = int(0.0006 * RATE)
    x[:ramp] *= np.linspace(0, 1, ramp)
    n = int(len(x) * 0.5)
    x[-n:] *= np.cos(np.linspace(0, np.pi, n)) * 0.5 + 0.5
    # Round the peaks, as a studio would, until the stroke is as dense as wanted.
    x /= np.abs(x).max()
    drive = 1.0
    y = x
    while level(y) < crest and drive < 12:
        drive *= 1.12
        y = np.tanh(drive * x) / np.tanh(drive)
    return (y / np.abs(y).max() * 0.97).astype(np.float32)


def main():
    src, out = sys.argv[1:]

    def kit(folder, takes):
        files = sorted(glob.glob(f'{src}/muldjordkit/samples/{folder}/*.flac'),
                       key=lambda p: int(re.search(r'(\d+)-[^/]*$', p).group(1)))
        # The takes go from soft to loud; neighbours are equally strong but never the same.
        at = int(len(files) * takes)
        return files[at:at + 4]

    vcsl = src + '/VCSL/'
    beaten = vcsl + 'Membranophones/Struck Membranophones/Darbuka/Darbuka_'
    wood = vcsl + 'Idiophones/Struck Idiophones/'
    drums = [
        (kit('KdrumL', 0.72), 0.55, 0.15, 30),
        (kit('Snare1', 0.62), 0.60, 0.17, 90),
        (kit('HihatClosed', 0.55), 0.30, 0.12, 400),
        (kit('HihatOpen', 0.55), 1.00, 0.16, 400),
        (kit('RideR', 0.40), 2.20, 0.10, 250),
        ([f'{wood}Claps/Clap_rr{i}.wav' for i in (1, 2, 4, 6)], 0.40, 0.16, 300),
        ([f'{wood}Claves/Claves1_Hit_v3_rr1_Mid.wav'], 0.25, 0.14, 400),
        ([f'{wood}Shaker, Small/{n}.wav' for n in ('Mid_ShakerHighFaster_Down_rr1', 'Mid_ShakerHighFaster_Up_rr1',
                                                   'Mid_ShakerHighFaster_Down_rr2', 'Mid_ShakerHighFaster_Up_rr2')], 0.22, 0.12, 900),
        ([beaten + f'1_hit_vl{v}_rr{r}.wav' for v, r in ((2, 1), (2, 2))], 0.60, 0.17, 40),
        ([beaten + f'2_hit_vl{v}_rr{r}.wav' for v, r in ((2, 1), (2, 2))], 0.35, 0.16, 120),
    ]
    samples, zones = [], []
    for d, (paths, seconds, crest, low) in enumerate(drums):
        assert paths, d
        for t, path in enumerate(paths):
            x = stroke(path, seconds, crest, low)
            print(d, t, path.split('/')[-1], f'{level(x):.3f} {len(x) / RATE:.2f}s')
            key = d * 4 + t
            samples.append((f'd{d}t{t}', encode(np.stack([x], axis=1), RATE, 4), 0, 0, RATE, key, 0, 0, 1))
            zones.append([(43, key | key << 8), (58, key), (53, len(samples) - 1)])
    sf.write(out, 'Drums', 'MuldjordKit, muldjord.com, CC BY 4.0; VCSL, Versilian Studios, CC0',
             [[(41, 0)]], [('Drums', zones)], samples)


if __name__ == '__main__':
    main()
