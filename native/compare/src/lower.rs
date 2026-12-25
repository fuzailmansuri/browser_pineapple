use crate::blood::Blood;
use crate::random::Random;

fn same(blood: &Blood, s: &str) { assert_eq!(blood.lower(s), s.trim().to_lowercase(), "{s:?}") }

/// Every code point by itself, on both sides of a sigma, and as something to trim; then random mixtures.
pub fn check(blood: &Blood, seed: u64) {
    let mut n = 0;
    for c in '\0'..=char::MAX {
        for s in [format!("{c}"), format!("{c}Σ"), format!("A{c}Σ"), format!("AΣ{c}"), format!("AΣ{c}A"), format!("{c}B{c}")] { same(blood, &s); n += 1 }
    }
    println!("lower: {n} strings with every code point agree");
    let mut r = Random(seed);
    let hard: Vec<char> = "ΣσςΣΣaA.':\u{ad}\u{345}\u{301}İıßẞǅǄΆ \u{a0}\u{3000}\u{180e}\u{200b}\n中🍍𐐀".chars().collect();
    for _ in 0..1_000_000 {
        let s: String = (0..r.below(12)).map(|_| if r.below(8) == 0 { char::from_u32(r.below(0x110000) as u32).unwrap_or('Σ') } else { hard[r.below(hard.len())] }).collect();
        same(blood, &s);
    }
    println!("lower: 1000000 random strings agree, seed {seed}");
}
