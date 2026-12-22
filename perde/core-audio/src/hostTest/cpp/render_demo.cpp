// Renders a short phrase (J. S. Bach, Prelude in C major BWV 846, bars 1-4) through the real engine
// to a 16-bit WAV file, so the synthesized piano can be judged by ear without a device.
#include <cstdint>
#include <cstdio>
#include <vector>

#include "piano_engine.h"

int main(int argc, char** argv) {
    if (argc != 2) {
        std::fprintf(stderr, "usage: render_demo out.wav\n");
        return 1;
    }
    constexpr int kRate = 48000;
    constexpr int kStep = kRate * 60 / 68 / 4;  // sixteenth notes at 68 bpm
    const int bars[4][5] = {
            {60, 64, 67, 72, 76}, {60, 62, 69, 74, 77}, {59, 62, 67, 74, 77}, {60, 64, 67, 72, 76}};
    const int order[8] = {0, 1, 2, 3, 4, 2, 3, 4};

    perde::PianoEngine engine;
    engine.prepare(kRate);
    std::vector<float> audio;
    const auto run = [&](int frames) {
        const size_t at = audio.size();
        audio.resize(at + 2 * static_cast<size_t>(frames));
        engine.render(audio.data() + at, frames, 0);
    };
    for (const auto& bar : bars) {
        for (int half = 0; half < 2; ++half) {
            engine.post({perde::EventType::Sustain, 0, 0.0f, 0});
            run(480);
            engine.post({perde::EventType::Sustain, 0, 1.0f, 0});
            for (int i = 0; i < 8; ++i) {
                const int note = bar[order[i]];
                const float velocity = (i == 0 ? 0.62f : 0.42f + 0.05f * static_cast<float>(order[i]));
                engine.post({perde::EventType::NoteOn, note, velocity, 0});
                run(i == 0 ? kStep - 480 : kStep);
                engine.post({perde::EventType::NoteOff, note, 0.0f, 0});
            }
        }
    }
    engine.post({perde::EventType::Sustain, 0, 0.0f, 0});
    run(480);
    engine.post({perde::EventType::Sustain, 0, 1.0f, 0});
    for (int note : {36, 48, 55, 60, 64, 72}) engine.post({perde::EventType::NoteOn, note, 0.6f, 0});
    run(kRate * 4);

    std::vector<int16_t> pcm(audio.size());
    for (size_t i = 0; i < audio.size(); ++i) pcm[i] = static_cast<int16_t>(audio[i] * 32767.0f);
    FILE* file = std::fopen(argv[1], "wb");
    if (file == nullptr) return 1;
    const auto u32 = [&](uint32_t v) { std::fwrite(&v, 4, 1, file); };
    const auto u16 = [&](uint16_t v) { std::fwrite(&v, 2, 1, file); };
    const auto bytes = static_cast<uint32_t>(pcm.size() * 2);
    std::fwrite("RIFF", 1, 4, file);
    u32(36 + bytes);
    std::fwrite("WAVEfmt ", 1, 8, file);
    u32(16);
    u16(1);
    u16(2);
    u32(kRate);
    u32(kRate * 4);
    u16(4);
    u16(16);
    std::fwrite("data", 1, 4, file);
    u32(bytes);
    std::fwrite(pcm.data(), 2, pcm.size(), file);
    std::fclose(file);
    return 0;
}
