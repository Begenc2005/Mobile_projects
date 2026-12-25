// Plays the opening of J. S. Bach's Prelude in C major (BWV 846) through the real engine to a WAV
// file, so an instrument can be judged by ear without a device.
// usage: render_demo OUT.wav [INSTRUMENT.sf3 [GAIN]]
#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>
#include <memory>
#include <string>
#include <vector>

#include "offline_renderer.h"

int main(int argc, char** argv) {
    if (argc < 2) return EXIT_FAILURE;
    std::unique_ptr<perde::Instrument> instrument;
    if (argc > 2) {
        std::ifstream in(argv[2], std::ios::binary);
        const std::vector<uint8_t> data{std::istreambuf_iterator<char>(in), {}};
        std::string error;
        instrument = perde::Instrument::parse(data.data(), data.size(), 0, error);
        if (instrument == nullptr) return EXIT_FAILURE;
        instrument->gain = argc > 3 ? std::strtof(argv[3], nullptr) : 1.0f;
        instrument->decodeAll(2, std::atomic<bool>{false});
    }
    const int bars[8][5] = {{60, 64, 67, 72, 76}, {60, 62, 69, 74, 77}, {59, 62, 67, 74, 77},
                            {60, 64, 67, 72, 76}, {60, 64, 69, 76, 81}, {60, 62, 66, 69, 74},
                            {59, 62, 67, 74, 79}, {59, 60, 64, 67, 72}};
    const int order[8] = {0, 1, 2, 3, 4, 2, 3, 4};
    const int64_t step = 60'000'000'000LL / 70 / 4;
    using perde::EventType;
    std::vector<perde::EngineEvent> song;
    int64_t t = 100'000'000;
    const auto add = [&](EventType type, int note, float value, int64_t at) {
        song.push_back({type, note, value, 0, 0, at});
    };
    for (const auto& bar : bars) {
        for (int half = 0; half < 2; ++half) {
            add(EventType::Sustain, 0, 0.0f, t);
            add(EventType::Sustain, 0, 1.0f, t + step / 4);
            for (int i = 0; i < 8; ++i, t += step) {
                const float v = i == 0 ? 0.62f : 0.40f + 0.04f * static_cast<float>(order[i]);
                add(EventType::NoteOn, bar[order[i]], v, t + (i == 0 ? 0 : step / 50));
                add(EventType::NoteOff, bar[order[i]], 0.0f, t + step * 9 / 10);
            }
        }
    }
    add(EventType::Sustain, 0, 0.0f, t);
    add(EventType::Sustain, 0, 1.0f, t + step / 4);
    for (int note : {36, 48, 55, 60, 64, 72}) add(EventType::NoteOn, note, 0.55f, t);
    add(EventType::Sustain, 0, 0.0f, t + 5'000'000'000);
    for (int note : {36, 48, 55, 60, 64, 72}) add(EventType::NoteOff, note, 0.0f, t + 5'000'000'000);
    return perde::renderToWav(argv[1], instrument.get(), nullptr, {}, song) ? EXIT_SUCCESS : EXIT_FAILURE;
}
