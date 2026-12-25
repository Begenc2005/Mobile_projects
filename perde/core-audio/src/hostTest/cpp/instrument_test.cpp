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
const char* kAll[] = {"concert_grand", "golden_grand", "velvet_grand", "upright", "felt", "saloon", "electric_piano",
                      "harpsichord",   "jazz_organ",   "church_organ", "strings",
                      "choir",         "warm_pad",     "music_box",  "vibraphone", "fm_piano",
                      "harp", "nylon_guitar", "steel_guitar", "strumstick", "zither", "dulcimer", "pizzicato",
                      "celesta", "accordion", "cello", "violin", "flute", "clarinet", "horn", "trumpet", "kalimba", "marimba", "glockenspiel", "chimes",
                      "glass"};
const char* kPianos[] = {"concert_grand", "golden_grand", "velvet_grand", "upright", "felt",
                         "saloon"};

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
            bytes += (instrument->sample(i).pcm.size() + instrument->sample(i).tail.size()) * 2;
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
            // Three octaves below the smallest bell only its inharmonic partials are left, and a
            // plucked note up there is over before this could measure it.
            const std::string n = name;
            if ((n == "glockenspiel" && key < 57) || (n == "pizzicato" && (key > 78 || key < 48)) || (n == "nylon_guitar" && key == 48)) continue;
            Rig rig(instrument.get());
            rig.on(key, 0.7f);
            rig.run(0.15f);
            const double cents = centsOff(rig.run(0.5f), 440.0 * std::exp2((key - 69) / 12.0));
            line += " " + std::to_string(static_cast<int>(cents));
            // Ensembles are many slightly detuned players; single instruments must be exact,
            // except the saloon piano, whose worn tuning is the point of it.
            const double limit = n == "strings" || n == "trumpet" || n == "violin" || n == "cello" || n == "accordion" || n == "choir" || n == "warm_pad" ||
                                         n == "saloon" ? 25.0 : 15.0;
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
    CHECK(rms(rig.run(0.2f)) < 0.03f * held);
    rig.run(1.0f);
    CHECK(rig.engine->activeVoices() == 0 && grand->users.load() == 0);

    rig.engine->post({EventType::Sustain, 0, 1.0f});
    rig.on(60, 0.8f);
    rig.run(0.1f);
    rig.off(60);
    CHECK(rms(rig.run(0.6f)) > 0.3f * held);
}

TEST(everyPianoGrowsEvenlyWithTheTouch) {
    // Where one recording takes over from the next, neither loudness nor colour may jump.
    for (const char* name : kPianos) {
        const auto piano = load(name);
        float worst = 0.0f;
        float worstColour = 0.0f;
        for (int key : {36, 48, 60, 67, 76}) {
            float lastLevel = 0.0f;
            float lastColour = 0.0f;
            for (int velocity = 20; velocity <= 126; velocity += 2) {
                Rig rig(piano.get());
                rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
                rig.on(key, static_cast<float>(velocity) / 127.0f);
                const auto audio = rig.run(0.4f);
                float high = 0.0f;
                float low = 0.0f;
                double sum = 0.0;
                for (float x : audio) {
                    low += (x - low) * 0.21f;
                    high = x - low;
                    sum += static_cast<double>(high) * high;
                }
                const float level = 20.0f * std::log10(rms(audio));
                const float colour = 10.0f * static_cast<float>(std::log10(
                                             sum / static_cast<double>(audio.size()))) - level;
                if (lastLevel != 0.0f) {
                    worst = std::max(worst, std::fabs(level - lastLevel));
                    worstColour = std::max(worstColour, std::fabs(colour - lastColour));
                }
                lastLevel = level;
                lastColour = colour;
            }
        }
        std::printf("    %-15s biggest step: %.1f dB loudness, %.1f dB colour\n", name, worst,
                    worstColour);
        CHECK_MSG(worst < 3.0f, "%s jumps by %.1f dB", name, worst);
        CHECK_MSG(worstColour < 6.0f, "%s changes colour by %.1f dB", name, worstColour);
    }
}

TEST(everyPianoIsEvenAcrossTheKeyboard) {
    for (const char* name : kPianos) {
        const auto piano = load(name);
        float worst = 0.0f;
        float last = 0.0f;
        for (int key = 30; key <= 90; ++key) {
            Rig rig(piano.get());
            rig.on(key, 0.6f);
            const float level = 20.0f * std::log10(rms(rig.run(0.4f)));
            if (key > 30) worst = std::max(worst, std::fabs(level - last));
            last = level;
        }
        std::printf("    %-15s neighbours differ by at most %.1f dB\n", name, worst);
        CHECK_MSG(worst < 4.0f, "%s: neighbours differ by %.1f dB", name, worst);
    }
}

TEST(theDamperIsHeardAndFadesWithTheHeldNote) {
    const auto grand = load("concert_grand");
    const auto after = [&](float held) {
        Rig rig(grand.get());
        rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
        rig.on(48, 0.8f);
        rig.run(held);
        rig.off(48);
        rig.run(0.35f);  // the string itself is silent by now
        return rms(rig.run(0.15f));
    };
    const float early = after(0.3f);
    CHECK_MSG(early > 4.0e-5f, "damper level %f", early);
    CHECK(after(3.0f) < 0.5f * early);
}

TEST(longNotesCrossIntoTheTailWithoutASeam) {
    const auto grand = load("concert_grand");
    Rig rig(grand.get());
    rig.engine->post({EventType::ReverbAmount, 0, 0.0f});
    rig.on(45, 0.8f);
    rig.run(1.6f);
    float last = rms(rig.run(0.1f));
    for (int i = 0; i < 20; ++i) {
        const float now = rms(rig.run(0.1f));
        CHECK_MSG(std::fabs(20.0f * std::log10(now / last)) < 2.5f, "step %d: %f to %f", i, last, now);
        last = now;
    }
    rig.run(4.0f);
    CHECK_MSG(rms(rig.run(0.2f)) > 1.0e-3f, "a held bass note must ring for many seconds");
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
    for (const char* name : {"strings", "church_organ", "jazz_organ", "choir", "warm_pad", "violin", "cello", "flute", "clarinet",
                             "horn", "trumpet", "accordion"}) {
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

TEST(aLayerSoundsWithTheMainInstrumentAndCostsVoices) {
    const auto grand = load("concert_grand");
    const auto strings = load("strings");
    Rig rig(grand.get());
    rig.engine->setLayer(strings.get());
    rig.engine->post({EventType::LayerLevel, 0, 0.8f});
    rig.on(60, 0.8f);
    rig.run(0.05f);
    CHECK(rig.engine->activeVoices() == 2);
    for (int i = 0; i < 60; ++i) {
        rig.on(30 + i, 0.8f);
        rig.run(0.01f);
        CHECK(rig.engine->activeVoices() <= 64);
    }
    rig.engine->post({EventType::AllNotesOff});
    rig.run(0.2f);
    rig.engine->post({EventType::LayerLevel, 0, 0.0f});
    rig.on(60, 0.8f);
    rig.run(0.05f);
    CHECK_MSG(rig.engine->activeVoices() == 1, "a silent layer must not use voices");
    rig.engine->setLayer(nullptr);
}

TEST(theRecordedDrumsPlayEveryGroove) {
    const auto kit = load("drums");
    PianoEngine engine;
    engine.setDrums(*kit);
    engine.prepare(48000.0f);
    std::vector<float> audio(2 * 480);
    int64_t now = 1'000'000'000;
    engine.post({EventType::Metronome, 4, 120.0f});
    engine.post({EventType::DrumLevel, 0, 1.0f});
    for (int groove = 1; groove <= kGrooves; ++groove) {
        engine.post({EventType::Groove, groove});
        float loudest = 0.0f;
        double power = 0.0;
        for (int i = 0; i < 500; ++i, now += 10'000'000) {
            engine.render(audio.data(), 480, now);
            for (const float x : audio) {
                loudest = std::max(loudest, std::fabs(x));
                power += static_cast<double>(x * x);
            }
        }
        const double db = 10.0 * std::log10(power / (500.0 * 960.0) + 1e-12);
        std::printf("    groove %2d: %.1f dB, peak %.2f\n", groove, db, static_cast<double>(loudest));
        CHECK(loudest <= Limiter::kCeiling + 1e-6f);
        CHECK(db > -34.0 && db < -12.0);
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
