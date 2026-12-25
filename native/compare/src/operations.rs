//! One random list of operations through both versions, comparing every search.
use crate::{Index, java, random::Random};
use crate::blood::Blood;
use std::collections::HashMap;

const NOW: i64 = 1_800_000_000_000;
const BITS: [&str; 40] = ["news", "New", "pine", "apple", "-", "|", " ", "  ", "/", "?", "#", ":", "@", "www.", "WWW.", "://", "https://", "http://www.", "about:", ".org", "a", "b", "aa", "ab",
    "ba", "rust-lang", "map|city", "\n", "\0", "\u{a0}", "İstanbul", "ß", "ΟΔΟΣ", "Σ", "ς", "मुंबई", "🍍", "é", "中文", "𐐀"];

fn text(r: &mut Random, most: usize) -> Vec<u16> {
    let mut s: Vec<u16> = (0..r.below(most + 1)).flat_map(|_| BITS[r.below(BITS.len())].encode_utf16().collect::<Vec<_>>()).collect();
    // Now and then half of an emoji.
    if r.below(30) == 0 { let at = r.below(s.len() + 1); s.insert(at, 0xd800 + r.below(0x800) as u16) }
    s
}

fn url(r: &mut Random) -> Vec<u16> {
    if r.below(4) == 0 { return text(r, 6) }
    let mut s: Vec<u16> = ["https://", "http://www.", "https://user@", "https://m."][r.below(4)].encode_utf16().collect();
    s.extend(text(r, 2)); s.extend([".org/", ".b:8080/?x=/", ".org#"][r.below(3)].encode_utf16()); s.extend(text(r, 4));
    s
}

/// Few different numbers, so that ties are common, and the largest and smallest there are.
fn count(r: &mut Random) -> i32 {
    match r.below(12) { 0 => i32::MIN, 1 => i32::MAX, 2 => -1, 3 => -2, 4 => -(r.below(1000) as i32), 5 => 0, _ => 1 + r.below(3) as i32 }
}

fn time(r: &mut Random) -> i64 {
    match r.below(14) { 0 => i64::MIN, 1 => i64::MAX, 2 => 0, 3 => NOW + r.below(1 << 40) as i64, 4 => -(r.below(1 << 50) as i64), _ => NOW - r.below(4) as i64 * 400_000_000 }
}

/// Mostly a piece of something that was put, with its capitals changed or white space around it.
fn query(r: &mut Random, put: &[Vec<u16>]) -> Vec<u16> {
    if put.is_empty() || r.below(5) == 0 { return text(r, 3) }
    let from = &put[r.below(put.len())];
    let at = r.below(from.len() + 1);
    let mut q = from[at..(at + r.below(9)).min(from.len())].to_vec();
    if r.below(4) == 0 { q = String::from_utf16_lossy(&q).to_uppercase().encode_utf16().collect() }
    if r.below(4) == 0 { q.insert(0, [32, 0x2003, 10][r.below(3)]); q.push(32) }
    q
}

#[derive(Default)]
struct Seen { puts: usize, repeats: usize, removes: usize, searches: usize, found: usize, cut: usize, not_numbers: usize, tidied: usize }

/// Half of the rounds take text as Android gives it. A library built with BLOOD_TEST=inside also has its pages counted.
pub fn check(blood: &Blood, seed: u64, operations: usize) {
    let mut r = Random(seed);
    let mut seen = Seen::default();
    let mut done = 0;
    for round in 0.. {
        if done >= operations { break }
        // The last size keeps more than 1,000 pages, so removals tidy up.
        let rows = [5, 60, 700, 3000][round % 4];
        let android = round / 4 % 2 == 0;
        let (mut rust, mut other) = (Index::default(), blood.index());
        let mut put: Vec<Vec<u16>> = Vec::new();
        let mut real: HashMap<i64, usize> = HashMap::new();
        for step in 0..rows * 6 {
            done += 1;
            let row = r.below(rows);
            let id = match row { 0 => i64::MIN, 1 => i64::MAX, 2 => -1, n => n as i64 };
            let before = rust.pages.len();
            // Puts outnumber removals at first, then the other way round.
            if r.below(10) < if step < rows * 3 { 2 } else { 6 } {
                rust.remove(id); other.remove(id); real.remove(&id);
                seen.removes += 1;
            } else {
                let again = real.get(&id).filter(|_| r.below(3) == 0).copied();
                let at = again.unwrap_or(put.len());
                if again.is_none() { put.extend([url(&mut r), text(&mut r, 9)]); real.insert(id, at); }
                let (u, t, c, l) = (java::encode(&put[at], android), java::encode(&put[at + 1], android), count(&mut r), time(&mut r));
                rust.put(id, &java::read(&u), &java::read(&t), c, l); other.put(id, u.to_bytes(), t.to_bytes(), c, l);
                seen.puts += 1; seen.repeats += again.is_some() as usize;
            }
            if let Some(pages) = other.pages() { assert_eq!(pages, rust.pages.len(), "seed {seed}, operation {done}: pages held") }
            seen.tidied += (rust.pages.len() < before) as usize;
            if r.below(1 + rows / 100) != 0 { continue }
            let q = java::encode(&query(&mut r, &put), android);
            let now = if r.below(8) == 0 { time(&mut r) } else { NOW };
            let limit = [0, -1, i32::MIN, 1, 2, 6, 20, 5000, i32::MAX][r.below(9)];
            let read = java::read(&q);
            let want = rust.rank(&read, now, limit.max(0) as usize);
            assert_eq!(other.rank(q.to_bytes(), now, limit), want, "seed {seed}, operation {done}, query {read:?}, now {now}, limit {limit}");
            let all = rust.rank(&read, now, usize::MAX);
            seen.searches += 1; seen.found += !want.is_empty() as usize; seen.cut += (want.len() < all.len()) as usize;
            seen.not_numbers += all.iter().any(|id| rust.pages[rust.at[id]].count < -1) as usize;
        }
    }
    let Seen { puts, repeats, removes, searches, found, cut, not_numbers, tidied } = seen;
    println!("{done} operations agree, seed {seed}: {puts} puts ({repeats} with the same text), {removes} removals, {tidied} clean-ups; {searches} searches, {found} found something, {cut} cut short by the limit, {not_numbers} with scores that aren't numbers; pages {}counted", if blood.index().pages().is_some() { "" } else { "not " });
}
