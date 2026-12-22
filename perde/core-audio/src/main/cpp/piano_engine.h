#pragma once

#include <array>
#include <atomic>
#include <cstdint>

#include "engine_event.h"
#include "limiter.h"
#include "piano_voice.h"
#include "soundboard.h"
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
 * lets the same code be tested on a desktop.
 *
 * Threads: post() from one input thread, render() from the audio thread, prepare() only while
 * no render() can run.
 */
class PianoEngine {
public:
    static constexpr int kPolyphony = 64;

    /** Allocates. Call before the stream starts; silences everything and empties the queue. */
    void prepare(float sampleRate);

    /** Input thread. Lock-free; returns false if the queue is full. */
    bool post(const EngineEvent& event) noexcept;

    /** Audio thread. Writes interleaved stereo. No allocation, locks, logging or system calls. */
    void render(float* interleaved, int frames, int64_t nowNanos) noexcept;

    int activeVoices() const noexcept { return mActiveVoices.load(std::memory_order_relaxed); }
    int64_t droppedEvents() const noexcept { return mDropped.load(std::memory_order_relaxed); }
    const InputDelayStats& inputDelay() const noexcept { return mInputDelay; }
    void resetStats() noexcept;

private:
    // Stolen voices fade out in spare slots, so 64 full voices still sound meanwhile.
    static constexpr int kSpareSlots = 16;
    static constexpr int kSlots = kPolyphony + kSpareSlots;
    static constexpr float kWet = 0.085f;

    void handle(const EngineEvent& event, int64_t nowNanos) noexcept;
    void noteOn(int note, float velocity) noexcept;
    void noteOff(int note) noexcept;
    PianoVoice& claimSlot() noexcept;
    void stealOne() noexcept;

    SpscQueue<EngineEvent, 1024> mQueue;
    std::array<PianoVoice, kSlots> mVoices;
    Soundboard mSoundboard;
    Limiter mLimiter;

    float mSampleRate{48000.0f};
    float mA4{440.0f};
    float mGain{1.0f};
    float mTargetGain{1.0f};
    float mGainCoef{0.01f};
    bool mSustain{false};
    uint32_t mSerial{0};
    // Residue of a voice that had to be cut mid-fade, bled off smoothly instead of clicking.
    float mResidueL{0.0f}, mResidueR{0.0f};
    float mResidueCoef{0.98f};

    std::atomic<int> mActiveVoices{0};
    std::atomic<int64_t> mDropped{0};
    InputDelayStats mInputDelay;
};

}  // namespace perde
