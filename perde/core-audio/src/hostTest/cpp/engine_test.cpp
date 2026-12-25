#include <algorithm>
#include <chrono>
#include <cmath>
#include <complex>
#include <cstdlib>
#include <memory>
#include <new>
#include <vector>

#include "check.h"
#include "piano_engine.h"

using namespace perde;

// Every heap allocation in this process goes through here, so a test can prove render() makes none.
static bool gCountAllocations = false;
static int gAllocations = 0;

void* operator new(std::size_t size) {
    if (gCountAllocations) ++gAllocations;
    if (void* p = std::malloc(size)) return p;
    throw std::bad_alloc();
}
void operator delete(void* p) noexcept { std::free(p); }
void operator delete(void* p, std::size_t) noexcept { std::free(p); }

namespace {

constexpr float kRate = 48000.0f;

struct Rig {
    explicit Rig(float rate = kRate) : engine(std::make_unique<PianoEngine>()), rate(rate) {
        engine->prepare(rate);
    }
    void on(int note, float velocity = 0.8f, int64_t time = 0) {
        CHECK(engine->post({EventType::NoteOn, note, velocity, 0, time}));
    }
    void off(int note) { CHECK(engine->post({EventType::NoteOff, note, 0.0f})); }
    void set(EventType type, float value) { CHECK(engine->post({type, 0, value})); }

    /** Renders mono-summed audio in callback-sized blocks. */
    std::vector<float> run(float seconds, int block = 96) {
        std::vector<float> out;
        std::vector<float> buffer(2 * static_cast<size_t>(block));
        const int total = static_cast<int>(seconds * rate);
        for (int done = 0; done < total; done += block) {
            engine->render(buffer.data(), block, 0);
            for (int i = 0; i < block; ++i) out.push_back(0.5f * (buffer[2 * i] + buffer[2 * i + 1]));
        }
        return out;
    }

    std::unique_ptr<PianoEngine> engine;
    float rate;
};

float rms(const std::vector<float>& x, size_t from, size_t to);
float rms(const std::vector<float>& x) { return rms(x, 0, x.size()); }

float rms(const std::vector<float>& x, size_t from, size_t to) {
    double sum = 0.0;
    for (size_t i = from; i < to; ++i) sum += static_cast<double>(x[i]) * x[i];
    return static_cast<float>(std::sqrt(sum / static_cast<double>(to - from)));
}

float peak(const std::vector<float>& x) {
    float p = 0.0f;
    for (float s : x) p = std::max(p, std::fabs(s));
    return p;
}

/** Hann-windowed magnitude at one frequency. */
double magnitude(const std::vector<float>& x, double hz, double rate) {
    std::complex<double> sum = 0.0;
    const double n = static_cast<double>(x.size());
    for (size_t i = 0; i < x.size(); ++i) {
        const double w = 0.5 - 0.5 * std::cos(2.0 * M_PI * static_cast<double>(i) / n);
        sum += w * x[i] * std::polar(1.0, -2.0 * M_PI * hz * static_cast<double>(i) / rate);
    }
    return std::abs(sum);
}

double strongestNear(const std::vector<float>& x, double hz, double rate) {
    double best = 0.0;
    double bestHz = 0.0;
    for (double cents = -60.0; cents <= 60.0; cents += 0.5) {
        const double f = hz * std::exp2(cents / 1200.0);
        const double m = magnitude(x, f, rate);
        if (m > best) {
            best = m;
            bestHz = f;
        }
    }
    return bestHz;
}

double centroid(const std::vector<float>& x, double rate) {
    double weighted = 0.0;
    double total = 0.0;
    for (double f = 100.0; f < 10000.0; f *= 1.03) {
        const double m = magnitude(x, f, rate);
        weighted += f * m;
        total += m;
    }
    return weighted / total;
}

}  // namespace

TEST(silentWithoutNotes) {
    Rig rig;
    CHECK(peak(rig.run(0.2f)) == 0.0f);
}

TEST(everyKeySoundsCleanlyAtCommonSampleRates) {
    for (float rate : {44100.0f, 48000.0f, 96000.0f}) {
        for (int note = kLowestNote; note <= kHighestNote; ++note) {
            Rig rig(rate);
            rig.on(note, 1.0f);
            const auto audio = rig.run(0.25f);
            const bool finite = std::all_of(audio.begin(), audio.end(),
                                            [](float s) { return std::isfinite(s); });
            CHECK_MSG(finite, "note %d rate %.0f", note, rate);
            const float p = peak(audio);
            CHECK_MSG(p > 0.05f && p <= Limiter::kCeiling + 1e-6f, "note %d peak %f", note, p);
        }
    }
}

TEST(loudnessIsEvenAcrossTheKeyboard) {
    float lowest = 1e9f;
    float highest = 0.0f;
    for (int note = 28; note <= 96; ++note) {
        Rig rig;
        rig.on(note, 0.7f);
        const auto audio = rig.run(0.3f);
        const float level = rms(audio, 0, audio.size());
        lowest = std::min(lowest, level);
        highest = std::max(highest, level);
    }
    const float spreadDb = 20.0f * std::log10(highest / lowest);
    CHECK_MSG(spreadDb < 9.0f, "spread %.1f dB", spreadDb);
}

TEST(a4IsInTuneAndFollowsTheTuningSetting) {
    for (float a4 : {415.0f, 440.0f, 466.0f}) {
        Rig rig;
        rig.set(EventType::Tuning, a4);
        rig.on(69);
        const double measured = strongestNear(rig.run(1.5f), a4, kRate);
        const double cents = 1200.0 * std::log2(measured / a4);
        CHECK_MSG(std::fabs(cents) < 2.0, "A4=%.0f measured %.2f (%.2f cents)", a4, measured, cents);
    }
}

TEST(middleCHasTheRightPitch) {
    Rig rig;
    rig.on(60);
    const double measured = strongestNear(rig.run(1.5f), 261.626, kRate);
    CHECK_MSG(std::fabs(1200.0 * std::log2(measured / 261.626)) < 2.0, "measured %.2f", measured);
}

TEST(harderStrikesAreLouderAndBrighter) {
    Rig soft;
    soft.on(60, 0.2f);
    Rig hard;
    hard.on(60, 1.0f);
    const auto softAudio = soft.run(0.4f);
    const auto hardAudio = hard.run(0.4f);
    const float ratioDb =
            20.0f * std::log10(rms(hardAudio, 0, hardAudio.size()) / rms(softAudio, 0, softAudio.size()));
    CHECK_MSG(ratioDb > 12.0f && ratioDb < 36.0f, "dynamic range %.1f dB", ratioDb);
    CHECK(centroid(hardAudio, kRate) > 1.2 * centroid(softAudio, kRate));
}

TEST(releasedNoteStopsAndHeldNoteRings) {
    Rig rig;
    rig.on(48);
    rig.run(0.5f);
    const auto held = rig.run(0.5f);
    rig.off(48);
    rig.run(0.6f);
    const auto released = rig.run(0.5f);
    CHECK(rms(held, 0, held.size()) > 0.01f);
    CHECK(rms(released, 0, released.size()) < 0.02f * rms(held, 0, held.size()));
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 0);
}

TEST(sustainPedalHoldsReleasedNotesUntilItGoesUp) {
    Rig rig;
    rig.set(EventType::Sustain, 1.0f);
    rig.on(60);
    rig.run(0.2f);
    rig.off(60);
    const auto held = rig.run(0.6f);
    CHECK(rig.engine->activeVoices() == 1);
    CHECK(rms(held, held.size() / 2, held.size()) > 0.01f);
    rig.set(EventType::Sustain, 0.0f);
    rig.run(1.5f);
    CHECK(rig.engine->activeVoices() == 0);
}

TEST(sustainLevelSetsHowLongThePedalHoldsNotes) {
    // Share of a pedalled note that is left half a second after the finger went up.
    const auto left = [](float level) {
        Rig rig;
        rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
        rig.engine->post({EventType::ResonanceAmount, 0, 0.0f});
        rig.set(EventType::SustainLevel, level);
        rig.set(EventType::Sustain, 1.0f);
        rig.on(48);
        rig.run(0.3f);
        rig.off(48);
        const float start = rms(rig.run(0.1f));
        rig.run(0.4f);
        return rms(rig.run(0.1f)) / start;
    };
    float previous = -1.0f;
    for (float level : {0.0f, 0.25f, 0.5f, 0.75f, 1.0f}) {
        const float now = left(level);
        std::printf("    sustain %3.0f%%: %5.1f%% left after 0.5 s\n", level * 100.0f, now * 100.0f);
        CHECK_MSG(now > previous, "level %.2f is not longer than the one before", level);
        previous = now;
    }
    CHECK(left(0.0f) < 0.005f);
    CHECK(left(1.0f) > 0.4f);
}

TEST(sustainLevelActsOnNotesAlreadyRingingButNotOnHeldKeys) {
    Rig rig;
    rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
    rig.set(EventType::Sustain, 1.0f);
    rig.on(48);
    rig.on(55);
    rig.run(0.2f);
    rig.off(48);
    rig.run(0.5f);
    CHECK(rig.engine->activeVoices() == 2);
    rig.set(EventType::SustainLevel, 0.0f);
    rig.run(2.0f);
    CHECK(rig.engine->activeVoices() == 1);  // the key that is still down keeps its note
}

TEST(openStringsAnswerOnlyWhileThePedalIsDown) {
    const auto shimmer = [](bool pedal, float amount) {
        Rig rig;
        rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
        rig.engine->post({EventType::ResonanceAmount, 0, amount});
        rig.set(EventType::Sustain, pedal ? 1.0f : 0.0f);
        rig.on(60, 1.0f);
        const float note = rms(rig.run(0.5f));
        rig.set(EventType::AllNotesOff, 0.0f);  // silences the struck string, not the others
        rig.run(0.1f);
        return rms(rig.run(0.2f)) / note;
    };
    const float open = shimmer(true, 1.0f);
    std::printf("    open strings: %.1f dB below the note\n", -20.0f * std::log10(open));
    CHECK(open > 0.01f && open < 0.25f);
    CHECK(shimmer(true, 0.0f) < 1.0e-4f);
    CHECK(shimmer(false, 1.0f) < 1.0e-4f);
}

TEST(pedalUpKeepsNotesWhoseKeysAreStillDown) {
    Rig rig;
    rig.set(EventType::Sustain, 1.0f);
    rig.on(60);
    rig.on(64);
    rig.run(0.1f);
    rig.off(60);
    rig.set(EventType::Sustain, 0.0f);
    rig.run(1.0f);
    CHECK_MSG(rig.engine->activeVoices() == 1, "active %d", rig.engine->activeVoices());
}

TEST(topOctaveRingsWithoutDampersButPanicSilencesIt) {
    Rig rig;
    rig.on(96);
    rig.run(0.1f);
    rig.off(96);
    rig.run(0.2f);
    CHECK(rig.engine->activeVoices() == 1);
    rig.set(EventType::AllNotesOff, 0.0f);
    rig.run(0.05f);
    CHECK(rig.engine->activeVoices() == 0);
}

TEST(playsSixtyFourVoicesAndNeverMore) {
    Rig rig;
    for (int i = 0; i < 64; ++i) rig.on(24 + i);
    rig.run(0.05f);
    CHECK_MSG(rig.engine->activeVoices() == 64, "active %d", rig.engine->activeVoices());
    for (int i = 64; i < 80; ++i) rig.on(24 + i);
    rig.run(0.05f);
    CHECK_MSG(rig.engine->activeVoices() == 64, "active %d", rig.engine->activeVoices());
}

TEST(stealingTakesReleasedVoicesBeforeHeldKeys) {
    Rig rig;
    rig.on(36);
    rig.run(0.5f);
    rig.set(EventType::Sustain, 1.0f);
    for (int i = 0; i < 80; ++i) {
        if (24 + i == 36) continue;
        rig.on(24 + i, 0.6f);
        rig.off(24 + i);
        rig.run(0.01f);
    }
    rig.set(EventType::Sustain, 0.0f);
    rig.run(3.0f);
    // Only the held bass key and the damper-less top strings may still sound; release those.
    const int before = rig.engine->activeVoices();
    rig.off(36);
    rig.run(1.5f);
    CHECK_MSG(before >= 1 && rig.engine->activeVoices() <= before - 1, "before %d after %d", before,
              rig.engine->activeVoices());
}

TEST(stealingAndRetriggeringDoNotClick) {
    // Low notes have smooth waveforms, so any discontinuity stands out as a jump between samples.
    Rig reference;
    for (int i = 0; i < 12; ++i) reference.on(33 + i, 0.5f);
    const auto clean = reference.run(0.8f);
    float cleanStep = 0.0f;
    for (size_t i = 1; i < clean.size(); ++i) {
        cleanStep = std::max(cleanStep, std::fabs(clean[i] - clean[i - 1]));
    }

    Rig rig;
    rig.set(EventType::Sustain, 1.0f);
    for (int i = 0; i < 64; ++i) rig.on(24 + i, 0.25f);
    rig.run(1.0f);
    float worst = 0.0f;
    for (int i = 0; i < 40; ++i) {
        rig.on(24 + (i * 7) % 80, 0.05f);  // nearly silent strikes: only the cut-offs can click
        const auto audio = rig.run(0.004f);
        for (size_t j = 1; j < audio.size(); ++j) {
            worst = std::max(worst, std::fabs(audio[j] - audio[j - 1]));
        }
    }
    CHECK_MSG(worst < cleanStep, "worst step %f, ordinary playing %f", worst, cleanStep);
}

TEST(limiterHoldsTheCeilingUnderAFullKeyboardSmash) {
    Rig rig;
    for (int note = kLowestNote; note <= kHighestNote; ++note) rig.on(note, 1.0f);
    CHECK(peak(rig.run(1.0f)) <= Limiter::kCeiling + 1e-6f);
}

TEST(renderNeverAllocates) {
    Rig rig;
    CHECK(rig.engine->post({EventType::Groove, 2}));
    CHECK(rig.engine->post({EventType::Metronome, 4, 200.0f}));
    std::vector<float> buffer(2 * 192);
    gAllocations = 0;
    gCountAllocations = true;
    for (int i = 0; i < 400; ++i) {
        rig.engine->post({EventType::NoteOn, 21 + (i * 5) % 88, 0.9f, 0, 1});
        rig.engine->post({EventType::NoteOff, 21 + (i * 3) % 88, 0.0f});
        if (i % 50 == 0) rig.engine->post({EventType::Sustain, 0, (i % 100) ? 1.0f : 0.0f});
        rig.engine->render(buffer.data(), 192, 2);
    }
    gCountAllocations = false;
    CHECK_MSG(gAllocations == 0, "%d allocations", gAllocations);
}

TEST(outputDoesNotDependOnCallbackSize) {
    Rig a;
    Rig b;
    a.on(55);
    b.on(55);
    const auto x = a.run(0.2f, 64);
    const auto y = b.run(0.2f, 192);
    float difference = 0.0f;
    for (size_t i = 0; i < std::min(x.size(), y.size()); ++i) {
        difference = std::max(difference, std::fabs(x[i] - y[i]));
    }
    CHECK_MSG(difference < 1e-5f, "difference %g", difference);
}

TEST(measuresInputDelay) {
    Rig rig;
    rig.on(60, 0.5f, 1'000'000);
    std::vector<float> buffer(2 * 96);
    rig.engine->render(buffer.data(), 96, 4'000'000);
    CHECK(rig.engine->inputDelay().lastNanos.load() == 3'000'000);
    CHECK(rig.engine->inputDelay().count.load() == 1);
    rig.engine->resetStats();
    CHECK(rig.engine->inputDelay().count.load() == 0);
}

TEST(countsDroppedEventsWhenNobodyDrainsTheQueue) {
    PianoEngine engine;
    engine.prepare(kRate);
    for (int i = 0; i < 2048; ++i) CHECK(engine.post({EventType::NoteOn, 60, 0.5f}));
    CHECK(!engine.post({EventType::NoteOn, 60, 0.5f}));
    CHECK(engine.droppedEvents() == 1);
}

TEST(reopeningTheStreamForgetsStaleNotesButKeepsSettings) {
    Rig rig;
    rig.on(60);
    rig.set(EventType::Tuning, 466.0f);
    rig.engine->prepare(kRate);
    CHECK(peak(rig.run(0.1f)) == 0.0f);
    rig.on(69);
    CHECK(std::fabs(strongestNear(rig.run(1.0f), 466.0, kRate) - 466.0) < 1.0);
}

TEST(fullPolyphonyIsMuchFasterThanRealTime) {
    Rig rig;
    for (int i = 0; i < 64; ++i) rig.on(24 + i, 1.0f);
    std::vector<float> buffer(2 * 96);
    double worst = 0.0;
    double total = 0.0;
    constexpr int kBlocks = 500;  // the loudest, busiest first second
    for (int i = 0; i < kBlocks; ++i) {
        const auto begin = std::chrono::steady_clock::now();
        rig.engine->render(buffer.data(), 96, 0);
        const double us =
                std::chrono::duration<double, std::micro>(std::chrono::steady_clock::now() - begin)
                        .count();
        worst = std::max(worst, us);
        total += us;
    }
    std::printf("    64 voices, 96 frames (2000 us of audio): average %.0f us, worst %.0f us\n",
                total / kBlocks, worst);
    CHECK_MSG(total / kBlocks < 1000.0, "average %.0f us", total / kBlocks);
}

TEST(scheduledNotesStartOnTheExactSample) {
    Rig rig;
    rig.set(EventType::ReverbAmount, 0.0f);
    constexpr int64_t kNow = 1'000'000'000;
    constexpr int kDelay = 1234;  // in the middle of a block of a later callback
    CHECK(rig.engine->post({EventType::NoteOn, 60, 0.9f, PianoEngine::kSong, 0,
                            kNow + kDelay * 1'000'000'000LL / 48000 + 1}));
    std::vector<float> buffer(2 * 96);
    int frame = 0;
    int first = -1;
    for (int block = 0; block < 40; ++block) {
        rig.engine->render(buffer.data(), 96, kNow + frame * 1'000'000'000LL / 48000);
        for (int i = 0; i < 96; ++i, ++frame) {
            if (first < 0 && std::fabs(buffer[2 * i]) > 1e-7f) first = frame;
        }
    }
    CHECK_MSG(std::abs(first - kDelay) <= 3, "first sound at %d", first);
}

TEST(stoppingASongLeavesThePlayerAlone) {
    Rig rig;
    CHECK(rig.engine->post({EventType::NoteOn, 60, 0.8f, PianoEngine::kSong}));
    CHECK(rig.engine->post({EventType::NoteOn, 64, 0.8f, PianoEngine::kSong, 0, 900'000'000'000}));
    rig.on(60);
    rig.run(0.1f);
    CHECK(rig.engine->activeVoices() == 2);
    CHECK(rig.engine->post({EventType::StopChannel, 0, 0.0f, PianoEngine::kSong}));
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 1);
    rig.off(60);
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 0);
}

TEST(sostenutoHoldsOnlyTheKeysThatWereDown) {
    Rig rig;
    rig.on(48);
    rig.run(0.05f);
    rig.set(EventType::Sostenuto, 1.0f);
    rig.on(60);
    rig.run(0.05f);
    rig.off(48);
    rig.off(60);
    rig.run(1.0f);
    CHECK_MSG(rig.engine->activeVoices() == 1, "active %d", rig.engine->activeVoices());
    rig.set(EventType::Sostenuto, 0.0f);
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 0);
}

TEST(softPedalIsQuieter) {
    Rig loud;
    loud.on(60, 0.8f);
    Rig soft;
    soft.set(EventType::Soft, 1.0f);
    soft.on(60, 0.8f);
    const auto a = loud.run(0.4f);
    const auto b = soft.run(0.4f);
    CHECK(rms(b, 0, b.size()) < 0.7f * rms(a, 0, a.size()));
}

TEST(metronomeKeepsTime) {
    Rig rig;
    CHECK(rig.engine->post({EventType::Metronome, 4, 120.0f}));
    const auto audio = rig.run(4.0f);
    std::vector<int> clicks;
    int quiet = 10000;
    for (size_t i = 0; i < audio.size(); ++i) {
        if (std::fabs(audio[i]) > 0.02f) {
            if (quiet > 5000) clicks.push_back(static_cast<int>(i));
            quiet = 0;
        } else {
            ++quiet;
        }
    }
    CHECK_MSG(clicks.size() == 8, "%zu clicks", clicks.size());
    for (size_t i = 1; i < clicks.size(); ++i) CHECK(std::abs(clicks[i] - clicks[i - 1] - 24000) <= 3);
}

TEST(everyGrooveKeepsTimeAndStaysClean) {
    for (int g = 1; g <= kGrooves; ++g) {
        Rig rig;
        CHECK(rig.engine->post({EventType::Groove, g}));
        CHECK(rig.engine->post({EventType::DrumLevel, 0, 1.0f}));
        CHECK(rig.engine->post({EventType::Metronome, 4, 120.0f}));
        const Groove& groove = grooveAt(g);
        const float bar = 0.5f * static_cast<float>(groove.beats) * groove.beatLength;
        const float loop = bar * static_cast<float>(groove.bars);
        // The stream starts with a bar line, so after whole patterns the same thing sounds again.
        rig.run(loop);
        const auto a = rig.run(loop);
        CHECK_MSG(rig.engine->metronomeBeat() == groove.beats - 1, "groove %d ends on beat %d", g, rig.engine->metronomeBeat());
        const auto b = rig.run(loop);
        double difference = 0.0;
        for (size_t i = 0; i < a.size(); ++i) difference += std::fabs(a[i] - b[i]);
        difference /= static_cast<double>(a.size());
        CHECK_MSG(difference < 0.004, "groove %d wanders by %f", g, difference);
        CHECK_MSG(rms(a) > 0.008f && rms(a) < 0.25f, "groove %d at %f", g, rms(a));
        CHECK_MSG(peak(a) < 0.95f, "groove %d peaks at %f", g, peak(a));
        CHECK(rig.engine->post({EventType::Metronome, 4, 0.0f}));
        rig.run(2.0f);
        CHECK(peak(rig.run(0.2f)) < 1.0e-3f);
        CHECK(rig.engine->metronomeBeat() == -1);
    }
}

TEST(aNewGrooveWaitsForTheBarLine) {
    Rig rig;
    CHECK(rig.engine->post({EventType::Groove, 1}));
    CHECK(rig.engine->post({EventType::Metronome, 4, 120.0f}));
    rig.run(0.7f);
    CHECK(rig.engine->post({EventType::Groove, 11}));  // a waltz
    rig.run(1.2f);
    CHECK(rig.engine->metronomeBeat() == 3);  // still in four
    rig.run(1.4f);
    CHECK(rig.engine->metronomeBeat() == 2);
    rig.run(0.3f);
    CHECK(rig.engine->metronomeBeat() == 0);  // three beats and round again
}

TEST(theBarLineCanBeReadFromOutside) {
    PianoEngine engine;
    engine.prepare(48000.0f);
    std::vector<float> buffer(2 * 480);
    int64_t now = 5'000'000'000;
    CHECK(engine.barNanos() == 0);
    const auto run = [&](int blocks) {
        for (int i = 0; i < blocks; ++i, now += 10'000'000) engine.render(buffer.data(), 480, now);
    };
    run(10);
    const int64_t start = now;
    CHECK(engine.post({EventType::Metronome, 4, 120.0f}));
    run(150);
    CHECK_MSG(std::llabs(engine.barNanos() - start) < 200'000, "%lld", static_cast<long long>(engine.barNanos() - start));
    run(100);
    CHECK_MSG(std::llabs(engine.barNanos() - start - 2'000'000'000) < 200'000, "%lld",
              static_cast<long long>(engine.barNanos() - start));
}

TEST(everyEffectStaysStableAtItsLimits) {
    Rig rig;
    for (auto type : {EventType::ReverbAmount, EventType::ChorusAmount, EventType::EchoAmount}) {
        rig.set(type, 1.0f);
    }
    CHECK(rig.engine->post({EventType::ReverbSpace, 2}));
    for (int band = 0; band < 3; ++band) CHECK(rig.engine->post({EventType::EqBand, band, 12.0f}));
    for (int i = 0; i < 40; ++i) {
        rig.on(30 + i, 1.0f);
        CHECK(peak(rig.run(0.05f)) <= Limiter::kCeiling + 1e-6f);
    }
    rig.set(EventType::AllNotesOff, 0.0f);
    rig.run(12.0f);
    CHECK_MSG(peak(rig.run(0.5f)) < 0.003f, "the effects never die away");
}

TEST(theNewEffectsStayCleanAndDieAway) {
    Rig rig;
    for (auto type : {EventType::Warmth, EventType::Tremolo, EventType::Shimmer, EventType::ReverbAmount}) {
        rig.set(type, 1.0f);
    }
    rig.set(EventType::TremoloRate, 6.0f);
    CHECK(rig.engine->post({EventType::ReverbSpace, 2}));
    for (int i = 0; i < 30; ++i) {
        rig.on(33 + i, 1.0f);
        CHECK(peak(rig.run(0.05f)) <= Limiter::kCeiling + 1e-6f);
    }
    rig.set(EventType::AllNotesOff, 0.0f);
    rig.run(14.0f);
    CHECK_MSG(peak(rig.run(0.5f)) < 0.003f, "the effects never die away");
}

TEST(warmthAddsOvertonesWithoutMakingItMuchLouder) {
    const auto play = [](float warmth) {
        Rig rig;
        rig.set(EventType::ReverbAmount, 0.0f);
        rig.set(EventType::Warmth, warmth);
        rig.run(0.3f);
        rig.on(60, 0.8f);
        return rms(rig.run(0.6f));
    };
    const float ratio = play(0.6f) / play(0.0f);
    CHECK_MSG(ratio > 0.6f && ratio < 1.8f, "%.2f", static_cast<double>(ratio));
}

TEST(tremoloSwaysBetweenTheEars) {
    Rig rig;
    rig.set(EventType::ReverbAmount, 0.0f);
    rig.set(EventType::Tremolo, 1.0f);
    rig.set(EventType::TremoloRate, 2.0f);
    rig.on(48, 0.9f);
    float most = 0.0f, least = 1.0e9f;
    for (int i = 0; i < 20; ++i) {
        std::vector<float> audio(2 * 2400);
        rig.engine->render(audio.data(), 2400, 0);
        float l = 1.0e-9f, r = 1.0e-9f;
        for (size_t f = 0; f + 1 < audio.size(); f += 2) {
            l += audio[f] * audio[f];
            r += audio[f + 1] * audio[f + 1];
        }
        most = std::max(most, l / r);
        least = std::min(least, l / r);
    }
    CHECK_MSG(most > 2.0f * least, "%.2f %.2f", static_cast<double>(most), static_cast<double>(least));
}

int main() { return runAllTests(); }
