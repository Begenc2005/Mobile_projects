#pragma once

#include <string>
#include <vector>

#include "piano_engine.h"

namespace perde {

/** Plays events (dueNanos counted from the start of the song) into a 16-bit stereo WAV file. */
bool renderToWav(const std::string& path, const Instrument* instrument, const Instrument* layer,
                 const std::vector<EngineEvent>& settings, const std::vector<EngineEvent>& song);

}  // namespace perde
