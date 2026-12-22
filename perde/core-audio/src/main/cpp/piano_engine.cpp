#include "piano_engine.h"

#include <algorithm>
#include <cmath>

#include "audio_thread.h"

namespace perde {

namespace {
constexpr float kStealFadeSeconds = 0.005f;
constexpr float kRetriggerFadeSeconds = 0.045f;
constexpr float kPanicFadeSeconds = 0.012f;
}  // namespace

void PianoEngine::prepare(float sampleRate) {
    mSampleRate = sampleRate;
    for (PianoVoice& voice : mVoices) voice.kill();
    mSoundboard.prepare(sampleRate);
    mLimiter.prepare(sampleRate);
    mGainCoef = 1.0f - std::exp(-1.0f / (0.02f * sampleRate));
    mResidueCoef = std::exp(-1.0f / (0.0015f * sampleRate));
    mResidueL = mResidueR = 0.0f;

    // Notes queued while there was no stream are stale; settings queued meanwhile are not.
    EngineEvent event;
    while (mQueue.tryPop(event)) {
        if (event.type == EventType::Tuning) mA4 = event.value;
        if (event.type == EventType::MasterGain) mTargetGain = event.value;
        if (event.type == EventType::Sustain) mSustain = event.value >= 0.5f;
    }
    mGain = mTargetGain;
    mActiveVoices.store(0, std::memory_order_relaxed);
}

bool PianoEngine::post(const EngineEvent& event) noexcept {
    if (mQueue.tryPush(event)) return true;
    mDropped.fetch_add(1, std::memory_order_relaxed);
    return false;
}

void PianoEngine::resetStats() noexcept {
    mInputDelay.lastNanos.store(0, std::memory_order_relaxed);
    mInputDelay.maxNanos.store(0, std::memory_order_relaxed);
    mInputDelay.totalNanos.store(0, std::memory_order_relaxed);
    mInputDelay.count.store(0, std::memory_order_relaxed);
}

void PianoEngine::handle(const EngineEvent& event, int64_t nowNanos) noexcept {
    switch (event.type) {
        case EventType::NoteOn: {
            noteOn(event.note, event.value);
            const int64_t delay = nowNanos - event.timeNanos;
            if (event.timeNanos > 0 && delay >= 0) {
                mInputDelay.lastNanos.store(delay, std::memory_order_relaxed);
                mInputDelay.totalNanos.fetch_add(delay, std::memory_order_relaxed);
                mInputDelay.count.fetch_add(1, std::memory_order_relaxed);
                if (delay > mInputDelay.maxNanos.load(std::memory_order_relaxed)) {
                    mInputDelay.maxNanos.store(delay, std::memory_order_relaxed);
                }
            }
            break;
        }
        case EventType::NoteOff:
            noteOff(event.note);
            break;
        case EventType::Sustain:
            mSustain = event.value >= 0.5f;
            if (!mSustain) {
                for (PianoVoice& voice : mVoices) {
                    if (voice.active()) voice.pedalUp();
                }
            }
            break;
        case EventType::AllNotesOff:  // the pedal state stays with whoever is holding it
            for (PianoVoice& voice : mVoices) {
                if (voice.active()) voice.fadeOut(kPanicFadeSeconds);
            }
            break;
        case EventType::Tuning:
            mA4 = std::clamp(event.value, 400.0f, 480.0f);
            break;
        case EventType::MasterGain:
            mTargetGain = std::clamp(event.value, 0.0f, 2.0f);
            break;
    }
}

void PianoEngine::stealOne() noexcept {
    PianoVoice* victim = nullptr;
    float lowest = 0.0f;
    for (PianoVoice& voice : mVoices) {
        if (!voice.active() || voice.fading()) continue;
        // Prefer strings that are already damped, then pedal-held ones, then held keys;
        // within each class take the quietest.
        const float weight = voice.damped() ? 0.05f : (voice.keyDown() ? 1.0f : 0.35f);
        const float cost = voice.level() * weight;
        if (victim == nullptr || cost < lowest ||
            (cost == lowest && voice.serial() < victim->serial())) {
            victim = &voice;
            lowest = cost;
        }
    }
    if (victim != nullptr) victim->fadeOut(kStealFadeSeconds);
}

PianoVoice& PianoEngine::claimSlot() noexcept {
    PianoVoice* quietest = &mVoices[0];
    for (PianoVoice& voice : mVoices) {
        if (!voice.active()) return voice;
        const bool better = voice.fading() && !quietest->fading();
        if (better || (voice.fading() == quietest->fading() && voice.level() < quietest->level())) {
            quietest = &voice;
        }
    }
    mResidueL += quietest->lastLeft();
    mResidueR += quietest->lastRight();
    quietest->kill();
    return *quietest;
}

void PianoEngine::noteOn(int note, float velocity) noexcept {
    if (note < kLowestNote || note > kHighestNote) return;
    int sounding = 0;
    for (PianoVoice& voice : mVoices) {
        if (!voice.active() || voice.fading()) continue;
        if (voice.note() == note) {
            voice.fadeOut(kRetriggerFadeSeconds);  // the hammer hits the same string again
        } else {
            ++sounding;
        }
    }
    if (sounding >= kPolyphony) stealOne();
    claimSlot().start(note, velocity, mA4, mSampleRate, ++mSerial);
}

void PianoEngine::noteOff(int note) noexcept {
    for (PianoVoice& voice : mVoices) {
        if (voice.active() && !voice.fading() && voice.keyDown() && voice.note() == note) {
            voice.keyUp(mSustain);
        }
    }
}

void PianoEngine::render(float* interleaved, int frames, int64_t nowNanos) noexcept {
    const ScopedFlushDenormals flushDenormals;

    EngineEvent event;
    // Bounded, so a flooding producer can never hold the audio thread.
    for (size_t i = 0; i < mQueue.capacity() && mQueue.tryPop(event); ++i) handle(event, nowNanos);

    alignas(32) float left[kMaxBlock];
    alignas(32) float right[kMaxBlock];
    for (int done = 0; done < frames;) {
        const int n = std::min(kMaxBlock, frames - done);
        std::fill(left, left + n, 0.0f);
        std::fill(right, right + n, 0.0f);

        for (PianoVoice& voice : mVoices) voice.renderAdd(left, right, n);

        for (int i = 0; i < n; ++i) {
            left[i] += mResidueL;
            right[i] += mResidueR;
            mResidueL *= mResidueCoef;
            mResidueR *= mResidueCoef;
        }
        mSoundboard.process(left, right, n, kWet);
        for (int i = 0; i < n; ++i) {
            mGain += (mTargetGain - mGain) * mGainCoef;
            left[i] *= mGain;
            right[i] *= mGain;
        }
        mLimiter.process(left, right, n);

        float* out = interleaved + 2 * done;
        for (int i = 0; i < n; ++i) {
            out[2 * i] = left[i];
            out[2 * i + 1] = right[i];
        }
        done += n;
    }

    int active = 0;
    for (const PianoVoice& voice : mVoices) {
        if (voice.active() && !voice.fading()) ++active;
    }
    mActiveVoices.store(active, std::memory_order_relaxed);
}

}  // namespace perde
