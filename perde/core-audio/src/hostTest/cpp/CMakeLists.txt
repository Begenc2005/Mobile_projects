# Desktop build of the platform-independent audio engine and its tests. No Android tools needed:
#   cmake -S core-audio/src/hostTest/cpp -B build/engine-tests -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/engine-tests && ctest --test-dir build/engine-tests --output-on-failure
cmake_minimum_required(VERSION 3.22)
project(perde_engine_tests CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(ENGINE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../main/cpp)
find_package(Threads REQUIRED)

add_library(perde_engine STATIC
        ${ENGINE_DIR}/drums.cpp
        ${ENGINE_DIR}/instrument.cpp
        ${ENGINE_DIR}/offline_renderer.cpp
        ${ENGINE_DIR}/piano_engine.cpp
        ${ENGINE_DIR}/piano_voice.cpp
        ${ENGINE_DIR}/sample_voice.cpp
        ${ENGINE_DIR}/third_party/vorbis_decoder.cpp)
target_link_libraries(perde_engine PUBLIC Threads::Threads)
target_include_directories(perde_engine PUBLIC ${ENGINE_DIR})
target_compile_options(perde_engine PUBLIC -Wall -Wextra -Werror)
target_compile_options(perde_engine PRIVATE -O3 -fno-math-errno -fassociative-math
        -fno-signed-zeros -fno-trapping-math)

add_executable(engine_test engine_test.cpp)
target_link_libraries(engine_test perde_engine)

add_executable(queue_test queue_test.cpp)
target_include_directories(queue_test PRIVATE ${ENGINE_DIR})
target_link_libraries(queue_test Threads::Threads)
target_compile_options(queue_test PRIVATE -Wall -Wextra -Werror)

# The same queue test under ThreadSanitizer, which reports any missing acquire/release pair.
add_executable(queue_test_tsan queue_test.cpp)
target_include_directories(queue_test_tsan PRIVATE ${ENGINE_DIR})
target_link_libraries(queue_test_tsan Threads::Threads)
target_compile_options(queue_test_tsan PRIVATE -O1 -g -fsanitize=thread)
target_link_options(queue_test_tsan PRIVATE -fsanitize=thread)

add_executable(render_demo render_demo.cpp)
target_link_libraries(render_demo perde_engine)

enable_testing()
add_test(NAME engine COMMAND engine_test)
add_test(NAME queue COMMAND queue_test)
add_test(NAME queue_tsan COMMAND queue_test_tsan)

add_executable(instrument_test instrument_test.cpp)
target_link_libraries(instrument_test perde_engine)
add_test(NAME instruments COMMAND instrument_test
        ${CMAKE_CURRENT_SOURCE_DIR}/../../main/assets/instruments)
