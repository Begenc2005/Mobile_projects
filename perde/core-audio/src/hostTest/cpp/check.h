#pragma once

#include <cstdio>
#include <cstdlib>
#include <functional>
#include <string>
#include <vector>

/** Just enough of a test framework to stay dependency-free. */
struct TestCase {
    const char* name;
    std::function<void()> body;
};

inline std::vector<TestCase>& testCases() {
    static std::vector<TestCase> cases;
    return cases;
}

inline int gFailures = 0;

struct Register {
    Register(const char* name, std::function<void()> body) {
        testCases().push_back({name, std::move(body)});
    }
};

#define TEST(name)                                    \
    static void name();                               \
    static const Register register_##name(#name, name); \
    static void name()

#define CHECK_MSG(cond, ...)                                      \
    do {                                                          \
        if (!(cond)) {                                            \
            ++gFailures;                                          \
            std::printf("    FAIL %s:%d: %s  ", __FILE__, __LINE__, #cond); \
            std::printf(__VA_ARGS__);                             \
            std::printf("\n");                                    \
        }                                                         \
    } while (0)

#define CHECK(cond) CHECK_MSG(cond, " ")

/** Runs the tests whose name contains `filter`. */
inline int runAllTests(const std::string& filter = "") {
    for (const TestCase& test : testCases()) {
        if (std::string(test.name).find(filter) == std::string::npos) continue;
        const int before = gFailures;
        test.body();
        std::printf("%s %s\n", gFailures == before ? "ok  " : "FAIL", test.name);
        std::fflush(stdout);
    }
    std::printf("%zu tests, %d failed checks\n", testCases().size(), gFailures);
    return gFailures == 0 ? EXIT_SUCCESS : EXIT_FAILURE;
}
