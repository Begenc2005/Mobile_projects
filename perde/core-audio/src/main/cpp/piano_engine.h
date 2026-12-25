#pragma once

#include <array>
#include <atomic>
#include <cstdint>

#include "drums.h"
#include "effects.h"
#include "engine_event.h"
#include "limiter.h"
#include "piano_voice.h"
#include "sample_voice.h"
#include "spsc_queue.h"

namespace perde {

/** Touch-to-callback delays, accumulated on the audio thread and read from anywhere. */
struct InputDelayStats {
    std::atomic<int64_t> lastNanos{0};
    std::atomic<int64_t> maxNanos{0};
    std::atomic<int64_t> totalNanos{0};
    std::atomic<int64_t> count{0};
};

/**
 * The platform-independent instrument. It knows nothing about Oboe or Android, which is what
 * lets the same code be tested on a desktop and render songs to a file faster than real time.
 *
 * Threads: post() from the main thread, postMidi() from the MIDI thread, render() from the audio
 * thread, setInstrument() from any one control thread, prepare() only while no render() can run.
 */
class PianoEngine {
public:
    static constexpr int kPolyphony = 64;
    static constexpr int kChannels = 2;
    static constexpr int kPlayer = 0;
    static constexpr int kSong = 1;

    PianoEngine() = default;
    ~PianoEngine();

    /** Allocates. Call before the stream starts; silences everything and drops stale notes. */
    void prepare(float sampleRate);

    bool post(const EngineEvent& event) noexcept;
    bool postMidi(const EngineEvent& event) noexcept;

    /**
     * Used for notes struck from now on; sounding ones finish on the old instrument. Null, or a
     * note whose recordings are still loading, plays the built-in synthesized piano instead.
     */
    void setInstrument(const Instrument* instrument) noexcept {
        mInstrument.store(instrument, std::memory_order_release);
    }

    /** A second instrument that sounds with the first; null for none. */
    void setLayer(const Instrument* instrument) noexcept {
        mLayer.store(instrument, std::memory_order_release);
    }

    /** Replaces the synthesized drums. Only while no render() can run. */
    void setDrums(const Instrument& kit) { mRhythm.setKit(kit); }

    /** Audio thread. Writes interleaved stereo. No allocation, locks, logging or system calls. */
    void render(float* interleaved, int frames, int64_t nowNanos) noexcept;

    int activeVoices() const noexcept { return mActiveVoices.load(std::memory_order_relaxed); }
    int64_t droppedEvents() const noexcept { return mDropped.load(std::memory_order_relaxed); }
    /** Grows with every callback; lets the owner of an old instrument wait one out. */
    int64_t callbacks() const noexcept { return mCallbacks.load(std::memory_order_acquire); }
    /** Smoothed loudness of the output, for visuals. */
    float loudness() const noexcept { return mLoudness.load(std::memory_order_relaxed); }
    int metronomeBeat() const noexcept { return mBeat.load(std::memory_order_relaxed); }
    /** CLOCK_MONOTONIC time of the last bar line of the rhythm; 0 while there is none. */
    int64_t barNanos() const noexcept { return mBarNanos.load(std::memory_order_relaxed); }
    const InputDelayStats& inputDelay() const noexcept { return mInputDelay; }
    void resetStats() noexcept;

private:
    // Stolen voices fade out in spare slots, so 64 full voices still sound meanwhile.
    static constexpr int kSpareSlots = 16;
    static constexpr int kSlots = kPolyphony + kSpareSlots;
    static constexpr int kMaxScheduled = 1024;

    struct Voice {
        PianoVoice synth;
        SampleVoice sampled;
        bool active{false}, usesSamples{false};
        bool layer{false};
        bool keyDown{false}, damped{false}, fading{false}, sostenuto{false};
        int note{0}, channel{0};
        uint32_t serial{0};
        float level{0.0f}, fade{1.0f}, fadeStep{0.0f}, gain{1.0f};
        float ring{1.0f};  // what a half-pressed pedal has left of the note
        float lastLeft{0.0f}, lastRight{0.0f};
    };
    struct Pedals {
        bool sustain{false}, sostenuto{false}, soft{false};
    };

    void accept(const EngineEvent& event, int64_t nowNanos) noexcept;
    void handle(const EngineEvent& event, int64_t nowNanos) noexcept;
    void noteOn(int note, float velocity, int channel) noexcept;
    /** Without samples to play, a layer stays silent and the main instrument is synthesized. */
    void strike(const Instrument* instrument, bool layer, int note, float velocity, int channel) noexcept;
    void noteOff(int note, int channel) noexcept;
    bool heldByPedal(const Voice& voice) const noexcept;
    void dampIfFree(Voice& voice) noexcept;
    void damp(Voice& voice) noexcept;
    void fadeOut(Voice& voice, float seconds) noexcept;
    void end(Voice& voice) noexcept;
    void renderVoice(Voice& voice, float* left, float* right, int frames) noexcept;
    void renderBlock(float* interleaved, int frames) noexcept;
    Voice& claimSlot() noexcept;
    void stealOne() noexcept;

    SpscQueue<EngineEvent, 2048> mQueue;
    SpscQueue<EngineEvent, 1024> mMidiQueue;
    std::atomic<const Instrument*> mInstrument{nullptr};
    const Instrument* mCurrent{nullptr};
    std::atomic<const Instrument*> mLayer{nullptr};
    const Instrument* mCurrentLayer{nullptr};
    float mLayerLevel{0.6f};
    std::array<Voice, kSlots> mVoices;
    std::array<Pedals, kChannels> mPedals;
    std::array<float, kChannels> mChannelGain{1.0f, 1.0f};

    /** Future events, latest first, so that the next one is popped off the end. */
    std::array<EngineEvent, kMaxScheduled> mScheduled;
    int mScheduledCount{0};
    double mBlockNanos{0.0};  // smoothed start time of the current callback

    /** Per-frame gain of notes that only the sustain pedal keeps alive. */
    float ringCoef() const noexcept;
    void updateResonance() noexcept;

    StringResonance mStrings;
    Reverb mReverb;
    Chorus mChorus;
    Echo mEcho;
    Tremolo mTremolo;
    Warmth mWarmth;
    OctaveUp mOctave;
    Equalizer mEqualizer;
    RhythmSection mRhythm;
    Limiter mLimiter;
    Smoothed mGain{1.0f, 1.0f}, mWet{0.22f, 0.22f}, mChorusDepth, mEchoWet, mWarm, mSway, mGlow;

    float mSampleRate{48000.0f};
    float mA4{440.0f};
    float mSustainLevel{1.0f}, mRingCoef{1.0f}, mResonanceAmount{0.6f};
    uint32_t mSerial{0};
    // Residue of a voice that had to be cut mid-fade, bled off smoothly instead of clicking.
    float mResidueL{0.0f}, mResidueR{0.0f};
    float mResidueCoef{0.98f};
    float mPower{0.0f};

    std::atomic<int> mActiveVoices{0};
    std::atomic<int64_t> mDropped{0};
    std::atomic<int64_t> mCallbacks{0};
    std::atomic<float> mLoudness{0.0f};
    std::atomic<int> mBeat{-1};
    std::atomic<int64_t> mBarNanos{0};
    InputDelayStats mInputDelay;
};

}  // namespace perde
