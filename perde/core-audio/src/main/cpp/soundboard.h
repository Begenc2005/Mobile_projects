#pragma once

#include <array>
#include <cmath>
#include <cstddef>
#include <vector>

namespace perde {

/**
 * Small fixed room / soundboard bloom: an 8-line feedback delay network with a Hadamard matrix.
 * It keeps the dry synthesis from sounding boxed-in. Memory is allocated in prepare() only.
 */
class Soundboard {
public:
    void prepare(float sampleRate) {
        constexpr std::array<float, kLines> kDelayMs = {13.7f, 17.3f, 21.1f, 24.7f,
                                                        29.9f, 34.3f, 39.7f, 45.1f};
        constexpr float kT60 = 0.95f;
        for (size_t i = 0; i < kLines; ++i) {
            const auto length = static_cast<size_t>(kDelayMs[i] * 0.001f * sampleRate) | 1u;
            mLines[i].assign(length, 0.0f);
            mPos[i] = 0;
            mState[i] = 0.0f;
            const float seconds = static_cast<float>(length) / sampleRate;
            // 1/sqrt(8) normalizes the Hadamard matrix to be lossless before the decay gain.
            mFeedback[i] = std::pow(10.0f, -3.0f * seconds / kT60) * 0.35355339f;
        }
        mDamping = 1.0f - std::exp(-6.2831853f * 4200.0f / sampleRate);
    }

    void reset() noexcept {
        for (size_t i = 0; i < kLines; ++i) {
            for (float& x : mLines[i]) x = 0.0f;
            mState[i] = 0.0f;
        }
    }

    /** Adds the wet signal to the dry one in place. */
    void process(float* left, float* right, int frames, float wet) noexcept {
        for (int f = 0; f < frames; ++f) {
            float d[kLines];
            for (size_t i = 0; i < kLines; ++i) {
                mState[i] += (mLines[i][mPos[i]] - mState[i]) * mDamping;
                d[i] = mState[i];
            }
            const float outL = d[0] - d[2] + d[4] - d[6];
            const float outR = d[1] - d[3] + d[5] - d[7];
            hadamard(d);
            for (size_t i = 0; i < kLines; ++i) {
                mLines[i][mPos[i]] = ((i & 1) ? right[f] : left[f]) + d[i] * mFeedback[i];
                if (++mPos[i] == mLines[i].size()) mPos[i] = 0;
            }
            left[f] += outL * wet;
            right[f] += outR * wet;
        }
    }

private:
    static constexpr size_t kLines = 8;

    static void hadamard(float* d) noexcept {
        for (size_t step = 1; step < kLines; step *= 2) {
            for (size_t i = 0; i < kLines; i += 2 * step) {
                for (size_t j = i; j < i + step; ++j) {
                    const float a = d[j];
                    const float b = d[j + step];
                    d[j] = a + b;
                    d[j + step] = a - b;
                }
            }
        }
    }

    std::array<std::vector<float>, kLines> mLines;
    std::array<size_t, kLines> mPos{};
    std::array<float, kLines> mState{};
    std::array<float, kLines> mFeedback{};
    float mDamping{0.5f};
};

}  // namespace perde
