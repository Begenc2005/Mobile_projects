#pragma once

#include <cstdint>

namespace perde {

constexpr int kLowestNote = 21;    // A0
constexpr int kHighestNote = 108;  // C8
/** Largest block a voice renders at once; keeps envelopes and pruning fine-grained. */
constexpr int kMaxBlock = 64;

/**
 * One struck piano string group, synthesized with a bank of decaying resonators.
 *
 * Every partial is stretched by string inharmonicity and rendered twice: a "prompt" mode that is
 * loud and decays quickly, and a slightly detuned "after-sound" mode that is quiet and rings on.
 * Their interaction gives the two-stage decay and slow beating of real multi-string notes.
 * Hammer hardness (velocity) shapes the spectrum, not just the level.
 *
 * All methods are allocation-free and are called on the audio thread only.
 */
class PianoVoice {
public:
    void start(int note, float velocity, float a4Hz, float sampleRate, uint32_t seed) noexcept;

    /** The damper falls back on the string. */
    void damp() noexcept;

    /** Adds `frames` (<= kMaxBlock) samples and returns the current level, 0 when finished. */
    float renderAdd(float* left, float* right, int frames) noexcept;

private:
    static constexpr int kLanes = 8;
    static constexpr int kMaxPartials = 40;

    struct alignas(32) ModeBank {
        float re[kMaxPartials];
        float im[kMaxPartials];
        float c[kMaxPartials];
        float s[kMaxPartials];
        int count;  // always a multiple of kLanes; unused lanes are zero

        void clear() noexcept;
        void set(int i, float amplitude, float hz, float decayPerSecond, float sampleRate) noexcept;
        void render(float* out, int frames) noexcept;
        /** Drops inaudible groups from the top and returns the remaining energy. */
        float prune() noexcept;
    };

    float nextNoise() noexcept;

    ModeBank mPrompt{};
    ModeBank mAfter{};

    bool mDamped{false};
    int mNote{0};
    float mSampleRate{48000.0f};

    float mAttack{0.0f};
    float mAttackCoef{0.0f};
    float mEnvelope{1.0f};
    float mEnvelopeCoef{1.0f};

    uint32_t mNoiseState{1};
    float mNoiseGain{0.0f};
    float mNoiseDecay{0.0f};
    float mNoiseLpCoef{0.0f};
    float mNoiseLp1{0.0f};
    float mNoiseLp2{0.0f};

    float mPromptL{0.0f}, mPromptR{0.0f}, mAfterL{0.0f}, mAfterR{0.0f};
};

}  // namespace perde
