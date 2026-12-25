#pragma once

#include <array>
#include <cstdint>
#include <vector>

#include "instrument.h"

namespace perde {

enum class Drum { Kick, Snare, Closed, Open, Ride, Clap, Rim, Shaker, Dum, Tek, Count };

/**
 * The sounds of the rhythm section: recordings when there are some, otherwise synthesized once so
 * that playing them is only a mix.
 */
class DrumKit {
public:
    /** Allocates; not for the audio thread. */
    void prepare(float sampleRate);
    /** Takes over a decoded kit whose keys are drum * 4 + take. Allocates. */
    void record(const Instrument& kit);
    /** One of the takes of a drum, so that a run of strokes does not sound like a machine. */
    const std::vector<float>& sound(Drum drum, uint32_t turn = 0) const noexcept {
        const auto& takes = mSounds[static_cast<size_t>(drum)];
        const auto count = static_cast<uint32_t>(mTakes[static_cast<size_t>(drum)]);
        return takes[count > 1 ? turn % count : 0];
    }

private:
    float mRate{0.0f};
    static constexpr size_t kDrums = static_cast<size_t>(Drum::Count);
    static constexpr size_t kTakes = 4;
    struct Recording {
        std::vector<float> data;
        float rate{48000.0f};
    };
    void synthesize(float rate);

    std::array<std::array<std::vector<float>, kTakes>, kDrums> mSounds;
    std::array<int, kDrums> mTakes{};
    std::array<std::array<Recording, kTakes>, kDrums> mRecordings;
};

struct GrooveLine {
    Drum drum{Drum::Kick};
    /** One character per step: '.' is a rest, '1' to '9' the strength of the stroke. */
    const char* hits{nullptr};
};

struct Groove {
    int beats;          // in a bar
    int steps;          // in a beat; 3 makes it swing
    int bars;           // until the pattern repeats
    float beatLength;   // in quarter notes: the beats of a 9/8 are eighths
    std::array<GrooveLine, 5> lines;
};

/** Pattern 0 is the plain click of a metronome and has no entry here. */
constexpr int kGrooves = 14;
const Groove& grooveAt(int index) noexcept;

/** Keeps the beat: a click, or a drummer. The clock of both is the same. */
class RhythmSection {
public:
    /** Allocates; not for the audio thread. */
    void prepare(float rate);

    /** Allocates; only while no process() can run. */
    void setKit(const Instrument& kit) { mKit.record(kit); }

    /** bpm counts quarter notes, 0 stops. beatsPerBar only matters for the click. */
    void set(float bpm, int beatsPerBar) noexcept;
    /** Taken over at the next bar line while running. */
    void setGroove(int index) noexcept;
    void setLevel(float level) noexcept;

    /** Index of the beat that sounded last, counting from 0 at the bar line; -1 when off. */
    int beat() const noexcept { return mFramesPerQuarter > 0.0 ? mBeat : -1; }
    /** Frames since the last bar line; negative when there was none yet. */
    int64_t framesSinceBar() const noexcept {
        return mFramesPerQuarter > 0.0 && mBeat >= 0 ? mSinceBar : -1;
    }

    void process(float* left, float* right, int frames) noexcept;

private:
    struct Stroke {
        const std::vector<float>* sound{nullptr};
        size_t at{0};
        float left{0.0f}, right{0.0f};
        Drum drum{Drum::Kick};
        float choke{1.0f};
    };

    void step() noexcept;
    void mix(float* left, float* right, int frames) noexcept;
    void strike(Drum drum, float strength) noexcept;
    double framesPerStep() const noexcept;

    DrumKit mKit;
    std::array<Stroke, 14> mStrokes;
    float mRate{48000.0f};
    double mFramesPerQuarter{0.0}, mUntilNext{0.0};
    int mClickBeats{4}, mBeats{4}, mBeat{-1}, mStep{0}, mBar{0};
    int mGroove{0}, mWanted{0};
    uint32_t mTurn{0};
    int64_t mSinceBar{0};
    float mLevel{0.7f};
    float mClick{0.0f}, mPhase{0.0f}, mPitch{0.0f};
};

}  // namespace perde
