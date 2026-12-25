//! Copies the shipped Rust without its file comment, which `include!` can't take.
fn main() {
    println!("cargo:rerun-if-changed=../src/lib.rs");
    let source = std::fs::read_to_string("../src/lib.rs").unwrap();
    let code: String = source.lines().filter(|l| !l.starts_with("//!")).map(|l| format!("{l}\n")).collect();
    std::fs::write(format!("{}/shipped.rs", std::env::var("OUT_DIR").unwrap()), code).unwrap();
}
