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
    void start(int note, float velocity, float a4Hz, float sampleRate, uint32_t serial) noexcept;

    /** Key went up. The voice keeps sounding if the sustain pedal is held. */
    void keyUp(bool sustainDown) noexcept;

    /** Sustain pedal went up: damp the string unless its key is still held. */
    void pedalUp() noexcept;

    /** Fades to silence over the given time; used for stealing, retriggering and panic. */
    void fadeOut(float seconds) noexcept;

    /** Stops at once. Read lastLeft()/lastRight() first to compensate for the step. */
    void kill() noexcept { mActive = false; }

    /** Adds `frames` (<= kMaxBlock) samples to the two mix buffers. */
    void renderAdd(float* left, float* right, int frames) noexcept;

    bool active() const noexcept { return mActive; }
    bool fading() const noexcept { return mFading; }
    bool keyDown() const noexcept { return mKeyDown; }
    bool damped() const noexcept { return mDamped; }
    int note() const noexcept { return mNote; }
    uint32_t serial() const noexcept { return mSerial; }
    float level() const noexcept { return mLevel; }
    float lastLeft() const noexcept { return mLastLeft; }
    float lastRight() const noexcept { return mLastRight; }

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

    void damp() noexcept;
    float nextNoise() noexcept;

    ModeBank mPrompt{};
    ModeBank mAfter{};

    bool mActive{false};
    bool mKeyDown{false};
    bool mDamped{false};
    bool mFading{false};
    int mNote{0};
    uint32_t mSerial{0};
    float mSampleRate{48000.0f};

    float mAttack{0.0f};
    float mAttackCoef{0.0f};
    float mEnvelope{1.0f};
    float mEnvelopeCoef{1.0f};
    float mFadeStep{0.0f};
    float mFade{1.0f};

    uint32_t mNoiseState{1};
    float mNoiseGain{0.0f};
    float mNoiseDecay{0.0f};
    float mNoiseLpCoef{0.0f};
    float mNoiseLp1{0.0f};
    float mNoiseLp2{0.0f};

    float mPromptL{0.0f}, mPromptR{0.0f}, mAfterL{0.0f}, mAfterR{0.0f};
    float mLevel{0.0f};
    float mLastLeft{0.0f}, mLastRight{0.0f};
};

}  // namespace perde
