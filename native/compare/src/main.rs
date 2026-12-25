//! Checks the Blood index against the shipped Rust one, function by function. See docs/specs/blood-search.md.
#![allow(dead_code)]

include!(concat!(env!("OUT_DIR"), "/shipped.rs"));

mod blood;
mod java;
mod lower;
mod operations;
mod random;
mod shim;
mod tables;
mod threads;
mod timing;
mod trap;

const HELP: &str = "compare tables
compare lower LIBRARY SEED
compare operations LIBRARY SEED HOW_MANY
compare jni LIBRARY
compare trap LIBRARY
compare threads LIBRARY HOW_MANY
compare timing LIBRARY SEED PAGES BUILDS SEARCHES";

fn main() {
    let arg: Vec<String> = std::env::args().skip(1).collect();
    if arg == ["tables"] { return print!("{}", tables::blood()) }
    let (Some(what), Some(library)) = (arg.first(), arg.get(1)) else { eprintln!("{HELP}"); std::process::exit(2) };
    let number = |i: usize| arg[i].parse::<usize>().expect(HELP);
    let blood = blood::Blood::open(library);
    match what.as_str() {
        "lower" => lower::check(&blood, number(2) as u64),
        "operations" => operations::check(&blood, number(2) as u64, number(3)),
        "jni" => shim::check(&blood),
        "trap" => trap::check(&blood),
        "threads" => threads::check(&blood, number(2)),
        "timing" => timing::run(&blood, number(2) as u64, number(3), number(4), number(5)),
        _ => panic!("{HELP}"),
    }
}
