#include <cstdint>
#include <thread>

#include "check.h"
#include "spsc_queue.h"

using perde::SpscQueue;

TEST(emptyQueuePopsNothing) {
    SpscQueue<int, 8> queue;
    int value = 42;
    CHECK(!queue.tryPop(value));
    CHECK(value == 42);
    CHECK(queue.sizeApprox() == 0);
}

TEST(keepsFifoOrder) {
    SpscQueue<int, 8> queue;
    for (int i = 0; i < 5; ++i) CHECK(queue.tryPush(i));
    CHECK(queue.sizeApprox() == 5);
    for (int i = 0; i < 5; ++i) {
        int value = -1;
        CHECK(queue.tryPop(value));
        CHECK(value == i);
    }
}

TEST(usesEverySlotAndRejectsOverflowWithoutLosingItems) {
    SpscQueue<int, 8> queue;
    for (int i = 0; i < 8; ++i) CHECK(queue.tryPush(i));
    CHECK(!queue.tryPush(99));
    int value = -1;
    CHECK(queue.tryPop(value) && value == 0);
    CHECK(queue.tryPush(8));
    CHECK(!queue.tryPush(99));
    for (int i = 1; i <= 8; ++i) CHECK(queue.tryPop(value) && value == i);
    CHECK(!queue.tryPop(value));
}

TEST(survivesManyWrapArounds) {
    SpscQueue<int, 4> queue;
    int value = -1;
    for (int i = 0; i < 10000; ++i) {
        CHECK(queue.tryPush(i));
        CHECK(queue.tryPush(-i));
        CHECK(queue.tryPop(value) && value == i);
        CHECK(queue.tryPop(value) && value == -i);
    }
}

TEST(concurrentTransferIsCompleteOrderedAndUntorn) {
    struct Item {
        uint64_t sequence;
        uint64_t mirror;
    };
    static SpscQueue<Item, 1024> queue;
    constexpr uint64_t kItems = 2'000'000;
    std::thread producer([] {
        for (uint64_t i = 0; i < kItems;) {
            if (queue.tryPush({i, ~i})) {
                ++i;
            } else {
                std::this_thread::yield();
            }
        }
    });
    uint64_t expected = 0;
    uint64_t broken = 0;
    while (expected < kItems) {
        Item item{};
        if (!queue.tryPop(item)) {
            std::this_thread::yield();
            continue;
        }
        if (item.sequence != expected || item.mirror != ~expected) ++broken;
        ++expected;
    }
    producer.join();
    CHECK_MSG(broken == 0, "broken=%llu", static_cast<unsigned long long>(broken));
    CHECK(queue.sizeApprox() == 0);
}

int main() { return runAllTests(); }
