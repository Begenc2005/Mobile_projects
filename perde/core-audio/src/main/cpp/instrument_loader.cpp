#include "instrument_loader.h"

#include <algorithm>
#include <cstdio>
#include <thread>

namespace perde {

int InstrumentLoader::threads() {
    // Leave a core for the audio callback and one for the screen.
    return std::clamp(static_cast<int>(std::thread::hardware_concurrency()) - 2, 1, 4);
}

void InstrumentLoader::activate(Instrument* instrument, int request, Slot slot) {
    // The player may already have picked another one.
    if (request != (slot == Slot::Main ? mRequest : mLayerRequest).load()) return;
    if (slot == Slot::Main) {
        mActive = instrument;
        mEngine.setInstrument(instrument);
    } else {
        mLayer = instrument;
        mEngine.setLayer(instrument);
    }
}

void InstrumentLoader::clearLayer() {
    std::lock_guard<std::mutex> lock(mMutex);
    activate(nullptr, ++mLayerRequest, Slot::Layer);
}

void InstrumentLoader::loadDrums(AAssetManager* assets, const std::string& path) {
    AAsset* asset = AAssetManager_open(assets, path.c_str(), AASSET_MODE_BUFFER);
    if (asset == nullptr) return;
    if (const auto* data = static_cast<const uint8_t*>(AAsset_getBuffer(asset))) {
        std::string error;
        const auto kit = Instrument::parse(data, static_cast<size_t>(AAsset_getLength64(asset)), 0, error);
        if (kit != nullptr) {
            kit->decodeAll(2, mNever);
            mEngine.setDrums(*kit);
        }
    }
    AAsset_close(asset);
}

std::string InstrumentLoader::loadAsset(AAssetManager* assets, const std::string& path,
                                        float gain, Slot slot) {
    const int request = ++(slot == Slot::Main ? mRequest : mLayerRequest);
    const int now = ++mClock;
    {
        std::lock_guard<std::mutex> lock(mMutex);
        const auto known = mBuiltIn.find(path);
        if (known != mBuiltIn.end()) {
            known->second.lastUse = now;
            activate(known->second.instrument.get(), request, slot);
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
        const auto cancelled = std::make_shared<std::atomic<bool>>(false);
        {
            std::lock_guard<std::mutex> lock(mMutex);
            const auto known = mBuiltIn.find(path);
            if (known != mBuiltIn.end()) {  // two requests for the same one crossed on the way here
                known->second.lastUse = now;
                activate(known->second.instrument.get(), request, slot);
                AAsset_close(asset);
                return "";
            }
            instrument->users.fetch_add(1);  // decoding counts as a use
            mBuiltIn[path] = {std::move(parsed), cancelled, now};
            activate(instrument, request, slot);
        }
        instrument->decodeAll(threads(), *cancelled);
        instrument->users.fetch_sub(1);
        makeRoom();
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
    activate(mImported.get(), request, Slot::Main);
    return "";
}

void InstrumentLoader::makeRoom() {
    std::lock_guard<std::mutex> lock(mMutex);
    size_t total = 0;
    for (const auto& [path, entry] : mBuiltIn) total += entry.instrument->bytes();
    while (total > kBudget) {
        auto oldest = mBuiltIn.end();
        for (auto it = mBuiltIn.begin(); it != mBuiltIn.end(); ++it) {
            const Instrument* known = it->second.instrument.get();
            if (known == mActive || known == mLayer) continue;
            if (oldest == mBuiltIn.end() || it->second.lastUse < oldest->second.lastUse) oldest = it;
        }
        if (oldest == mBuiltIn.end()) break;
        total -= oldest->second.instrument->bytes();
        oldest->second.cancelled->store(true);
        mRetired.push_back({std::move(oldest->second.instrument), mEngine.callbacks()});
        mBuiltIn.erase(oldest);
    }
}

float InstrumentLoader::progress() const {
    std::lock_guard<std::mutex> lock(mMutex);
    if (mActive == nullptr || mActive->sampleCount() == 0) return 0.0f;
    int ready = mActive->readySamples();
    int all = mActive->sampleCount();
    if (mLayer != nullptr && mLayer != mActive) {
        ready += mLayer->readySamples();
        all += mLayer->sampleCount();
    }
    return static_cast<float>(ready) / static_cast<float>(all);
}

void InstrumentLoader::collect() {
    std::lock_guard<std::mutex> lock(mMutex);
    // Two callbacks later no render() can still be holding the old pointer without counting it.
    std::erase_if(mRetired, [this](const Retired& r) {
        return r.instrument->users.load(std::memory_order_acquire) == 0 &&
               mEngine.callbacks() > r.callbacks + 2;
    });
}

std::unique_ptr<InstrumentLoader::Use> InstrumentLoader::use(Slot slot) const {
    std::lock_guard<std::mutex> lock(mMutex);
    return std::make_unique<Use>(slot == Slot::Main ? mActive : mLayer);
}

}  // namespace perde
