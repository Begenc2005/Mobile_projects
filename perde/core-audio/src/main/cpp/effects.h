#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <vector>

namespace perde {

/** Moves toward a target a little every block, so that sliders never click. */
struct Smoothed {
    float now{0.0f}, target{0.0f};
    float next(float amount) noexcept { return now += (target - now) * amount; }
};

class DelayLine {
public:
    void allocate(size_t frames) {
        mData.assign(frames, 0.0f);
        mWrite = 0;
    }
    void write(float x) noexcept {
        mData[mWrite] = x;
        if (++mWrite == mData.size()) mWrite = 0;
    }
    /** `delay` in frames, at least 1 and less than the allocated size. */
    float read(size_t delay) const noexcept {
        return mData[mWrite >= delay ? mWrite - delay : mWrite + mData.size() - delay];
    }
    float readBetween(float delay) const noexcept {
        const auto whole = static_cast<size_t>(delay);
        const float t = delay - static_cast<float>(whole);
        return read(whole) * (1.0f - t) + read(whole + 1) * t;
    }

private:
    std::vector<float> mData;
    size_t mWrite{0};
};

/** Eight-line feedback delay network behind two diffusers per side: from a room to a cathedral. */
class Reverb {
public:
    struct Space {
        float seconds, size, dampingHz, preDelayMs;
    };
    static constexpr std::array<Space, 4> kSpaces = {{
            {0.55f, 0.55f, 5200.0f, 2.0f},   // room
            {1.90f, 1.15f, 5600.0f, 14.0f},  // concert hall
            {4.60f, 1.70f, 4200.0f, 28.0f},  // cathedral
            {1.30f, 0.80f, 7800.0f, 6.0f},   // plate
    }};

    void prepare(float rate) {
        mRate = rate;
        for (auto& line : mLines) line.allocate(static_cast<size_t>(0.10f * rate) + 8);
        for (auto& line : mDiffusers) line.allocate(static_cast<size_t>(0.02f * rate) + 8);
        for (auto& line : mPre) line.allocate(static_cast<size_t>(0.05f * rate) + 8);
        mState = {};
        setSpace(mSpace);
    }

    void setSpace(int index) noexcept {
        constexpr std::array<float, kCount> kMs = {29.7f, 32.9f, 37.1f, 41.1f,
                                                   43.7f, 47.3f, 51.1f, 53.9f};
        constexpr std::array<float, 4> kDiffuserMs = {4.7f, 7.1f, 5.3f, 8.3f};
        mSpace = std::clamp(index, 0, static_cast<int>(kSpaces.size()) - 1);
        const Space& s = kSpaces[static_cast<size_t>(mSpace)];
        for (size_t i = 0; i < kCount; ++i) {
            mLength[i] = static_cast<size_t>(kMs[i] * s.size * 0.001f * mRate) | 1u;
            const float t = static_cast<float>(mLength[i]) / mRate;
            mFeedback[i] = std::pow(10.0f, -3.0f * t / s.seconds) * 0.35355339f;
        }
        for (size_t i = 0; i < 4; ++i) {
            mDiffuserLength[i] = static_cast<size_t>(kDiffuserMs[i] * 0.001f * mRate) | 1u;
        }
        mPreLength = std::max<size_t>(1, static_cast<size_t>(s.preDelayMs * 0.001f * mRate));
        mDamping = 1.0f - std::exp(-6.2831853f * s.dampingHz / mRate);
    }

    /** Adds the reverberation of (inL, inR) to (left, right). */
    void process(const float* inL, const float* inR, float* left, float* right, int frames,
                 float wet) noexcept {
        for (int f = 0; f < frames; ++f) {
            const float a = diffuse(1, diffuse(0, delayed(0, inL[f])));
            const float b = diffuse(3, diffuse(2, delayed(1, inR[f])));
            float d[kCount];
            for (size_t i = 0; i < kCount; ++i) {
                mState[i] += (mLines[i].read(mLength[i]) - mState[i]) * mDamping;
                d[i] = mState[i];
            }
            left[f] += wet * (d[0] - d[2] + d[4] - d[6]);
            right[f] += wet * (d[1] - d[3] + d[5] - d[7]);
            for (size_t step = 1; step < kCount; step *= 2) {
                for (size_t i = 0; i < kCount; i += 2 * step) {
                    for (size_t j = i; j < i + step; ++j) {
                        const float x = d[j];
                        d[j] = x + d[j + step];
                        d[j + step] = x - d[j + step];
                    }
                }
            }
            for (size_t i = 0; i < kCount; ++i) {
                mLines[i].write(((i & 1) ? b : a) * 0.5f + d[i] * mFeedback[i]);
            }
        }
    }

private:
    static constexpr size_t kCount = 8;

    float delayed(size_t side, float x) noexcept {
        mPre[side].write(x);
        return mPre[side].read(mPreLength);
    }
    float diffuse(size_t i, float x) noexcept {
        const float old = mDiffusers[i].read(mDiffuserLength[i]);
        const float in = x - 0.62f * old;
        mDiffusers[i].write(in);
        return old + 0.62f * in;
    }

    float mRate{48000.0f};
    int mSpace{1};
    std::array<DelayLine, kCount> mLines;
    std::array<DelayLine, 4> mDiffusers;
    std::array<DelayLine, 2> mPre;
    std::array<size_t, kCount> mLength{};
    std::array<size_t, 4> mDiffuserLength{};
    std::array<float, kCount> mState{}, mFeedback{};
    size_t mPreLength{1};
    float mDamping{0.5f};
};

class Chorus {
public:
    void prepare(float rate) {
        mRate = rate;
        for (auto& line : mLines) line.allocate(static_cast<size_t>(0.04f * rate) + 8);
        mPhase = 0.0f;
    }
    void process(float* left, float* right, int frames, float depth) noexcept {
        const float base = 0.012f * mRate;
        const float swing = 0.0035f * mRate;
        for (int f = 0; f < frames; ++f) {
            mLines[0].write(left[f]);
            mLines[1].write(right[f]);
            mPhase += 0.55f / mRate;
            if (mPhase >= 1.0f) mPhase -= 1.0f;
            // A parabola is close enough to a sine for a slow sweep.
            const float x = mPhase < 0.5f ? 4.0f * mPhase - 1.0f : 3.0f - 4.0f * mPhase;
            const float s = x * (1.5f - 0.5f * x * x);
            left[f] += depth * mLines[0].readBetween(base + swing * s);
            right[f] += depth * mLines[1].readBetween(base - swing * s);
        }
    }

private:
    float mRate{48000.0f};
    float mPhase{0.0f};
    std::array<DelayLine, 2> mLines;
};

/** Ping-pong echo with a darkening feedback path. */
class Echo {
public:
    void prepare(float rate) {
        mRate = rate;
        for (auto& line : mLines) line.allocate(static_cast<size_t>(1.2f * rate) + 8);
        mTone[0] = mTone[1] = 0.0f;
        setTime(mSeconds);
    }
    void setTime(float seconds) noexcept {
        mSeconds = std::clamp(seconds, 0.05f, 1.1f);
        mLength = static_cast<size_t>(mSeconds * mRate);
    }
    void process(float* left, float* right, int frames, float wet) noexcept {
        for (int f = 0; f < frames; ++f) {
            const float a = mLines[0].read(mLength);
            const float b = mLines[1].read(mLength);
            mTone[0] += (a - mTone[0]) * 0.45f;
            mTone[1] += (b - mTone[1]) * 0.45f;
            mLines[0].write(0.5f * (left[f] + right[f]) + 0.42f * mTone[1]);
            mLines[1].write(0.62f * mTone[0]);
            left[f] += wet * a;
            right[f] += wet * b;
        }
    }

private:
    float mRate{48000.0f};
    float mSeconds{0.38f};
    size_t mLength{1};
    std::array<DelayLine, 2> mLines;
    float mTone[2]{};
};

/** Low shelf at 180 Hz, bell at 1 kHz, high shelf at 5 kHz. */
class Equalizer {
public:
    void prepare(float rate) noexcept {
        mRate = rate;
        for (auto& band : mBands) band.z = {};
        for (int i = 0; i < 3; ++i) set(i, mDb[static_cast<size_t>(i)]);
    }
    void set(int band, float db) noexcept {
        if (band < 0 || band > 2) return;
        db = std::clamp(db, -12.0f, 12.0f);
        mDb[static_cast<size_t>(band)] = db;
        Band& x = mBands[static_cast<size_t>(band)];
        x.active = std::fabs(db) > 0.05f;
        const float A = std::pow(10.0f, db / 40.0f);
        constexpr float kHz[3] = {180.0f, 1000.0f, 5000.0f};
        const float w = 6.2831853f * kHz[band] / mRate;
        const float c = std::cos(w);
        const float s = std::sin(w);
        float b0, b1, b2, a0, a1, a2;
        if (band == 1) {
            const float alpha = s / 1.4f;
            b0 = 1 + alpha * A, b1 = -2 * c, b2 = 1 - alpha * A;
            a0 = 1 + alpha / A, a1 = -2 * c, a2 = 1 - alpha / A;
        } else {
            const float k = band == 0 ? 1.0f : -1.0f;  // the high shelf mirrors the low one
            const float root = 2.0f * std::sqrt(A) * s * 0.70710678f;
            b0 = A * ((A + 1) - k * (A - 1) * c + root);
            b1 = k * 2 * A * ((A - 1) - k * (A + 1) * c);
            b2 = A * ((A + 1) - k * (A - 1) * c - root);
            a0 = (A + 1) + k * (A - 1) * c + root;
            a1 = -k * 2 * ((A - 1) + k * (A + 1) * c);
            a2 = (A + 1) + k * (A - 1) * c - root;
        }
        x.b = {b0 / a0, b1 / a0, b2 / a0};
        x.a = {a1 / a0, a2 / a0};
    }
    void process(float* left, float* right, int frames) noexcept {
        for (Band& x : mBands) {
            if (!x.active) continue;
            run(x, x.z.data(), left, frames);
            run(x, x.z.data() + 2, right, frames);
        }
    }

private:
    struct Band {
        bool active{false};
        std::array<float, 3> b{1, 0, 0};
        std::array<float, 2> a{};
        std::array<float, 4> z{};
    };
    static void run(const Band& x, float* z, float* data, int frames) noexcept {
        for (int i = 0; i < frames; ++i) {
            const float in = data[i];
            const float out = x.b[0] * in + z[0];
            z[0] = x.b[1] * in - x.a[0] * out + z[1];
            z[1] = x.b[2] * in - x.a[1] * out;
            data[i] = out;
        }
    }

    float mRate{48000.0f};
    std::array<float, 3> mDb{};
    std::array<Band, 3> mBands;
};

/** Woodblock-like click that runs on the engine's own sample clock. */
class Metronome {
public:
    void prepare(float rate) noexcept { mRate = rate; }
    void set(float bpm, int beatsPerBar) noexcept {
        const bool wasOff = mFramesPerBeat <= 0.0;
        if (bpm < 1.0f) {
            mFramesPerBeat = 0.0;
            return;
        }
        mFramesPerBeat = 60.0 / static_cast<double>(std::clamp(bpm, 20.0f, 300.0f)) * mRate;
        mBeats = std::clamp(beatsPerBar, 1, 12);
        if (wasOff) {
            mBeat = -1;
            mUntilNext = 0.0;
        }
        mUntilNext = std::min(mUntilNext, mFramesPerBeat);
    }
    /** Index of the beat that sounded last, counting from 0 at the bar line; -1 when off. */
    int beat() const noexcept { return mFramesPerBeat > 0.0 ? mBeat : -1; }

    void process(float* left, float* right, int frames) noexcept {
        for (int i = 0; i < frames; ++i) {
            if (mFramesPerBeat > 0.0) {
                if (mUntilNext <= 0.0) {
                    mUntilNext += mFramesPerBeat;
                    mBeat = (mBeat + 1) % mBeats;
                    const bool accent = mBeat == 0 && mBeats > 1;
                    mLevel = accent ? 0.42f : 0.26f;
                    mPhase = 0.0f;
                    mStep = (accent ? 1980.0f : 1320.0f) / mRate;
                }
                mUntilNext -= 1.0;
            }
            if (mLevel > 1.0e-4f) {
                mPhase += mStep;
                const float x = mLevel * std::sin(6.2831853f * mPhase);
                left[i] += x;
                right[i] += x;
                mLevel *= 1.0f - 95.0f / mRate;
            }
        }
    }

private:
    float mRate{48000.0f};
    double mFramesPerBeat{0.0}, mUntilNext{0.0};
    int mBeats{4}, mBeat{-1};
    float mLevel{0.0f}, mPhase{0.0f}, mStep{0.0f};
};

}  // namespace perde
