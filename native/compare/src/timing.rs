//! Whole `rank` calls and building the index, Rust and Blood in turn on the same pages.
use crate::{Index, java, random::Random};
use crate::blood::Blood;
use std::{ffi::CString, hint::black_box, time::Instant};

const NOW: i64 = 1_800_000_000_000;
const HOSTS: [&str; 6] = ["www.example.com", "m.youtube.com", "news.site.org:8080", "user@git.host.dev", "Mail.Google.com", "rust-lang.org"];
const WORDS: [&str; 13] = ["Pineapple", "news", "HDR", "video", "Über", "मुंबई", "recipe", "kotlin", "rust-lang", "map|city", "İstanbul", "mail", "🍍 fruit"];

fn java(s: &str) -> CString { java::encode(&s.encode_utf16().collect::<Vec<_>>(), cfg!(target_os = "android")) }

fn ms(run: impl FnOnce()) -> f64 { let t = Instant::now(); run(); t.elapsed().as_secs_f64() * 1e3 }

fn row(name: &str, mut times: [Vec<f64>; 2]) {
    for t in &mut times { t.sort_by(f64::total_cmp) }
    let at = |t: &Vec<f64>, part: usize| t[t.len() * part / 100];
    let [r, b] = &times;
    println!("{name:<10} | {:8.3} | {:8.3} | {:8.3} | {:8.3} | {:+6.1}%", at(r, 50), at(r, 95), at(b, 50), at(b, 95), (at(b, 50) / at(r, 50) - 1.0) * 100.0);
}

pub fn run(blood: &Blood, seed: u64, pages: usize, builds: usize, searches: usize) {
    let mut r = Random(seed);
    let rows: Vec<_> = (0..pages).map(|i| {
        let mut word = || WORDS[r.below(WORDS.len())];
        let (path, title) = (word(), [word(), word(), word(), word()].join(" "));
        (java(&format!("https://{}/{path}/{i}", HOSTS[r.below(HOSTS.len())])), java(&title), 1 + r.below(400) as i32, NOW - i as i64 * 60_000)
    }).collect();
    let build_rust = || { let mut x = Index::default(); for (i, p) in rows.iter().enumerate() { x.put(i as i64, &java::read(&p.0), &java::read(&p.1), p.2, p.3) } x };
    let build_blood = || { let mut x = blood.index(); for (i, p) in rows.iter().enumerate() { x.put(i as i64, p.0.to_bytes(), p.1.to_bytes(), p.2, p.3) } x };
    println!("{pages} pages, seed {seed}, {searches} searches a query, {builds} builds, milliseconds\nquery      | Rust med | Rust p95 | Bl. med  | Bl. p95  | median");
    let (rust, mut other) = (build_rust(), build_blood());
    for q in ["y", "pin", "news", "youtube", "zzz", "kotlin/99"] {
        let q = java(q);
        let mut times = [Vec::new(), Vec::new()];
        for n in 0..searches + 5 {
            let mut one = [0.0; 2];
            for turn in 0..2 {
                let which = (n + turn) % 2;
                one[which] = if which == 0 { ms(|| { black_box(rust.rank(&java::read(&q), NOW, 20)); }) } else { ms(|| { black_box(other.rank(q.to_bytes(), NOW, 20)); }) };
            }
            if n >= 5 { for i in 0..2 { times[i].push(one[i]) } }
        }
        row(&String::from_utf8_lossy(q.to_bytes()), times);
    }
    drop((rust, other));
    let mut times = [Vec::new(), Vec::new()];
    for n in 0..builds {
        for turn in 0..2 {
            let which = (n + turn) % 2;
            times[which].push(if which == 0 { ms(|| { black_box(build_rust()); }) } else { ms(|| { black_box(build_blood()); }) })
        }
    }
    row("build", times);
}
