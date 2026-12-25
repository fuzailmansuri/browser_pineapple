//! All visited pages, held ready to search, so every key typed in the search bar can look through the whole history.
//! `Suggest.rank` in Kotlin is the reference for the order; `HistoryTest` checks that both agree.

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong, jlongArray};
use memchr::memmem::Finder;
use std::collections::HashMap;

const WEEK: f64 = 7.0 * 24.0 * 60.0 * 60.0 * 1000.0;

struct Page {
    id: i64,
    /// Lower-case address, a line break, then the lower-case title.
    text: Box<str>,
    /// Where the host starts and ends, and where the title starts.
    host: (u32, u32),
    title: u32,
    count: i32,
    last: i64,
}

#[derive(Default)]
struct Index {
    pages: Vec<Page>,
    at: HashMap<i64, usize>,
}

/// The host without a leading `www.`, as `Urls.host` does it.
fn host(url: &str) -> (u32, u32) {
    let Some(scheme) = url.find("://") else { return (0, 0) };
    let mut start = scheme + 3;
    let mut end = url[start..].find(['/', '?', '#']).map_or(url.len(), |i| start + i);
    if let Some(i) = url[start..end].rfind('@') { start += i + 1 }
    if let Some(i) = url[start..end].find(':') { end = start + i }
    if url[start..end].starts_with("www.") { start += 4 }
    (start as u32, end as u32)
}

impl Index {
    fn put(&mut self, id: i64, url: &str, title: &str, count: i32, last: i64) {
        let url = url.to_lowercase();
        let page = Page { id, host: host(&url), title: url.len() as u32 + 1, text: format!("{url}\n{}", title.to_lowercase()).into(), count, last };
        match self.at.get(&id) {
            Some(&i) => self.pages[i] = page,
            None => { self.at.insert(id, self.pages.len()); self.pages.push(page) }
        }
    }

    fn remove(&mut self, id: i64) {
        let Some(i) = self.at.remove(&id) else { return };
        self.pages.swap_remove(i);
        if let Some(moved) = self.pages.get(i) { self.at.insert(moved.id, i); }
    }

    /// Host prefix beats word prefix beats substring, then frequency and recency.
    fn rank(&self, query: &str, now: i64, limit: usize) -> Vec<i64> {
        let q = query.trim().to_lowercase();
        if q.is_empty() || q.contains('\n') { return Vec::new() }
        let find = Finder::new(&q);
        let mut hits: Vec<(f64, i64, i64)> = Vec::new();
        for p in &self.pages {
            if find.find(p.text.as_bytes()).is_none() { continue }
            let title = &p.text[p.title as usize..];
            let kind = if p.text[p.host.0 as usize..p.host.1 as usize].starts_with(&q) { 8.0 }
                else if title.split([' ', '-', '|']).any(|w| w.starts_with(&q)) { 4.0 }
                else { 2.0 };
            let age = now.saturating_sub(p.last).max(0) as f64;
            hits.push((kind * (1.0 + (1.0 + p.count as f64).ln() / (1.0 + age / WEEK)), p.last, p.id));
        }
        let order = |a: &(f64, i64, i64), b: &(f64, i64, i64)| b.0.total_cmp(&a.0).then(b.1.cmp(&a.1)).then(a.2.cmp(&b.2));
        if hits.len() > limit && limit > 0 { hits.select_nth_unstable_by(limit - 1, order); hits.truncate(limit) }
        hits.sort_unstable_by(order);
        hits.into_iter().take(limit).map(|h| h.2).collect()
    }
}

// Kotlin's `History` owns the index: it makes one, passes it to one call at a time, and frees it once.

#[unsafe(no_mangle)]
pub extern "system" fn Java_app_pineapple_core_History_create(_: JNIEnv, _: JClass) -> jlong {
    Box::into_raw(Box::<Index>::default()) as jlong
}

/// # Safety
/// `index` must come from `create` and not be used again.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_app_pineapple_core_History_free(_: JNIEnv, _: JClass, index: jlong) {
    drop(unsafe { Box::from_raw(index as *mut Index) })
}

/// # Safety
/// `index` must come from `create`, with no other call using it.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_app_pineapple_core_History_put(mut env: JNIEnv, _: JClass, index: jlong, id: jlong, url: JString, title: JString, count: jint, last: jlong) {
    let (Ok(url), Ok(title)) = (env.get_string(&url).map(String::from), env.get_string(&title).map(String::from)) else { return };
    unsafe { &mut *(index as *mut Index) }.put(id, &url, &title, count, last)
}

/// # Safety
/// As for `put`.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_app_pineapple_core_History_remove(_: JNIEnv, _: JClass, index: jlong, id: jlong) {
    unsafe { &mut *(index as *mut Index) }.remove(id)
}

/// # Safety
/// As for `put`.
#[unsafe(no_mangle)]
pub unsafe extern "system" fn Java_app_pineapple_core_History_rank(mut env: JNIEnv, _: JClass, index: jlong, query: JString, now: jlong, limit: jint) -> jlongArray {
    let query = env.get_string(&query).map(String::from).unwrap_or_default();
    let ids = unsafe { &*(index as *const Index) }.rank(&query, now, limit.max(0) as usize);
    let Ok(out) = env.new_long_array(ids.len() as jint) else { return std::ptr::null_mut() };
    let _ = env.set_long_array_region(&out, 0, &ids);
    out.into_raw()
}
