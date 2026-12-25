//! The Blood library as Rust sees it.
use libloading::Library;

type Lower = unsafe extern "C" fn(*const u8, usize, *mut u8, usize) -> usize;

pub struct Blood {
    create: unsafe extern "C" fn() -> u64,
    free: unsafe extern "C" fn(u64),
    put: unsafe extern "C" fn(u64, i64, *const u8, usize, *const u8, usize, i32, i64) -> bool,
    remove: unsafe extern "C" fn(u64, i64) -> bool,
    rank: unsafe extern "C" fn(u64, *const u8, usize, i64, i32) -> u64,
    hits: unsafe extern "C" fn(u64, *mut i64, usize) -> bool,
    /// Only in builds with `test/lower.blood` added.
    lower: Option<Lower>,
}

impl Blood {
    pub fn open(path: &str) -> Blood {
        let l: &'static Library = Box::leak(Box::new(unsafe { Library::new(path) }.unwrap()));
        unsafe {
            Blood {
                create: *l.get(b"pineapple_create").unwrap(), free: *l.get(b"pineapple_free").unwrap(),
                put: *l.get(b"pineapple_put").unwrap(), remove: *l.get(b"pineapple_remove").unwrap(),
                rank: *l.get(b"pineapple_rank").unwrap(), hits: *l.get(b"pineapple_hits").unwrap(),
                lower: l.get::<Lower>(b"pineapple_lower").ok().map(|f| *f),
            }
        }
    }

    pub fn lower(&self, s: &str) -> String {
        let mut out = vec![0; s.len() * 3 + 1];
        let n = unsafe { self.lower.unwrap()(s.as_ptr(), s.len(), out.as_mut_ptr(), out.len()) };
        assert!(n > 0, "trapped on {s:?}");
        out.truncate(n - 1);
        String::from_utf8(out).unwrap()
    }

    pub fn index(&self) -> Index<'_> {
        let at = unsafe { (self.create)() };
        assert!(at != 0);
        Index { blood: self, at }
    }
}

/// Text is in Java's modified UTF-8, as it is for the JNI shim.
pub struct Index<'a> { blood: &'a Blood, at: u64 }

impl Index<'_> {
    pub fn put(&mut self, id: i64, url: &[u8], title: &[u8], count: i32, last: i64) {
        assert!(unsafe { (self.blood.put)(self.at, id, url.as_ptr(), url.len(), title.as_ptr(), title.len(), count, last) })
    }

    pub fn remove(&mut self, id: i64) { assert!(unsafe { (self.blood.remove)(self.at, id) }) }

    pub fn rank(&mut self, query: &[u8], now: i64, limit: i32) -> Vec<i64> {
        let found = unsafe { (self.blood.rank)(self.at, query.as_ptr(), query.len(), now, limit) };
        assert!(found > 0, "trapped");
        let mut out = vec![0; found as usize - 1];
        assert!(unsafe { (self.blood.hits)(self.at, out.as_mut_ptr(), out.len()) });
        out
    }
}

impl Drop for Index<'_> { fn drop(&mut self) { unsafe { (self.blood.free)(self.at) } } }
