#include "instrument_loader.h"

#include <algorithm>
#include <cstdio>
#include <thread>

namespace perde {

int InstrumentLoader::threads() {
    // Leave a core for the audio callback and one for the screen.
    return std::clamp(static_cast<int>(std::thread::hardware_concurrency()) - 2, 1, 4);
}

void InstrumentLoader::activate(Instrument* instrument, int request) {
    if (request != mRequest.load()) return;  // the player has already picked another one
    mActive = instrument;
    mEngine.setInstrument(instrument);
}

std::string InstrumentLoader::loadAsset(AAssetManager* assets, const std::string& path,
                                        float gain) {
    const int request = ++mRequest;
    {
        std::lock_guard<std::mutex> lock(mMutex);
        const auto known = mBuiltIn.find(path);
        if (known != mBuiltIn.end()) {
            activate(known->second.get(), request);
            return "";
        }
    }
    AAsset* asset = AAssetManager_open(assets, path.c_str(), AASSET_MODE_BUFFER);
    if (asset == nullptr) return "missing asset";
    const auto* data = static_cast<const uint8_t*>(AAsset_getBuffer(asset));
    std::string error = "unreadable asset";
    std::unique_ptr<Instrument> parsed;
    if (data != nullptr) {
        parsed = Instrument::parse(data, static_cast<size_t>(AAsset_getLength64(asset)), 0, error);
    }
    if (parsed != nullptr) {
        Instrument* instrument = parsed.get();
        instrument->gain = gain;
        {
            std::lock_guard<std::mutex> lock(mMutex);
            mBuiltIn[path] = std::move(parsed);
            activate(instrument, request);
        }
        instrument->decodeAll(threads(), mNever);
        error.clear();
    }
    AAsset_close(asset);
    return error;
}

std::string InstrumentLoader::loadFile(const std::string& path, float gain) {
    const int request = ++mRequest;
    std::vector<uint8_t> data;
    if (FILE* file = std::fopen(path.c_str(), "rb")) {
        std::fseek(file, 0, SEEK_END);
        const long size = std::ftell(file);
        std::rewind(file);
        if (size > 0) {
            data.resize(static_cast<size_t>(size));
            if (std::fread(data.data(), 1, data.size(), file) != data.size()) data.clear();
        }
        std::fclose(file);
    }
    std::string error = "unreadable file";
    if (data.empty()) return error;
    auto parsed = Instrument::parse(data.data(), data.size(), 0, error, false);
    if (parsed == nullptr) return error;
    parsed->gain = gain;
    parsed->decodeAll(threads(), mNever);
    std::lock_guard<std::mutex> lock(mMutex);
    if (request != mRequest.load()) return "";
    if (mImported != nullptr) mRetired.push_back({std::move(mImported), mEngine.callbacks()});
    mImported = std::move(parsed);
    activate(mImported.get(), request);
    return "";
}

float InstrumentLoader::progress() const {
    std::lock_guard<std::mutex> lock(mMutex);
    if (mActive == nullptr || mActive->sampleCount() == 0) return 0.0f;
    return static_cast<float>(mActive->readySamples()) / static_cast<float>(mActive->sampleCount());
}

void InstrumentLoader::collect() {
    std::lock_guard<std::mutex> lock(mMutex);
    // Two callbacks later no render() can still be holding the old pointer without counting it.
    std::erase_if(mRetired, [this](const Retired& r) {
        return r.instrument->users.load(std::memory_order_acquire) == 0 &&
               mEngine.callbacks() > r.callbacks + 2;
    });
}

std::unique_ptr<InstrumentLoader::Use> InstrumentLoader::use() const {
    std::lock_guard<std::mutex> lock(mMutex);
    return std::make_unique<Use>(mActive);
}

}  // namespace perde
