#!/usr/bin/env python3
"""Turns engraved scores into performances for the song library.

    python3 perform.py MUTOPIA_FILES OUT_DIR

A score rendered by notation software is as flat as a music box: every note equally loud, no pedal,
no breath. This script plays it the way a pianist reads it. The melody sings over the
accompaniment, phrases swell and fall, the pedal follows the harmony, the tempo leans a little and
the last bars slow down. It also reduces ensemble scores to what two hands can hold.
"""
import glob
import math
import os
import random
import re
import sys

import mido

from pieces import pieces

TPQ = 480


def load(path):
    """Notes per track as [start, end, pitch, velocity] in quarter notes, tempi and meters."""
    mid = mido.MidiFile(path)
    tracks, tempi, meters = [], [], []
    for track in mid.tracks:
        at, open_, notes = 0, {}, []
        for m in track:
            at += m.time
            t = at / mid.ticks_per_beat
            if m.type == 'note_on' and m.velocity > 0:
                open_.setdefault(m.note, []).append((t, m.velocity))
            elif m.type in ('note_off', 'note_on'):
                if open_.get(m.note):
                    start, v = open_[m.note].pop(0)
                    if t > start and 21 <= m.note <= 108:
                        notes.append([start, t, m.note, v])
            elif m.type == 'set_tempo':
                tempi.append((t, mido.tempo2bpm(m.tempo)))
            elif m.type == 'time_signature':
                meters.append((t, m.numerator, m.denominator))
        tracks.append(sorted(notes))
    return tracks, sorted(tempi) or [(0, 120)], sorted(meters) or [(0, 4, 4)]


def hands(tracks, how):
    used = [t for t in tracks if t]
    if how == '1':  # a single staff: tunes above, bass below
        notes = used[0]
        return [n for n in notes if n[2] >= 60], [n for n in notes if n[2] < 60]
    if how and how != '*':
        r, l = (re.search(k + r'([\d,]+)', how)[1].split(',') for k in 'RL')
        pick = lambda ids: sorted(n for i in ids for n in used[int(i) - 1])
        return hold(pick(r), True), hold(pick(l), False)
    if len(used) == 2 and not how:
        a, b = used
        mean = lambda t: sum(n[2] for n in t) / len(t)
        return (a, b) if mean(a) >= mean(b) else (b, a)
    right, left = [], []
    for t in used:
        (right if sum(n[2] for n in t) / len(t) >= 57 else left).extend(t)
    return hold(sorted(right), True, 14, 5), hold(sorted(left), False, 14, 5)


def hold(notes, top, span=12, most=3):
    """Keeps what one hand can reach: the outer voice first, then its closest companions."""
    kept = []
    groups = {}
    for n in notes:
        groups.setdefault(round(n[0] * 24), []).append(n)
    for _, group in sorted(groups.items()):
        seen, unique = set(), []
        for n in sorted(group, key=lambda n: -n[2] if top else n[2]):
            if n[2] not in seen:
                seen.add(n[2])
                unique.append(n)
        lead = unique[0]
        near = [n for n in unique[1:] if abs(n[2] - lead[2]) <= span][:most - 1]
        kept += [lead] + near
    return sorted(kept)


def tidy(right, left):
    """One hand per key at a time, and air between repeated notes."""
    marked = sorted([n + ['R'] for n in right] + [n + ['L'] for n in left],
                    key=lambda n: (n[0], n[4] != 'R'))
    last, out = {}, []
    for n in marked:
        old = last.get(n[2])
        if old and abs(old[0] - n[0]) < 0.03:
            old[1] = max(old[1], n[1])
            continue
        if old and old[1] > n[0] - 0.04:
            old[1] = max(old[0] + 0.05, n[0] - 0.04)
        last[n[2]] = n
        out.append(n)
    return out


def bar_starts(meters, notes, end):
    """Bar lines; a single meter may start with an upbeat, which is found by where the basses fall."""
    starts = []
    if len(meters) == 1:
        _, num, den = meters[0]
        bar = 4 * num / den
        # Basses fall on the first beat, long notes start on it, chords fill the weak beats.
        onset = {}
        for start, stop, pitch, _, hand in notes:
            k = round(start * 8) / 8
            low, long_ = onset.get(k, (200, 0))
            onset[k] = min(low, pitch), max(long_, stop - start)
        offset, best = 0, -1
        for i in range(int(round(bar * 2))):
            at = i / 2
            hits = [v for k, v in onset.items() if abs((k - at) / bar - round((k - at) / bar)) < 0.01]
            score = sum(max(0, 76 - low) / 12 + min(long_, 3) * 0.5 for low, long_ in hits)
            if score > best * (1.08 if i else 1):
                best, offset = score, at
        t = offset
        while t < end:
            starts.append(t)
            t += bar
        return starts, bar, offset, (num, den)
    for i, (t, num, den) in enumerate(meters):
        stop = meters[i + 1][0] if i + 1 < len(meters) else end
        while t < stop - 0.01:
            starts.append(t)
            t += 4 * num / den
    return starts, 4 * meters[0][1] / meters[0][2], 0, meters[0][1:]


def perform(p, tracks, tempi, meters):
    random.seed(p['id'])
    right, left = hands(tracks, p['hands'])
    notes = tidy(right, left)
    end = max(n[1] for n in notes)
    bars, bar, offset, meter = bar_starts(meters, notes, end)
    written = {n[3] for n in notes}
    romantic = {'r': 1.0, 'c': 0.5, 'd': 0.15}[p['style']]

    # Loudness: a slow arch that follows the height and density of the melody.
    tops = sorted((n[0], n[2]) for n in notes if n[4] == 'R') or [(0, 72)]
    middle = sum(t[1] for t in tops) / len(tops)

    def arch(t, reach=2.0):
        near = [(math.exp(-((x - t) / (bar * reach)) ** 2), y) for x, y in tops
                if abs(x - t) < bar * reach * 2.2]
        w = sum(a for a, _ in near)
        height = (sum(a * y for a, y in near) / w - middle) / 12 if w else 0
        return max(-1.0, min(1.0, height)), w

    arches = {}
    mean_velocity = sum(n[3] for n in notes) / len(notes)
    onsets = {}
    for n in notes:
        onsets.setdefault((round(n[0] * 16), n[4]), []).append(n)
    is_bar = {round(b * 16) for b in bars}
    for (tick, hand), chord in onsets.items():
        t = chord[0][0]
        if tick not in arches:
            arches[tick] = arch(t)[0]
        if len(written) > 8:  # the engraver wrote dynamics: keep their shape
            base = 0.56 + 0.30 * (sum(n[3] for n in chord) / len(chord) - mean_velocity) / 40
        else:
            base = 0.55 + 0.13 * arches[tick]
        beat = 0.05 if tick in is_bar else 0.02 if tick % 16 == 0 else -0.01
        lead = max(n[2] for n in chord) if hand == 'R' else min(n[2] for n in chord)
        for n in chord:
            v = base + beat + random.uniform(-0.018, 0.018)
            if hand == 'R':
                v += 0.09 if n[2] == lead else -0.10
            else:
                v += (-0.05 if tick in is_bar else -0.12) - (0.03 if n[2] != lead else 0)
            n[3] = max(18, min(118, int(v * 127)))

    # Tempo: what the score says, leaning a little within four-bar phrases, settling at the end.
    def score_bpm(t):
        return [b for at, b in tempi if at <= t + 1e-6][-1] if tempi[0][0] <= t + 1e-6 else tempi[0][1]

    tempo = []
    steps = int(end * 2) + 2
    for i in range(steps):
        t = i / 2
        phrase = ((t - offset) / (bar * 4)) % 1.0
        lean = 1 + romantic * (0.035 * math.sin(math.pi * phrase) - 0.045 * max(0, phrase - 0.86) / 0.14)
        close = min(1.0, max(0.0, (t - (end - min(bar * 1.6, 6))) / min(bar * 1.6, 6)))
        lean *= 1 - close * (0.34 if p['style'] == 'r' else 0.2 if p['style'] == 'c' else 0.08)
        tempo.append((t, max(16, score_bpm(t) * p['pace'] * lean)))

    # Pedal: down through each harmony, changed where a new bass arrives on a beat.
    pedal = []
    if p['style'] != 'd':
        basses = {}
        for n in notes:
            if n[4] == 'L' and abs(n[0] * 2 - round(n[0] * 2)) < 0.02:
                basses[n[0]] = min(n[2], basses.get(n[0], 200))
        last_pitch, last_change = None, -9
        changes = []
        for t in sorted(set(bars) | set(basses)):
            low = basses.get(t)
            new_bass = low is not None and low < 55 and last_pitch is not None and \
                low % 12 != last_pitch % 12 and low <= last_pitch + 5 and t - last_change >= bar / 4
            if round(t * 16) in is_bar or (new_bass and t - last_change >= min(1.0, bar / 3)):
                changes.append(t)
                last_change, last_pitch = t, low if low is not None else last_pitch
        for t, following in zip(changes, changes[1:] + [end]):
            pedal.append((t + 0.06, True))
            # Classical pieces breathe: the pedal only colours the first half of the harmony.
            up = following - 0.03 if p['style'] == 'r' else t + (following - t) * 0.55
            pedal.append((up, False))
    return notes, tempo, pedal, bars, offset, meter, meters


def write(path, title, notes, tempo, pedal, offset, meter, meters):
    mid = mido.MidiFile(type=1, ticks_per_beat=TPQ)

    def track(events, name):
        t = mido.MidiTrack()
        mid.tracks.append(t)
        t.append(mido.MetaMessage('track_name', name=name.encode('ascii', 'ignore').decode(), time=0))
        now = 0
        for at, _, message in sorted(events, key=lambda e: (e[0], e[1])):
            tick = max(now, round(at * TPQ))
            t.append(message.copy(time=tick - now))
            now = tick
        t.append(mido.MetaMessage('end_of_track', time=0))

    head = [(t, 1, mido.MetaMessage('set_tempo', tempo=mido.bpm2tempo(b))) for t, b in tempo]
    sign = lambda n, d: mido.MetaMessage('time_signature', numerator=n, denominator=d)
    if len(meters) > 1:
        head += [(t, 0, sign(n, d)) for t, n, d in meters]
    elif offset:
        head += [(0, 0, sign(int(offset * 2), 8)), (offset, 0, sign(*meter))]
    else:
        head += [(0, 0, sign(*meter))]
    track(head, title)
    for hand, name in (('R', 'Right'), ('L', 'Left')):
        events = []
        for start, stop, pitch, v, h in notes:
            if h == hand:
                events.append((start, 2, mido.Message('note_on', note=pitch, velocity=v)))
                events.append((stop, 0, mido.Message('note_off', note=pitch, velocity=0)))
        if hand == 'R':
            events += [(t, 1, mido.Message('control_change', control=64, value=127 if d else 0))
                       for t, d in pedal]
        track(events, name)
    mid.save(path)
    return mid.length


def find(folder, p):
    base = os.path.join(folder, p['path'].replace('/', '~'))
    files = glob.glob(glob.escape(base) + '~~*.mid') + \
        glob.glob(glob.escape(base) + '~~*.d/**/*.mid', recursive=True)
    if p['file']:
        files = [f for f in files if os.path.basename(f).split('~~')[-1] == p['file'] + '.mid']
    assert len(files) == 1, (p['id'], files)
    rdf = open(glob.glob(glob.escape(base) + '~~*.rdf')[0], errors='ignore').read()
    get = lambda k: (re.search(rf'<mp:{k}>(.*?)<', rdf) or [0, ''])[1].strip()
    return files[0], get('licence'), get('maintainer')


def main():
    folder, out = sys.argv[1:]
    os.makedirs(out, exist_ok=True)
    index, credits = [], []
    for p in pieces():
        path, licence, engraver = find(folder, p)
        tracks, tempi, meters = load(path)
        notes, tempo, pedal, bars, offset, meter, meters = perform(p, tracks, tempi, meters)
        length = write(os.path.join(out, p['id'] + '.mid'), p['title'], notes, tempo, pedal, offset,
                       meter, meters)
        most = lambda h: max(sum(1 for m in notes if m[4] == h and m[0] <= n[0] < m[1])
                             for n in notes[::3] if n[4] == h)
        print(f"{p['id']:22} {int(length // 60)}:{int(length % 60):02d}  {len(notes):5} notes  hands "
              f"{most('R')}/{most('L')}  bar {meter[0]}/{meter[1]} upbeat {offset}")
        index.append('\t'.join([p['id'], str(p['level']), p['title'], p['title_tr'], p['composer'],
                                str(round(length))]))
        credits.append((p['title'], p['composer'], engraver, licence))
    open(os.path.join(out, 'index.tsv'), 'w').write('\n'.join(index) + '\n')
    with open(os.path.join(out, '..', '..', '..', '..', '..', 'licenses', 'SCORES.md')
              if os.path.isdir(os.path.join(out, '..', '..', '..', '..', '..', 'licenses'))
              else os.path.join(out, 'SCORES.md'), 'w') as f:
        f.write('# Scores\n\nThe music itself is in the public domain. These editions were typeset by '
                'volunteers of the\n[Mutopia Project](https://www.mutopiaproject.org) and turned into '
                'performances by `tools/songs/perform.py`\n(dynamics, pedal, tempo and, where needed, a '
                'reduction for two hands). Files derived from\nShareAlike editions stay under the same '
                'licence.\n\n| Piece | Composer | Typeset by | Licence |\n| --- | --- | --- | --- |\n')
        for row in credits:
            f.write('| ' + ' | '.join(row) + ' |\n')


if __name__ == '__main__':
    main()
