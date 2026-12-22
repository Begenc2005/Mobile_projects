#include "vorbis_decoder.h"

#if defined(__clang__)
#pragma clang diagnostic push
#pragma clang diagnostic ignored "-Wall"
#pragma clang diagnostic ignored "-Wextra"
#pragma clang diagnostic ignored "-Weverything"
#elif defined(__GNUC__)
#pragma GCC diagnostic push
#pragma GCC diagnostic ignored "-Wall"
#pragma GCC diagnostic ignored "-Wextra"
#pragma GCC diagnostic ignored "-Wunused-value"
#pragma GCC diagnostic ignored "-Wmaybe-uninitialized"
#pragma GCC diagnostic ignored "-Wsign-compare"
#endif
#undef STB_VORBIS_HEADER_ONLY
#define STB_VORBIS_NO_STDIO
#define STB_VORBIS_NO_PUSHDATA_API
#include "stb_vorbis.c"
// The library leaves these single-letter macros behind.
#undef L
#undef C
#undef R
#if defined(__clang__)
#pragma clang diagnostic pop
#elif defined(__GNUC__)
#pragma GCC diagnostic pop
#endif

namespace perde {

bool decodeVorbis(const uint8_t* data, int size, std::vector<int16_t>& out, int& channels,
                  int& sampleRate) {
    int error = 0;
    stb_vorbis* v = stb_vorbis_open_memory(data, size, &error, nullptr);
    if (v == nullptr) return false;
    const stb_vorbis_info info = stb_vorbis_get_info(v);
    channels = info.channels;
    sampleRate = static_cast<int>(info.sample_rate);
    const auto expected = static_cast<size_t>(stb_vorbis_stream_length_in_samples(v));
    out.resize(expected * static_cast<size_t>(channels));
    size_t done = 0;
    while (done < expected) {
        const int got = stb_vorbis_get_samples_short_interleaved(
                v, channels, out.data() + done * static_cast<size_t>(channels),
                static_cast<int>((expected - done) * static_cast<size_t>(channels)));
        if (got <= 0) break;
        done += static_cast<size_t>(got);
    }
    stb_vorbis_close(v);
    out.resize(done * static_cast<size_t>(channels));
    return done > 0 && (channels == 1 || channels == 2);
}

}  // namespace perde
