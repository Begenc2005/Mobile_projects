cmake_minimum_required(VERSION 3.22.1)
project(perde_audio CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(perde_audio SHARED
        drums.cpp
        instrument.cpp
        instrument_loader.cpp
        jni_bridge.cpp
        oboe_output.cpp
        offline_renderer.cpp
        piano_engine.cpp
        piano_voice.cpp
        sample_voice.cpp
        third_party/vorbis_decoder.cpp)

# -O3 in every build type: a debug build that cannot meet the audio deadline is useless.
# Reassociation is what lets the resonator bank sum be vectorized; NaN handling stays intact.
target_compile_options(perde_audio PRIVATE
        -O3 -Wall -Wextra -Werror
        -fno-math-errno -fassociative-math -fno-signed-zeros -fno-trapping-math)

target_link_libraries(perde_audio PRIVATE oboe::oboe android log)
