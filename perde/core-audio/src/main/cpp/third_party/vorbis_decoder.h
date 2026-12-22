#pragma once

#include <cstdint>
#include <vector>

namespace perde {

/** Decodes a whole Ogg Vorbis stream to interleaved 16-bit samples. False if it is damaged. */
bool decodeVorbis(const uint8_t* data, int size, std::vector<int16_t>& out, int& channels,
                  int& sampleRate);

}  // namespace perde
