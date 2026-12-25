#pragma once

#include <cstdint>

namespace perde {

enum class EventType : int32_t {
    NoteOn,           // note, value: velocity 0..1
    NoteOff,          // note
    Sustain,          // value: 0 = up, 1 = down
    Sostenuto,        // value: 0 = up, 1 = down
    Soft,             // value: 0 = up, 1 = down
    AllNotesOff,      // every channel
    StopChannel,      // drops the channel's scheduled events and silences it
    Tuning,           // value: frequency of A4 in Hz
    MasterGain,       // value: linear gain
    ChannelGain,      // value: linear gain
    ReverbSpace,      // note: index into Reverb::kSpaces
    ReverbAmount,     // value: 0..1
    ChorusAmount,     // value: 0..1
    EchoAmount,       // value: 0..1
    EchoTime,         // value: seconds
    EqBand,           // note: band 0..2, value: decibels
    Metronome,        // value: beats per minute, 0 = off; note: beats per bar
    SustainLevel,     // value: 0..1, how long the sustain pedal lets notes ring; 1 = their full life
    ResonanceAmount,  // value: 0..1, how much the undamped strings answer
    Groove,           // note: 0 = the metronome's click, 1.. = a drum pattern
    DrumLevel,        // value: 0..1, loudness of the click and the drums
    LayerLevel,       // value: 0..1, loudness of the second instrument
    Warmth,           // value: 0..1, soft saturation as from tape and tubes
    Tremolo,          // value: 0..1, sound that sways between left and right
    TremoloRate,      // value: sways per second
    Shimmer,          // value: 0..1, the octave above glowing in the reverberation
};

struct EngineEvent {
    EventType type{EventType::AllNotesOff};
    int32_t note{0};
    float value{0.0f};
    /** 0 = the player, 1 = a song that is being played back. Each has its own pedals. */
    int32_t channel{0};
    /** CLOCK_MONOTONIC time of the originating input event; 0 when it should not be measured. */
    int64_t timeNanos{0};
    /** CLOCK_MONOTONIC time at which to act, on the exact sample; 0 means as soon as possible. */
    int64_t dueNanos{0};
};

}  // namespace perde
