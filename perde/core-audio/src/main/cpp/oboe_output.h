#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <memory>
#include <mutex>

#include "piano_engine.h"

namespace perde {

struct OutputReport {
    bool running{false};
    bool exclusive{false};
    bool lowLatency{false};
    bool aaudio{false};
    int sampleRate{0};
    int framesPerBurst{0};
    int bufferFrames{0};
    int underruns{0};
    int restarts{0};
    double outputLatencyMs{-1.0};  // negative while the device has not reported a timestamp yet
    double peakLoad{0.0};          // share of the callback deadline used, worst case
};

/**
 * Owns the Oboe stream and feeds it from a PianoEngine.
 *
 * start(), stop(), tune() and report() run on control threads and share a mutex. The audio callback
 * never touches that mutex: it only reads members that are constant while the stream runs, and
 * atomics.
 */
class OboeOutput : public oboe::AudioStreamDataCallback,
                   public oboe::AudioStreamErrorCallback,
                   public std::enable_shared_from_this<OboeOutput> {
public:
    explicit OboeOutput(PianoEngine& engine) : mEngine(engine) {}

    bool start();
    void stop();
    /** Grows the device buffer by one burst after new underruns. Call about twice a second. */
    void tune();
    OutputReport report();

    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    bool openLocked();
    void closeLocked();

    PianoEngine& mEngine;
    std::mutex mControl;
    std::shared_ptr<oboe::AudioStream> mStream;
    bool mWanted{false};
    int mSeenUnderruns{0};
    int mRestarts{0};

    double mNanosPerFrame{0.0};
    std::atomic<float> mPeakLoad{0.0f};
};

}  // namespace perde
