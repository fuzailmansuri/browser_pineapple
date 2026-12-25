//! Strings as Java hands them over, and as the shipped Rust reads them.
use jni::strings::JNIStr;
use std::borrow::Cow;

/// Modified UTF-8: U+0000 takes two bytes, and each surrogate, paired or not, takes three.
pub fn encode(units: &[u16]) -> Vec<u8> {
    let mut out = Vec::new();
    for &u in units {
        match u {
            1..0x80 => out.push(u as u8),
            0 | 0x80..0x800 => out.extend([0xc0 | (u >> 6) as u8, 0x80 | (u & 63) as u8]),
            _ => out.extend([0xe0 | (u >> 12) as u8, 0x80 | (u >> 6 & 63) as u8, 0x80 | (u & 63) as u8]),
        }
    }
    out
}

/// What `JNIEnv::get_string` followed by `String::from` makes of it.
pub fn read(modified: &[u8]) -> String {
    let c = std::ffi::CString::new(modified).unwrap();
    Cow::from(unsafe { JNIStr::from_ptr(c.as_ptr()) }).into_owned()
}
