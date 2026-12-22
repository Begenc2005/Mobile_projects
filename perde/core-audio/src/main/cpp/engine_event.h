#pragma once

#include <cstdint>

namespace perde {

enum class EventType : int32_t {
    NoteOn,
    NoteOff,
    Sustain,       // value: 0 = up, 1 = down
    AllNotesOff,
    Tuning,        // value: frequency of A4 in Hz
    MasterGain,    // value: linear gain
};

struct EngineEvent {
    EventType type{EventType::AllNotesOff};
    int32_t note{0};
    float value{0.0f};
    /** CLOCK_MONOTONIC time of the originating input event; 0 when it should not be measured. */
    int64_t timeNanos{0};
};

}  // namespace perde
