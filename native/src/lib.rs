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
    /// Logarithm of visits plus one, which every search needs.
    ln: f64,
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
        let ln = (1.0 + count as f64).ln();
        // A repeat visit usually changes only the numbers.
        if let Some(p) = self.at.get(&id).map(|&i| &mut self.pages[i]) {
            if self.text[p.start..p.title - 1] == *url && self.text[p.title..p.end - 1] == *title { p.ln = ln; p.last = last; return }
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
        self.pages.push(Page { id, start, end: self.text.len(), host: (start + h.0 as usize, start + h.1 as usize), title: from, ln, last, gone: false });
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
        if q.is_empty() || q.contains('\n') || limit == 0 { return Vec::new() }
        // A word never contains what separates words.
        let whole = !q.contains([' ', '-', '|']);
        let find = Finder::new(&q);
        let mut best = Best { hits: Vec::new(), limit, floor: f64::NEG_INFINITY };
        let (mut i, mut from) = (0, 0);
        while let Some(found) = find.find(&self.text.as_bytes()[from..]) {
            let at = from + found;
            while self.pages[i].end <= at { i += 1 }
            let p = &self.pages[i];
            from = p.end;
            if p.gone { continue }
            let base = 1.0 + p.ln / (1.0 + now.saturating_sub(p.last).max(0) as f64 / WEEK);
            // Most matches can't reach the best ones whatever kind they are, so their kind is never worked out.
            if 8.0 * base < best.floor { continue }
            let kind = if self.text.as_bytes()[p.host.0..p.host.1].starts_with(q.as_bytes()) { 8.0 }
                else if 4.0 * base < best.floor { continue }
                else if whole && self.starts_word(p, at, q.len(), &find) { 4.0 }
                else { 2.0 };
            best.add((kind * base, p.last, p.id));
        }
        best.done()
    }

    /// Whether any word of the title starts with the query, whose first match in the page is at `at`.
    fn starts_word(&self, p: &Page, at: usize, len: usize, find: &Finder) -> bool {
        let text = &self.text.as_bytes()[..p.end];
        let mut from = at.max(p.title);
        while from + len <= p.end {
            let Some(i) = find.find(&text[from..]) else { return false };
            from += i;
            if from == p.title || matches!(text[from - 1], b' ' | b'-' | b'|') { return true }
            from += 1;
        }
        false
    }
}

/// Score, last visit, id.
type Hit = (f64, i64, i64);

fn order(a: &Hit, b: &Hit) -> std::cmp::Ordering { b.0.total_cmp(&a.0).then(b.1.cmp(&a.1)).then(a.2.cmp(&b.2)) }

/// Keeps the best `limit` hits, cutting back to them now and then.
struct Best {
    hits: Vec<Hit>,
    limit: usize,
    /// Anything scoring less is certainly not among the best.
    floor: f64,
}

impl Best {
    fn add(&mut self, hit: Hit) {
        self.hits.push(hit);
        if self.hits.len() / 4 < self.limit { return }
        self.hits.select_nth_unstable_by(self.limit - 1, order);
        self.hits.truncate(self.limit);
        self.floor = self.hits[self.limit - 1].0;
    }

    fn done(mut self) -> Vec<i64> {
        self.hits.sort_unstable_by(order);
        self.hits.into_iter().take(self.limit).map(|h| h.2).collect()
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
    // Null leaves the failure for Kotlin to raise. Calling on with one waiting is not allowed.
    let Ok(query) = env.get_string(&query).map(String::from) else { return std::ptr::null_mut() };
    let ids = unsafe { &*(index as *const Index) }.rank(&query, now, limit.max(0) as usize);
    let Ok(out) = env.new_long_array(ids.len() as jint) else { return std::ptr::null_mut() };
    let _ = env.set_long_array_region(&out, 0, &ids);
    out.into_raw()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The rules as plainly as they can be written: score every match, then sort.
    fn plain(x: &Index, query: &str, now: i64, limit: usize) -> Vec<i64> {
        let q = query.trim().to_lowercase();
        let mut hits: Vec<Hit> = x.pages.iter().filter(|p| !p.gone && x.text[p.start..p.end].contains(&q)).map(|p| {
            let kind = if x.text[p.host.0..p.host.1].starts_with(&q) { 8.0 }
                else if x.text[p.title..p.end - 1].split([' ', '-', '|']).any(|w| w.starts_with(&q)) { 4.0 }
                else { 2.0 };
            (kind * (1.0 + p.ln / (1.0 + now.saturating_sub(p.last).max(0) as f64 / WEEK)), p.last, p.id)
        }).collect();
        hits.sort_by(order);
        hits.into_iter().take(limit).map(|h| h.2).collect()
    }

    #[test]
    fn skipping_changes_no_answer() {
        let mut seed = 0x2545F4914F6CDD1Du64;
        let mut n = |m: u64| { seed ^= seed << 13; seed ^= seed >> 7; seed ^= seed << 17; seed % m };
        let words = ["news", "newsnews", "new", "pine", "apple-pie", "a|b", "\u{130}x", "xnews", "ne ws", "", "n"];
        for round in 0..400 {
            let mut x = Index::default();
            for id in 0..n(900) as i64 {
                let title = (0..n(5)).map(|_| words[n(11) as usize]).collect::<Vec<_>>().join([" ", "-", "|", ""][n(4) as usize]);
                let count = [0, 1, 3, 50, i32::MAX, -1, -2][n(7) as usize];
                let last = [0, 5, i64::MAX, i64::MIN, n(1 << 41) as i64][n(5) as usize];
                x.put(id, &format!("https://{}.org/{}", ["www.news", "n", "me@apple", "x"][n(4) as usize], words[n(11) as usize]), &title, count, last);
                if n(9) == 0 { x.remove(n(900) as i64) }
            }
            for q in ["n", "ne", "news", "w", "https", "a", "-", "e p", "|b", "zz", "x", " News "] {
                let limit = [0, 1, 2, 20, 5000][n(5) as usize];
                assert_eq!(x.rank(q, 1 << 40, limit), plain(&x, q, 1 << 40, limit), "round {round}, {q:?}, {limit}");
            }
        }
    }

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
