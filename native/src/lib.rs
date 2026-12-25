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
    /// Where this page is in `Index::text`: lower-case address, line break, lower-case title, line break.
    start: usize,
    end: usize,
    /// Where the host starts and ends, and where the title starts.
    host: (usize, usize),
    title: usize,
    count: i32,
    last: i64,
    /// Replaced or removed; skipped until the next clean-up.
    gone: bool,
}

/// All text sits in one block, in the order of `pages`, so a search is a single pass over memory.
#[derive(Default)]
struct Index {
    text: String,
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
        let title = title.to_lowercase();
        // A repeat visit usually changes only the numbers.
        if let Some(p) = self.at.get(&id).map(|&i| &mut self.pages[i]) {
            if self.text[p.start..p.title - 1] == *url && self.text[p.title..p.end - 1] == *title { p.count = count; p.last = last; return }
        }
        self.remove(id);
        let start = self.text.len();
        let h = host(&url);
        self.text.push_str(&url);
        self.text.push('\n');
        let from = self.text.len();
        self.text.push_str(&title);
        self.text.push('\n');
        self.at.insert(id, self.pages.len());
        self.pages.push(Page { id, start, end: self.text.len(), host: (start + h.0 as usize, start + h.1 as usize), title: from, count, last, gone: false });
    }

    fn remove(&mut self, id: i64) {
        let Some(i) = self.at.remove(&id) else { return };
        self.pages[i].gone = true;
        if self.pages.len() > 1000 && self.pages.len() > self.at.len() * 2 { self.tidy() }
    }

    fn tidy(&mut self) {
        let mut text = String::new();
        self.pages.retain(|p| !p.gone);
        for (i, p) in self.pages.iter_mut().enumerate() {
            let back = p.start - text.len();
            text.push_str(&self.text[p.start..p.end]);
            p.start -= back; p.end -= back; p.title -= back; p.host = (p.host.0 - back, p.host.1 - back);
            self.at.insert(p.id, i);
        }
        self.text = text;
    }

    /// Host prefix beats word prefix beats substring, then frequency and recency.
    fn rank(&self, query: &str, now: i64, limit: usize) -> Vec<i64> {
        let q = query.trim().to_lowercase();
        if q.is_empty() || q.contains('\n') { return Vec::new() }
        let find = Finder::new(&q);
        let mut hits: Vec<(f64, i64, i64)> = Vec::new();
        let (mut i, mut from) = (0, 0);
        while let Some(found) = find.find(&self.text.as_bytes()[from..]) {
            let at = from + found;
            while self.pages[i].end <= at { i += 1 }
            let p = &self.pages[i];
            from = p.end;
            if p.gone { continue }
            let kind = if self.text[p.host.0..p.host.1].starts_with(&q) { 8.0 }
                else if self.text[p.title..p.end - 1].split([' ', '-', '|']).any(|w| w.starts_with(&q)) { 4.0 }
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

#[cfg(test)]
mod tests {
    use super::*;

    /// Random edits, each followed by a search checked against a page-by-page one.
    #[test]
    fn edits_keep_the_index_right() {
        let mut seed = 88172645463325252u64;
        let mut n = |m: u64| { seed ^= seed << 13; seed ^= seed >> 7; seed ^= seed << 17; seed % m };
        let words = ["news", "pineapple", "\u{920}\u{940}", "map|city", "rust-lang", "", "line\nbreak"];
        let mut index = Index::default();
        let mut real: HashMap<i64, String> = HashMap::new();
        for _ in 0..60_000 {
            let id = n(700) as i64;
            if n(3) == 0 { index.remove(id); real.remove(&id); } else {
                let (url, title) = (format!("https://www.{}.org/{}", ["a", "news", "b"][n(3) as usize], n(50)), words[n(7) as usize]);
                index.put(id, &url, title, n(9) as i32, n(1000) as i64);
                real.insert(id, format!("{url}\n{title}"));
            }
            if n(40) != 0 { continue }
            let q = ["news", "a", "org/4", "lang", "city", "zz", "\u{920}"][n(7) as usize];
            let mut got = index.rank(q, 2000, 5000);
            got.sort();
            let mut want: Vec<i64> = real.iter().filter(|(_, t)| t.contains(q)).map(|(id, _)| *id).collect();
            want.sort();
            assert_eq!(got, want, "{q}");
        }
        assert!(index.pages.len() <= 1401);
    }
}
