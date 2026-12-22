#pragma once

#include <cstdint>

#include "instrument.h"

namespace perde {

/** One note of a sampled instrument: up to four zones sounding together. Audio thread only. */
class SampleVoice {
public:
    /** Returns false, changing nothing, when no recording for this note is loaded yet. */
    bool start(const Instrument& instrument, int note, float velocity, float a4Hz,
               float sampleRate) noexcept;
    void release() noexcept;
    /** Adds `frames` (<= kMaxBlock) samples and returns the current level, 0 when finished. */
    float renderAdd(float* left, float* right, int frames) noexcept;
    /** Must be called once per successful start(), when the voice falls silent. */
    void finish() noexcept;

private:
    static constexpr int kBlock = 64;  // = kMaxBlock

    /** Attack is linear; decay and release are linear in decibels, as the format defines. */
    struct Envelope {
        enum class Stage : uint8_t { Delay, Attack, Hold, Decay, Sustain, Release, Done };
        Stage stage{Stage::Delay};
        float level{0.0f};
        int remaining{0};
        float attackStep{0.0f}, decayCoef{1.0f}, releaseCoef{1.0f}, sustain{1.0f};
        int holdFrames{0};
        bool brisk{true};       // attack too short to be heard as a swell
        bool letGoLater{false};

        void start(float delay, float attack, float hold, float decay, float sustainLevel,
                   float release, float rate) noexcept;
        void renderGain(float* gain, int frames) noexcept;
        void letGo() noexcept;
    };

    /** The slower, linear envelope that moves pitch and filter; advanced once per block. */
    struct ModEnvelope {
        float time{0.0f}, level{0.0f}, releaseFrom{0.0f};
        bool released{false};
        float at(const Zone& z, float seconds) noexcept;
    };

    struct Oscillator {
        const Zone* zone{nullptr};
        const Sample* sample{nullptr};
        double position{0.0};
        double baseStep{1.0};
        uint32_t end{0}, loopStart{0}, loopEnd{0};
        bool loops{false};
        bool done{false};
        float gainL{0.0f}, gainR{0.0f};
        Envelope envelope;
        ModEnvelope modulation;
        float lfoTime{0.0f};
        // Treble shelf: carries the colour smoothly from one recorded loudness to the next.
        float shelf{0.0f};
        float low[2]{};
        // Low-pass filter, transposed direct form II, two channels.
        bool filtered{false};
        float b0{1.0f}, b1{0.0f}, a1{0.0f}, a2{0.0f};
        float z1[2]{}, z2[2]{};
    };

    void setUp(Oscillator& o, const Zone& z, float loudness) noexcept;
    /** Interpolated frames from the recording; returns how many there were. */
    int read(Oscillator& o, double step, float wave[2][kBlock], int frames) const noexcept;
    void updateFilter(Oscillator& o, float cents) noexcept;

    const Instrument* mInstrument{nullptr};
    const Zone* mReleaseZone{nullptr};
    int mNote{60};
    float mVelocity{0.0f}, mLoudness{0.0f}, mMasterCents{0.0f}, mHeldSeconds{0.0f},
            mShelfCoef{0.2f};
    Oscillator mOscillators[Instrument::kMaxZonesPerNote + 1];  // the last one for the damper
    int mCount{0};
    float mRate{48000.0f};
};

}  // namespace perde
