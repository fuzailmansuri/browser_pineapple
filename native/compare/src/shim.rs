//! The calls Java makes, with a stand-in for Java that counts what is held and can run out of memory.
use crate::{blood::Blood, java};
use jni::sys::{JNIEnv, JNINativeInterface_, jboolean, jint, jlong, jlongArray, jsize, jstring};
use std::{ffi::{CStr, CString, c_char}, mem, ptr::null_mut};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicI64, Ordering::SeqCst};

/// Strings and arrays given out and not yet handed back.
static HELD: AtomicI32 = AtomicI32::new(0);
/// How many more calls succeed before one finds no memory.
static LEFT: AtomicI32 = AtomicI32::new(i32::MAX);
/// Java's exception. Until it is dealt with, only calls that give something back are allowed.
static WAITING: AtomicBool = AtomicBool::new(false);
/// An index to break between finding rows and copying them.
static BREAK: AtomicI64 = AtomicI64::new(0);
static FREE: AtomicI64 = AtomicI64::new(0);

type Env = *mut JNIEnv;
type Free = unsafe extern "system" fn(Env, jstring, jlong);

fn allowed() { assert!(!WAITING.load(SeqCst), "a call to Java while its exception waits") }

fn memory() -> bool {
    allowed();
    let ok = LEFT.fetch_sub(1, SeqCst) > 0;
    if !ok { WAITING.store(true, SeqCst) }
    ok
}

unsafe extern "system" fn chars(_: Env, s: jstring, _: *mut jboolean) -> *const c_char {
    if !memory() { return null_mut() }
    HELD.fetch_add(1, SeqCst);
    s as *const c_char
}
unsafe extern "system" fn length(_: Env, s: jstring) -> jsize { allowed(); unsafe { CStr::from_ptr(s as *const c_char) }.count_bytes() as jsize }
unsafe extern "system" fn release(_: Env, _: jstring, _: *const c_char) { HELD.fetch_sub(1, SeqCst); }
unsafe extern "system" fn array(env: Env, n: jsize) -> jlongArray {
    if !memory() { return null_mut() }
    let index = BREAK.swap(0, SeqCst);
    if index != 0 { unsafe { mem::transmute::<i64, Free>(FREE.load(SeqCst))(env, null_mut(), index) } }
    Box::into_raw(Box::new(vec![0i64; n as usize])) as jlongArray
}
unsafe extern "system" fn elements(_: Env, a: jlongArray, _: *mut jboolean) -> *mut jlong {
    if !memory() { return null_mut() }
    HELD.fetch_add(1, SeqCst);
    unsafe { (*(a as *mut Vec<i64>)).as_mut_ptr() }
}
unsafe extern "system" fn give_back(_: Env, _: jlongArray, _: *mut jlong, _: jint) { HELD.fetch_sub(1, SeqCst); }

pub struct Shim {
    env: Env,
    create: unsafe extern "system" fn(Env, jstring) -> jlong,
    free: Free,
    put: unsafe extern "system" fn(Env, jstring, jlong, jlong, jstring, jstring, jint, jlong),
    remove: unsafe extern "system" fn(Env, jstring, jlong, jlong),
    rank: unsafe extern "system" fn(Env, jstring, jlong, jstring, jlong, jint) -> jlongArray,
}

fn string(s: Option<&CString>) -> jstring { s.map_or(null_mut(), |s| s.as_ptr() as jstring) }

impl Shim {
    pub fn new(blood: &Blood) -> Shim {
        let mut table: JNINativeInterface_ = unsafe { mem::zeroed() };
        table.GetStringUTFChars = Some(chars); table.GetStringUTFLength = Some(length); table.ReleaseStringUTFChars = Some(release);
        table.NewLongArray = Some(array); table.GetLongArrayElements = Some(elements); table.ReleaseLongArrayElements = Some(give_back);
        let env = Box::into_raw(Box::new(Box::into_raw(Box::new(table)) as JNIEnv));
        let f = |name| blood.address(&format!("Java_app_pineapple_core_History_{name}"));
        FREE.store(f("free") as i64, SeqCst);
        unsafe { Shim { env, create: mem::transmute(f("create")), free: mem::transmute(f("free")), put: mem::transmute(f("put")), remove: mem::transmute(f("remove")), rank: mem::transmute(f("rank")) } }
    }

    pub fn create(&self) -> i64 { unsafe { (self.create)(self.env, null_mut()) } }
    pub fn free(&self, index: i64) { unsafe { (self.free)(self.env, null_mut(), index) } }

    pub fn put(&self, index: i64, id: i64, url: Option<&CString>, title: Option<&CString>) {
        unsafe { (self.put)(self.env, null_mut(), index, id, string(url), string(title), 1, 0) }
        assert_eq!(HELD.load(SeqCst), 0, "put keeps a string")
    }

    pub fn remove(&self, index: i64, id: i64) { unsafe { (self.remove)(self.env, null_mut(), index, id) } }

    /// None for null.
    pub fn rank(&self, index: i64, query: Option<&CString>) -> Option<Vec<i64>> {
        let rows = unsafe { (self.rank)(self.env, null_mut(), index, string(query), 0, 6) };
        assert_eq!(HELD.load(SeqCst), 0, "rank keeps a string or an array");
        (!rows.is_null()).then(|| *unsafe { Box::from_raw(rows as *mut Vec<i64>) })
    }
}

/// Runs `call` with memory for only `calls` of Java's, which must be too little.
fn short<T>(calls: i32, call: impl FnOnce() -> T) -> T {
    LEFT.store(calls, SeqCst);
    let out = call();
    assert!(WAITING.swap(false, SeqCst), "never ran out of memory");
    LEFT.store(i32::MAX, SeqCst);
    out
}

pub fn check(blood: &Blood) {
    let java = Shim::new(blood);
    let text = |s: &str| java::encode(&s.encode_utf16().collect::<Vec<_>>(), true);
    let (url, news, fruit) = (text("https://a.org/"), text("Good news"), text("🍍 a\0b"));
    let index = java.create();
    java.put(index, 1, Some(&url), Some(&news));
    java.put(index, 2, Some(&url), Some(&fruit));
    java.put(index, 3, None, Some(&news));
    java.put(index, 4, Some(&url), None);
    for calls in 0..2 { short(calls, || java.put(index, 5, Some(&url), Some(&news))) }
    assert_eq!(java.rank(index, Some(&url)), Some(vec![1, 2]));
    assert_eq!(java.rank(index, Some(&text("NEWS"))), Some(vec![1]));
    assert_eq!(java.rank(index, Some(&text("zzz"))), Some(vec![]));
    assert_eq!(java.rank(index, None), Some(vec![]));
    for calls in 0..3 { assert_eq!(short(calls, || java.rank(index, Some(&news))), None) }
    java.remove(index, 1);
    assert_eq!(java.rank(index, Some(&news)), Some(vec![]));
    java.free(index);

    let index = java.create();
    java.put(index, 1, Some(&url), Some(&news));
    BREAK.store(index, SeqCst);
    assert_eq!(java.rank(index, Some(&news)), None, "rows that were never copied");
    assert_eq!(java.create(), 0, "a new index after a failure");
    println!("the calls from Java give back every string and array, make no call while an exception waits, and stop for good after a failure");
}
