//! The Blood library as Rust sees it.
use libloading::Library;

type Lower = unsafe extern "C" fn(*const u8, usize, *mut u8, usize) -> usize;
type Pages = unsafe extern "C" fn(u64) -> u64;

pub struct Blood {
    library: &'static Library,
    create: unsafe extern "C" fn() -> u64,
    free: unsafe extern "C" fn(u64),
    put: unsafe extern "C" fn(u64, i64, *const u8, usize, *const u8, usize, i32, i64) -> bool,
    remove: unsafe extern "C" fn(u64, i64) -> bool,
    rank: unsafe extern "C" fn(u64, *const u8, usize, i64, i32) -> u64,
    hits: unsafe extern "C" fn(u64, *mut i64, usize) -> bool,
    /// Only in builds with BLOOD_TEST=inside, as is the next.
    lower: Option<Lower>,
    pages: Option<Pages>,
}

impl Blood {
    pub fn open(path: &str) -> Blood {
        let l: &'static Library = Box::leak(Box::new(unsafe { Library::new(path) }.unwrap()));
        unsafe {
            Blood {
                library: l,
                create: *l.get(b"pineapple_create").unwrap(), free: *l.get(b"pineapple_free").unwrap(),
                put: *l.get(b"pineapple_put").unwrap(), remove: *l.get(b"pineapple_remove").unwrap(),
                rank: *l.get(b"pineapple_rank").unwrap(), hits: *l.get(b"pineapple_hits").unwrap(),
                lower: l.get::<Lower>(b"pineapple_lower").ok().map(|f| *f),
                pages: l.get::<Pages>(b"pineapple_pages").ok().map(|f| *f),
            }
        }
    }

    pub fn address(&self, name: &str) -> usize { unsafe { self.library.get::<unsafe extern "C" fn()>(name.as_bytes()) }.map(|f| *f as usize).unwrap() }

    pub fn lower(&self, s: &str) -> String {
        let mut out = vec![0; s.len() * 3 + 1];
        let n = unsafe { self.lower.unwrap()(s.as_ptr(), s.len(), out.as_mut_ptr(), out.len()) };
        assert!(n > 0, "trapped on {s:?}");
        out.truncate(n - 1);
        String::from_utf8(out).unwrap()
    }

    pub fn index(&self) -> Index<'_> { self.try_index().expect("trapped") }

    /// None after a trap, as for everything called `try` below.
    pub fn try_index(&self) -> Option<Index<'_>> {
        let at = unsafe { (self.create)() };
        (at != 0).then_some(Index { blood: self, at })
    }
}

/// Text is in Java's modified UTF-8, as it is for the JNI shim.
pub struct Index<'a> { blood: &'a Blood, at: u64 }

impl Index<'_> {
    pub fn put(&mut self, id: i64, url: &[u8], title: &[u8], count: i32, last: i64) {
        assert!(self.try_put(id, url, title, count, last), "trapped")
    }

    pub fn try_put(&mut self, id: i64, url: &[u8], title: &[u8], count: i32, last: i64) -> bool {
        unsafe { (self.blood.put)(self.at, id, url.as_ptr(), url.len(), title.as_ptr(), title.len(), count, last) }
    }

    /// The pages held, those marked gone included.
    pub fn pages(&self) -> Option<usize> { self.blood.pages.map(|f| unsafe { f(self.at) } as usize - 1) }

    pub fn remove(&mut self, id: i64) { assert!(self.try_remove(id), "trapped") }

    pub fn try_remove(&mut self, id: i64) -> bool { unsafe { (self.blood.remove)(self.at, id) } }

    pub fn rank(&mut self, query: &[u8], now: i64, limit: i32) -> Vec<i64> { self.try_rank(query, now, limit).expect("trapped") }

    pub fn try_rank(&mut self, query: &[u8], now: i64, limit: i32) -> Option<Vec<i64>> {
        let found = unsafe { (self.blood.rank)(self.at, query.as_ptr(), query.len(), now, limit) };
        let mut out = vec![0; found.checked_sub(1)? as usize];
        assert!(unsafe { (self.blood.hits)(self.at, out.as_mut_ptr(), out.len()) });
        Some(out)
    }
}

impl Drop for Index<'_> { fn drop(&mut self) { unsafe { (self.blood.free)(self.at) } } }
