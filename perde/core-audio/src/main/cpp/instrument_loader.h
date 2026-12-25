#pragma once

#include <android/asset_manager.h>

#include <atomic>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "instrument.h"
#include "piano_engine.h"

namespace perde {

/**
 * Loads instruments on the calling (background) thread and hands them to the engine. A new
 * instrument is playable while it is still decoding. Recent built-in ones stay in memory for
 * instant switching, as many as fit the budget; anything else is deleted once its last note ended.
 */
class InstrumentLoader {
public:
    /** The instrument under the fingers, and one that may sound along with it. */
    enum class Slot { Main, Layer };

    explicit InstrumentLoader(PianoEngine& engine) : mEngine(engine) {}

    /** Blocks until fully decoded. Returns an empty string or what went wrong. */
    std::string loadAsset(AAssetManager* assets, const std::string& path, float gain, Slot slot = Slot::Main);
    std::string loadFile(const std::string& path, float gain);

    /** Plays the main instrument alone again. */
    void clearLayer();
    /** The recorded drums. Call before the stream is started for the first time. */
    void loadDrums(AAssetManager* assets, const std::string& path);

    /** 0..1 for the instruments that were requested last. */
    float progress() const;
    /** Frees retired instruments that nothing uses any more. Call now and then. */
    void collect();

    /** Keeps the current instrument alive for offline rendering while the guard exists. */
    class Use {
    public:
        explicit Use(const Instrument* i) : instrument(i) {
            if (i != nullptr) i->users.fetch_add(1);
        }
        ~Use() {
            if (instrument != nullptr) instrument->users.fetch_sub(1);
        }
        Use(const Use&) = delete;
        Use& operator=(const Use&) = delete;
        const Instrument* const instrument;
    };
    std::unique_ptr<Use> use(Slot slot = Slot::Main) const;

private:
    /** One concert grand and a few small instruments. Another grand is playable again at once. */
    static constexpr size_t kBudget = 130u << 20;

    struct BuiltIn {
        std::unique_ptr<Instrument> instrument;
        std::shared_ptr<std::atomic<bool>> cancelled;
        int lastUse{0};
    };
    struct Retired {
        std::unique_ptr<Instrument> instrument;
        int64_t callbacks;
    };
    static int threads();
    void activate(Instrument* instrument, int request, Slot slot);
    void makeRoom();

    PianoEngine& mEngine;
    mutable std::mutex mMutex;
    std::map<std::string, BuiltIn> mBuiltIn;
    std::unique_ptr<Instrument> mImported;
    std::vector<Retired> mRetired;
    Instrument* mActive{nullptr};
    Instrument* mLayer{nullptr};
    std::atomic<int> mRequest{0}, mLayerRequest{0};
    /** Orders the uses of both slots for the eviction of the oldest. */
    std::atomic<int> mClock{0};
    const std::atomic<bool> mNever{false};
};

}  // namespace perde
