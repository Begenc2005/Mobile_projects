#include "sample_voice.h"

#include <algorithm>
#include <cmath>

#include "piano_voice.h"

namespace perde {

namespace {

constexpr float kPi = 3.14159265358979f;
constexpr float kSilence = 1.0e-5f;
/** Six octaves up. Also bounds the work of wrapping around a short loop. */
constexpr double kMaxStep = 64.0;
constexpr float kShelfHz = 1800.0f;

/** Amplitude factor per frame of a fall by 100 dB over `seconds`. */
float fallCoef(float seconds, float rate) noexcept {
    return std::exp(-11.512925f / std::max(1.0f, seconds * rate));
}

float triangle(float phase) noexcept {
    const float x = phase - std::floor(phase);
    return x < 0.25f ? 4.0f * x : x < 0.75f ? 2.0f - 4.0f * x : 4.0f * x - 4.0f;
}

}  // namespace

void SampleVoice::Envelope::start(float delay, float attack, float hold, float decay,
                                  float sustainLevel, float release, float rate) noexcept {
    stage = Stage::Delay;
    level = 0.0f;
    remaining = delay < 0.002f ? 0 : static_cast<int>(delay * rate);
    attackStep = 1.0f / std::max(24.0f, attack * rate);  // never a step, whatever the file says
    brisk = delay + attack < 0.03f;
    letGoLater = false;
    holdFrames = hold < 0.002f ? 0 : static_cast<int>(hold * rate);
    decayCoef = fallCoef(decay, rate);
    sustain = sustainLevel;
    releaseCoef = fallCoef(std::max(release, 0.06f), rate);
}

void SampleVoice::Envelope::letGo() noexcept {
    // A quick tap can press and release a key within one audio callback. The hammer has struck the
    // string all the same, so the attack is played out before the damper falls.
    if (brisk && (stage == Stage::Delay || stage == Stage::Attack)) {
        letGoLater = true;
    } else if (stage != Stage::Done) {
        stage = Stage::Release;
    }
}

void SampleVoice::Envelope::renderGain(float* gain, int frames) noexcept {
    for (int i = 0; i < frames; ++i) {
        switch (stage) {
            case Stage::Delay:
                if (--remaining < 0) stage = Stage::Attack;
                break;
            case Stage::Attack:
                level += attackStep;
                if (level >= 1.0f) {
                    level = 1.0f;
                    remaining = holdFrames;
                    stage = letGoLater ? Stage::Release : Stage::Hold;
                }
                break;
            case Stage::Hold:
                if (--remaining < 0) stage = Stage::Decay;
                break;
            case Stage::Decay:
                level *= decayCoef;
                if (level <= sustain) {
                    level = sustain;
                    stage = sustain < kSilence ? Stage::Done : Stage::Sustain;
                }
                break;
            case Stage::Sustain:
                break;
            case Stage::Release:
                level *= releaseCoef;
                if (level < kSilence) {
                    level = 0.0f;
                    stage = Stage::Done;
                }
                break;
            case Stage::Done:
                level = 0.0f;
                break;
        }
        gain[i] = level;
    }
}

float SampleVoice::ModEnvelope::at(const Zone& z, float seconds) noexcept {
    time += seconds;
    if (released) {
        level = std::max(0.0f, level - seconds / std::max(0.01f, z.modRelease));
        return level;
    }
    float t = time - z.modDelay;
    if (t < 0.0f) return level = 0.0f;
    if (t < z.modAttack) return level = t / z.modAttack;
    t -= z.modAttack + z.modHold;
    if (t < 0.0f) return level = 1.0f;
    return level = std::max(z.modSustain, 1.0f - t / std::max(0.001f, z.modDecay));
}

bool SampleVoice::start(const Instrument& instrument, int note, float velocity, float a4Hz,
                        float sampleRate) noexcept {
    const float v = std::clamp(velocity, 0.01f, 1.0f);
    const int midiVelocity = std::clamp(static_cast<int>(v * 127.0f + 0.5f), 1, 127);
    const Zone* zones[Instrument::kMaxZonesPerNote];
    const int count = instrument.findZones(note, midiVelocity, zones);
    if (count == 0) return false;

    mInstrument = &instrument;
    instrument.users.fetch_add(1, std::memory_order_relaxed);
    mReleaseZone = instrument.findRelease(note);
    mRate = sampleRate;
    mNote = note;
    mVelocity = v * 127.0f;
    mLoudness = instrument.gain * std::pow(v, 1.55f);
    mMasterCents = 1200.0f * std::log2(a4Hz / 440.0f);
    mHeldSeconds = 0.0f;
    mShelfCoef = 1.0f - std::exp(-2.0f * kPi * kShelfHz / sampleRate);
    mCount = count;
    for (int i = 0; i < count; ++i) setUp(mOscillators[i], *zones[i], mLoudness);
    return true;
}

void SampleVoice::setUp(Oscillator& o, const Zone& z, float loudness) noexcept {
    const Sample& s = mInstrument->sample(z.sample);
    o = Oscillator{};
    o.zone = &z;
    o.sample = &s;
    o.position = std::min(z.start, s.frames - 1);
    o.end = z.end < s.frames ? s.frames - z.end : s.frames;
    o.loopStart = std::min(z.loopStart, s.frames);
    o.loopEnd = std::min(z.loopEnd, s.frames);
    o.loops = z.loops && o.loopEnd > o.loopStart + 8;
    const float cents = static_cast<float>(mNote) * z.centsPerKey - z.rootCents + mMasterCents;
    o.baseStep = std::min(kMaxStep, static_cast<double>(s.rate / mRate) *
                                            std::exp2(static_cast<double>(cents) / 1200.0));
    const float angle = (z.pan + 1.0f) * 0.25f * kPi;
    const float gain = loudness * z.gain * (1.0f / 32768.0f);
    // A mono zone hard-panned to one side plays at full level there.
    o.gainL = gain * std::cos(angle) * (s.channels == 2 ? 1.41421356f : 1.0f);
    o.gainR = gain * std::sin(angle) * (s.channels == 2 ? 1.41421356f : 1.0f);
    o.envelope.start(z.delay, z.attack, z.hold, z.decay, z.sustain, z.release, mRate);
    o.filtered = z.cutoffCents < 13400.0f || z.modToFilter < 0.0f || z.lfoToFilter != 0.0f;

    const float middle = 0.5f * static_cast<float>(z.velocityLow + z.velocityHigh);
    const float reach = std::max(1.0f, 0.5f * static_cast<float>(z.velocityHigh - z.velocityLow));
    const float off = std::clamp((mVelocity - middle) / reach, -1.0f, 1.0f);
    const float db = off < 0.0f ? -off * z.dimDb : off * z.shineDb;
    o.shelf = std::fabs(db) < 0.2f ? 0.0f : std::pow(10.0f, db / 20.0f) - 1.0f;
}

void SampleVoice::release() noexcept {
    if (mReleaseZone != nullptr) {
        // The string has been dying away while the key was held, and what the damper stops with it.
        const float quieter = std::pow(10.0f, -mHeldSeconds * mReleaseZone->releaseDecay / 20.0f);
        setUp(mOscillators[mCount], *mReleaseZone, mLoudness * quieter);
        ++mCount;
        mReleaseZone = nullptr;
    }
    for (int i = 0; i < mCount; ++i) {
        Oscillator& o = mOscillators[i];
        if (o.zone->onRelease) continue;
        o.envelope.letGo();
        o.modulation.released = true;
        if (o.zone->loopsUntilRelease) o.loops = false;
    }
}

void SampleVoice::finish() noexcept {
    if (mInstrument == nullptr) return;
    mInstrument->users.fetch_sub(1, std::memory_order_release);
    mInstrument = nullptr;
    mReleaseZone = nullptr;
    mCount = 0;
}

void SampleVoice::updateFilter(Oscillator& o, float cents) noexcept {
    const float hz = std::min(8.176f * std::exp2(std::clamp(cents, 1500.0f, 13500.0f) / 1200.0f),
                              0.45f * mRate);
    const float q = std::max(0.5f, std::pow(10.0f, (o.zone->resonanceDb - 3.01f) / 20.0f));
    const float w = 2.0f * kPi * hz / mRate;
    const float cosw = std::cos(w);
    const float alpha = std::sin(w) / (2.0f * q);
    const float norm = 1.0f / (1.0f + alpha);
    // The format asks for the resonance peak not to raise the overall level.
    const float level = 1.0f / std::sqrt(std::max(1.0f, q * 1.41421356f));
    o.b1 = (1.0f - cosw) * norm * level;
    o.b0 = 0.5f * o.b1;
    o.a1 = -2.0f * cosw * norm;
    o.a2 = (1.0f - alpha) * norm;
}

namespace {

/** Cubic interpolation over a stretch that never wraps. */
void interpolate(const int16_t* pcm, int channels, double position, double step, int frames,
                 float* out0, float* out1) noexcept {
    for (int i = 0; i < frames; ++i, position += step) {
        const auto at = static_cast<uint32_t>(position);
        const auto t = static_cast<float>(position - at);
        const int16_t* p = pcm + static_cast<size_t>(at) * static_cast<size_t>(channels);
        const int16_t* before = at > 0 ? p - channels : p;
        for (int c = 0; c < channels; ++c) {
            const float y0 = before[c];
            const float y1 = p[c];
            const float y2 = p[channels + c];
            const float y3 = p[2 * channels + c];
            const float c1 = 0.5f * (y2 - y0);
            const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
            const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
            (c == 0 ? out0 : out1)[i] = ((c3 * t + c2) * t + c1) * t + y1;
        }
    }
}

}  // namespace

int SampleVoice::read(Oscillator& o, double step, float wave[2][kBlock], int frames) const noexcept {
    const Sample& s = *o.sample;
    const int channels = s.channels;
    int made = 0;
    if (!o.loops) {
        const double end = o.end - 1;
        const double split = s.tail.empty() ? end : std::min<double>(end, s.split);
        const double blended = std::min(end, split + Sample::kBlend);
        while (made < frames && o.position < end) {
            const double until = o.position < split ? split : o.position < blended ? blended : end;
            const int run = std::min(frames - made,
                                     static_cast<int>((until - o.position) / step) + 1);
            float* w0 = wave[0] + made;
            float* w1 = wave[1] + made;
            if (o.position < split) {
                interpolate(s.pcm.data(), channels, o.position, step, run, w0, w1);
            } else {
                interpolate(s.tail.data(), channels, (o.position - s.split) * 0.5, step * 0.5, run,
                            w0, w1);
                if (o.position < blended) {
                    float full[2][kBlock];
                    interpolate(s.pcm.data(), channels, o.position, step, run, full[0], full[1]);
                    for (int i = 0; i < run; ++i) {
                        const float t = std::min(
                                1.0f, static_cast<float>((o.position + i * step - s.split) /
                                                         Sample::kBlend));
                        w0[i] = full[0][i] + (w0[i] - full[0][i]) * t;
                        if (channels == 2) w1[i] = full[1][i] + (w1[i] - full[1][i]) * t;
                    }
                }
            }
            o.position += run * step;
            made += run;
        }
        return made;
    }
    const int16_t* pcm = s.pcm.data();
    const uint32_t length = o.loopEnd - o.loopStart;
    for (; made < frames; ++made, o.position += step) {
        while (o.position >= o.loopEnd) o.position -= length;
        const auto at = static_cast<uint32_t>(o.position);
        const auto t = static_cast<float>(o.position - at);
        const uint32_t before = at > 0 ? at - 1 : 0;
        const uint32_t after = at + 1 >= o.loopEnd ? at + 1 - length : at + 1;
        const uint32_t later = at + 2 >= o.loopEnd ? at + 2 - length : at + 2;
        for (int c = 0; c < channels; ++c) {
            const float y0 = pcm[before * channels + c];
            const float y1 = pcm[at * channels + c];
            const float y2 = pcm[after * channels + c];
            const float y3 = pcm[later * channels + c];
            const float c1 = 0.5f * (y2 - y0);
            const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
            const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
            wave[c][made] = ((c3 * t + c2) * t + c1) * t + y1;
        }
    }
    return made;
}

float SampleVoice::renderAdd(float* left, float* right, int frames) noexcept {
    float level = 0.0f;
    float envelope[kMaxBlock];
    float wave[2][kBlock];
    const float blockSeconds = static_cast<float>(frames) / mRate;
    if (mReleaseZone != nullptr) mHeldSeconds += blockSeconds;
    for (int n = 0; n < mCount; ++n) {
        Oscillator& o = mOscillators[n];
        if (o.done) continue;
        const Zone& z = *o.zone;

        const float mod = o.modulation.at(z, blockSeconds);
        const float lfo = o.lfoTime > z.lfoDelay ? triangle((o.lfoTime - z.lfoDelay) * z.lfoHz) : 0;
        const float vibrato = o.lfoTime > z.vibratoDelay
                                      ? triangle((o.lfoTime - z.vibratoDelay) * z.vibratoHz)
                                      : 0;
        o.lfoTime += blockSeconds;
        const float bend = mod * z.modToPitch + lfo * z.lfoToPitch + vibrato * z.vibratoToPitch;
        const double step = bend == 0.0f
                                    ? o.baseStep
                                    : std::min(kMaxStep, o.baseStep * std::exp2(bend / 1200.0f));
        const float tremolo =
                z.lfoToVolume == 0.0f ? 1.0f : std::pow(10.0f, lfo * z.lfoToVolume / 20.0f);

        o.envelope.renderGain(envelope, frames);

        const int channels = o.sample->channels;
        const int made = read(o, step, wave, frames);
        if (made < frames) {
            o.done = true;
            for (int c = 0; c < channels; ++c) std::fill(wave[c] + made, wave[c] + frames, 0.0f);
        }
        if (o.filtered) {
            updateFilter(o, z.cutoffCents + mod * z.modToFilter + lfo * z.lfoToFilter);
            for (int c = 0; c < channels; ++c) {
                float z1 = o.z1[c];
                float z2 = o.z2[c];
                for (int i = 0; i < frames; ++i) {
                    const float x = wave[c][i];
                    const float y = o.b0 * x + z1;
                    z1 = o.b1 * x - o.a1 * y + z2;
                    z2 = o.b0 * x - o.a2 * y;
                    wave[c][i] = y;
                }
                o.z1[c] = z1;
                o.z2[c] = z2;
            }
        }

        if (o.shelf != 0.0f) {
            for (int c = 0; c < channels; ++c) {
                float low = o.low[c];
                for (int i = 0; i < frames; ++i) {
                    low += (wave[c][i] - low) * mShelfCoef;
                    wave[c][i] += o.shelf * (wave[c][i] - low);
                }
                o.low[c] = low;
            }
        }

        const float* right1 = channels == 2 ? wave[1] : wave[0];
        const float gl = o.gainL * tremolo;
        const float gr = o.gainR * tremolo;
        for (int i = 0; i < frames; ++i) {
            left[i] += wave[0][i] * envelope[i] * gl;
            right[i] += right1[i] * envelope[i] * gr;
        }
        if (o.envelope.stage == Envelope::Stage::Done) o.done = true;
        if (!o.done) {
            // How much of a decayed recording is left matters for stealing: fold in its age.
            const float age = o.loops ? 0.0f : static_cast<float>(o.position / o.end);
            level += o.envelope.level * (1.0f - 0.9f * age) * (o.gainL + o.gainR) * 8000.0f;
        }
    }
    return level;
}

}  // namespace perde
