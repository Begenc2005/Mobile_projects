#pragma once

#include <array>
#include <atomic>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace perde {

/** One recording. Playable as soon as `ready` is set; until then a neighbour stands in for it. */
struct Sample {
    std::vector<int16_t> pcm;  // interleaved if stereo, with guard frames after the end
    /**
     * A struck string loses its overtones within seconds, so the rest of a long recording is kept
     * at half the rate: tail[k] continues at frame split + 2k. Empty when there is no such part.
     */
    std::vector<int16_t> tail;
    uint32_t split{0};
    static constexpr uint32_t kBlend = 2048;  // frames over which pcm hands over to tail
    int channels{1};
    float rate{44100.0f};
    uint32_t frames{0};
    std::atomic<bool> ready{false};
};

/** A key and velocity range of an instrument with everything needed to play it. */
struct Zone {
    int keyLow{0}, keyHigh{127}, velocityLow{0}, velocityHigh{127};
    int sample{-1};
    float rootCents{6000.0f};      // pitch of the recording, tuning included
    float centsPerKey{100.0f};
    uint32_t start{0}, end{0}, loopStart{0}, loopEnd{0};
    bool loops{false}, loopsUntilRelease{false};
    float gain{1.0f};
    float pan{0.0f};               // -1..1
    // Volume envelope: seconds, and the sustain level as an amplitude.
    float delay{0.0f}, attack{0.001f}, hold{0.0f}, decay{0.001f}, sustain{1.0f}, release{0.1f};
    // Modulation envelope and oscillators, all depths in cents (volume in decibels).
    float modDelay{0.0f}, modAttack{0.001f}, modHold{0.0f}, modDecay{0.001f}, modSustain{1.0f},
            modRelease{0.1f};
    float modToPitch{0.0f}, modToFilter{0.0f};
    float lfoDelay{0.0f}, lfoHz{8.176f}, lfoToPitch{0.0f}, lfoToFilter{0.0f}, lfoToVolume{0.0f};
    float vibratoDelay{0.0f}, vibratoHz{8.176f}, vibratoToPitch{0.0f};
    float cutoffCents{13500.0f};
    float resonanceDb{0.0f};
    // Our own additions to the format, in generators it leaves unused.
    bool onRelease{false};         // the damper falling back; played when the note ends
    float releaseDecay{0.0f};      // how much quieter that gets per second of holding, decibels
    float dimDb{0.0f}, shineDb{0.0f};  // treble at the softest and at the hardest touch it covers
};

/**
 * A SoundFont preset. Reads SF2 and SF3 (Ogg Vorbis) files; for our own files a sample may also be
 * a stereo Vorbis stream, which halves the number of oscillators a piano note needs.
 *
 * Built and decoded on worker threads. The audio thread only reads it, and counts the voices that
 * use it in `users` so that the owner knows when it may be deleted.
 */
class Instrument {
public:
    static constexpr int kMaxZonesPerNote = 4;

    /**
     * Parses the file image, which must stay valid until decodeAll() returns. Only pass
     * `allowVorbis` for files that ship with the app: the decoder trusts its input.
     */
    static std::unique_ptr<Instrument> parse(const uint8_t* data, size_t size, int presetIndex,
                                             std::string& error, bool allowVorbis = true);

    /** Decodes every sample, the middle of the keyboard first, on `threads` threads. */
    void decodeAll(int threads, const std::atomic<bool>& cancelled);

    /**
     * Audio thread. Collects the zones for a note whose samples are ready. When the right velocity
     * layer is still loading, the closest loaded layer is used. Returns 0 if nothing is ready.
     */
    int findZones(int key, int velocity, const Zone** out) const noexcept;
    /** The damper sound for a key, or null. */
    const Zone* findRelease(int key) const noexcept;

    const Sample& sample(int index) const noexcept { return *mSamples[static_cast<size_t>(index)]; }
    int sampleCount() const noexcept { return static_cast<int>(mSamples.size()); }
    int readySamples() const noexcept { return mReady.load(std::memory_order_relaxed); }
    /** Memory the decoded recordings take. */
    size_t bytes() const noexcept { return mBytes.load(std::memory_order_relaxed); }
    int zoneCount() const noexcept { return static_cast<int>(mZones.size()); }
    const std::vector<std::string>& presetNames() const noexcept { return mPresetNames; }

    float gain{1.0f};
    mutable std::atomic<int> users{0};

private:
    struct Source {
        const uint8_t* data{nullptr};
        size_t size{0};
        bool vorbis{false};
        float headerRate{44100.0f};
        int key{60};
        int rank{0};        // which layer it belongs to: 0 is decoded first
        bool looped{false};
    };

    void decode(size_t index);

    std::vector<Zone> mZones;
    std::vector<std::unique_ptr<Sample>> mSamples;
    std::vector<Source> mSources;
    std::vector<std::string> mPresetNames;
    std::atomic<int> mReady{0};
    std::atomic<size_t> mBytes{0};
};

}  // namespace perde
