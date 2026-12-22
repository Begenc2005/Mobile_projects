#include "piano_voice.h"

#include <algorithm>
#include <cmath>

namespace perde {

namespace {

constexpr float kPi = 3.14159265358979f;
constexpr float kLn1000 = 6.90775528f;        // amplitude ratio of a 60 dB decay
constexpr int kFirstUndampedNote = 90;        // real pianos have no dampers above ~F#6
constexpr float kStrikePosition = 0.122f;     // hammer strikes ~1/8 along the string
constexpr float kInaudibleEnergy = 1.0e-10f;  // -100 dB
constexpr float kVoiceGain = 0.13f;         // a fortissimo triad just stays below the limiter

/** Inharmonicity coefficient fitted to a mid-size grand (bass and treble bridge terms). */
float inharmonicity(int note) noexcept {
    const float n = static_cast<float>(note);
    return std::exp(0.0926f * n - 13.64f) + std::exp(-0.0847f * n - 5.82f);
}

}  // namespace

void PianoVoice::ModeBank::clear() noexcept {
    std::fill(re, re + kMaxPartials, 0.0f);
    std::fill(im, im + kMaxPartials, 0.0f);
    std::fill(c, c + kMaxPartials, 0.0f);
    std::fill(s, s + kMaxPartials, 0.0f);
    count = 0;
}

void PianoVoice::ModeBank::set(int i, float amplitude, float hz, float decayPerSecond,
                               float sampleRate) noexcept {
    const float w = 2.0f * kPi * hz / sampleRate;
    const float r = std::exp(-decayPerSecond / sampleRate);
    re[i] = amplitude;
    im[i] = 0.0f;  // sine phase: every partial starts at zero, so a note never starts with a step
    c[i] = r * std::cos(w);
    s[i] = r * std::sin(w);
}

void PianoVoice::ModeBank::render(float* __restrict out, int frames) noexcept {
    const int n = count;
    float* __restrict x = re;
    float* __restrict y = im;
    const float* __restrict cc = c;
    const float* __restrict ss = s;
    for (int f = 0; f < frames; ++f) {
        float sum = 0.0f;
        for (int i = 0; i < n; ++i) {
            const float nx = cc[i] * x[i] - ss[i] * y[i];
            const float ny = ss[i] * x[i] + cc[i] * y[i];
            x[i] = nx;
            y[i] = ny;
            sum += ny;
        }
        out[f] = sum;
    }
}

float PianoVoice::ModeBank::prune() noexcept {
    float energy = 0.0f;
    bool trimming = true;
    for (int group = count - kLanes; group >= 0; group -= kLanes) {
        float e = 0.0f;
        for (int i = group; i < group + kLanes; ++i) e += re[i] * re[i] + im[i] * im[i];
        if (trimming && e < kInaudibleEnergy) {
            count = group;
        } else {
            trimming = false;
            energy += e;
        }
    }
    return energy;
}

float PianoVoice::nextNoise() noexcept {
    mNoiseState ^= mNoiseState << 13;
    mNoiseState ^= mNoiseState >> 17;
    mNoiseState ^= mNoiseState << 5;
    return static_cast<float>(static_cast<int32_t>(mNoiseState)) * (1.0f / 2147483648.0f);
}

void PianoVoice::start(int note, float velocity, float a4Hz, float sampleRate,
                       uint32_t serial) noexcept {
    note = std::clamp(note, kLowestNote, kHighestNote);
    const float v = std::clamp(velocity, 0.01f, 1.0f);

    mPrompt.clear();
    mAfter.clear();
    mNote = note;
    mSerial = serial;
    mSampleRate = sampleRate;
    mActive = true;
    mKeyDown = true;
    mDamped = false;
    mFading = false;

    const float f0 = a4Hz * std::exp2(static_cast<float>(note - 69) / 12.0f);
    const float b = inharmonicity(note);
    const float stretch0 = std::sqrt(1.0f + b);

    // Harder strikes keep the felt in contact for less time and excite more high partials.
    const float hammerCutoff =
            (320.0f + 2700.0f * std::pow(v, 1.4f)) * std::pow(f0 / 261.63f, 0.38f);

    const float t60 = 17.0f * std::exp2(-static_cast<float>(note - kLowestNote) / 24.0f);
    const float baseDecay = kLn1000 / t60;

    // Beating between the strings of one note: slow in the bass, a little faster up high.
    const float detuneHz = 0.10f + 0.00045f * f0;
    const float maxHz = std::min(0.45f * sampleRate, 12000.0f);

    float amplitude[kMaxPartials];
    float frequency[kMaxPartials];
    float decay[kMaxPartials];
    int partials = 0;
    float energy = 0.0f;
    for (int k = 1; partials < kMaxPartials; ++k) {
        const float kf = static_cast<float>(k);
        const float hz = f0 * kf * std::sqrt(1.0f + b * kf * kf) / stretch0;
        if (hz > maxHz) break;
        const float comb = std::sin(kf * kPi * kStrikePosition);
        const float ratio = hz / hammerCutoff;
        const float felt = 1.0f / (1.0f + ratio * ratio);
        const float soundboard = hz * hz / (hz * hz + 75.0f * 75.0f);
        const float a = comb * felt * soundboard * std::pow(kf, -0.65f);
        if (k > 1 && std::fabs(a) < 1.0e-4f) {
            if (ratio > 1.0f && kf * kStrikePosition > 1.0f) break;
            continue;  // a node at the strike point: this partial is silent
        }
        amplitude[partials] = a;
        frequency[partials] = hz;
        decay[partials] = baseDecay * (1.0f + 0.055f * (kf - 1.0f)) + 2.6e-7f * hz * hz;
        energy += a * a;
        ++partials;
    }

    const float loudness = kVoiceGain * (0.02f + 0.98f * std::pow(v, 1.55f));
    // The treble decays sooner, so it gets nearly the same strike level to stay equally loud.
    const float keyScale = 1.06f - 0.10f * static_cast<float>(note - kLowestNote) / 87.0f;
    const float norm = loudness * keyScale / std::sqrt(std::max(energy, 1.0e-9f));

    for (int i = 0; i < partials; ++i) {
        const float a = amplitude[i] * norm;
        mPrompt.set(i, a * 0.82f, frequency[i], decay[i] * 2.1f, sampleRate);
        mAfter.set(i, a * 0.30f, frequency[i] + detuneHz, decay[i] * 0.62f, sampleRate);
    }
    const int padded = (partials + kLanes - 1) / kLanes * kLanes;
    mPrompt.count = padded;
    mAfter.count = padded;

    const float contact = 0.0004f + 0.0011f * (1.0f - v) * (1.0f - (note - kLowestNote) / 120.0f);
    mAttack = 0.0f;
    mAttackCoef = 1.0f - std::exp(-1.0f / (contact * sampleRate));
    mEnvelope = 1.0f;
    mEnvelopeCoef = 1.0f;
    mFade = 1.0f;
    mFadeStep = 0.0f;

    // Felt-on-string and key-bed knock.
    mNoiseState = 0x9E3779B9u ^ (static_cast<uint32_t>(note) * 2654435761u) ^ (serial * 40503u);
    if (mNoiseState == 0) mNoiseState = 1;
    mNoiseGain = kVoiceGain * 0.55f * std::pow(v, 1.7f);
    mNoiseDecay = std::exp(-1.0f / (0.011f * sampleRate));
    mNoiseLpCoef = 1.0f - std::exp(-2.0f * kPi * (260.0f + 1500.0f * v) / sampleRate);
    mNoiseLp1 = 0.0f;
    mNoiseLp2 = 0.0f;

    // Bass on the left, treble on the right, as heard from the player's seat.
    const float place = static_cast<float>(note - kLowestNote) / 87.0f - 0.5f;
    const auto pan = [](float p, float& l, float& r) {
        const float angle = (std::clamp(p, -1.0f, 1.0f) + 1.0f) * 0.25f * kPi;
        l = std::cos(angle) * 1.41421356f;
        r = std::sin(angle) * 1.41421356f;
    };
    pan(place * 0.55f, mPromptL, mPromptR);
    pan(place * 0.55f + ((note & 1) ? 0.28f : -0.28f), mAfterL, mAfterR);

    mLevel = loudness;
    mLastLeft = 0.0f;
    mLastRight = 0.0f;
}

void PianoVoice::damp() noexcept {
    if (mDamped) return;
    mDamped = true;
    if (mNote >= kFirstUndampedNote) return;  // no damper up here: the string rings out
    const float t60 = 0.34f - 0.20f * static_cast<float>(mNote - kLowestNote) / 87.0f;
    mEnvelopeCoef = std::exp(-kLn1000 / (t60 * mSampleRate));
}

void PianoVoice::keyUp(bool sustainDown) noexcept {
    mKeyDown = false;
    if (!sustainDown) damp();
}

void PianoVoice::pedalUp() noexcept {
    if (!mKeyDown) damp();
}

void PianoVoice::fadeOut(float seconds) noexcept {
    const float step = 1.0f / std::max(1.0f, seconds * mSampleRate);
    mFading = true;
    mKeyDown = false;
    mFadeStep = std::max(mFadeStep, step);
}

void PianoVoice::renderAdd(float* left, float* right, int frames) noexcept {
    if (!mActive) return;

    alignas(32) float prompt[kMaxBlock];
    alignas(32) float after[kMaxBlock];
    mPrompt.render(prompt, frames);
    mAfter.render(after, frames);

    float attack = mAttack;
    float envelope = mEnvelope;
    float fade = mFade;
    float noiseGain = mNoiseGain;
    float l = mLastLeft;
    float r = mLastRight;
    const bool noisy = noiseGain > 1.0e-6f;

    for (int i = 0; i < frames; ++i) {
        attack += (1.0f - attack) * mAttackCoef;
        envelope *= mEnvelopeCoef;
        fade = std::max(0.0f, fade - mFadeStep);
        float knock = 0.0f;
        if (noisy) {
            mNoiseLp1 += (nextNoise() - mNoiseLp1) * mNoiseLpCoef;
            mNoiseLp2 += (mNoiseLp1 - mNoiseLp2) * mNoiseLpCoef;
            knock = mNoiseLp2 * noiseGain;
            noiseGain *= mNoiseDecay;
        }
        const float gain = attack * envelope * fade;
        l = gain * (prompt[i] * mPromptL + after[i] * mAfterL + knock);
        r = gain * (prompt[i] * mPromptR + after[i] * mAfterR + knock);
        left[i] += l;
        right[i] += r;
    }

    mAttack = attack;
    mEnvelope = envelope;
    mFade = fade;
    mNoiseGain = noisy ? noiseGain : 0.0f;
    mLastLeft = l;
    mLastRight = r;

    const float energy = mPrompt.prune() + mAfter.prune();
    mLevel = std::sqrt(energy) * envelope * fade;
    const bool silent = (mPrompt.count == 0 && mAfter.count == 0 && mNoiseGain < 1.0e-5f);
    if (fade <= 0.0f || silent || (mDamped && mLevel < 1.0e-5f)) {
        mActive = false;
        mLevel = 0.0f;
        mLastLeft = 0.0f;
        mLastRight = 0.0f;
    }
}

}  // namespace perde
