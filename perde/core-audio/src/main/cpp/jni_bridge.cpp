#include <android/asset_manager_jni.h>
#include <jni.h>
#include <oboe/Oboe.h>

#include <memory>
#include <string>
#include <vector>

#include "instrument_loader.h"
#include "oboe_output.h"
#include "offline_renderer.h"
#include "piano_engine.h"

namespace {

struct Synth {
    perde::PianoEngine engine;
    std::shared_ptr<perde::OboeOutput> output = std::make_shared<perde::OboeOutput>(engine);
    perde::InstrumentLoader loader{engine};
};

/** Lives for the whole process: the callback may run until the very end. */
Synth& synth() {
    static auto* instance = new Synth();
    return *instance;
}

std::string text(JNIEnv* env, jstring s) {
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string result = chars != nullptr ? chars : "";
    if (chars != nullptr) env->ReleaseStringUTFChars(s, chars);
    return result;
}

std::vector<perde::EngineEvent> events(JNIEnv* env, jintArray types, jintArray notes,
                                       jfloatArray values, jlongArray times) {
    const auto n = static_cast<size_t>(env->GetArrayLength(types));
    std::vector<jint> t(n), k(n);
    std::vector<jfloat> v(n);
    std::vector<jlong> d(n);
    env->GetIntArrayRegion(types, 0, static_cast<jsize>(n), t.data());
    env->GetIntArrayRegion(notes, 0, static_cast<jsize>(n), k.data());
    env->GetFloatArrayRegion(values, 0, static_cast<jsize>(n), v.data());
    env->GetLongArrayRegion(times, 0, static_cast<jsize>(n), d.data());
    std::vector<perde::EngineEvent> result(n);
    for (size_t i = 0; i < n; ++i) {
        result[i] = {static_cast<perde::EventType>(t[i]), k[i], v[i], 0, 0, d[i]};
    }
    return result;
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
    return synth().output->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_stop(JNIEnv*, jobject) {
    synth().output->stop();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_tune(JNIEnv*, jobject) {
    synth().output->tune();
    synth().loader.collect();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_post(JNIEnv*, jobject, jint type,
                                                                 jint note, jfloat value,
                                                                 jint channel, jlong timeNanos,
                                                                 jlong dueNanos) {
    synth().engine.post({static_cast<perde::EventType>(type), note, value, channel, timeNanos,
                         dueNanos});
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_postMidi(JNIEnv*, jobject, jint type,
                                                                     jint note, jfloat value,
                                                                     jlong timeNanos) {
    synth().engine.postMidi({static_cast<perde::EventType>(type), note, value, 0, timeNanos, 0});
}

JNIEXPORT jstring JNICALL Java_tm_perde_core_audio_NativePiano_loadAsset(
        JNIEnv* env, jobject, jobject assets, jstring path, jfloat gain, jboolean layer) {
    using Slot = perde::InstrumentLoader::Slot;
    const std::string error = synth().loader.loadAsset(AAssetManager_fromJava(env, assets), text(env, path), gain,
                                                       layer ? Slot::Layer : Slot::Main);
    return error.empty() ? nullptr : env->NewStringUTF(error.c_str());
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_clearLayer(JNIEnv*, jobject) {
    synth().loader.clearLayer();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_loadDrums(JNIEnv* env, jobject, jobject assets,
                                                                      jstring path) {
    synth().loader.loadDrums(AAssetManager_fromJava(env, assets), text(env, path));
}

JNIEXPORT jstring JNICALL Java_tm_perde_core_audio_NativePiano_loadFile(JNIEnv* env, jobject,
                                                                        jstring path,
                                                                        jfloat gain) {
    const std::string error = synth().loader.loadFile(text(env, path), gain);
    return error.empty() ? nullptr : env->NewStringUTF(error.c_str());
}

JNIEXPORT jfloat JNICALL Java_tm_perde_core_audio_NativePiano_loadProgress(JNIEnv*, jobject) {
    return synth().loader.progress();
}

JNIEXPORT jboolean JNICALL Java_tm_perde_core_audio_NativePiano_renderWav(
        JNIEnv* env, jobject, jstring path, jintArray settingTypes, jintArray settingNotes,
        jfloatArray settingValues, jlongArray settingTimes, jintArray types, jintArray notes,
        jfloatArray values, jlongArray times) {
    const auto use = synth().loader.use();
    const auto layer = synth().loader.use(perde::InstrumentLoader::Slot::Layer);
    return perde::renderToWav(text(env, path), use->instrument, layer->instrument,
                              events(env, settingTypes, settingNotes, settingValues, settingTimes),
                              events(env, types, notes, values, times))
                   ? JNI_TRUE
                   : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL Java_tm_perde_core_audio_NativePiano_loudness(JNIEnv*, jobject) {
    return synth().engine.loudness();
}

JNIEXPORT jint JNICALL Java_tm_perde_core_audio_NativePiano_metronomeBeat(JNIEnv*, jobject) {
    return synth().engine.metronomeBeat();
}

JNIEXPORT jlong JNICALL Java_tm_perde_core_audio_NativePiano_barNanos(JNIEnv*, jobject) {
    return synth().engine.barNanos();
}

JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_resetStats(JNIEnv*, jobject) {
    synth().engine.resetStats();
}

/** Fills the array in the order documented on NativePiano.report. */
JNIEXPORT void JNICALL Java_tm_perde_core_audio_NativePiano_report(JNIEnv* env, jobject,
                                                                   jdoubleArray out) {
    const perde::OutputReport r = synth().output->report();
    const perde::InputDelayStats& d = synth().engine.inputDelay();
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
            static_cast<jdouble>(synth().engine.activeVoices()),
            static_cast<jdouble>(synth().engine.droppedEvents()),
            count,
            count > 0 ? static_cast<jdouble>(d.totalNanos.load()) / count / 1.0e6 : 0.0,
            static_cast<jdouble>(d.maxNanos.load()) / 1.0e6,
    };
    constexpr jsize kCount = sizeof(values) / sizeof(values[0]);
    if (env->GetArrayLength(out) >= kCount) env->SetDoubleArrayRegion(out, 0, kCount, values);
}

}  // extern "C"
