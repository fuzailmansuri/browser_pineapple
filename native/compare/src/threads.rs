use crate::{Index, blood::Blood};

fn memory() -> usize {
    let s = std::fs::read_to_string("/proc/self/statm").unwrap();
    s.split(' ').nth(1).unwrap().parse::<usize>().unwrap() * 4
}

/// One thread after another. Returns the resident KB after each tenth of them.
fn run(threads: usize, mut work: impl FnMut(usize) + Send) -> Vec<usize> {
    let mut seen = Vec::new();
    for t in 0..threads {
        std::thread::scope(|s| { s.spawn(|| work(t)); });
        if (t + 1) % (threads / 10) == 0 { seen.push(memory()) }
    }
    seen
}

/// Each thread adds, searches and removes, as the app's dispatcher threads come and go. The same on the Rust index shows
/// what the threads themselves cost here: emulated ones aren't free.
pub fn check(blood: &Blood, threads: usize) {
    let (mut index, mut rust) = (blood.index(), Index::default());
    for i in 0..2000 { let url = format!("https://site{i}.org/"); index.put(i, url.as_bytes(), b"A title", 1, i); rust.put(i, &url, "A title", 1, i) }
    let growth = |name: &str, seen: Vec<usize>| {
        println!("{name}: {threads} threads, resident KB after each tenth: {seen:?}");
        seen[9] as i64 - seen[1] as i64
    };
    let id = |t: usize| 2000 + t as i64 % 50;
    let base = growth("Rust", run(threads, |t| {
        rust.put(id(t), &format!("https://thread.org/{t}"), "Ein Titel mit Ä", 1, 5000);
        assert_eq!(rust.rank(&format!("thread.org/{t}"), 6000, 6), [id(t)]);
        assert_eq!(rust.rank("site", 6000, 20).len(), 20);
        rust.remove(id(t));
    }));
    let own = growth("Blood", run(threads, |t| {
        index.put(id(t), format!("https://thread.org/{t}").as_bytes(), "Ein Titel mit Ä".as_bytes(), 1, 5000);
        assert_eq!(index.rank(format!("thread.org/{t}").as_bytes(), 6000, 6), [id(t)]);
        assert_eq!(index.rank(b"site", 6000, 20).len(), 20);
        index.remove(id(t));
    }));
    assert!(own < base.max(0) + 1024, "Blood keeps memory for threads that have ended");
}
