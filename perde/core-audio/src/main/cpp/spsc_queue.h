#pragma once

#include <array>
#include <atomic>
#include <cstddef>
#include <type_traits>

namespace perde {

/**
 * Wait-free single-producer / single-consumer ring buffer.
 *
 * Exactly one thread may call tryPush() and exactly one thread may call tryPop(). Neither call
 * allocates, locks or enters the kernel, so the consumer side is safe inside an audio callback.
 *
 * Capacity must be a power of two; all Capacity slots are usable because the indices are
 * free-running counters rather than wrapped positions.
 */
template <typename T, size_t Capacity>
class SpscQueue {
    static_assert(Capacity >= 2 && (Capacity & (Capacity - 1)) == 0,
                  "Capacity must be a power of two");
    static_assert(std::is_trivially_copyable_v<T>, "T must be trivially copyable");
    static_assert(std::atomic<size_t>::is_always_lock_free, "size_t atomics must be lock-free");

public:
    /** Producer thread only. Returns false when the queue is full. */
    bool tryPush(const T& item) noexcept {
        const size_t write = mWrite.load(std::memory_order_relaxed);
        if (write - mCachedRead == Capacity) {
            mCachedRead = mRead.load(std::memory_order_acquire);
            if (write - mCachedRead == Capacity) return false;
        }
        mItems[write & kMask] = item;
        mWrite.store(write + 1, std::memory_order_release);
        return true;
    }

    /** Consumer thread only. Returns false when the queue is empty. */
    bool tryPop(T& out) noexcept {
        const size_t read = mRead.load(std::memory_order_relaxed);
        if (read == mCachedWrite) {
            mCachedWrite = mWrite.load(std::memory_order_acquire);
            if (read == mCachedWrite) return false;
        }
        out = mItems[read & kMask];
        mRead.store(read + 1, std::memory_order_release);
        return true;
    }

    /** Approximate when called concurrently; exact when both sides are idle. */
    size_t sizeApprox() const noexcept {
        return mWrite.load(std::memory_order_acquire) - mRead.load(std::memory_order_acquire);
    }

    static constexpr size_t capacity() noexcept { return Capacity; }

private:
    static constexpr size_t kMask = Capacity - 1;
    static constexpr size_t kCacheLine = 64;

    // Producer-owned and consumer-owned state live on separate cache lines (no false sharing).
    alignas(kCacheLine) std::atomic<size_t> mWrite{0};
    size_t mCachedRead{0};
    alignas(kCacheLine) std::atomic<size_t> mRead{0};
    size_t mCachedWrite{0};
    alignas(kCacheLine) std::array<T, Capacity> mItems{};
};

}  // namespace perde
