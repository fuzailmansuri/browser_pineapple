//! Checks the Blood index against the shipped Rust one, function by function. See docs/specs/blood-search.md.
#![allow(dead_code)]

include!(concat!(env!("OUT_DIR"), "/shipped.rs"));

mod blood;
mod java;
mod lower;
mod operations;
mod random;
mod tables;

fn main() {
    let arg: Vec<String> = std::env::args().skip(1).collect();
    match arg.iter().map(String::as_str).collect::<Vec<_>>()[..] {
        ["tables"] => print!("{}", tables::blood()),
        ["lower", library, seed] => lower::check(&blood::Blood::open(library), seed.parse().unwrap()),
        ["operations", library, seed, n] => operations::check(&blood::Blood::open(library), seed.parse().unwrap(), n.parse().unwrap()),
        _ => { eprintln!("compare tables | lower LIBRARY SEED | operations LIBRARY SEED HOW_MANY"); std::process::exit(2) }
    }
}
