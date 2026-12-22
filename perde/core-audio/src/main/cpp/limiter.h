#pragma once

#include <algorithm>
#include <cmath>

namespace perde {

/**
 * Keeps thick chords clean without adding latency. A gentle compressor does the work; whatever
 * slips past its attack is rounded off below the ceiling, never chopped flat.
 */
class Limiter {
public:
    static constexpr float kCeiling = 0.94f;

    void prepare(float sampleRate) noexcept {
        mAttack = 1.0f - std::exp(-1.0f / (0.0012f * sampleRate));
        mRelease = 1.0f - std::exp(-1.0f / (0.18f * sampleRate));
        mPeak = 0.0f;
    }

    void process(float* left, float* right, int frames) noexcept {
        for (int i = 0; i < frames; ++i) {
            const float in = std::max(std::fabs(left[i]), std::fabs(right[i]));
            mPeak += (in - mPeak) * (in > mPeak ? mAttack : mRelease);
            if (mPeak > kThreshold) {
                // Above the threshold the level grows at a fifth of the pace.
                const float gain = (kThreshold + (mPeak - kThreshold) * 0.2f) / mPeak;
                left[i] *= gain;
                right[i] *= gain;
            }
            left[i] = round(left[i]);
            right[i] = round(right[i]);
        }
    }

private:
    static constexpr float kThreshold = 0.62f;
    static constexpr float kKnee = 0.70f;

    static float round(float x) noexcept {
        const float size = std::fabs(x);
        if (size <= kKnee) return x;
        constexpr float kRoom = kCeiling - kKnee;
        const float over = (size - kKnee) / kRoom;
        return std::copysign(kKnee + kRoom * over / (1.0f + over), x);
    }

    float mAttack{0.02f}, mRelease{0.0001f};
    float mPeak{0.0f};
};

}  // namespace perde
