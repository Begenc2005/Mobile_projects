// Plays the instrument files that ship in the app through the real engine.
// usage: instrument_test ASSETS_DIR [part of a test name]
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <complex>
#include <fstream>
#include <iterator>
#include <memory>
#include <string>
#include <vector>

#include "check.h"
#include "piano_engine.h"

using namespace perde;

namespace {

std::string gDirectory;
constexpr float kRate = 48000.0f;
const char* kAll[] = {"concert_grand", "bright_grand", "honky_tonk", "electric_piano",
                      "harpsichord",   "jazz_organ",   "church_organ", "strings",
                      "choir",         "warm_pad",     "music_box",  "vibraphone"};

std::vector<uint8_t> file(const std::string& name) {
    std::ifstream in(gDirectory + "/" + name + ".sf3", std::ios::binary);
    return {std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>()};
}

std::unique_ptr<Instrument> load(const std::string& name) {
    const auto data = file(name);
    std::string error;
    auto result = Instrument::parse(data.data(), data.size(), 0, error);
    CHECK_MSG(result != nullptr, "%s: %s", name.c_str(), error.c_str());
    if (result != nullptr) result->decodeAll(2, std::atomic<bool>{false});
    return result;
}

struct Rig {
    explicit Rig(const Instrument* instrument) : engine(std::make_unique<PianoEngine>()) {
        engine->post({EventType::ReverbAmount, 0, 0.0f});
        engine->prepare(kRate);
        engine->setInstrument(instrument);
    }
    void on(int note, float velocity) { engine->post({EventType::NoteOn, note, velocity}); }
    void off(int note) { engine->post({EventType::NoteOff, note, 0.0f}); }
    std::vector<float> run(float seconds) {
        std::vector<float> out;
        std::vector<float> buffer(2 * 96);
        for (int done = 0; done < static_cast<int>(seconds * kRate); done += 96) {
            engine->render(buffer.data(), 96, 0);
            for (int i = 0; i < 96; ++i) out.push_back(0.5f * (buffer[2 * i] + buffer[2 * i + 1]));
        }
        return out;
    }
    std::unique_ptr<PianoEngine> engine;
};

float rms(const std::vector<float>& x) {
    double sum = 0.0;
    for (float s : x) sum += static_cast<double>(s) * s;
    return static_cast<float>(std::sqrt(sum / static_cast<double>(x.size())));
}

/** Deviation from `hz` in cents, by sweeping a windowed Fourier probe over the harmonics. */
double centsOff(const std::vector<float>& x, double hz) {
    double best = 0.0;
    double bestCents = 0.0;
    for (double cents = -90.0; cents <= 90.0; cents += 3.0) {
        double strength = 0.0;
        for (int h = 1; h <= 4; ++h) {
            const double f = hz * h * std::exp2(cents / 1200.0);
            if (f > 12000.0) break;
            std::complex<double> sum = 0.0;
            const std::complex<double> turn = std::polar(1.0, -2.0 * M_PI * f / kRate);
            std::complex<double> phase = 1.0;
            for (size_t i = 0; i < x.size(); ++i) {
                const double w = 0.5 - 0.5 * std::cos(2.0 * M_PI * i / x.size());
                sum += w * x[i] * phase;
                phase *= turn;
            }
            strength += std::abs(sum);
        }
        if (strength > best) {
            best = strength;
            bestCents = cents;
        }
    }
    return bestCents;
}

}  // namespace

TEST(everyInstrumentLoadsAndSoundsOnEveryKey) {
    for (const char* name : kAll) {
        const auto instrument = load(name);
        CHECK(instrument->readySamples() == instrument->sampleCount());
        size_t bytes = 0;
        for (int i = 0; i < instrument->sampleCount(); ++i) {
            bytes += instrument->sample(i).pcm.size() * 2;
        }
        double level = 0.0;
        float peak = 0.0f;
        int silent = 0;
        for (int key = kLowestNote; key <= kHighestNote; ++key) {
            Rig rig(instrument.get());
            rig.on(key, 0.75f);
            const auto audio = rig.run(0.8f);
            const float r = rms(audio);
            const bool finite = std::all_of(audio.begin(), audio.end(),
                                            [](float s) { return std::isfinite(s); });
            CHECK_MSG(finite, "%s key %d", name, key);
            if (r < 0.0008f) ++silent;
            for (float s : audio) peak = std::max(peak, std::fabs(s));
            if (key >= 48 && key < 84) level += r / 36.0;
        }
        std::printf("    %-15s %3d samples %4zu MB  zones %3d  level %.4f  peak %.2f  silent %d\n",
                    name, instrument->sampleCount(), bytes >> 20, instrument->zoneCount(), level,
                    peak, silent);
        CHECK_MSG(silent == 0, "%s has %d silent keys", name, silent);
        CHECK(instrument->users.load() == 0);
    }
}

TEST(everyInstrumentIsInTune) {
    for (const char* name : kAll) {
        const auto instrument = load(name);
        std::string line;
        for (int key : {36, 48, 57, 60, 64, 69, 72, 81, 84}) {
            Rig rig(instrument.get());
            rig.on(key, 0.7f);
            rig.run(0.15f);
            const double cents = centsOff(rig.run(0.5f), 440.0 * std::exp2((key - 69) / 12.0));
            line += " " + std::to_string(static_cast<int>(cents));
            // Ensembles are many slightly detuned players; single instruments must be exact.
            const std::string n = name;
            const double limit = n == "strings" || n == "choir" || n == "warm_pad" ? 25.0 : 15.0;
            CHECK_MSG(std::fabs(cents) <= limit, "%s key %d is %.0f cents off", name, key, cents);
        }
        std::printf("    %-15s cents:%s\n", name, line.c_str());
    }
}

TEST(theGrandHasDynamicsAndAnswersAtOnce) {
    const auto grand = load("concert_grand");
    float previous = 0.0f;
    for (float v : {0.15f, 0.3f, 0.45f, 0.6f, 0.75f, 0.9f, 1.0f}) {
        float sum = 0.0f;
        for (int key = 48; key <= 84; key += 3) {
            Rig rig(grand.get());
            rig.on(key, v);
            sum += rms(rig.run(0.5f));
        }
        CHECK_MSG(sum > previous * 1.05f, "velocity %.2f is not louder", v);
        previous = sum;
    }
    for (int key = kLowestNote; key <= kHighestNote; ++key) {
        Rig rig(grand.get());
        rig.on(key, 0.8f);
        const auto audio = rig.run(0.3f);
        float peak = 0.0f;
        for (float s : audio) peak = std::max(peak, std::fabs(s));
        size_t onset = 0;
        while (std::fabs(audio[onset]) < 0.05f * peak) ++onset;
        CHECK_MSG(onset < (key < 36 ? 0.018f : 0.009f) * kRate, "key %d speaks after %.1f ms", key, onset / kRate * 1e3);
    }
}

TEST(releaseAndPedalWorkOnRecordings) {
    const auto grand = load("concert_grand");
    Rig rig(grand.get());
    rig.on(60, 0.8f);
    rig.run(0.3f);
    const float held = rms(rig.run(0.2f));
    rig.off(60);
    rig.run(0.5f);
    CHECK(rms(rig.run(0.2f)) < 0.01f * held);
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 0 && grand->users.load() == 0);

    rig.engine->post({EventType::Sustain, 0, 1.0f});
    rig.on(60, 0.8f);
    rig.run(0.1f);
    rig.off(60);
    CHECK(rms(rig.run(0.6f)) > 0.3f * held);
}

TEST(theQuickestTapIsStillHeard) {
    for (const char* name : {"concert_grand", "electric_piano", "harpsichord", "music_box"}) {
        const auto instrument = load(name);
        Rig rig(instrument.get());
        rig.on(64, 0.8f);
        rig.off(64);  // both arrive in the same callback
        const auto audio = rig.run(0.15f);
        float peak = 0.0f;
        for (float s : audio) peak = std::max(peak, std::fabs(s));
        CHECK_MSG(peak > 0.03f, "%s peaks at %f", name, peak);
        // A music box has no dampers and rings for a while, but nothing may ring forever.
        float seconds = 0.0f;
        for (; rig.engine->activeVoices() > 0 && seconds < 30.0f; seconds += 0.5f) rig.run(0.5f);
        std::printf("    %-15s silent after %.1f s\n", name, seconds);
        CHECK_MSG(seconds < 15.0f, "%s never ends", name);
    }
}

TEST(sustainingInstrumentsKeepSoundingAndLoopCleanly) {
    for (const char* name : {"strings", "church_organ", "jazz_organ", "choir", "warm_pad"}) {
        const auto instrument = load(name);
        Rig rig(instrument.get());
        rig.on(60, 0.8f);
        rig.run(2.0f);
        const float early = rms(rig.run(1.0f));
        rig.run(6.0f);
        const float late = rms(rig.run(1.0f));
        CHECK_MSG(late > 0.4f * early, "%s fades from %f to %f", name, early, late);
    }
}

TEST(sixtyFourSampledVoicesAreCheap) {
    const auto grand = load("concert_grand");
    const auto strings = load("strings");
    for (const Instrument* instrument : {grand.get(), strings.get()}) {
        Rig rig(instrument);
        rig.engine->post({EventType::ReverbAmount, 0, 0.6f});
        rig.engine->post({EventType::ChorusAmount, 0, 0.6f});
        rig.engine->post({EventType::EchoAmount, 0, 0.6f});
        for (int b = 0; b < 3; ++b) rig.engine->post({EventType::EqBand, b, 4.0f});
        for (int i = 0; i < 64; ++i) rig.on(24 + i, 0.9f);
        rig.run(0.05f);
        CHECK(rig.engine->activeVoices() == 64);
        const auto begin = std::chrono::steady_clock::now();
        rig.run(1.0f);
        const double share = std::chrono::duration<double>(std::chrono::steady_clock::now() - begin)
                                     .count();
        std::printf("    64 voices with every effect: %.1f%% of real time\n", share * 100.0);
        CHECK(share < 0.5);
    }
}

TEST(aBrokenFileIsRejectedWithoutCrashing) {
    const auto good = file("music_box");
    std::string error;
    CHECK(Instrument::parse(good.data(), 40, 0, error) == nullptr);
    CHECK(Instrument::parse(nullptr, 0, 0, error) == nullptr);
    // Damage the tables. The recordings stay whole: imported files may not contain Vorbis at all,
    // because the decoder is not hardened against hostile streams.
    const uint8_t tag[] = {'p', 'd', 't', 'a'};
    const size_t tables = static_cast<size_t>(
            std::search(good.begin(), good.end(), std::begin(tag), std::end(tag)) - good.begin());
    uint32_t random = 12345;
    for (int round = 0; round < 400; ++round) {
        auto bad = good;
        for (int i = 0; i < 12; ++i) {
            random = random * 1664525u + 1013904223u;
            bad[tables + (random >> 8) % (bad.size() - tables)] = static_cast<uint8_t>(random >> 24);
        }
        const auto instrument = Instrument::parse(bad.data(), bad.size(), 0, error);
        if (instrument == nullptr) continue;
        instrument->decodeAll(1, std::atomic<bool>{false});
        Rig rig(instrument.get());
        for (int key = 21; key <= 108; key += 9) rig.on(key, 0.8f);
        rig.run(0.05f);
    }
}

TEST(importedFilesMayNotContainVorbis) {
    const auto data = file("music_box");
    std::string error;
    CHECK(Instrument::parse(data.data(), data.size(), 0, error, false) == nullptr);
    CHECK(!error.empty());
}

int main(int argc, char** argv) {
    if (argc < 2) return EXIT_FAILURE;
    gDirectory = argv[1];
    return runAllTests(argc > 2 ? argv[2] : "");
}
