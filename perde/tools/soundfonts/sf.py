"""Minimal SoundFont 2/3 reader and writer, enough to cut single instruments out of a GM bank."""
import struct

GEN = dict(startOffs=0, endOffs=1, startLoop=2, endLoop=3, startCoarse=4, modLfoToPitch=5,
           vibLfoToPitch=6, modEnvToPitch=7, cutoff=8, q=9, modLfoToFilter=10, modEnvToFilter=11,
           endCoarse=12, modLfoToVolume=13, chorus=15, reverb=16, pan=17, delayModLfo=21,
           freqModLfo=22, delayVibLfo=23, freqVibLfo=24, instrument=41, keyRange=43, velRange=44,
           delayVolEnv=33, attackVolEnv=34, holdVolEnv=35, decayVolEnv=36, sustainVolEnv=37,
           releaseVolEnv=38, attenuation=48, startLoopCoarse=45, coarseTune=51, fineTune=52,
           sampleID=53, sampleModes=54, scaleTuning=56, exclusiveClass=57, rootKey=58)
SF3_FLAG = 0x10


def _chunks(data, start, end):
    while start + 8 <= end:
        cid = data[start:start + 4]
        size = struct.unpack_from('<I', data, start + 4)[0]
        yield cid, start + 8, size
        start += 8 + size + (size & 1)


class Bank:
    def __init__(self, path):
        self.data = data = open(path, 'rb').read()
        assert data[:4] == b'RIFF' and data[8:12] == b'sfbk'
        self.t = {}
        for cid, at, size in _chunks(data, 12, len(data)):
            assert cid == b'LIST'
            for sub, sat, ssize in _chunks(data, at + 4, at + size):
                self.t[sub.decode()] = (sat, ssize)
        self.phdr = self._table('phdr', '<20sHHHIII')
        self.pbag = self._table('pbag', '<HH')
        self.pgen = self._table('pgen', '<HH')
        self.inst = self._table('inst', '<20sH')
        self.ibag = self._table('ibag', '<HH')
        self.igen = self._table('igen', '<HH')
        self.shdr = self._table('shdr', '<20sIIIIIBbHH')

    def _table(self, name, fmt):
        at, size = self.t[name]
        n = struct.calcsize(fmt)
        return [struct.unpack_from(fmt, self.data, at + i * n) for i in range(size // n)]

    def presets(self):
        return [(p[2], p[1], p[0].split(b'\0')[0].decode('latin1'), i)
                for i, p in enumerate(self.phdr[:-1])]

    def _zones(self, bags, gens, first, last):
        for b in range(first, last):
            yield [gens[g] for g in range(bags[b][0], bags[b + 1][0])]

    def preset_zones(self, index):
        return list(self._zones(self.pbag, self.pgen, self.phdr[index][3], self.phdr[index + 1][3]))

    def instrument_zones(self, index):
        return list(self._zones(self.ibag, self.igen, self.inst[index][1], self.inst[index + 1][1]))

    def sample_bytes(self, i):
        """(is_ogg, bytes) of one sample."""
        s = self.shdr[i]
        at = self.t['smpl'][0]
        if s[9] & SF3_FLAG:
            return True, self.data[at + s[1]:at + s[2]]
        return False, self.data[at + 2 * s[1]:at + 2 * s[2]]


def _pad(b):
    return b + b'\0' * (len(b) & 1)


def _chunk(cid, body):
    return cid + struct.pack('<I', len(body)) + _pad(body)


def write(path, name, copyright_text, preset_zones, instruments, samples):
    """instruments: [(name, zones)]; samples: [(name, ogg, loop_start, loop_end, rate, root, tune,
    link, type)]. Zones are lists of (generator, amount) in SoundFont order."""
    smpl, shdr = b'', b''
    for n, ogg, ls, le, rate, root, tune, link, kind in samples:
        start = len(smpl)
        smpl += ogg
        shdr += struct.pack('<20sIIIIIBbHH', n.encode('latin1')[:19], start, len(smpl), ls, le,
                            rate, root, tune, link, kind | SF3_FLAG)
    shdr += struct.pack('<20sIIIIIBbHH', b'EOS', 0, 0, 0, 0, 0, 0, 0, 0, 0)

    def bags(groups):
        bag, gen, starts = b'', b'', []
        count = gens = 0
        for zones in groups:
            starts.append(count)
            for z in zones:
                bag += struct.pack('<HH', gens, 0)
                for op, amount in z:
                    gen += struct.pack('<HH', op, amount & 0xFFFF)
                gens += len(z)
                count += 1
        starts.append(count)
        return bag + struct.pack('<HH', gens, 0), gen + struct.pack('<HH', 0, 0), starts

    pbag, pgen, pstart = bags([preset_zones])
    ibag, igen, istart = bags([z for _, z in instruments])
    phdr = struct.pack('<20sHHHIII', name.encode()[:19], 0, 0, 0, 0, 0, 0)
    phdr += struct.pack('<20sHHHIII', b'EOP', 0, 0, pstart[1], 0, 0, 0)
    inst = b''.join(struct.pack('<20sH', n.encode('latin1')[:19], istart[i])
                    for i, (n, _) in enumerate(instruments))
    inst += struct.pack('<20sH', b'EOI', istart[-1])
    mod = b'\0' * 10
    info = b'INFO' + _chunk(b'ifil', struct.pack('<HH', 3, 1)) + _chunk(b'isng', b'EMU8000\0') \
        + _chunk(b'INAM', name.encode() + b'\0') + _chunk(b'ICOP', copyright_text.encode() + b'\0')
    pdta = b'pdta' + b''.join(_chunk(c, b) for c, b in [
        (b'phdr', phdr), (b'pbag', pbag), (b'pmod', mod), (b'pgen', pgen), (b'inst', inst),
        (b'ibag', ibag), (b'imod', mod), (b'igen', igen), (b'shdr', shdr)])
    body = b'sfbk' + _chunk(b'LIST', info) + _chunk(b'LIST', b'sdta' + _chunk(b'smpl', smpl)) \
        + _chunk(b'LIST', pdta)
    open(path, 'wb').write(b'RIFF' + struct.pack('<I', len(body)) + body)
