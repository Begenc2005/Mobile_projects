#include <jni.h>
#include <oboe/Oboe.h>

#include <memory>

#include "oboe_output.h"
#include "piano_engine.h"

namespace {

struct Instrument {
    perde::PianoEngine engine;
    std::shared_ptr<perde::OboeOutput> output = std::make_shared<perde::OboeOutput>(engine);
};

/** Lives for the whole process: the callback may run until the very end. */
Instrument& instrument() {
    static auto* instance = new Instrument();
    return *instance;
}

void post(perde::EventType type, int note, float value, int64_t timeNanos) {
    instrument().engine.post({type, note, value, timeNanos});
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_setDeviceDefaults(
        JNIEnv*, jobject, jint sampleRate, jint framesPerBurst) {
    // Only used by the OpenSL ES path on Android 8.0, which cannot discover these itself.
    if (sampleRate > 0) oboe::DefaultStreamValues::SampleRate = sampleRate;
    if (framesPerBurst > 0) oboe::DefaultStreamValues::FramesPerBurst = framesPerBurst;
}

JNIEXPORT jboolean JNICALL Java_tm_perde_core_audio_NativePiano_start(JNIEnv*, jobject) {
    return instrument().output->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_stop(JNIEnv*, jobject) {
    instrument().output->stop();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_tune(JNIEnv*, jobject) {
    instrument().output->tune();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_noteOn(JNIEnv*, jobject, jint note,
                                                                   jfloat velocity,
                                                                   jlong timeNanos) {
    post(perde::EventType::NoteOn, note, velocity, timeNanos);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_noteOff(JNIEnv*, jobject, jint note) {
    post(perde::EventType::NoteOff, note, 0.0f, 0);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_sustain(JNIEnv*, jobject,
                                                                    jboolean down) {
    post(perde::EventType::Sustain, 0, down ? 1.0f : 0.0f, 0);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_allNotesOff(JNIEnv*, jobject) {
    post(perde::EventType::AllNotesOff, 0, 0.0f, 0);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_tuning(JNIEnv*, jobject, jfloat a4Hz) {
    post(perde::EventType::Tuning, 0, a4Hz, 0);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_masterGain(JNIEnv*, jobject,
                                                                       jfloat gain) {
    post(perde::EventType::MasterGain, 0, gain, 0);
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_resetStats(JNIEnv*, jobject) {
    instrument().engine.resetStats();
}

/** Fills the array in the order documented on NativePiano.report. */
JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_report(JNIEnv* env, jobject,
                                                                   jdoubleArray out) {
    const perde::OutputReport r = instrument().output->report();
    const perde::InputDelayStats& d = instrument().engine.inputDelay();
    const auto count = static_cast<jdouble>(d.count.load());
    const jdouble values[] = {
            r.running ? 1.0 : 0.0,
            r.exclusive ? 1.0 : 0.0,
            r.lowLatency ? 1.0 : 0.0,
            r.aaudio ? 1.0 : 0.0,
            static_cast<jdouble>(r.sampleRate),
            static_cast<jdouble>(r.framesPerBurst),
            static_cast<jdouble>(r.bufferFrames),
            static_cast<jdouble>(r.underruns),
            static_cast<jdouble>(r.restarts),
            r.outputLatencyMs,
            r.peakLoad,
            static_cast<jdouble>(instrument().engine.activeVoices()),
            static_cast<jdouble>(instrument().engine.droppedEvents()),
            count,
            count > 0 ? static_cast<jdouble>(d.totalNanos.load()) / count / 1.0e6 : 0.0,
            static_cast<jdouble>(d.maxNanos.load()) / 1.0e6,
    };
    constexpr jsize kCount = sizeof(values) / sizeof(values[0]);
    if (env->GetArrayLength(out) >= kCount) env->SetDoubleArrayRegion(out, 0, kCount, values);
}

}  // extern "C"
