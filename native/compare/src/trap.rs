use crate::{blood::Blood, shim::Shim};

/// Needs a library built with BLOOD_TEST=trap, which traps on the letter Ω. After a trap nothing may work, and nothing may crash.
pub fn check(blood: &Blood) {
    let omega = "Ω".as_bytes();
    let mut a = blood.index();
    assert!(a.try_put(1, b"a", b"page", 1, 0));
    assert!(!a.try_put(2, b"a", omega, 1, 0));
    let mut b = blood.index();
    assert!(b.try_put(1, b"a", b"page", 1, 0));
    assert_eq!(b.try_rank(omega, 0, 6), None);
    for broken in [&mut a, &mut b] {
        for _ in 0..2 {
            assert_eq!(broken.try_rank(b"page", 0, 6), None);
            assert!(!broken.try_put(3, b"a", b"page", 1, 0));
            assert!(!broken.try_remove(1));
        }
    }
    let mut all = Vec::new();
    while let Some(i) = blood.try_index() { all.push(i) }
    println!("traps: put, rank and create (after {} indexes) each failed cleanly, and the broken indexes stayed broken", all.len() + 2);
    all.clear();
    assert!(blood.index().try_put(1, b"a", b"page", 1, 0));

    let java = Shim::new(blood);
    let index = java.create();
    java.put(index, 1, Some(&c"a".into()), Some(&c"Ω".into()));
    assert_eq!(java.rank(index, Some(&c"a".into())), None);
    assert_eq!(java.create(), 0);
    println!("traps through the calls from Java: every string was given back, and no new index was made");
}
