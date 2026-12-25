//! Strings as Java hands them over, and as the shipped Rust reads them.
use jni::strings::JNIStr;
use std::{borrow::Cow, ffi::{CStr, CString}};

/// What `GetStringUTFChars` gives: U+0000 in two bytes, half an emoji in three, and a whole one in four on Android but in
/// twice three on the PC.
pub fn encode(units: &[u16], android: bool) -> CString {
    let mut out = Vec::new();
    for c in char::decode_utf16(units.iter().copied()) {
        let mut half = |u: u16| out.extend([0xe0 | (u >> 12) as u8, 0x80 | (u >> 6 & 63) as u8, 0x80 | (u & 63) as u8]);
        match c {
            Ok('\0') => out.extend([0xc0, 0x80]),
            Ok(c) if c > '\u{ffff}' && !android => for &mut u in c.encode_utf16(&mut [0; 2]) { half(u) },
            Ok(c) => out.extend(c.encode_utf8(&mut [0; 4]).as_bytes()),
            Err(e) => half(e.unpaired_surrogate()),
        }
    }
    CString::new(out).unwrap()
}

/// What `JNIEnv::get_string` followed by `String::from` makes of it.
pub fn read(s: &CStr) -> String { Cow::from(unsafe { JNIStr::from_ptr(s.as_ptr()) }).into_owned() }
