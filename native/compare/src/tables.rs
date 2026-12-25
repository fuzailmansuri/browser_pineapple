//! Blood's lowercase tables, taken from what this rustc does rather than from a Unicode version.

/// Whether a sigma after `s` becomes the form for the end of a word.
fn ends_word(s: String) -> bool { (s + "Σ").to_lowercase().ends_with('ς') }

fn ranges(name: &str, is: impl Fn(char) -> bool) -> String {
    let mut runs: Vec<(u32, u32)> = Vec::new();
    for c in ('\0'..=char::MAX).filter(|c| is(*c)).map(u32::from) {
        match runs.last_mut() { Some(r) if r.1 + 1 == c => r.1 = c, _ => runs.push((c, c)) }
    }
    table(name, "Range", runs.iter().map(|r| format!("Range {{ first: {:#x}, last: {:#x} }}", r.0, r.1)).collect())
}

fn table(name: &str, of: &str, rows: Vec<String>) -> String {
    format!("\npriv const {name}: [{of}; {}] = [\n{}]\n", rows.len(), rows.iter().map(|r| format!("    {r},\n")).collect::<String>())
}

pub fn blood() -> String {
    let mut shifts: Vec<(u32, u32, u32, i32)> = Vec::new();
    for c in '\0'..=char::MAX {
        let mut low = c.to_lowercase();
        let to = low.next().unwrap();
        if low.next().is_some() { assert_eq!(c, 'İ', "Blood handles only İ growing"); continue }
        if to == c { continue }
        let (c, add) = (c as u32, to as i32 - c as i32);
        match shifts.last_mut() {
            Some(r) if r.3 == add && (c - r.1 == r.2 || r.0 == r.1 && c - r.1 <= 2) => { r.2 = c - r.1; r.1 = c }
            _ => shifts.push((c, c, 1, add)),
        }
    }
    let solid = |c: char| ends_word(c.into());
    let mut out = String::from("// Written by `native/compare tables` from rustc 1.97.0. Don't edit.\nnamespace pineapple\n");
    out += &table("LOWER", "Shift", shifts.iter().map(|r| format!("Shift {{ first: {:#x}, last: {:#x}, step: {}, add: {} }}", r.0, r.1, r.2, r.3)).collect());
    out += &ranges("CASED", solid);
    out += &ranges("CASE_IGNORABLE", |c| ends_word(format!("A{c}")) && !solid(c));
    out += &ranges("SPACE", char::is_whitespace);
    out
}
