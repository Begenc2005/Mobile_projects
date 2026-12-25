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

/**
 * The strings nobody struck. While the dampers are up they answer whatever is played, each at its
 * own pitch and overtones, and that shimmer is most of what a pressed pedal sounds like. Two tuned
 * loops per pitch class, an octave and a hair apart, stand in for the open strings.
 */
class StringResonance {
public:
    void prepare(float rate) {
        mRate = rate;
        size_t size = 256;
        while (size < static_cast<size_t>(rate / 38.0f)) size *= 2;
        mMask = size - 1;
        for (auto& s : mStrings) {
            s.line.assign(size, 0.0f);
            s.tone = 0.0f;
        }
        mWrite = 0;
        mQuiet = 0;
        mOut.now = mOut.target;
        mTone = 1.0f - std::exp(-6.2831853f * 3400.0f / rate);
        mCut = 1.0f - std::exp(-6.2831853f * 150.0f / rate);
        tune(mA4);
        set(mOpen, mAmount);
    }

    void tune(float a4) noexcept {
        mA4 = a4;
        for (size_t i = 0; i < kCount; ++i) {
            // E1 to D#2, then the same an octave higher; the hair of detuning keeps them apart.
            const float key = 28.0f + static_cast<float>(i % 12) + (i < 12 ? 0.0f : 12.03f);
            mStrings[i].length = mRate * std::exp2((69.0f - key) / 12.0f) / a4;
        }
        set(mOpen, mAmount);
    }

    /** `open` 0..1: how long the strings may ring; 0 has the dampers on them. */
    void set(float open, float amount) noexcept {
        mOpen = open;
        mAmount = amount;
        const float seconds = open > 0.0f ? 0.4f + 5.6f * open : 0.16f;
        for (auto& s : mStrings) {
            s.feedback = std::pow(10.0f, -3.0f * s.length / (mRate * seconds));
        }
        mOut.target = open > 0.0f ? amount * (0.35f + 0.65f * open) : 0.0f;
    }

    void process(float* left, float* right, int frames) noexcept {
        if (mOut.target <= 0.0f && mOut.now < 1.0e-4f) {
            if (mQuiet > static_cast<int>(mMask)) return;  // rung out: nothing left in the loops
            mQuiet += frames;
        } else {
            mQuiet = 0;
        }
        const float out = mOut.next(1.0f - std::exp(-static_cast<float>(frames) / (0.05f * mRate)));
        const float feed = mOut.target > 0.0f ? 1.0f : 0.0f;
        for (int f = 0; f < frames; ++f) {
            // Only what the soundboard passes on, without the rumble.
            const float x = 0.5f * (left[f] + right[f]);
            mLow += (x - mLow) * mCut;
            const float in = (x - mLow) * feed;
            float sum[2] = {0.0f, 0.0f};
            for (size_t i = 0; i < kCount; ++i) {
                String& s = mStrings[i];
                const auto whole = static_cast<size_t>(s.length);
                const float t = s.length - static_cast<float>(whole);
                const float a = s.line[(mWrite - whole) & mMask];
                const float b = s.line[(mWrite - whole - 1) & mMask];
                s.tone += (a + (b - a) * t - s.tone) * mTone;
                const float y = s.tone;
                s.line[mWrite & mMask] = in + y * s.feedback;
                sum[(i ^ (i / 12)) & 1] += (i & 2) ? y : -y;
            }
            ++mWrite;
            left[f] += out * kLevel * (sum[0] + 0.3f * sum[1]);
            right[f] += out * kLevel * (sum[1] + 0.3f * sum[0]);
        }
    }

private:
    static constexpr size_t kCount = 24;
    static constexpr float kLevel = 0.0105f;
    struct String {
        std::vector<float> line;
        float length{1000.0f}, feedback{0.0f}, tone{0.0f};
    };
    float mRate{48000.0f}, mA4{440.0f};
    float mOpen{0.0f}, mAmount{0.6f};
    float mTone{0.3f}, mCut{0.02f}, mLow{0.0f};
    size_t mMask{255}, mWrite{0};
    int mQuiet{0};
    Smoothed mOut;
    std::array<String, kCount> mStrings;
};

/**
 * A room around the instrument: a handful of early reflections, then a sixteen-line feedback
 * network whose lines drift by a few samples, which keeps the tail smooth instead of metallic.
 */
class Reverb {
public:
    struct Space {
        float seconds, size, dampingHz, preDelayMs, early;
    };
    static constexpr std::array<Space, 4> kSpaces = {{
            {0.60f, 0.42f, 5200.0f, 1.0f, 0.55f},   // room
            {2.10f, 1.00f, 5400.0f, 16.0f, 0.34f},  // concert hall
            {5.20f, 1.45f, 3800.0f, 30.0f, 0.16f},  // cathedral
            {1.50f, 0.60f, 8200.0f, 4.0f, 0.10f},   // plate
    }};

    void prepare(float rate) {
        mRate = rate;
        for (auto& line : mLines) line.allocate(static_cast<size_t>(0.13f * rate) + 32);
        for (auto& line : mDiffusers) line.allocate(static_cast<size_t>(0.03f * rate) + 8);
        for (auto& line : mPre) line.allocate(static_cast<size_t>(0.16f * rate) + 8);
        mState = {};
        mRumble = {};
        mCut = 1.0f - std::exp(-6.2831853f * 140.0f / rate);
        setSpace(mSpace);
    }

    void setSpace(int index) noexcept {
        constexpr std::array<float, kCount> kMs = {
                29.7f, 31.9f, 34.3f, 37.1f, 40.7f, 43.3f, 46.1f, 49.7f,
                53.3f, 56.9f, 60.1f, 63.7f, 67.3f, 71.9f, 75.1f, 79.3f};
        constexpr std::array<float, 8> kDiffuserMs = {4.7f, 7.9f, 12.1f, 19.3f,
                                                      5.3f, 8.7f, 13.3f, 21.1f};
        constexpr std::array<float, 12> kEarlyMs = {7.3f,  13.1f, 21.7f, 31.3f, 43.9f, 61.1f,
                                                    9.1f,  15.7f, 24.1f, 35.9f, 48.7f, 66.7f};
        mSpace = std::clamp(index, 0, static_cast<int>(kSpaces.size()) - 1);
        const Space& s = kSpaces[static_cast<size_t>(mSpace)];
        for (size_t i = 0; i < kCount; ++i) {
            mLength[i] = std::floor(kMs[i] * s.size * 0.001f * mRate) + kDrift + 2.0f;
            mFeedback[i] = std::pow(10.0f, -3.0f * mLength[i] / (mRate * s.seconds)) * 0.25f;
        }
        for (size_t i = 0; i < mDiffuserLength.size(); ++i) {
            const float size = std::min(1.0f, 0.4f + 0.6f * s.size);
            mDiffuserLength[i] = static_cast<size_t>(kDiffuserMs[i] * size * 0.001f * mRate) | 1u;
        }
        for (size_t i = 0; i < mEarly.size(); ++i) {
            mEarly[i] = 1 + static_cast<size_t>((s.preDelayMs * 0.4f + kEarlyMs[i] * s.size) *
                                                0.001f * mRate);
        }
        mEarlyLevel = s.early;
        mPreLength = std::max<size_t>(1, static_cast<size_t>(s.preDelayMs * 0.001f * mRate));
        mDamping = 1.0f - std::exp(-6.2831853f * s.dampingHz / mRate);
        // Longer tails hold more energy; keep the spaces about equally loud.
        mLevel = 0.62f / std::sqrt(0.35f + 0.65f * s.seconds);
    }

    /** Adds the reverberation of (inL, inR) to (left, right). */
    void process(const float* inL, const float* inR, float* left, float* right, int frames,
                 float wet) noexcept {
        // The drift moves so slowly that once per block is enough.
        float whole[kCount];
        for (size_t i = 0; i < kCount; ++i) {
            const float x = mPhase + static_cast<float>(i) * 0.0625f;
            const float p = x - std::floor(x);
            whole[i] = mLength[i] + kDrift * (p < 0.5f ? 4.0f * p - 1.0f : 3.0f - 4.0f * p);
        }
        const float next = 0.31f * static_cast<float>(frames) / mRate;
        const float drift = 4.0f * kDrift * 0.31f / mRate;
        const float level = wet * mLevel;
        const float early = wet * mEarlyLevel;
        for (int f = 0; f < frames; ++f) {
            float in[2] = {inL[f], inR[f]};
            for (size_t c = 0; c < 2; ++c) {
                mRumble[c] += (in[c] - mRumble[c]) * mCut;
                mPre[c].write(in[c] - 0.75f * mRumble[c]);
            }
            float reflected[2] = {0.0f, 0.0f};
            for (size_t i = 0; i < 6; ++i) {
                const float gain = 0.62f - 0.08f * static_cast<float>(i);
                reflected[0] += gain * mPre[i & 1].read(mEarly[i]);
                reflected[1] += gain * mPre[1 - (i & 1)].read(mEarly[i + 6]);
            }
            float a = mPre[0].read(mPreLength);
            float b = mPre[1].read(mPreLength);
            for (size_t i = 0; i < 4; ++i) {
                a = diffuse(i, a);
                b = diffuse(i + 4, b);
            }
            float d[kCount];
            for (size_t i = 0; i < kCount; ++i) {
                const float p = mPhase + static_cast<float>(i) * 0.0625f;
                const float sign = p - std::floor(p) < 0.5f ? 1.0f : -1.0f;
                const float at = whole[i] + sign * drift * static_cast<float>(f);
                mState[i] += (mLines[i].readBetween(at) - mState[i]) * mDamping;
                d[i] = mState[i];
            }
            float outL = 0.0f, outR = 0.0f;
            for (size_t i = 0; i < kCount; i += 4) {
                outL += d[i] - d[i + 2];
                outR += d[i + 1] - d[i + 3];
            }
            left[f] += level * outL + early * reflected[0];
            right[f] += level * outR + early * reflected[1];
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
                mLines[i].write(((i & 1) ? b : a) * 0.36f + d[i] * mFeedback[i]);
            }
        }
        mPhase += next;
        mPhase -= std::floor(mPhase);
    }

private:
    static constexpr size_t kCount = 16;
    static constexpr float kDrift = 7.0f;

    float diffuse(size_t i, float x) noexcept {
        const float old = mDiffusers[i].read(mDiffuserLength[i]);
        const float in = x - 0.6f * old;
        mDiffusers[i].write(in);
        return old + 0.6f * in;
    }

    float mRate{48000.0f};
    int mSpace{1};
    std::array<DelayLine, kCount> mLines;
    std::array<DelayLine, 8> mDiffusers;
    std::array<DelayLine, 2> mPre;
    std::array<float, kCount> mLength{}, mState{}, mFeedback{};
    std::array<size_t, 8> mDiffuserLength{};
    std::array<size_t, 12> mEarly{};
    std::array<float, 2> mRumble{};
    size_t mPreLength{1};
    float mDamping{0.5f}, mCut{0.02f}, mPhase{0.0f}, mLevel{0.4f}, mEarlyLevel{0.3f};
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

/** Moves the sound from side to side and back, as the case of an old electric piano does. */
class Tremolo {
public:
    void prepare(float rate) noexcept {
        mRate = rate;
        mPhase = 0.0f;
    }
    void setRate(float hz) noexcept { mHz = std::clamp(hz, 0.2f, 12.0f); }
    void process(float* left, float* right, int frames, float depth) noexcept {
        const float step = mHz / mRate;
        for (int f = 0; f < frames; ++f) {
            mPhase += step;
            if (mPhase >= 1.0f) mPhase -= 1.0f;
            const float x = mPhase < 0.5f ? 4.0f * mPhase - 1.0f : 3.0f - 4.0f * mPhase;
            const float s = depth * 0.62f * x * (1.5f - 0.5f * x * x);
            left[f] *= 1.0f + s - 0.18f * depth;
            right[f] *= 1.0f - s - 0.18f * depth;
        }
    }

private:
    float mRate{48000.0f}, mHz{4.5f}, mPhase{0.0f};
};

/** Rounds the peaks, thickens what is below them and takes the edge off the top. */
class Warmth {
public:
    void prepare(float rate) noexcept {
        mCut = 1.0f - std::exp(-6.2831853f * 5200.0f / rate);
        mBlock = 1.0f - std::exp(-6.2831853f * 12.0f / rate);
        mLow[0] = mLow[1] = mStill[0] = mStill[1] = 0.0f;
    }
    void process(float* left, float* right, int frames, float amount) noexcept {
        run(0, left, frames, amount);
        run(1, right, frames, amount);
    }

private:
    void run(size_t c, float* x, int frames, float amount) noexcept {
        const float drive = 1.0f + 5.0f * amount;
        const float back = 1.0f / (1.0f + 3.0f * amount);
        for (int f = 0; f < frames; ++f) {
            // Slightly lopsided, for the even overtones that make it sound warm and not harsh.
            const float in = x[f] * drive + 0.12f * amount;
            const float bent = in / (1.0f + std::fabs(in));
            mStill[c] += (bent - mStill[c]) * mBlock;
            const float y = (bent - mStill[c]) * back * 1.35f;
            mLow[c] += (y - mLow[c]) * mCut;
            const float soft = y + (mLow[c] - y) * 0.6f * amount;
            x[f] += (soft - x[f]) * std::min(1.0f, amount * 4.0f);
        }
    }
    float mCut{0.4f}, mBlock{0.001f};
    float mLow[2]{}, mStill[2]{};
};

/**
 * What goes into the reverberation an octave higher: two short windows run over the sound at
 * double speed and take turns, so that neither is heard when it jumps back.
 */
class OctaveUp {
public:
    void prepare(float rate) {
        mWindow = std::floor(0.085f * rate);
        for (auto& line : mLines) line.allocate(static_cast<size_t>(mWindow) + 16);
        mPhase = 0.0f;
        mCut = 1.0f - std::exp(-6.2831853f * 420.0f / rate);
        mLow[0] = mLow[1] = 0.0f;
    }
    /** Adds the octave of (inL, inR) to (outL, outR). */
    void process(const float* inL, const float* inR, float* outL, float* outR, int frames, float amount) noexcept {
        for (int f = 0; f < frames; ++f) {
            const float in[2] = {inL[f], inR[f]};
            mPhase += 1.0f / mWindow;
            if (mPhase >= 1.0f) mPhase -= 1.0f;
            const float other = mPhase < 0.5f ? mPhase + 0.5f : mPhase - 0.5f;
            const float g = mPhase < 0.5f ? 2.0f * mPhase : 2.0f - 2.0f * mPhase;  // triangles that add up to one
            float* out[2] = {outL, outR};
            for (size_t c = 0; c < 2; ++c) {
                mLow[c] += (in[c] - mLow[c]) * mCut;
                mLines[c].write(in[c] - 0.8f * mLow[c]);
                const float a = mLines[c].readBetween(1.0f + (1.0f - mPhase) * mWindow);
                const float b = mLines[c].readBetween(1.0f + (1.0f - other) * mWindow);
                out[1 - c][f] += amount * (a * g + b * (1.0f - g));
            }
        }
    }

private:
    float mWindow{4000.0f}, mPhase{0.0f}, mCut{0.05f};
    float mLow[2]{};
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

}  // namespace perde
