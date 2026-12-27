//! Pictures, 3D cards and text, drawn on the processor.
use rayon::prelude::*;
use std::collections::HashMap;

pub type C = [f32; 3];
pub fn hex(h: u32) -> C { [(h >> 16 & 255) as f32 / 255., (h >> 8 & 255) as f32 / 255., (h & 255) as f32 / 255.] }
pub fn lerp(a: f32, b: f32, t: f32) -> f32 { a + (b - a) * t }
pub fn mix(a: C, b: C, t: f32) -> C { [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)] }
pub fn smooth(a: f32, b: f32, x: f32) -> f32 { let t = ((x - a) / (b - a)).clamp(0., 1.); t * t * (3. - 2. * t) }
/// Fast start, soft landing.
pub fn out(x: f32) -> f32 { 1. - (1. - x.clamp(0., 1.)).powi(4) }
/// A spring let go at 0 that rests at 1, with a little overshoot.
pub fn spring(t: f32, speed: f32, damp: f32) -> f32 {
    if t <= 0. { return 0. }
    let w = speed * (1. - damp * damp).sqrt();
    1. - (-damp * speed * t).exp() * ((w * t).cos() + damp * speed / w * (w * t).sin())
}

/// A picture with smaller copies of itself, so that it stays clean when drawn small. Premultiplied.
pub struct Img { pub w: usize, pub h: usize, levels: Vec<(usize, usize, Vec<[u8; 4]>)> }
impl Img {
    pub fn new(w: usize, h: usize, px: Vec<[u8; 4]>) -> Img {
        let mut levels = vec![(w, h, px)];
        while levels.last().unwrap().0.min(levels.last().unwrap().1) > 8 {
            let (w, h, p) = levels.last().unwrap();
            let (nw, nh) = (w / 2, h / 2);
            let q = (0..nw * nh).map(|i| {
                let (x, y) = (i % nw * 2, i / nw * 2);
                std::array::from_fn(|c| ((p[y * w + x][c] as u32 + p[y * w + x + 1][c] as u32 + p[(y + 1) * w + x][c] as u32 + p[(y + 1) * w + x + 1][c] as u32 + 2) / 4) as u8)
            }).collect();
            levels.push((nw, nh, q));
        }
        Img { w, h, levels }
    }
    pub fn png(path: &str) -> Img {
        let mut d = png::Decoder::new(std::fs::File::open(path).unwrap_or_else(|e| panic!("{path}: {e}")));
        d.set_transformations(png::Transformations::normalize_to_color8());
        let mut r = d.read_info().unwrap();
        let mut b = vec![0; r.output_buffer_size()];
        let i = r.next_frame(&mut b).unwrap();
        let n = i.color_type.samples();
        let px = b[..i.buffer_size()].chunks(n).map(|p| { let a = if n == 4 { p[3] } else { 255 }; let m = |v: u8| (v as u32 * a as u32 / 255) as u8; if n < 3 { [p[0], p[0], p[0], 255] } else { [m(p[0]), m(p[1]), m(p[2]), a] } }).collect();
        Img::new(i.width as usize, i.height as usize, px)
    }
    pub fn svg(path: &str, size: u32) -> Img {
        let t = resvg::usvg::Tree::from_str(&std::fs::read_to_string(path).unwrap(), &Default::default()).unwrap();
        let mut p = resvg::tiny_skia::Pixmap::new(size, size).unwrap();
        let s = size as f32 / t.size().width();
        resvg::render(&t, resvg::tiny_skia::Transform::from_scale(s, s), &mut p.as_mut());
        Img::new(size as usize, size as usize, p.data().chunks(4).map(|c| [c[0], c[1], c[2], c[3]]).collect())
    }
    fn at(&self, l: usize, u: f32, v: f32) -> [f32; 4] {
        let (w, h, p) = &self.levels[l];
        let (x, y) = ((u * *w as f32 - 0.5).clamp(0., (w - 1) as f32), (v * *h as f32 - 0.5).clamp(0., (h - 1) as f32));
        let (x0, y0) = (x as usize, y as usize);
        let (x1, y1, fx, fy) = ((x0 + 1).min(w - 1), (y0 + 1).min(h - 1), x.fract(), y.fract());
        let g = |x: usize, y: usize| p[y * w + x];
        let (a, b, c, d) = (g(x0, y0), g(x1, y0), g(x0, y1), g(x1, y1));
        std::array::from_fn(|i| lerp(lerp(a[i] as f32, b[i] as f32, fx), lerp(c[i] as f32, d[i] as f32, fx), fy) / 255.)
    }
    /// `size`: how many of our pixels fall on one pixel of the film.
    pub fn sample(&self, u: f32, v: f32, size: f32) -> [f32; 4] {
        let l = (size.max(1.).log2() - 0.15).clamp(0., (self.levels.len() - 1) as f32);
        let (a, f) = (l as usize, l.fract());
        let p = self.at(a, u, v);
        if f < 0.02 || a + 1 >= self.levels.len() { return p }
        let q = self.at(a + 1, u, v);
        std::array::from_fn(|i| lerp(p[i], q[i], f))
    }
}

#[derive(Clone, Copy)]
pub enum Change { Fade, Rise, Push, Ripple(f32, f32) }

/// What a phone shows: one picture, or one turning into the next. `tap`: where, and seconds since.
#[derive(Clone, Copy)]
pub struct Shown<'a> { pub a: &'a Img, pub b: Option<(&'a Img, Change, f32)>, pub tap: Option<(f32, f32, f32)>, pub accent: C }
impl Shown<'_> {
    fn color(&self, u: f32, v: f32, size: f32, aspect: f32) -> [f32; 4] {
        let mut c = match self.b {
            None => self.a.sample(u, v, size),
            Some((b, how, t)) => {
                let e = out(t);
                match how {
                    Change::Fade => { let (p, q) = (self.a.sample(u, v, size), b.sample(u, v, size)); let e = smooth(0., 0.6, t); std::array::from_fn(|i| lerp(p[i], q[i], e)) }
                    Change::Push => if u > 1. - e { b.sample(u - (1. - e), v, size) } else { let p = self.a.sample(u + e * 0.3, v, size); let d = 1. - e * 0.25; [p[0] * d, p[1] * d, p[2] * d, p[3]] },
                    Change::Rise => { let edge = 1. - e; if v > edge { b.sample(u, v - edge, size) } else { let p = self.a.sample(0.5 + (u - 0.5) * (1. + e * 0.06), 0.5 + (v - 0.5) * (1. + e * 0.06), size); let d = 1. - e * 0.35; [p[0] * d, p[1] * d, p[2] * d, p[3]] } }
                    Change::Ripple(x, y) => {
                        let d = ((u - x).powi(2) + ((v - y) / aspect).powi(2)).sqrt();
                        let r = e * 2.4;
                        let k = smooth(r, r - 0.22, d);
                        let (p, q) = (self.a.sample(u, v, size), b.sample(u, v, size));
                        let ring = (1. - ((d - r + 0.1) / 0.14).abs()).max(0.) * (1. - t).max(0.) * 0.6;
                        std::array::from_fn(|i| { let m = lerp(p[i], q[i], k); if i < 3 { lerp(m, self.accent[i], ring) } else { m } })
                    }
                }
            }
        };
        if let Some((x, y, t)) = self.tap { if t > -0.25 && t < 0.7 {
            let d = ((u - x).powi(2) + ((v - y) / aspect).powi(2)).sqrt();
            let dot = smooth(0.062, 0.052, d) * smooth(-0.25, -0.05, t) * smooth(0.3, 0.05, t) * 0.42;
            let r = 0.05 + out(t / 0.7) * 0.2;
            let ring = if t > 0. { (1. - ((d - r) / 0.022).abs()).max(0.) * (1. - t / 0.7) * 0.55 } else { 0. };
            for i in 0..3 { c[i] = lerp(lerp(c[i], 0.35, dot), self.accent[i], ring) }
        } }
        c
    }
}

pub struct Card<'a> { pub x: f32, pub y: f32, pub w: f32, pub h: f32, pub ry: f32, pub rx: f32, pub rz: f32, pub alpha: f32, pub radius: f32, pub frame: f32, pub shadow: f32, pub dim: f32, pub show: Shown<'a> }

pub struct Glyph { w: usize, h: usize, m: Vec<u8> }
pub struct Put<'a> { pub g: &'a Glyph, pub x: f32, pub y: f32, pub color: C, pub alpha: f32, pub scale: f32 }

pub struct Font { raster: fontdue::Font, shape: Vec<u8>, cache: HashMap<(u16, u32), Glyph> }
impl Font {
    pub fn load(p: &str) -> Font { let b = std::fs::read(p).unwrap(); Font { raster: fontdue::Font::from_bytes(b.clone(), fontdue::FontSettings { scale: 200., ..Default::default() }).unwrap(), shape: b, cache: HashMap::new() } }
    /// Glyphs with their places from the start of the line, and the width. `track` is in ems.
    pub fn line(&mut self, s: &str, px: f32, track: f32) -> (Vec<(u16, u32, f32, f32, usize)>, f32) {
        let f = rustybuzz::Face::from_slice(&self.shape, 0).unwrap();
        let k = px / f.units_per_em() as f32;
        let mut b = rustybuzz::UnicodeBuffer::new(); b.push_str(s);
        let g = rustybuzz::shape(&f, &[], b);
        let (mut x, mut v) = (0., vec![]);
        for (i, p) in g.glyph_infos().iter().zip(g.glyph_positions()) {
            let (id, size) = (i.glyph_id as u16, px.to_bits());
            let m = self.raster.metrics_indexed(id, px);
            if !self.cache.contains_key(&(id, size)) { let (m, c) = self.raster.rasterize_indexed(id, px); self.cache.insert((id, size), Glyph { w: m.width, h: m.height, m: c }); }
            let word = s[..i.cluster as usize].matches(' ').count();
            v.push((id, size, x + m.xmin as f32 + p.x_offset as f32 * k, -(m.ymin as f32) - m.height as f32, word));
            x += p.x_advance as f32 * k + track * px;
        }
        (v, x - track * px)
    }
    pub fn has(&self, id: u16, size: u32) -> bool { self.cache.contains_key(&(id, size)) }
    pub fn glyph(&self, id: u16, size: u32) -> &Glyph { &self.cache[&(id, size)] }
}

/// The page: plain, with soft lights. `next`: the page that rises over it, and how far it is.
#[derive(Clone)]
pub struct Page { pub base: C, pub lights: [(f32, f32, f32, C); 5] }

fn inv(m: [[f32; 3]; 3]) -> [[f32; 3]; 3] {
    let c = |a: usize, b: usize, d: usize, e: usize| m[a][b] * m[d][e] - m[a][e] * m[d][b];
    let det = m[0][0] * c(1, 1, 2, 2) - m[0][1] * c(1, 0, 2, 2) + m[0][2] * c(1, 0, 2, 1);
    let k = 1. / det;
    [[c(1, 1, 2, 2) * k, -c(0, 1, 2, 2) * k, c(0, 1, 1, 2) * k], [-c(1, 0, 2, 2) * k, c(0, 0, 2, 2) * k, -c(0, 0, 1, 2) * k], [c(1, 0, 2, 1) * k, -c(0, 0, 2, 1) * k, c(0, 0, 1, 1) * k]]
}

struct Ready<'a> { card: &'a Card<'a>, to: [[f32; 3]; 3], y0: f32, y1: f32, x0: f32, x1: f32, back: (f32, f32) }
fn ready<'a>(c: &'a Card<'a>, far: f32) -> Ready<'a> {
    let ((sy, cy), (sx, cx), (sz, cz)) = (c.ry.sin_cos(), c.rx.sin_cos(), c.rz.sin_cos());
    // Rotation: around the picture's own middle, z first, then x, then y.
    let r = [[cy * cz + sy * sx * sz, -cy * sz + sy * sx * cz], [cx * sz, cx * cz], [-sy * cz + cy * sx * sz, sy * sz + cy * sx * cz]];
    let h = [[far * r[0][0] + c.x * r[2][0], far * r[0][1] + c.x * r[2][1], far * c.x], [far * r[1][0] + c.y * r[2][0], far * r[1][1] + c.y * r[2][1], far * c.y], [r[2][0], r[2][1], far]];
    let (hw, hh) = (c.w / 2. + c.frame + 2., c.h / 2. + c.frame + 2.);
    let (mut x0, mut y0, mut x1, mut y1) = (f32::MAX, f32::MAX, f32::MIN, f32::MIN);
    for (a, b) in [(-hw, -hh), (hw, -hh), (-hw, hh), (hw, hh)] {
        let z = h[2][0] * a + h[2][1] * b + h[2][2];
        let (x, y) = ((h[0][0] * a + h[0][1] * b + h[0][2]) / z, (h[1][0] * a + h[1][1] * b + h[1][2]) / z);
        x0 = x0.min(x); x1 = x1.max(x); y0 = y0.min(y); y1 = y1.max(y);
    }
    let thick = c.w.min(c.h) * 0.035;
    Ready { card: c, to: inv(h), y0, y1, x0, x1, back: (-sy * thick, sx * cy * thick) }
}
fn round(x: f32, y: f32, hw: f32, hh: f32, r: f32) -> f32 {
    let (qx, qy) = (x.abs() - hw + r, y.abs() - hh + r);
    (qx.max(0.).powi(2) + qy.max(0.).powi(2)).sqrt() + qx.max(qy).min(0.) - r
}
impl Ready<'_> {
    fn to(&self, x: f32, y: f32) -> (f32, f32) { let m = &self.to; let z = m[2][0] * x + m[2][1] * y + m[2][2]; ((m[0][0] * x + m[0][1] * y + m[0][2]) / z, (m[1][0] * x + m[1][1] * y + m[1][2]) / z) }
    fn shade(&self, x: f32, y: f32, px: &mut C) {
        let c = self.card;
        let reach = c.shadow * 90.;
        if c.shadow > 0. && x > self.x0 - reach && x < self.x1 + reach && y > self.y0 - reach && y < self.y1 + reach * 2. {
            let (u, v) = self.to(x, y - c.shadow * 42.);
            let d = round(u, v, c.w / 2. - 8., c.h / 2. - 8., c.radius);
            let k = 0.30 * c.alpha * (1. - smooth(-reach * 0.55, reach, d)).powi(2);
            for i in 0..3 { px[i] *= 1. - k }
        }
        if x < self.x0 - 40. || x > self.x1 + 40. || y < self.y0 - 40. || y > self.y1 + 40. { return }
        let f = c.frame;
        if f > 0. { // the metal side, seen when the phone turns
            for s in 1..=4 {
                let k = s as f32 / 4.;
                let (u, v) = self.to(x - self.back.0 * k, y - self.back.1 * k);
                let a = (0.5 - round(u, v, c.w / 2. + f, c.h / 2. + f, c.radius + f)).clamp(0., 1.) * c.alpha;
                let m = lerp(0.34, 0.16, k) + 0.12 * (v / c.h * 5.).sin();
                for i in 0..3 { px[i] = lerp(px[i], m, a) }
            }
        }
        let (u, v) = self.to(x, y);
        let (u2, _) = self.to(x + 1., y); let (_, v2) = self.to(x, y + 1.);
        let step = ((u2 - u).abs().max((v2 - v).abs())).max(0.001);
        if f > 0. {
            let d = round(u, v, c.w / 2. + f, c.h / 2. + f, c.radius + f);
            let a = (0.5 - d / step).clamp(0., 1.) * c.alpha;
            let rim = smooth(-3.2, -1.2, d) * 0.55;
            for i in 0..3 { px[i] = lerp(px[i], lerp(0.03, 0.75, rim), a) }
        }
        let d = round(u, v, c.w / 2., c.h / 2., c.radius);
        let a = (0.5 - d / step).clamp(0., 1.) * c.alpha;
        if a > 0. {
            let p = c.show.color(u / c.w + 0.5, v / c.h + 0.5, step * c.show.a.w as f32 / c.w, c.w / c.h);
            let shine = if f > 0. { let s = (u / c.w + v / c.h * 0.6 - c.ry * 1.6 + 0.35).abs(); 0.05 * (1. - s * 3.).max(0.) } else { 0. };
            for i in 0..3 { px[i] = px[i] * (1. - a * p[3]) + (p[i] * (1. - c.dim) + shine) * a }
        }
    }
}

pub struct Frame<'a> { pub w: usize, pub h: usize, pub page: Page, pub next: Option<(Page, f32)>, pub cards: Vec<Card<'a>>, pub text: Vec<Put<'a>>, pub n: u32 }
impl Frame<'_> {
    fn light(&self, p: &Page, x: f32, y: f32) -> C {
        let s = self.h as f32;
        let mut c = p.base;
        for &(lx, ly, r, col) in &p.lights {
            let d = (((x - lx * self.w as f32) / s).powi(2) * 0.55 + ((y - ly * s) / s).powi(2)) / (r * r);
            c = mix(c, col, 0.82 * (-d * 1.6).exp());
        }
        c
    }
    pub fn draw(&self, to: &mut [u8]) {
        let cards: Vec<_> = self.cards.iter().filter(|c| c.alpha > 0.002).map(|c| ready(c, self.h.max(self.w) as f32 * 1.7)).collect();
        const S: usize = 8;
        let gw = self.w / S + 2;
        let grid = |p: &Page| -> Vec<C> { (0..gw * (self.h / S + 2)).into_par_iter().map(|i| self.light(p, (i % gw * S) as f32, (i / gw * S) as f32)).collect() };
        let (g, g2) = (grid(&self.page), self.next.as_ref().map(|n| grid(&n.0)));
        let look = |g: &[C], x: usize, y: usize| -> C {
            let (i, fx, fy) = (y / S * gw + x / S, (x % S) as f32 / S as f32, (y % S) as f32 / S as f32);
            mix(mix(g[i], g[i + 1], fx), mix(g[i + gw], g[i + gw + 1], fx), fy)
        };
        to.par_chunks_mut(self.w * 3).enumerate().for_each(|(y, row)| {
            let fy = y as f32 + 0.5;
            let mut line: Vec<C> = (0..self.w).map(|x| {
                let a = look(&g, x, y);
                match (&self.next, &g2) {
                    (Some((_, t)), Some(g2)) => {
                        let e = t * t * (3. - 2. * t);
                        let wave = 0.06 * ((x as f32 / self.w as f32) * 5. + t * 4.).sin();
                        let k = smooth(1.25 - e * 1.75 + wave, 1.25 - e * 1.75 + 0.42 + wave, fy / self.h as f32);
                        mix(a, look(g2, x, y), k)
                    }
                    _ => a,
                }
            }).collect();
            for c in &cards {
                let reach = c.card.shadow * 90. + 41.;
                if fy < c.y0 - reach || fy > c.y1 + reach * 2. { continue }
                let (a, b) = (((c.x0 - reach).max(0.)) as usize, ((c.x1 + reach).clamp(0., self.w as f32)) as usize);
                for x in a..b.max(a) { c.shade(x as f32 + 0.5, fy, &mut line[x]) }
            }
            for t in &self.text {
                if t.alpha <= 0.002 { continue }
                let (gw, gh) = (t.g.w as f32 * t.scale, t.g.h as f32 * t.scale);
                if fy < t.y - 1. || fy > t.y + gh + 1. { continue }
                let at = |x: isize, y: isize| if x < 0 || y < 0 || x >= t.g.w as isize || y >= t.g.h as isize { 0. } else { t.g.m[y as usize * t.g.w + x as usize] as f32 / 255. };
                let v = (fy - t.y) / t.scale - 0.5;
                for x in (t.x - 1.).max(0.) as usize..((t.x + gw + 2.).max(0.) as usize).min(self.w) {
                    let u = (x as f32 + 0.5 - t.x) / t.scale - 0.5;
                    let (i, j, a, b) = (u.floor() as isize, v.floor() as isize, u - u.floor(), v - v.floor());
                    let k = lerp(lerp(at(i, j), at(i + 1, j), a), lerp(at(i, j + 1), at(i + 1, j + 1), a), b) * t.alpha;
                    if k > 0. { line[x] = mix(line[x], t.color, k) }
                }
            }
            for (x, p) in line.iter().enumerate() {
                // A grain of noise, so soft light has no steps in it.
                let mut n = (x as u32).wrapping_mul(1973) ^ (y as u32).wrapping_mul(9277) ^ self.n.wrapping_mul(26699);
                n = (n ^ n >> 13).wrapping_mul(1274126177); let n = ((n ^ n >> 16) & 1023) as f32 / 1023. - 0.5;
                for i in 0..3 { row[x * 3 + i] = (p[i] * 255. + 0.5 + n * 1.6).clamp(0., 255.) as u8 }
            }
        });
    }
}
