#include "piano_engine.h"

#include <algorithm>
#include <cmath>

#include "audio_thread.h"

namespace perde {

namespace {

constexpr float kStealFadeSeconds = 0.005f;
constexpr float kRetriggerFadeSeconds = 0.045f;
constexpr float kPanicFadeSeconds = 0.012f;

bool isNote(EventType type) noexcept {
    return type == EventType::NoteOn || type == EventType::NoteOff;
}

}  // namespace

PianoEngine::~PianoEngine() {
    for (Voice& voice : mVoices) end(voice);
}

void PianoEngine::prepare(float sampleRate) {
    mSampleRate = sampleRate;
    for (Voice& voice : mVoices) end(voice);
    mStrings.prepare(sampleRate);
    mReverb.prepare(sampleRate);
    mChorus.prepare(sampleRate);
    mEcho.prepare(sampleRate);
    mTremolo.prepare(sampleRate);
    mWarmth.prepare(sampleRate);
    mOctave.prepare(sampleRate);
    mEqualizer.prepare(sampleRate);
    mRhythm.prepare(sampleRate);
    mLimiter.prepare(sampleRate);
    mResidueCoef = std::exp(-1.0f / (0.0015f * sampleRate));
    mResidueL = mResidueR = 0.0f;
    mScheduledCount = 0;
    mBlockNanos = 0.0;
    mPower = 0.0f;

    // Notes queued while there was no stream are stale; settings queued meanwhile are not.
    EngineEvent event;
    while (mQueue.tryPop(event)) {
        if (!isNote(event.type)) handle(event, 0);
    }
    while (mMidiQueue.tryPop(event)) {
    }
    for (Smoothed* s : {&mGain, &mWet, &mChorusDepth, &mEchoWet, &mWarm, &mSway, &mGlow}) s->now = s->target;
    mRingCoef = ringCoef();
    updateResonance();
    mActiveVoices.store(0, std::memory_order_relaxed);
}

bool PianoEngine::post(const EngineEvent& event) noexcept {
    if (mQueue.tryPush(event)) return true;
    mDropped.fetch_add(1, std::memory_order_relaxed);
    return false;
}

bool PianoEngine::postMidi(const EngineEvent& event) noexcept {
    if (mMidiQueue.tryPush(event)) return true;
    mDropped.fetch_add(1, std::memory_order_relaxed);
    return false;
}

void PianoEngine::resetStats() noexcept {
    mInputDelay.lastNanos.store(0, std::memory_order_relaxed);
    mInputDelay.maxNanos.store(0, std::memory_order_relaxed);
    mInputDelay.totalNanos.store(0, std::memory_order_relaxed);
    mInputDelay.count.store(0, std::memory_order_relaxed);
}

void PianoEngine::accept(const EngineEvent& event, int64_t nowNanos) noexcept {
    if (event.dueNanos <= nowNanos) {
        handle(event, nowNanos);
        return;
    }
    if (mScheduledCount == kMaxScheduled) {
        mDropped.fetch_add(1, std::memory_order_relaxed);
        return;
    }
    // Songs arrive nearly in order, so this insertion is short.
    int at = mScheduledCount++;
    int from = 0;
    // The new event belongs before (in array order) everything that is due earlier or at the same
    // time, which keeps equal times first-in, first-out.
    while (from < at && mScheduled[static_cast<size_t>(from)].dueNanos > event.dueNanos) ++from;
    for (; at > from; --at) mScheduled[static_cast<size_t>(at)] = mScheduled[static_cast<size_t>(at - 1)];
    mScheduled[static_cast<size_t>(from)] = event;
}

void PianoEngine::handle(const EngineEvent& event, int64_t nowNanos) noexcept {
    const int channel = std::clamp(event.channel, 0, kChannels - 1);
    Pedals& pedals = mPedals[static_cast<size_t>(channel)];
    const bool down = event.value >= 0.5f;
    switch (event.type) {
        case EventType::NoteOn: {
            noteOn(event.note, event.value, channel);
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
            noteOff(event.note, channel);
            break;
        case EventType::Sustain:
            pedals.sustain = down;
            for (Voice& voice : mVoices) {
                if (!down && voice.active && voice.channel == channel) dampIfFree(voice);
            }
            updateResonance();
            break;
        case EventType::Sostenuto:
            // Holds exactly the keys that are down at the moment the pedal is pressed.
            pedals.sostenuto = down;
            for (Voice& voice : mVoices) {
                if (!voice.active || voice.channel != channel) continue;
                voice.sostenuto = down && voice.keyDown && !voice.fading;
                if (!down) dampIfFree(voice);
            }
            break;
        case EventType::Soft:
            pedals.soft = down;
            break;
        case EventType::AllNotesOff:  // pedals stay with whoever is holding them
            mScheduledCount = 0;
            for (Voice& voice : mVoices) {
                if (voice.active) fadeOut(voice, kPanicFadeSeconds);
            }
            break;
        case EventType::StopChannel: {
            int kept = 0;
            for (int i = 0; i < mScheduledCount; ++i) {
                const EngineEvent& e = mScheduled[static_cast<size_t>(i)];
                if (e.channel != channel) mScheduled[static_cast<size_t>(kept++)] = e;
            }
            mScheduledCount = kept;
            pedals = {};
            updateResonance();
            for (Voice& voice : mVoices) {
                if (!voice.active || voice.channel != channel) continue;
                voice.keyDown = false;
                voice.sostenuto = false;
                damp(voice);
            }
            break;
        }
        case EventType::Tuning:
            mA4 = std::clamp(event.value, 400.0f, 480.0f);
            mStrings.tune(mA4);
            break;
        case EventType::MasterGain:
            mGain.target = std::clamp(event.value, 0.0f, 2.0f);
            break;
        case EventType::ChannelGain:
            mChannelGain[static_cast<size_t>(channel)] = std::clamp(event.value, 0.0f, 2.0f);
            break;
        case EventType::ReverbSpace:
            mReverb.setSpace(event.note);
            break;
        case EventType::ReverbAmount:
            mWet.target = std::clamp(event.value, 0.0f, 1.0f);
            break;
        case EventType::ChorusAmount:
            mChorusDepth.target = std::clamp(event.value, 0.0f, 1.0f) * 0.7f;
            break;
        case EventType::EchoAmount:
            mEchoWet.target = std::clamp(event.value, 0.0f, 1.0f) * 0.6f;
            break;
        case EventType::EchoTime:
            mEcho.setTime(event.value);
            break;
        case EventType::EqBand:
            mEqualizer.set(event.note, event.value);
            break;
        case EventType::Metronome:
            mRhythm.set(event.value, event.note);
            break;
        case EventType::Groove:
            mRhythm.setGroove(event.note);
            break;
        case EventType::DrumLevel:
            mRhythm.setLevel(event.value);
            break;
        case EventType::SustainLevel:
            mSustainLevel = std::clamp(event.value, 0.0f, 1.0f);
            mRingCoef = ringCoef();
            for (Voice& voice : mVoices) {
                if (voice.active) dampIfFree(voice);  // at zero the pedal holds nothing
            }
            updateResonance();
            break;
        case EventType::ResonanceAmount:
            mResonanceAmount = std::clamp(event.value, 0.0f, 1.0f);
            updateResonance();
            break;
        case EventType::LayerLevel:
            mLayerLevel = std::clamp(event.value, 0.0f, 1.0f);
            break;
        case EventType::Warmth:
            mWarm.target = std::clamp(event.value, 0.0f, 1.0f);
            break;
        case EventType::Tremolo:
            mSway.target = std::clamp(event.value, 0.0f, 1.0f);
            break;
        case EventType::TremoloRate:
            mTremolo.setRate(event.value);
            break;
        case EventType::Shimmer:
            mGlow.target = std::clamp(event.value, 0.0f, 1.0f);
            break;
    }
}

void PianoEngine::end(Voice& voice) noexcept {
    if (voice.active && voice.usesSamples) voice.sampled.finish();
    voice.active = false;
    voice.level = 0.0f;
}

void PianoEngine::fadeOut(Voice& voice, float seconds) noexcept {
    voice.fading = true;
    voice.keyDown = false;
    voice.sostenuto = false;
    voice.fadeStep = std::max(voice.fadeStep, 1.0f / std::max(1.0f, seconds * mSampleRate));
}

void PianoEngine::damp(Voice& voice) noexcept {
    if (voice.damped) return;
    voice.damped = true;
    if (voice.usesSamples) {
        voice.sampled.release();
    } else {
        voice.synth.damp();
    }
}

bool PianoEngine::heldByPedal(const Voice& voice) const noexcept {
    const Pedals& pedals = mPedals[static_cast<size_t>(voice.channel)];
    return (pedals.sustain && mSustainLevel > 0.005f) || (pedals.sostenuto && voice.sostenuto);
}

void PianoEngine::dampIfFree(Voice& voice) noexcept {
    if (!voice.keyDown && !heldByPedal(voice)) damp(voice);
}

float PianoEngine::ringCoef() const noexcept {
    if (mSustainLevel >= 0.995f) return 1.0f;  // the strings' own decay and nothing else
    // From a third of a second to a quarter of a minute, evenly spaced to the ear.
    const float seconds = 0.35f * std::pow(42.0f, mSustainLevel);
    return std::exp(-6.9077553f / (seconds * mSampleRate));
}

void PianoEngine::updateResonance() noexcept {
    const bool open = std::any_of(mPedals.begin(), mPedals.end(),
                                  [](const Pedals& p) { return p.sustain; });
    mStrings.set(open && mSustainLevel > 0.005f ? mSustainLevel : 0.0f, mResonanceAmount);
}

void PianoEngine::stealOne() noexcept {
    Voice* victim = nullptr;
    float lowest = 0.0f;
    for (Voice& voice : mVoices) {
        if (!voice.active || voice.fading) continue;
        // Prefer strings that are already damped, then pedal-held ones, then held keys;
        // within each class take the quietest.
        const float weight = voice.damped ? 0.05f : (voice.keyDown ? 1.0f : 0.35f);
        const float cost = voice.level * weight;
        if (victim == nullptr || cost < lowest ||
            (cost == lowest && voice.serial < victim->serial)) {
            victim = &voice;
            lowest = cost;
        }
    }
    if (victim != nullptr) fadeOut(*victim, kStealFadeSeconds);
}

PianoEngine::Voice& PianoEngine::claimSlot() noexcept {
    Voice* quietest = &mVoices[0];
    for (Voice& voice : mVoices) {
        if (!voice.active) return voice;
        const bool better = voice.fading && !quietest->fading;
        if (better || (voice.fading == quietest->fading && voice.level < quietest->level)) {
            quietest = &voice;
        }
    }
    mResidueL += quietest->lastLeft;
    mResidueR += quietest->lastRight;
    end(*quietest);
    return *quietest;
}

void PianoEngine::noteOn(int note, float velocity, int channel) noexcept {
    if (note < kLowestNote || note > kHighestNote) return;
    int sounding = 0;
    for (Voice& voice : mVoices) {
        if (!voice.active || voice.fading) continue;
        if (voice.note == note && voice.channel == channel) {
            fadeOut(voice, kRetriggerFadeSeconds);  // the hammer hits the same string again
        } else {
            ++sounding;
        }
    }
    const bool layered = mCurrentLayer != nullptr && mLayerLevel > 0.005f;
    for (int room = kPolyphony - (layered ? 1 : 0); sounding >= room; --sounding) stealOne();

    const bool soft = mPedals[static_cast<size_t>(channel)].soft;
    const float v = soft ? velocity * 0.62f : velocity;
    strike(mCurrent, false, note, v, channel);
    if (layered) strike(mCurrentLayer, true, note, v, channel);
}

void PianoEngine::strike(const Instrument* instrument, bool layer, int note, float v, int channel) noexcept {
    Voice& voice = claimSlot();
    voice.usesSamples = instrument != nullptr && voice.sampled.start(*instrument, note, v, mA4, mSampleRate);
    if (!voice.usesSamples && layer) return;
    if (!voice.usesSamples) voice.synth.start(note, v, mA4, mSampleRate, mSerial + 1);
    voice.active = true;
    voice.layer = layer;
    voice.keyDown = true;
    voice.damped = voice.fading = voice.sostenuto = false;
    voice.note = note;
    voice.channel = channel;
    voice.serial = ++mSerial;
    voice.level = v;
    voice.fade = voice.ring = 1.0f;
    voice.fadeStep = 0.0f;
    voice.gain = mChannelGain[static_cast<size_t>(channel)] * (layer ? mLayerLevel : 1.0f);
    voice.lastLeft = voice.lastRight = 0.0f;
}

void PianoEngine::noteOff(int note, int channel) noexcept {
    for (Voice& voice : mVoices) {
        if (voice.active && !voice.fading && voice.keyDown && voice.note == note &&
            voice.channel == channel) {
            voice.keyDown = false;
            dampIfFree(voice);
        }
    }
}

void PianoEngine::renderVoice(Voice& voice, float* left, float* right, int frames) noexcept {
    float l[kMaxBlock] = {};
    float r[kMaxBlock] = {};
    const float level = voice.usesSamples ? voice.sampled.renderAdd(l, r, frames)
                                          : voice.synth.renderAdd(l, r, frames);
    // Once the finger is up, a pedal that is only partly down lets the dampers brush the strings.
    const bool dying = mRingCoef < 1.0f && !voice.keyDown && !voice.damped && !voice.sostenuto;
    const float ringCoef = dying ? mRingCoef : 1.0f;
    float fade = voice.fade;
    float ring = voice.ring;
    for (int i = 0; i < frames; ++i) {
        fade = std::max(0.0f, fade - voice.fadeStep);
        ring *= ringCoef;
        const float gain = fade * ring * voice.gain;
        l[i] *= gain;
        r[i] *= gain;
        left[i] += l[i];
        right[i] += r[i];
    }
    voice.fade = fade;
    voice.ring = ring;
    voice.level = level * fade * ring;
    voice.lastLeft = l[frames - 1];
    voice.lastRight = r[frames - 1];
    if (level <= 0.0f || fade <= 0.0f || ring < 1.0e-4f) end(voice);
}

void PianoEngine::renderBlock(float* out, int n) noexcept {
    alignas(32) float left[kMaxBlock];
    alignas(32) float right[kMaxBlock];
    std::fill(left, left + n, 0.0f);
    std::fill(right, right + n, 0.0f);

    for (Voice& voice : mVoices) {
        if (voice.active) renderVoice(voice, left, right, n);
    }
    for (int i = 0; i < n; ++i) {
        left[i] += mResidueL;
        right[i] += mResidueR;
        mResidueL *= mResidueCoef;
        mResidueR *= mResidueCoef;
    }

    mStrings.process(left, right, n);
    const float glide = 1.0f - std::exp(-static_cast<float>(n) / (0.02f * mSampleRate));
    const float warm = mWarm.next(glide);
    if (warm > 0.001f) mWarmth.process(left, right, n, warm);
    const float sway = mSway.next(glide);
    if (sway > 0.001f) mTremolo.process(left, right, n, sway);
    const float chorus = mChorusDepth.next(glide);
    if (chorus > 0.001f) mChorus.process(left, right, n, chorus);
    const float echo = mEchoWet.next(glide);
    if (echo > 0.001f) mEcho.process(left, right, n, echo);
    const float wet = mWet.next(glide) * 0.62f;
    const float glow = mGlow.next(glide);
    if (glow > 0.001f) {
        // The octave only ever reaches the room, never the direct sound.
        alignas(32) float roomL[kMaxBlock];
        alignas(32) float roomR[kMaxBlock];
        std::copy(left, left + n, roomL);
        std::copy(right, right + n, roomR);
        mOctave.process(left, right, roomL, roomR, n, 1.5f * glow);
        mReverb.process(roomL, roomR, left, right, n, std::max(wet, 0.28f * glow));
    } else if (wet > 0.001f) {
        mReverb.process(left, right, left, right, n, wet);
    }
    mEqualizer.process(left, right, n);

    const float from = mGain.now;
    const float to = mGain.next(glide);
    float power = 0.0f;
    for (int i = 0; i < n; ++i) {
        const float gain = from + (to - from) * static_cast<float>(i + 1) / static_cast<float>(n);
        left[i] *= gain;
        right[i] *= gain;
        power += left[i] * left[i] + right[i] * right[i];
    }
    mPower += (power / static_cast<float>(2 * n) - mPower) *
              std::min(1.0f, static_cast<float>(n) / (0.06f * mSampleRate));
    mRhythm.process(left, right, n);
    mLimiter.process(left, right, n);
    for (int i = 0; i < n; ++i) {
        out[2 * i] = left[i];
        out[2 * i + 1] = right[i];
    }
}

void PianoEngine::render(float* interleaved, int frames, int64_t nowNanos) noexcept {
    const ScopedFlushDenormals flushDenormals;
    mCurrent = mInstrument.load(std::memory_order_acquire);
    mCurrentLayer = mLayer.load(std::memory_order_acquire);

    // Callbacks arrive with jitter. Following their average keeps scheduled notes evenly spaced.
    const double nanosPerFrame = 1.0e9 / static_cast<double>(mSampleRate);
    const double error = static_cast<double>(nowNanos) - mBlockNanos;
    if (std::fabs(error) > 40.0e6) {
        mBlockNanos = static_cast<double>(nowNanos);
    } else {
        mBlockNanos += error * 0.03;
    }

    EngineEvent event;
    // Bounded, so a flooding producer can never hold the audio thread.
    for (size_t i = 0; i < mQueue.capacity() && mQueue.tryPop(event); ++i) accept(event, nowNanos);
    for (size_t i = 0; i < mMidiQueue.capacity() && mMidiQueue.tryPop(event); ++i) {
        accept(event, nowNanos);
    }

    for (int done = 0; done < frames;) {
        int n = std::min(kMaxBlock, frames - done);
        while (mScheduledCount > 0) {
            const EngineEvent& next = mScheduled[static_cast<size_t>(mScheduledCount - 1)];
            const double due =
                    (static_cast<double>(next.dueNanos) - mBlockNanos) / nanosPerFrame - done;
            if (due >= 1.0) {
                if (due < n) n = static_cast<int>(due);
                break;
            }
            const EngineEvent now = next;
            --mScheduledCount;
            handle(now, nowNanos);
        }
        renderBlock(interleaved + 2 * done, n);
        done += n;
    }
    mBlockNanos += frames * nanosPerFrame;

    int active = 0;
    for (const Voice& voice : mVoices) {
        if (voice.active && !voice.fading) ++active;
    }
    mActiveVoices.store(active, std::memory_order_relaxed);
    mLoudness.store(std::sqrt(mPower), std::memory_order_relaxed);
    mBeat.store(mRhythm.beat(), std::memory_order_relaxed);
    const int64_t sinceBar = mRhythm.framesSinceBar();
    mBarNanos.store(sinceBar < 0 ? 0 : static_cast<int64_t>(mBlockNanos - static_cast<double>(sinceBar) * nanosPerFrame),
                    std::memory_order_relaxed);
    mCallbacks.fetch_add(1, std::memory_order_release);
}

}  // namespace perde
