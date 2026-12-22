#pragma once

#include <algorithm>
#include <cmath>

namespace perde {

/**
 * Stereo-linked peak limiter without look-ahead: it adds no latency and never lets a sample
 * exceed the ceiling, because the detector follows rising peaks instantly.
 */
class Limiter {
public:
    static constexpr float kCeiling = 0.92f;

    void prepare(float sampleRate) noexcept {
        mRelease = std::exp(-1.0f / (0.14f * sampleRate));
        mPeak = 0.0f;
    }

    void process(float* left, float* right, int frames) noexcept {
        for (int i = 0; i < frames; ++i) {
            const float in = std::max(std::fabs(left[i]), std::fabs(right[i]));
            mPeak = std::max(in, mPeak * mRelease);
            if (mPeak > kCeiling) {
                const float gain = kCeiling / mPeak;
                left[i] *= gain;
                right[i] *= gain;
            }
        }
    }

private:
    float mRelease{0.999f};
    float mPeak{0.0f};
};

}  // namespace perde
