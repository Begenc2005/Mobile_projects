#include "offline_renderer.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <memory>

namespace perde {

namespace {

constexpr int kRate = 48000;
constexpr int kBlock = 480;
constexpr int64_t kStart = 1'000'000'000;  // any time but zero, which means "now"

void header(FILE* file, uint32_t dataBytes) {
    const auto u32 = [file](uint32_t v) { std::fwrite(&v, 4, 1, file); };
    const auto u16 = [file](uint16_t v) { std::fwrite(&v, 2, 1, file); };
    std::fwrite("RIFF", 1, 4, file);
    u32(36 + dataBytes);
    std::fwrite("WAVEfmt ", 1, 8, file);
    u32(16);
    u16(1);
    u16(2);
    u32(kRate);
    u32(kRate * 4);
    u16(4);
    u16(16);
    std::fwrite("data", 1, 4, file);
    u32(dataBytes);
}

}  // namespace

bool renderToWav(const std::string& path, const Instrument* instrument, const Instrument* layer,
                 const std::vector<EngineEvent>& settings, const std::vector<EngineEvent>& song) {
    FILE* file = std::fopen(path.c_str(), "wb");
    if (file == nullptr) return false;
    header(file, 0);

    auto engine = std::make_unique<PianoEngine>();
    for (const EngineEvent& e : settings) engine->post(e);
    engine->prepare(kRate);
    engine->setInstrument(instrument);
    engine->setLayer(layer);

    const double seconds = song.empty() ? 0.0 : static_cast<double>(song.back().dueNanos) / 1.0e9;
    const auto minimum = static_cast<int64_t>((seconds + 0.5) * kRate);
    const auto maximum = static_cast<int64_t>((seconds + 8.0) * kRate);
    std::vector<float> audio(2 * kBlock);
    std::vector<int16_t> pcm(2 * kBlock);
    size_t next = 0;
    uint32_t bytes = 0;
    bool ok = true;
    for (int64_t frame = 0; ok && frame < maximum; frame += kBlock) {
        const int64_t now = kStart + frame * 1'000'000'000 / kRate;
        const int64_t horizon = now + 2 * kBlock * 1'000'000'000LL / kRate;
        for (; next < song.size() && kStart + song[next].dueNanos < horizon; ++next) {
            EngineEvent e = song[next];
            e.dueNanos += kStart;
            engine->post(e);
        }
        engine->render(audio.data(), kBlock, now);
        for (size_t i = 0; i < pcm.size(); ++i) {
            pcm[i] = static_cast<int16_t>(std::lrint(audio[i] * 32767.0f));
        }
        ok = std::fwrite(pcm.data(), sizeof(int16_t), pcm.size(), file) == pcm.size();
        bytes += static_cast<uint32_t>(pcm.size() * sizeof(int16_t));
        if (frame > minimum && engine->activeVoices() == 0 && engine->loudness() < 1.0e-4f) break;
    }
    std::rewind(file);
    header(file, bytes);
    return (std::fclose(file) == 0) && ok;
}

}  // namespace perde
