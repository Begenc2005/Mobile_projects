#pragma once

#include <cstdint>

#if defined(__SSE__)
#include <xmmintrin.h>
#endif

namespace perde {

/**
 * Flushes denormal floats to zero while in scope. Long decays otherwise end in denormal
 * arithmetic, which can be two orders of magnitude slower and would cause underruns.
 */
class ScopedFlushDenormals {
public:
    ScopedFlushDenormals() noexcept {
#if defined(__aarch64__)
        uint64_t fpcr;
        __asm__ volatile("mrs %0, fpcr" : "=r"(fpcr));
        mSaved = fpcr;
        __asm__ volatile("msr fpcr, %0" : : "r"(fpcr | (uint64_t{1} << 24)));
#elif defined(__arm__)
        uint32_t fpscr;
        __asm__ volatile("vmrs %0, fpscr" : "=r"(fpscr));
        mSaved = fpscr;
        __asm__ volatile("vmsr fpscr, %0" : : "r"(fpscr | (1u << 24)));
#elif defined(__SSE__)
        mSaved = _mm_getcsr();
        _mm_setcsr(static_cast<unsigned>(mSaved) | 0x8040u);
#endif
    }

    ~ScopedFlushDenormals() noexcept {
#if defined(__aarch64__)
        __asm__ volatile("msr fpcr, %0" : : "r"(mSaved));
#elif defined(__arm__)
        __asm__ volatile("vmsr fpscr, %0" : : "r"(static_cast<uint32_t>(mSaved)));
#elif defined(__SSE__)
        _mm_setcsr(static_cast<unsigned>(mSaved));
#endif
    }

    ScopedFlushDenormals(const ScopedFlushDenormals&) = delete;
    ScopedFlushDenormals& operator=(const ScopedFlushDenormals&) = delete;

private:
    uint64_t mSaved{0};
};

}  // namespace perde
