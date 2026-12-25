// The JNI calls for History.kt. Everything about the index itself is in Blood.
#include "jni.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// 0 or false after a trap, and from then on: see api.blood.
uint64_t pineapple_create(void);
void pineapple_free(uint64_t index);
bool pineapple_put(uint64_t index, int64_t id, const uint8_t *url, size_t url_len, const uint8_t *title, size_t title_len, int32_t count, int64_t last);
bool pineapple_remove(uint64_t index, int64_t id);
uint64_t pineapple_rank(uint64_t index, const uint8_t *query, size_t query_len, int64_t now, int32_t limit);
bool pineapple_hits(uint64_t index, int64_t *out, size_t count);

typedef struct { jstring java; const char *text; size_t len; } Text;

static Text text(JNIEnv *env, jstring s) {
    const char *t = s ? (*env)->GetStringUTFChars(env, s, NULL) : NULL;
    return (Text){s, t, t ? (size_t)(*env)->GetStringUTFLength(env, s) : 0};
}

static void done(JNIEnv *env, Text t) { if (t.text) (*env)->ReleaseStringUTFChars(env, t.java, t.text); }

static jlong create(JNIEnv *env, jclass c) { (void)env; (void)c; return (jlong)pineapple_create(); }

static void destroy(JNIEnv *env, jclass c, jlong index) { (void)env; (void)c; pineapple_free((uint64_t)index); }

static void put(JNIEnv *env, jclass c, jlong index, jlong id, jstring url, jstring title, jint count, jlong last) {
    (void)c;
    Text u = text(env, url), t = u.text ? text(env, title) : (Text){0};
    if (t.text) pineapple_put((uint64_t)index, id, (const uint8_t *)u.text, u.len, (const uint8_t *)t.text, t.len, count, last);
    done(env, t);
    done(env, u);
}

static void erase(JNIEnv *env, jclass c, jlong index, jlong id) { (void)env; (void)c; pineapple_remove((uint64_t)index, id); }

// Null when the index is broken.
static jlongArray rank(JNIEnv *env, jclass c, jlong index, jstring query, jlong now, jint limit) {
    (void)c;
    Text q = text(env, query);
    uint64_t found = pineapple_rank((uint64_t)index, (const uint8_t *)q.text, q.len, now, limit);
    done(env, q);
    jlongArray rows = found ? (*env)->NewLongArray(env, (jsize)(found - 1)) : NULL;
    if (!rows || found == 1) return rows;
    jlong *out = (*env)->GetLongArrayElements(env, rows, NULL);
    if (!out) return NULL;
    bool copied = pineapple_hits((uint64_t)index, (int64_t *)out, found - 1);
    (*env)->ReleaseLongArrayElements(env, rows, out, 0);
    return copied ? rows : NULL;
}

jint pineapple_load(JavaVM *vm) {
    JNIEnv *env;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6)) return JNI_ERR;
    const JNINativeMethod methods[] = {
        {"create", "()J", (void *)create},
        {"free", "(J)V", (void *)destroy},
        {"put", "(JJLjava/lang/String;Ljava/lang/String;IJ)V", (void *)put},
        {"remove", "(JJ)V", (void *)erase},
        {"rank", "(JLjava/lang/String;JI)[J", (void *)rank},
    };
    jclass history = (*env)->FindClass(env, "app/pineapple/core/History");
    if (!history || (*env)->RegisterNatives(env, history, methods, sizeof methods / sizeof *methods)) return JNI_ERR;
    return JNI_VERSION_1_6;
}
