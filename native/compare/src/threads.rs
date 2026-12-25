use crate::blood::Blood;

fn memory() -> usize {
    let s = std::fs::read_to_string("/proc/self/statm").unwrap();
    s.split(' ').nth(1).unwrap().parse::<usize>().unwrap() * 4
}

/// One thread after another, each adding, searching and removing, as the app's dispatcher threads come and go.
pub fn check(blood: &Blood, threads: usize) {
    let mut index = blood.index();
    for i in 0..2000 { index.put(i, format!("https://site{i}.org/").as_bytes(), b"A title", 1, i) }
    let mut seen = Vec::new();
    for t in 0..threads {
        std::thread::scope(|s| { s.spawn(|| {
            let id = 2000 + t as i64 % 50;
            index.put(id, format!("https://thread.org/{t}").as_bytes(), "Ein Titel mit Ä".as_bytes(), 1, 5000);
            assert_eq!(index.rank(format!("thread.org/{t}").as_bytes(), 6000, 6), [id]);
            assert_eq!(index.rank(b"site", 6000, 20).len(), 20);
            index.remove(id);
        }); });
        if (t + 1) % (threads / 10) == 0 { seen.push(memory()) }
    }
    println!("{threads} threads, resident KB after each tenth: {seen:?}");
    assert!(seen[9] < seen[1] + 1024, "memory keeps growing");
}
