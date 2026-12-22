#include "oboe_output.h"

#include <android/log.h>

#include <algorithm>
#include <ctime>

namespace perde {

namespace {

constexpr const char* kTag = "PerdeAudio";
constexpr int kStartBursts = 2;
constexpr int kMaxBursts = 8;

int64_t monotonicNanos() noexcept {
    timespec now{};
    clock_gettime(CLOCK_MONOTONIC, &now);  // vDSO read, no kernel entry
    return static_cast<int64_t>(now.tv_sec) * 1'000'000'000 + now.tv_nsec;
}

}  // namespace

bool OboeOutput::start() {
    std::lock_guard<std::mutex> lock(mControl);
    mWanted = true;
    if (mStream != nullptr) return true;
    return openLocked();
}

void OboeOutput::stop() {
    std::lock_guard<std::mutex> lock(mControl);
    mWanted = false;
    closeLocked();
}

bool OboeOutput::openLocked() {
    oboe::AudioStreamBuilder builder;
    // No sample rate is requested, so the stream runs at the device's native rate without
    // resampling. Exclusive falls back to Shared inside Oboe when no MMAP endpoint is free.
    builder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setFormatConversionAllowed(true)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setChannelConversionAllowed(true)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Music)
            ->setDataCallback(shared_from_this())
            ->setErrorCallback(shared_from_this());

    oboe::Result result = builder.openStream(mStream);
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "open failed: %s", oboe::convertToText(result));
        mStream.reset();
        return false;
    }

    const int burst = mStream->getFramesPerBurst();
    if (burst > 0) mStream->setBufferSizeInFrames(burst * kStartBursts);
    mNanosPerFrame = 1.0e9 / mStream->getSampleRate();
    mSeenUnderruns = 0;
    mPeakLoad.store(0.0f, std::memory_order_relaxed);
    mEngine.prepare(static_cast<float>(mStream->getSampleRate()));

    result = mStream->requestStart();
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, kTag, "start failed: %s",
                            oboe::convertToText(result));
        closeLocked();
        return false;
    }
    __android_log_print(ANDROID_LOG_INFO, kTag, "started: %s, %s, %d Hz, burst %d",
                        oboe::convertToText(mStream->getAudioApi()),
                        oboe::convertToText(mStream->getSharingMode()), mStream->getSampleRate(),
                        burst);
    return true;
}

void OboeOutput::closeLocked() {
    if (mStream == nullptr) return;
    mStream->stop();
    mStream->close();
    mStream.reset();
}

void OboeOutput::tune() {
    std::lock_guard<std::mutex> lock(mControl);
    if (mStream == nullptr) {
        // A route change can leave no usable device for a moment; keep trying while wanted.
        if (mWanted && openLocked()) ++mRestarts;
        return;
    }
    const auto xruns = mStream->getXRunCount();
    if (!xruns || xruns.value() <= mSeenUnderruns) return;
    mSeenUnderruns = xruns.value();
    const int burst = mStream->getFramesPerBurst();
    const int wanted = std::min(mStream->getBufferSizeInFrames() + burst, burst * kMaxBursts);
    mStream->setBufferSizeInFrames(wanted);
}

OutputReport OboeOutput::report() {
    std::lock_guard<std::mutex> lock(mControl);
    OutputReport out;
    out.restarts = mRestarts;
    if (mStream == nullptr) return out;
    out.running = true;
    out.exclusive = mStream->getSharingMode() == oboe::SharingMode::Exclusive;
    out.lowLatency = mStream->getPerformanceMode() == oboe::PerformanceMode::LowLatency;
    out.aaudio = mStream->getAudioApi() == oboe::AudioApi::AAudio;
    out.sampleRate = mStream->getSampleRate();
    out.framesPerBurst = mStream->getFramesPerBurst();
    out.bufferFrames = mStream->getBufferSizeInFrames();
    out.underruns = mStream->getXRunCount().value();
    if (const auto latency = mStream->calculateLatencyMillis()) {
        out.outputLatencyMs = latency.value();
    }
    out.peakLoad = mPeakLoad.load(std::memory_order_relaxed);
    return out;
}

oboe::DataCallbackResult OboeOutput::onAudioReady(oboe::AudioStream*, void* audioData,
                                                  int32_t numFrames) {
    const int64_t begin = monotonicNanos();
    mEngine.render(static_cast<float*>(audioData), numFrames, begin);
    const double spent = static_cast<double>(monotonicNanos() - begin);
    const auto load = static_cast<float>(spent / (mNanosPerFrame * numFrames));
    if (load > mPeakLoad.load(std::memory_order_relaxed)) {
        mPeakLoad.store(load, std::memory_order_relaxed);
    }
    return oboe::DataCallbackResult::Continue;
}

void OboeOutput::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
    // Runs on an Oboe-owned thread, typically because headphones were plugged in or removed.
    __android_log_print(ANDROID_LOG_INFO, kTag, "stream lost: %s", oboe::convertToText(error));
    std::lock_guard<std::mutex> lock(mControl);
    if (mStream.get() != stream) return;  // already replaced or stopped
    mStream.reset();
    if (mWanted && openLocked()) ++mRestarts;
}

}  // namespace perde
