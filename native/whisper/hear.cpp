// Joins whisper.cpp to Whisper.kt. Text goes over as bytes: Java's own string format can't hold every character.
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <string>
#include <vector>
#include "whisper.h"

static std::atomic<bool> stopped{false};

extern "C" JNIEXPORT jlong JNICALL Java_app_pineapple_pilot_Whisper_load(JNIEnv *env, jclass, jstring path) {
    whisper_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
    const char *p = env->GetStringUTFChars(path, nullptr);
    auto how = whisper_context_default_params();
    how.use_gpu = false;
    auto *c = whisper_init_from_file_with_params(p, how);
    env->ReleaseStringUTFChars(path, p);
    return reinterpret_cast<jlong>(c);
}

extern "C" JNIEXPORT void JNICALL Java_app_pineapple_pilot_Whisper_free(JNIEnv *, jclass, jlong c) { whisper_free(reinterpret_cast<whisper_context *>(c)); }
extern "C" JNIEXPORT void JNICALL Java_app_pineapple_pilot_Whisper_stop(JNIEnv *, jclass) { stopped = true; }

extern "C" JNIEXPORT jbyteArray JNICALL Java_app_pineapple_pilot_Whisper_hear(JNIEnv *env, jclass, jlong c, jshortArray sound, jbyteArray language, jbyteArray words, jint threads) {
    stopped = false;
    auto text = [&](jbyteArray a) { std::string s(env->GetArrayLength(a), 0); env->GetByteArrayRegion(a, 0, (jsize) s.size(), reinterpret_cast<jbyte *>(&s[0])); return s; };
    std::vector<jshort> in(env->GetArrayLength(sound));
    env->GetShortArrayRegion(sound, 0, (jsize) in.size(), in.data());
    std::vector<float> pcm(in.size());
    for (size_t i = 0; i < in.size(); i++) pcm[i] = in[i] / 32768.0f;
    auto *ctx = reinterpret_cast<whisper_context *>(c);
    const std::string lang = text(language), hint = text(words);
    auto how = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    how.n_threads = threads;
    how.language = whisper_lang_id(lang.c_str()) >= 0 ? lang.c_str() : "en";
    how.initial_prompt = hint.c_str();
    how.no_timestamps = true;
    how.no_context = true;
    how.print_progress = how.print_realtime = how.print_timestamps = false;
    // Whisper listens to 30 seconds whatever it is given. Fifteen are enough for most requests and take half the work.
    const int need = (int) (pcm.size() / 320) + 250;
    how.audio_ctx = pcm.size() <= 16000 * 28 ? std::min(1500, std::max(768, need)) : 0;
    how.abort_callback = [](void *) { return stopped.load(); };
    if (whisper_full(ctx, how, pcm.data(), (int) pcm.size()) != 0) return nullptr;
    std::string out;
    for (int i = 0; i < whisper_full_n_segments(ctx); i++) out += whisper_full_get_segment_text(ctx, i);
    auto r = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(r, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return r;
}
