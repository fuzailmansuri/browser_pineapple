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
    // Whisper writes nothing for less than a second.
    std::vector<float> pcm(std::max<size_t>(in.size(), 17600));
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
    const int spoken = (int) (pcm.size() / 320);
    int frames = std::max(768, spoken + 250);
    // The small model does well with less. These are Hex's numbers (github.com/anomalyco/hex, MIT), measured on 93 clips in six languages.
    if (whisper_model_n_audio_state(ctx) == 768) {
        frames = pcm.size() <= 16000 * 8 ? std::min(512, (spoken + 192 + 63) / 64 * 64) : (spoken + 640 + 63) / 64 * 64;
        // A language it doesn't know can make it repeat itself without end, so there is a limit, wide enough for Hindi. One second try, not five.
        how.max_tokens = std::min(220, (int) (pcm.size() * 30 / 16000) + 16);
        how.temperature = -0.8f; how.temperature_inc = 1.0f; how.greedy.best_of = 1;
        how.suppress_nst = true;
    }
    how.audio_ctx = frames < 1500 ? frames : 0;
    how.abort_callback = [](void *) { return stopped.load(); };
    if (whisper_full(ctx, how, pcm.data(), (int) pcm.size()) != 0) return nullptr;
    std::string out;
    for (int i = 0; i < whisper_full_n_segments(ctx); i++) out += whisper_full_get_segment_text(ctx, i);
    auto r = env->NewByteArray((jsize) out.size());
    env->SetByteArrayRegion(r, 0, (jsize) out.size(), reinterpret_cast<const jbyte *>(out.data()));
    return r;
}
