#include "instrument.h"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <map>
#include <thread>

#include "third_party/vorbis_decoder.h"

namespace perde {

namespace {

constexpr int kGuardFrames = 4;  // lets the interpolator read past the last frame
constexpr float kFullRateSeconds = 2.2f;

enum Gen : int {
    kStartOffset = 0, kEndOffset = 1, kLoopStartOffset = 2, kLoopEndOffset = 3,
    kStartCoarse = 4, kModLfoToPitch = 5, kVibLfoToPitch = 6, kModEnvToPitch = 7, kCutoff = 8,
    kResonance = 9, kModLfoToFilter = 10, kModEnvToFilter = 11, kEndCoarse = 12,
    kModLfoToVolume = 13, kOnRelease = 14, kPan = 17, kDim = 18, kShine = 19, kReleaseDecay = 20, kDelayModLfo = 21, kFreqModLfo = 22, kDelayVibLfo = 23,
    kFreqVibLfo = 24, kDelayModEnv = 25, kAttackModEnv = 26, kHoldModEnv = 27, kDecayModEnv = 28,
    kSustainModEnv = 29, kReleaseModEnv = 30, kDelayVolEnv = 33, kAttackVolEnv = 34,
    kHoldVolEnv = 35, kDecayVolEnv = 36, kSustainVolEnv = 37, kReleaseVolEnv = 38,
    kInstrumentId = 41, kKeyRange = 43, kVelRange = 44, kLoopStartCoarse = 45, kAttenuation = 48,
    kLoopEndCoarse = 50, kCoarseTune = 51, kFineTune = 52, kSampleId = 53, kSampleModes = 54,
    kScaleTuning = 56, kRootKey = 58, kGenCount = 61,
};

/** Little-endian reads that can never leave the file, however broken it is. */
class Reader {
public:
    Reader(const uint8_t* data, size_t size) : mData(data), mSize(size) {}
    uint16_t u16(size_t at) const {
        return at + 2 <= mSize ? static_cast<uint16_t>(mData[at] | (mData[at + 1] << 8)) : 0;
    }
    uint32_t u32(size_t at) const {
        return static_cast<uint32_t>(u16(at)) | (static_cast<uint32_t>(u16(at + 2)) << 16);
    }
    uint8_t u8(size_t at) const { return at < mSize ? mData[at] : 0; }
    bool is(size_t at, const char* id) const {
        return at + 4 <= mSize && std::memcmp(mData + at, id, 4) == 0;
    }
    std::string text(size_t at, size_t length) const {
        std::string s;
        for (size_t i = 0; i < length && u8(at + i) != 0; ++i) {
            const char c = static_cast<char>(u8(at + i));
            s.push_back(c >= 32 && c < 127 ? c : ' ');
        }
        return s;
    }
    size_t size() const { return mSize; }
    const uint8_t* data() const { return mData; }

private:
    const uint8_t* mData;
    size_t mSize;
};

struct Range {
    size_t at{0};
    size_t size{0};
    size_t count(size_t record) const { return size / record; }
};

struct GenSet {
    std::array<int, kGenCount> value{};
    std::array<bool, kGenCount> set{};
    int keyLow{0}, keyHigh{127}, velLow{0}, velHigh{127};

    void read(const Reader& r, size_t at) {
        const int op = r.u16(at);
        const uint16_t amount = r.u16(at + 2);
        if (op == kKeyRange) {
            keyLow = amount & 0xFF;
            keyHigh = amount >> 8;
        } else if (op == kVelRange) {
            velLow = amount & 0xFF;
            velHigh = amount >> 8;
        } else if (op < kGenCount) {
            value[static_cast<size_t>(op)] = static_cast<int16_t>(amount);
            set[static_cast<size_t>(op)] = true;
        }
    }
    int get(int op, int fallback) const {
        const auto i = static_cast<size_t>(op);
        return set[i] ? value[i] : fallback;
    }
};

float seconds(int timecents) {
    return std::exp2(static_cast<float>(std::clamp(timecents, -16000, 8000)) / 1200.0f);
}
float decibels(float db) { return std::pow(10.0f, db / 20.0f); }

/**
 * Moves everything after the first seconds into Sample::tail at half the rate. A symmetric
 * half-band filter keeps it in phase with the original, so the hand-over cannot be heard.
 */
void halveTail(Sample& s) {
    const auto split = static_cast<uint32_t>(kFullRateSeconds * s.rate);
    if (s.frames < split + 2 * Sample::kBlend + static_cast<uint32_t>(s.rate)) return;
    constexpr int kReach = 19;
    std::array<float, kReach + 1> taps{};
    float sum = 0.5f;
    taps[0] = 0.5f;
    for (int i = 1; i <= kReach; i += 2) {
        const float x = 3.14159265f * static_cast<float>(i);
        const float window = 0.5f + 0.5f * std::cos(x / static_cast<float>(kReach + 1));
        taps[static_cast<size_t>(i)] = std::sin(x * 0.5f) / x * window;
        sum += 2.0f * taps[static_cast<size_t>(i)];
    }
    for (float& t : taps) t /= sum;
    const auto channels = static_cast<uint32_t>(s.channels);
    const uint32_t frames = (s.frames - split) / 2;
    s.tail.assign(static_cast<size_t>((frames + kGuardFrames) * channels), 0);
    for (uint32_t f = 0; f < frames; ++f) {
        const uint32_t centre = split + 2 * f;
        for (uint32_t c = 0; c < channels; ++c) {
            float y = taps[0] * s.pcm[centre * channels + c];
            for (uint32_t i = 1; i <= kReach; i += 2) {
                const float after = centre + i < s.frames ? s.pcm[(centre + i) * channels + c] : 0;
                y += taps[i] * (s.pcm[(centre - i) * channels + c] + after);
            }
            s.tail[f * channels + c] =
                    static_cast<int16_t>(std::lrint(std::clamp(y, -32768.0f, 32767.0f)));
        }
    }
    s.split = split;
    s.pcm.resize(static_cast<size_t>((split + Sample::kBlend + kGuardFrames) * channels));
}

}  // namespace

std::unique_ptr<Instrument> Instrument::parse(const uint8_t* data, size_t size, int presetIndex,
                                              std::string& error, bool allowVorbis) {
    const Reader r(data, size);
    if (!r.is(0, "RIFF") || !r.is(8, "sfbk")) {
        error = "not a SoundFont";
        return nullptr;
    }
    std::map<std::string, Range> chunks;
    for (size_t at = 12; at + 8 <= size;) {
        const size_t length = r.u32(at + 4);
        if (r.is(at, "LIST")) {
            const size_t end = std::min(size, at + 8 + length);
            for (size_t sub = at + 12; sub + 8 <= end;) {
                const size_t n = r.u32(sub + 4);
                if (sub + 8 + n > size) break;
                chunks[r.text(sub, 4)] = {sub + 8, n};
                sub += 8 + n + (n & 1);
            }
        }
        at += 8 + length + (length & 1);
    }
    const Range phdr = chunks["phdr"], pbag = chunks["pbag"], pgen = chunks["pgen"];
    const Range inst = chunks["inst"], ibag = chunks["ibag"], igen = chunks["igen"];
    const Range shdr = chunks["shdr"], smpl = chunks["smpl"];
    if (phdr.count(38) < 2 || inst.count(22) < 2 || shdr.count(46) < 2 || smpl.size == 0) {
        error = "SoundFont has no presets";
        return nullptr;
    }

    auto result = std::make_unique<Instrument>();
    for (size_t i = 0; i + 1 < phdr.count(38); ++i) {
        result->mPresetNames.push_back(r.text(phdr.at + i * 38, 20));
    }
    const auto preset = static_cast<size_t>(
            std::clamp(presetIndex, 0, static_cast<int>(phdr.count(38)) - 2));

    // Large real soundfonts stay far below this; damaged tables can ask for billions of steps.
    int budget = 3'000'000;
    const auto readZone = [&r, &budget](const Range& bag, const Range& gen, size_t index,
                                        GenSet& g) {
        if (--budget < 0 || index + 1 >= bag.count(4)) return;
        const size_t first = r.u16(bag.at + index * 4);
        const size_t last = std::min<size_t>(r.u16(bag.at + (index + 1) * 4), gen.count(4));
        for (size_t i = first; i < last && --budget > 0; ++i) g.read(r, gen.at + i * 4);
    };

    std::map<int, int> sampleIndex;
    const auto addSample = [&](int id, int key, int rank, bool looped) -> int {
        if (id < 0 || static_cast<size_t>(id) + 1 >= shdr.count(46)) return -1;
        const auto known = sampleIndex.find(id);
        if (known != sampleIndex.end()) {
            result->mSources[static_cast<size_t>(known->second)].looped |= looped;
            return known->second;
        }
        const size_t h = shdr.at + static_cast<size_t>(id) * 46;
        const size_t start = r.u32(h + 20);
        const size_t end = r.u32(h + 24);
        const bool vorbis = (r.u16(h + 44) & 0x10) != 0;
        const size_t unit = vorbis ? 1 : 2;
        if (end <= start || end * unit > smpl.size || (vorbis && !allowVorbis)) return -1;
        Source source;
        source.data = data + smpl.at + start * unit;
        source.size = (end - start) * unit;
        source.vorbis = vorbis;
        source.headerRate = static_cast<float>(std::clamp<uint32_t>(r.u32(h + 36), 4000, 192000));
        source.key = key;
        source.rank = rank;
        source.looped = looped;
        result->mSources.push_back(source);
        result->mSamples.push_back(std::make_unique<Sample>());
        const int index = static_cast<int>(result->mSamples.size()) - 1;
        sampleIndex[id] = index;
        return index;
    };

    const size_t pFirst = r.u16(phdr.at + preset * 38 + 24);
    const size_t pLast = r.u16(phdr.at + (preset + 1) * 38 + 24);
    GenSet presetGlobal;
    for (size_t p = pFirst; p < pLast && budget > 0; ++p) {
        GenSet pz = presetGlobal;
        readZone(pbag, pgen, p, pz);
        if (!pz.set[kInstrumentId]) {
            if (p == pFirst) presetGlobal = pz;
            continue;
        }
        const auto id = static_cast<size_t>(static_cast<uint16_t>(pz.value[kInstrumentId]));
        if (id + 1 >= inst.count(22)) continue;
        const size_t iFirst = r.u16(inst.at + id * 22 + 20);
        const size_t iLast = r.u16(inst.at + (id + 1) * 22 + 20);
        GenSet instGlobal;
        for (size_t i = iFirst; i < iLast && budget > 0; ++i) {
            GenSet iz = instGlobal;
            readZone(ibag, igen, i, iz);
            if (!iz.set[kSampleId]) {
                if (i == iFirst) instGlobal = iz;
                continue;
            }
            Zone z;
            z.keyLow = std::max(pz.keyLow, iz.keyLow);
            z.keyHigh = std::min(pz.keyHigh, iz.keyHigh);
            z.velocityLow = std::max(pz.velLow, iz.velLow);
            z.velocityHigh = std::min(pz.velHigh, iz.velHigh);
            if (z.keyLow > z.keyHigh || z.velocityLow > z.velocityHigh) continue;
            const auto sampleId = static_cast<uint16_t>(iz.value[kSampleId]);
            const int mode = iz.get(kSampleModes, 0) & 3;
            z.onRelease = iz.get(kOnRelease, 0) == 1;
            // The layer of an ordinary touch comes first, so the whole keyboard plays at once.
            const bool usual = z.velocityLow <= 80 && z.velocityHigh >= 80;
            z.sample = addSample(sampleId, (z.keyLow + z.keyHigh) / 2,
                                 z.onRelease ? 2 : usual ? 0 : 1, mode == 1 || mode == 3);
            if (z.sample < 0) continue;

            // Preset values are offsets on top of the instrument's.
            const auto sum = [&](int op, int fallback) {
                return iz.get(op, fallback) + pz.get(op, 0);
            };
            const size_t h = shdr.at + static_cast<size_t>(sampleId) * 46;
            const uint32_t headerStart = r.u32(h + 20);
            const bool vorbis = (r.u16(h + 44) & 0x10) != 0;
            // SF2 loop points are absolute, SF3 ones are relative to the sample.
            const uint32_t base = vorbis ? 0 : headerStart;
            const auto offset = [&](uint32_t value, int fine, int coarse) {
                const int64_t v = static_cast<int64_t>(value) - base + iz.get(fine, 0) +
                                  32768LL * iz.get(coarse, 0);
                return static_cast<uint32_t>(std::max<int64_t>(0, v));
            };
            z.start = static_cast<uint32_t>(
                    std::max(0, iz.get(kStartOffset, 0) + 32768 * iz.get(kStartCoarse, 0)));
            z.end = static_cast<uint32_t>(
                    std::max(0, -(iz.get(kEndOffset, 0) + 32768 * iz.get(kEndCoarse, 0))));
            z.loopStart = offset(r.u32(h + 28), kLoopStartOffset, kLoopStartCoarse);
            z.loopEnd = offset(r.u32(h + 32), kLoopEndOffset, kLoopEndCoarse);
            z.loops = (mode == 1 || mode == 3) && z.loopEnd > z.loopStart + 8;
            z.loopsUntilRelease = mode == 3;

            const int headerRoot = r.u8(h + 40);
            const int root = iz.get(kRootKey, headerRoot > 127 ? 60 : headerRoot);
            const auto correction = static_cast<int8_t>(r.u8(h + 41));
            z.centsPerKey = static_cast<float>(sum(kScaleTuning, 100));
            // Expressed so that pitch(key) = key * centsPerKey - rootCents stays exact at the root.
            z.rootCents = static_cast<float>(root) * z.centsPerKey -
                          static_cast<float>(sum(kCoarseTune, 0) * 100 + sum(kFineTune, 0)) -
                          static_cast<float>(correction);
            // Attenuation counts at 0.4 of its written value, as on the hardware the format
            // comes from; every soundfont is balanced for that.
            z.gain = decibels(-0.04f * static_cast<float>(std::max(0, sum(kAttenuation, 0))));
            z.pan = std::clamp(static_cast<float>(sum(kPan, 0)) / 500.0f, -1.0f, 1.0f);

            z.delay = seconds(sum(kDelayVolEnv, -12000));
            z.attack = seconds(sum(kAttackVolEnv, -12000));
            z.hold = seconds(sum(kHoldVolEnv, -12000));
            z.decay = seconds(sum(kDecayVolEnv, -12000));
            z.sustain = decibels(
                    -0.1f * static_cast<float>(std::clamp(sum(kSustainVolEnv, 0), 0, 1440)));
            z.release = seconds(sum(kReleaseVolEnv, -12000));
            z.modDelay = seconds(sum(kDelayModEnv, -12000));
            z.modAttack = seconds(sum(kAttackModEnv, -12000));
            z.modHold = seconds(sum(kHoldModEnv, -12000));
            z.modDecay = seconds(sum(kDecayModEnv, -12000));
            z.modSustain =
                    1.0f - static_cast<float>(std::clamp(sum(kSustainModEnv, 0), 0, 1000)) / 1000.0f;
            z.modRelease = seconds(sum(kReleaseModEnv, -12000));
            z.modToPitch = static_cast<float>(sum(kModEnvToPitch, 0));
            z.modToFilter = static_cast<float>(sum(kModEnvToFilter, 0));
            z.lfoDelay = seconds(sum(kDelayModLfo, -12000));
            z.lfoHz = 8.176f * seconds(sum(kFreqModLfo, 0));
            z.lfoToPitch = static_cast<float>(sum(kModLfoToPitch, 0));
            z.lfoToFilter = static_cast<float>(sum(kModLfoToFilter, 0));
            z.lfoToVolume = 0.1f * static_cast<float>(sum(kModLfoToVolume, 0));
            z.vibratoDelay = seconds(sum(kDelayVibLfo, -12000));
            z.vibratoHz = 8.176f * seconds(sum(kFreqVibLfo, 0));
            z.vibratoToPitch = static_cast<float>(sum(kVibLfoToPitch, 0));
            z.cutoffCents = std::clamp(static_cast<float>(sum(kCutoff, 13500)), 1500.0f, 13500.0f);
            z.resonanceDb = 0.1f * static_cast<float>(std::clamp(sum(kResonance, 0), 0, 960));
            z.dimDb = 0.1f * static_cast<float>(std::clamp(iz.get(kDim, 0), -240, 240));
            z.shineDb = 0.1f * static_cast<float>(std::clamp(iz.get(kShine, 0), -240, 240));
            z.releaseDecay =
                    0.1f * static_cast<float>(std::clamp(iz.get(kReleaseDecay, 0), 0, 600));
            result->mZones.push_back(z);
        }
    }
    if (result->mZones.empty()) {
        error = "preset has no playable zones";
        return nullptr;
    }
    return result;
}

void Instrument::decode(size_t index) {
    const Source& source = mSources[index];
    Sample& sample = *mSamples[index];
    if (source.vorbis) {
        int rate = 0;
        if (!decodeVorbis(source.data, static_cast<int>(source.size), sample.pcm, sample.channels,
                          rate)) {
            return;
        }
        sample.rate = static_cast<float>(rate);
    } else {
        sample.pcm.resize(source.size / 2);
        for (size_t i = 0; i < sample.pcm.size(); ++i) {
            sample.pcm[i] = static_cast<int16_t>(source.data[2 * i] | (source.data[2 * i + 1] << 8));
        }
        sample.channels = 1;
        sample.rate = source.headerRate;
    }
    sample.frames = static_cast<uint32_t>(sample.pcm.size() / static_cast<size_t>(sample.channels));
    if (sample.frames < 16) return;
    if (!source.looped) halveTail(sample);
    if (sample.tail.empty()) {
        sample.pcm.resize(sample.pcm.size() + static_cast<size_t>(kGuardFrames * sample.channels), 0);
    }
    sample.pcm.shrink_to_fit();
    mBytes.fetch_add((sample.pcm.size() + sample.tail.size()) * sizeof(int16_t),
                     std::memory_order_relaxed);
    sample.ready.store(true, std::memory_order_release);
    mReady.fetch_add(1, std::memory_order_relaxed);
}

void Instrument::decodeAll(int threads, const std::atomic<bool>& cancelled) {
    std::vector<size_t> queue(mSources.size());
    for (size_t i = 0; i < queue.size(); ++i) queue[i] = i;
    std::stable_sort(queue.begin(), queue.end(), [this](size_t a, size_t b) {
        const auto order = [this](size_t i) {
            return mSources[i].rank * 200 + std::abs(mSources[i].key - 62);
        };
        return order(a) < order(b);
    });
    std::atomic<size_t> next{0};
    const auto work = [&] {
        for (size_t i = next.fetch_add(1); i < queue.size() && !cancelled.load();
             i = next.fetch_add(1)) {
            decode(queue[i]);
        }
    };
    std::vector<std::thread> pool;
    for (int i = 1; i < threads; ++i) pool.emplace_back(work);
    work();
    for (std::thread& t : pool) t.join();
}

int Instrument::findZones(int key, int velocity, const Zone** out) const noexcept {
    int count = 0;
    int bestDistance = 1000;
    for (const Zone& z : mZones) {
        if (key < z.keyLow || key > z.keyHigh || z.onRelease) continue;
        if (!sample(z.sample).ready.load(std::memory_order_acquire)) continue;
        const int distance = velocity < z.velocityLow    ? z.velocityLow - velocity
                             : velocity > z.velocityHigh ? velocity - z.velocityHigh
                                                         : 0;
        if (distance < bestDistance) {
            bestDistance = distance;
            count = 0;
        }
        if (distance == bestDistance && count < kMaxZonesPerNote) out[count++] = &z;
    }
    return count;
}

const Zone* Instrument::findRelease(int key) const noexcept {
    for (const Zone& z : mZones) {
        if (z.onRelease && key >= z.keyLow && key <= z.keyHigh &&
            sample(z.sample).ready.load(std::memory_order_acquire)) {
            return &z;
        }
    }
    return nullptr;
}

}  // namespace perde
