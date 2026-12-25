// What History.kt calls, through the exports in jni.blood. Everything about the index itself is in Blood.
#include "jni.h"
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// 0 or false after a trap, and from then on: see api.blood.
uint64_t pineapple_create(void);
bool pineapple_put(uint64_t index, int64_t id, const uint8_t *url, size_t url_len, const uint8_t *title, size_t title_len, int32_t count, int64_t last);
bool pineapple_remove(uint64_t index, int64_t id);
uint64_t pineapple_rank(uint64_t index, const uint8_t *query, size_t query_len, int64_t now, int32_t limit);
bool pineapple_hits(uint64_t index, int64_t *out, size_t count);

// A broken index can't be freed. So that the app doesn't lose one after another, the first failure is the last: no more are made.
static atomic_bool failed;

static bool worked(bool ok) { if (!ok) failed = true; return ok; }

typedef struct { jstring java; const char *text; size_t len; } Text;

static Text text(JNIEnv *env, jstring s) {
    const char *t = s ? (*env)->GetStringUTFChars(env, s, NULL) : NULL;
    return (Text){s, t, t ? (size_t)(*env)->GetStringUTFLength(env, s) : 0};
}

static void done(JNIEnv *env, Text t) { if (t.text) (*env)->ReleaseStringUTFChars(env, t.java, t.text); }

jlong shim_create(void) {
    uint64_t index = failed ? 0 : pineapple_create();
    worked(index);
    return (jlong)index;
}

void shim_put(JNIEnv *env, jlong index, jlong id, jstring url, jstring title, jint count, jlong last) {
    Text u = text(env, url), t = u.text ? text(env, title) : (Text){0};
    if (t.text) worked(pineapple_put((uint64_t)index, id, (const uint8_t *)u.text, u.len, (const uint8_t *)t.text, t.len, count, last));
    done(env, t);
    done(env, u);
}

void shim_remove(jlong index, jlong id) { worked(pineapple_remove((uint64_t)index, id)); }

// Null when the index is broken, or with Java's own exception waiting.
jlongArray shim_rank(JNIEnv *env, jlong index, jstring query, jlong now, jint limit) {
    Text q = text(env, query);
    if (query && !q.text) return NULL;
    uint64_t found = pineapple_rank((uint64_t)index, (const uint8_t *)q.text, q.len, now, limit);
    done(env, q);
    if (!worked(found)) return NULL;
    jlongArray rows = (*env)->NewLongArray(env, (jsize)(found - 1));
    if (!rows || found == 1) return rows;
    jlong *out = (*env)->GetLongArrayElements(env, rows, NULL);
    if (!out) return NULL;
    bool copied = worked(pineapple_hits((uint64_t)index, (int64_t *)out, found - 1));
    (*env)->ReleaseLongArrayElements(env, rows, out, 0);
    return copied ? rows : NULL;
}
