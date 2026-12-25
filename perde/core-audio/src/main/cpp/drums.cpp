#include "drums.h"

#include <algorithm>
#include <cmath>
#include <utility>

namespace perde {

namespace {

constexpr float kTau = 6.2831853f;

constexpr std::array<Groove, kGrooves> kPatterns = {{
        // Pop
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "9......6..8....."}, {Drum::Snare, "....8.......8..."},
           {Drum::Closed, "6.4.6.4.6.4.6.4."}}}},
        // Rock
        {4, 4, 2, 1.0f,
         {{{Drum::Kick, "9.......9.7.....9.....7.9.7....."},
           {Drum::Snare, "....9.......9.......9.......9..."},
           {Drum::Closed, "7.5.7.5.7.5.7.5.7.5.7.5.7.5.7..."},
           {Drum::Open, "..............................6."}}}},
        // Ballad
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "9.........6....."}, {Drum::Rim, "........8......."},
           {Drum::Closed, "5.3.4.3.5.3.4.3."}}}},
        // Disco
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "9...9...9...9..."}, {Drum::Clap, "....7.......7..."},
           {Drum::Open, "..5...5...5...5."}, {Drum::Closed, "4..34..34..34..3"}}}},
        // Hip-hop
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "9..5......75...."}, {Drum::Snare, "....9..2.2..9..2"},
           {Drum::Closed, "6.5.6.546.5.6.5."}}}},
        // Funk
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "9.5...7...9....."}, {Drum::Snare, "....9..3.3..9..3"},
           {Drum::Closed, "7354735473547354"}}}},
        // Blues shuffle
        {4, 3, 1, 1.0f,
         {{{Drum::Kick, "9....57....."}, {Drum::Snare, "...8.....8.."},
           {Drum::Closed, "7.47.47.47.4"}}}},
        // Swing
        {4, 3, 1, 1.0f,
         {{{Drum::Ride, "7..8.57..8.5"}, {Drum::Closed, "...6.....6.."},
           {Drum::Kick, "3..2..3..2.."}}}},
        // Bossa nova
        {4, 4, 2, 1.0f,
         {{{Drum::Kick, "8.....6.7.....6.8.....6.7.....6."},
           {Drum::Rim, "8.....8.....8.......8.....8....."},
           {Drum::Shaker, "5.3.5.3.5.3.5.3.5.3.5.3.5.3.5.3."}}}},
        // Reggae
        {4, 4, 1, 1.0f,
         {{{Drum::Kick, "........9......."}, {Drum::Rim, "........8......."},
           {Drum::Closed, "3.7.3.7.3.7.3.72"}}}},
        // Waltz
        {3, 2, 1, 1.0f,
         {{{Drum::Kick, "8....."}, {Drum::Snare, "..3.3."}, {Drum::Closed, "..6.6."}}}},
        // Slow 6/8
        {6, 1, 1, 0.5f,
         {{{Drum::Kick, "9....5"}, {Drum::Snare, "...8.."}, {Drum::Closed, "644544"}}}},
        // Maqsum, on a goblet drum
        {4, 4, 1, 1.0f,
         {{{Drum::Dum, "9.......9......."}, {Drum::Tek, "..8.3.8...3.8.34"},
           {Drum::Shaker, "3.2.3.2.3.2.3.2."}}}},
        // Karsilama in nine: two, two, two and three eighths
        {9, 2, 1, 0.5f,
         {{{Drum::Dum, "9.......9........."}, {Drum::Tek, "..3.8.3...3.8.7.73"},
           {Drum::Shaker, "4.2.4.2.4.2.4.2.2."}}}},
}};

constexpr bool complete() {
    for (const Groove& g : kPatterns) {
        const int length = g.beats * g.steps * g.bars;
        for (const GrooveLine& line : g.lines) {
            if (line.hits == nullptr) continue;
            int n = 0;
            while (line.hits[n] != '\0') ++n;
            if (n != length) return false;
        }
    }
    return true;
}
static_assert(complete(), "every line of a groove is as long as its bars");

struct Mix {
    float gain, pan;  // pan: -1 left .. 1 right
};

constexpr std::array<Mix, static_cast<size_t>(Drum::Count)> kMix = {{
        {0.62f, 0.0f},    // Kick
        {0.42f, 0.08f},   // Snare
        {0.17f, -0.35f},  // Closed
        {0.17f, -0.35f},  // Open
        {0.34f, 0.40f},   // Ride
        {0.34f, 0.12f},   // Clap
        {0.30f, 0.22f},   // Rim
        {0.15f, 0.38f},   // Shaker
        {0.62f, -0.05f},  // Dum
        {0.36f, 0.12f},   // Tek
}};

/** Second-order filters, only used while the kit is being made. */
struct Filter {
    float b0{1}, b1{0}, b2{0}, a1{0}, a2{0}, z1{0}, z2{0};
    static Filter make(bool high, float hz, float q, float rate) {
        const float w = kTau * std::min(hz, rate * 0.45f) / rate;
        const float c = std::cos(w), alpha = std::sin(w) / (2.0f * q), a0 = 1.0f + alpha;
        Filter f;
        f.b1 = (high ? -(1.0f + c) : 1.0f - c) / a0;
        f.b0 = f.b2 = (high ? (1.0f + c) : 1.0f - c) * 0.5f / a0;
        f.a1 = -2.0f * c / a0;
        f.a2 = (1.0f - alpha) / a0;
        return f;
    }
    float operator()(float x) {
        const float y = b0 * x + z1;
        z1 = b1 * x - a1 * y + z2;
        z2 = b2 * x - a2 * y;
        return y;
    }
};

struct Noise {
    uint32_t state{0x1234567u};
    float operator()() {
        state = state * 1664525u + 1013904223u;
        return static_cast<float>(static_cast<int32_t>(state)) / 2147483648.0f;
    }
};

float fall(float t, float seconds) { return std::exp(-t / seconds); }

template <typename Shape>
std::vector<float> make(float rate, float seconds, Shape shape) {
    std::vector<float> out(static_cast<size_t>(seconds * rate));
    const float n = static_cast<float>(out.size());
    for (size_t i = 0; i < out.size(); ++i) {
        const float t = static_cast<float>(i) / rate;
        // The very end always reaches zero.
        const float close = std::min(1.0f, (n - static_cast<float>(i)) / (0.012f * rate));
        out[i] = shape(t) * close;
    }
    return out;
}

/** A small, dark room around the drums, so that they sit behind the piano and not on top of it. */
void addRoom(std::vector<float>& sound, float rate, float amount) {
    const size_t dry = sound.size();
    sound.resize(dry + static_cast<size_t>(0.22f * rate), 0.0f);
    std::vector<float> wet(sound.size(), 0.0f);
    for (const float ms : {11.3f, 17.9f, 23.7f, 31.1f}) {
        const auto d = static_cast<size_t>(ms * 0.001f * rate);
        std::vector<float> line(sound.size(), 0.0f);
        float dark = 0.0f;
        const float back = std::pow(10.0f, -3.0f * ms * 0.001f / 0.32f);
        for (size_t i = d; i < sound.size(); ++i) {
            dark += (line[i - d] * back + sound[i - d] - dark) * 0.45f;
            line[i] = dark;
            wet[i] += dark * 0.35f;
        }
    }
    for (size_t i = 0; i < sound.size(); ++i) {
        const float end = std::min(1.0f, static_cast<float>(sound.size() - i) / (0.05f * rate));
        sound[i] = (sound[i] + amount * wet[i]) * end;
    }
}

void normalize(std::vector<float>& sound) {
    float peak = 1.0e-6f;
    for (const float x : sound) peak = std::max(peak, std::fabs(x));
    for (float& x : sound) x /= peak;
}

}  // namespace

const Groove& grooveAt(int index) noexcept {
    return kPatterns[static_cast<size_t>(std::clamp(index - 1, 0, kGrooves - 1))];
}

void DrumKit::record(const Instrument& kit) {
    for (size_t d = 0; d < kDrums; ++d) {
        for (size_t t = 0; t < kTakes; ++t) {
            const Zone* zones[Instrument::kMaxZonesPerNote];
            if (kit.findZones(static_cast<int>(d * kTakes + t), 100, zones) == 0) continue;
            const Sample& s = kit.sample(zones[0]->sample);
            Recording& r = mRecordings[d][t];
            r.rate = s.rate;
            r.data.resize(std::min<size_t>(s.frames, s.pcm.size() / static_cast<size_t>(s.channels)));
            for (size_t i = 0; i < r.data.size(); ++i) {
                r.data[i] = static_cast<float>(s.pcm[i * static_cast<size_t>(s.channels)]) / 32768.0f;
            }
        }
    }
    mRate = 0.0f;
}

void DrumKit::prepare(float rate) {
    if (rate == mRate) return;
    mRate = rate;
    const bool complete = std::all_of(mRecordings.begin(), mRecordings.end(),
                                      [](const auto& takes) { return takes[0].data.size() > 8; });
    if (!complete) synthesize(rate);
    for (size_t d = 0; d < kDrums; ++d) {
        mTakes[d] = 1;
        int takes = 0;
        for (const Recording& r : mRecordings[d]) {
            if (r.data.size() < 8) continue;
            std::vector<float>& out = mSounds[d][static_cast<size_t>(takes++)];
            const double step = static_cast<double>(r.rate) / static_cast<double>(rate);
            out.resize(static_cast<size_t>(static_cast<double>(r.data.size() - 1) / step));
            for (size_t i = 0; i < out.size(); ++i) {
                const double at = static_cast<double>(i) * step;
                const auto whole = static_cast<size_t>(at);
                const auto part = static_cast<float>(at - static_cast<double>(whole));
                out[i] = r.data[whole] + (r.data[whole + 1] - r.data[whole]) * part;
            }
        }
        if (takes > 0) mTakes[d] = takes;
        // The mix was made for the synthesized kit; this brings the recordings to the same loudness.
        constexpr std::array<float, kDrums> kLevel = {1.35f, 1.40f, 1.25f, 0.95f, 0.95f, 1.40f, 0.85f, 1.40f, 1.40f, 0.85f};
        for (int t = 0; t < takes; ++t) {
            std::vector<float>& out = mSounds[d][static_cast<size_t>(t)];
            addRoom(out, rate, 0.08f);
            for (float& x : out) x *= kLevel[d];
        }
    }
}

void DrumKit::synthesize(float rate) {
    Noise noise;
    const auto put = [&](Drum drum, std::vector<float> sound, float room) {
        addRoom(sound, rate, room);
        normalize(sound);
        mSounds[static_cast<size_t>(drum)][0] = std::move(sound);
    };
    const auto membrane = [&](float low, float bend, float bendTime, float decay, float slap) {
        float phase = 0.0f;
        Filter dull = Filter::make(false, 3200.0f, 0.7f, rate);
        return make(rate, decay * 5.0f, [&, phase, dull](float t) mutable {
            phase += (low + bend * fall(t, bendTime) + 3.0f * bend * fall(t, bendTime * 0.16f)) / rate;
            const float body = std::sin(kTau * phase) + 0.22f * std::sin(kTau * 1.59f * phase) * fall(t, decay * 0.3f);
            const float x = body * fall(t, decay) + slap * dull(noise()) * fall(t, 0.004f);
            return std::tanh(1.35f * x) * std::min(1.0f, t * 900.0f);
        });
    };
    put(Drum::Kick, membrane(49.0f, 62.0f, 0.030f, 0.15f, 0.55f), 0.10f);
    put(Drum::Dum, membrane(82.0f, 34.0f, 0.045f, 0.19f, 0.30f), 0.22f);

    Filter low = Filter::make(false, 8200.0f, 0.7f, rate);
    Filter high = Filter::make(true, 1500.0f, 0.8f, rate);
    put(Drum::Snare, make(rate, 0.42f, [&](float t) {
            const float shell = std::sin(kTau * (186.0f * t - 0.35f * fall(t, 0.012f))) * fall(t, 0.055f) +
                                0.55f * std::sin(kTau * 331.0f * t) * fall(t, 0.034f);
            const float wires = high(low(noise())) * (0.55f * fall(t, 0.095f) + 0.75f * fall(t, 0.016f));
            return std::tanh(1.2f * (0.50f * shell + 1.35f * wires));
        }), 0.30f);

    // Two plates of bronze ring at many unrelated pitches at once.
    const auto metal = [&](float t) {
        float x = 0.0f;
        for (const float hz : {2847.0f, 3672.0f, 4458.0f, 5377.0f, 6513.0f, 7859.0f, 9241.0f}) {
            x += std::sin(kTau * hz * t + 1.7f * std::sin(kTau * hz * 0.37f * t));
        }
        return x / 7.0f;
    };
    const auto hat = [&](float seconds, float decay) {
        Filter thin = Filter::make(true, 6800.0f, 0.75f, rate);
        return make(rate, seconds, [&, thin, decay](float t) mutable {
            const float x = thin(0.75f * metal(t) + 0.62f * noise());
            return x * (0.65f * fall(t, decay) + 0.35f * fall(t, decay * 0.22f));
        });
    };
    put(Drum::Closed, hat(0.16f, 0.030f), 0.12f);
    put(Drum::Open, hat(0.55f, 0.15f), 0.12f);
    Filter air = Filter::make(true, 3600.0f, 0.7f, rate);
    put(Drum::Ride, make(rate, 1.3f, [&](float t) {
            const float ping = std::sin(kTau * 3140.0f * t) * fall(t, 0.05f) + 0.6f * std::sin(kTau * 4710.0f * t) * fall(t, 0.03f);
            return 0.45f * ping + air(0.5f * metal(t) + 0.12f * noise()) * (0.5f * fall(t, 0.33f) + 0.5f * fall(t, 0.05f));
        }), 0.10f);

    Filter palmLow = Filter::make(false, 2700.0f, 0.9f, rate);
    Filter palmHigh = Filter::make(true, 850.0f, 1.0f, rate);
    put(Drum::Clap, make(rate, 0.36f, [&](float t) {
            float hands = 0.0f;
            for (const float at : {0.0f, 0.0105f, 0.0215f}) {
                if (t >= at) hands = std::max(hands, fall(t - at, 0.0042f));
            }
            if (t >= 0.031f) hands = std::max(hands, 0.8f * fall(t - 0.031f, 0.055f));
            return palmHigh(palmLow(noise())) * hands;
        }), 0.40f);
    put(Drum::Rim, make(rate, 0.12f, [&](float t) {
            return std::sin(kTau * 1720.0f * t) * fall(t, 0.0075f) + 0.7f * std::sin(kTau * 812.0f * t) * fall(t, 0.013f) +
                   0.3f * noise() * fall(t, 0.0015f);
        }), 0.35f);
    Filter beads = Filter::make(true, 5200.0f, 0.8f, rate);
    put(Drum::Shaker, make(rate, 0.16f, [&](float t) {
            return beads(noise()) * std::min(1.0f, t / 0.016f) * fall(std::max(0.0f, t - 0.016f), 0.026f);
        }), 0.10f);
    Filter skin = Filter::make(true, 700.0f, 0.7f, rate);
    put(Drum::Tek, make(rate, 0.26f, [&](float t) {
            float x = 0.0f;
            const float parts[4][3] = {{562.0f, 0.55f, 0.050f}, {948.0f, 0.75f, 0.042f},
                                       {1583.0f, 0.60f, 0.028f}, {2420.0f, 0.42f, 0.016f}};
            for (const auto& p : parts) x += p[1] * std::sin(kTau * p[0] * t) * fall(t, p[2]);
            return x + 0.8f * skin(noise()) * fall(t, 0.0035f);
        }), 0.30f);
}

void RhythmSection::prepare(float rate) {
    const double quarters = mFramesPerQuarter / static_cast<double>(mRate);
    mRate = rate;
    mFramesPerQuarter = quarters * static_cast<double>(rate);
    for (Stroke& s : mStrokes) s.sound = nullptr;
    mKit.prepare(rate);
    mClick = 0.0f;
}

double RhythmSection::framesPerStep() const noexcept {
    if (mGroove == 0) return mFramesPerQuarter;
    const Groove& g = grooveAt(mGroove);
    return mFramesPerQuarter * static_cast<double>(g.beatLength) / g.steps;
}

void RhythmSection::set(float bpm, int beatsPerBar) noexcept {
    mClickBeats = std::clamp(beatsPerBar, 1, 12);
    if (bpm < 1.0f) {
        mFramesPerQuarter = 0.0;
        mBeat = -1;
        return;
    }
    const bool wasOff = mFramesPerQuarter <= 0.0;
    mFramesPerQuarter = 60.0 / static_cast<double>(std::clamp(bpm, 20.0f, 300.0f)) * static_cast<double>(mRate);
    if (wasOff) {
        mGroove = mWanted;
        mBeat = -1;
        mStep = mBar = 0;
        mUntilNext = 0.0;
        mSinceBar = 0;
    }
    if (mGroove == 0) mBeats = mClickBeats;
    mUntilNext = std::min(mUntilNext, framesPerStep());
}

void RhythmSection::setGroove(int index) noexcept { mWanted = std::clamp(index, 0, kGrooves); }

void RhythmSection::setLevel(float level) noexcept { mLevel = std::clamp(level, 0.0f, 1.0f); }

void RhythmSection::strike(Drum drum, float strength) noexcept {
    if (drum == Drum::Closed || drum == Drum::Open) {  // the pedal shuts the ringing hats
        for (Stroke& s : mStrokes) {
            if (s.sound != nullptr && s.drum == Drum::Open) s.choke = 1.0f - 1.0f / (0.012f * mRate);
        }
    }
    Stroke* free = &mStrokes[0];
    for (Stroke& s : mStrokes) {
        if (s.sound == nullptr) {
            free = &s;
            break;
        }
        if (s.at > free->at) free = &s;
    }
    const Mix& mix = kMix[static_cast<size_t>(drum)];
    const float gain = mix.gain * std::pow(strength, 1.4f);
    free->sound = &mKit.sound(drum, ++mTurn);
    free->at = 0;
    free->drum = drum;
    free->choke = 1.0f;
    free->left = gain * std::sqrt(0.5f * (1.0f - mix.pan)) * 1.4142f;
    free->right = gain * std::sqrt(0.5f * (1.0f + mix.pan)) * 1.4142f;
}

void RhythmSection::step() noexcept {
    const auto stepsPerBar = [this] { return mGroove == 0 ? mBeats : grooveAt(mGroove).beats * grooveAt(mGroove).steps; };
    if (mBeat < 0) {
        mStep = 0;
    } else if (++mStep >= stepsPerBar()) {
        mStep = 0;
        ++mBar;
    }
    if (mStep == 0) {
        if (mGroove != mWanted) {
            mGroove = mWanted;
            mBar = 0;
        }
        mBeats = mGroove == 0 ? mClickBeats : grooveAt(mGroove).beats;
        mSinceBar = 0;
    }
    if (mGroove == 0) {
        mBeat = mStep;
        const bool accent = mBeat == 0 && mBeats > 1;
        mClick = accent ? 0.42f : 0.26f;
        mPhase = 0.0f;
        mPitch = (accent ? 1980.0f : 1320.0f) / mRate;
        return;
    }
    const Groove& g = grooveAt(mGroove);
    mBeat = mStep / g.steps;
    const int at = (mBar % g.bars) * g.beats * g.steps + mStep;
    for (const GrooveLine& line : g.lines) {
        if (line.hits == nullptr || line.hits[at] == '.') continue;
        strike(line.drum, static_cast<float>(line.hits[at] - '0') / 9.0f);
    }
}

void RhythmSection::process(float* left, float* right, int frames) noexcept {
    if (mFramesPerQuarter > 0.0) {
        for (int i = 0; i < frames;) {
            if (mUntilNext <= 0.0) {
                step();
                mUntilNext += framesPerStep();
            }
            const int n = std::min(frames - i, std::max(1, static_cast<int>(std::ceil(mUntilNext))));
            // Everything that sounds is mixed up to the next step, so strokes start on the sample.
            mix(left + i, right + i, n);
            mUntilNext -= n;
            mSinceBar += n;
            i += n;
        }
    } else {
        mix(left, right, frames);
    }
}

void RhythmSection::mix(float* left, float* right, int frames) noexcept {
    for (Stroke& s : mStrokes) {
        if (s.sound == nullptr) continue;
        const size_t n = std::min(static_cast<size_t>(frames), s.sound->size() - s.at);
        const float* x = s.sound->data() + s.at;
        if (s.choke < 1.0f) {
            for (size_t i = 0; i < n; ++i) {
                left[i] += x[i] * s.left * mLevel;
                right[i] += x[i] * s.right * mLevel;
                s.left *= s.choke;
                s.right *= s.choke;
            }
        } else {
            const float l = s.left * mLevel, r = s.right * mLevel;
            for (size_t i = 0; i < n; ++i) {
                left[i] += x[i] * l;
                right[i] += x[i] * r;
            }
        }
        s.at += n;
        if (s.at >= s.sound->size() || s.left + s.right < 1.0e-5f) s.sound = nullptr;
    }
    for (int i = 0; i < frames && mClick > 1.0e-4f; ++i) {
        mPhase += mPitch;
        const float x = mClick * std::sin(kTau * mPhase) * std::min(1.0f, 0.3f + mLevel);
        left[i] += x;
        right[i] += x;
        mClick *= 1.0f - 95.0f / mRate;
    }
}

}  // namespace perde
