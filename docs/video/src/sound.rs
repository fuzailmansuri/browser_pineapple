//! The music and the small sounds, made from nothing but arithmetic. Every film has its own key, tempo and groove.
use std::f32::consts::TAU;
pub const RATE: usize = 48000;
pub struct Song { pub bpm: f32, pub root: i32, pub chords: [[i32; 4]; 4], pub bass: [i8; 16], pub kick: [u8; 16], pub swing: f32, pub bright: f32 }
#[derive(Clone, Copy, PartialEq)] pub enum Hit { Turn, Tap, Drop, End }

struct Mix { l: Vec<f32>, r: Vec<f32> }
impl Mix {
    fn put(&mut self, s: &[f32], t: f32, g: f32, pan: f32) {
        let i = (t.max(0.) * RATE as f32) as usize;
        let (gl, gr) = (g * (1. - pan.max(0.)), g * (1. + pan.min(0.)));
        for (k, v) in s.iter().enumerate() { if i + k >= self.l.len() { break } self.l[i + k] += v * gl; self.r[i + k] += v * gr }
    }
}
fn hz(m: f32) -> f32 { 440. * ((m - 69.) / 12.).exp2() }
fn make(d: f32, mut f: impl FnMut(f32) -> f32) -> Vec<f32> { (0..(d * RATE as f32) as usize).map(|i| f(i as f32 / RATE as f32)).collect() }
struct Noise(u32);
impl Noise { fn next(&mut self) -> f32 { self.0 ^= self.0 << 13; self.0 ^= self.0 >> 17; self.0 ^= self.0 << 5; self.0 as f32 / u32::MAX as f32 * 2. - 1. } }
/// A filter that moves: low, band and high of one sound.
#[derive(Default)] struct Svf { a: f32, b: f32 }
impl Svf { fn go(&mut self, x: f32, f: f32, q: f32) -> (f32, f32, f32) { let g = (std::f32::consts::PI * (f / RATE as f32).min(0.45)).tan(); let k = 1. / q; let h = (x - (k + g) * self.a - self.b) / (1. + g * (g + k)); let b = g * h + self.a; let l = g * b + self.b; self.a = g * h + b; self.b = g * b + l; (l, b, h) } }
fn edge(d: f32, t: f32) -> f32 { (t * 400.).min(1.) * ((d - t) * 120.).clamp(0., 1.) }

fn slap(m: f32, d: f32, pop: bool, bright: f32) -> Vec<f32> {
    let (f, mut s, mut p) = (hz(m), Svf::default(), 0f32); let mut n = Noise(77);
    make(d, |t| {
        p = (p + f / RATE as f32).fract();
        let saw = 2. * p - 1. + if p < 0.5 { 0.5 } else { -0.5 };
        let cut = 180. + (if pop { 3400. } else { 1900. }) * bright * (-t * if pop { 22. } else { 14. }).exp();
        let (l, b, _) = s.go(saw + n.next() * (-t * 260.).exp() * 0.9, cut, 1.8);
        ((l + 0.35 * b) * 1.1 + 0.55 * (TAU * f * t).sin()).tanh() * (-t * 2.2).exp() * edge(d, t)
    })
}
fn clav(m: f32, d: f32, bright: f32) -> Vec<f32> {
    let (f, mut s, mut p) = (hz(m), Svf::default(), 0f32);
    make(d, |t| { p = (p + f / RATE as f32).fract(); let x = if p < 0.18 { 1. } else { -0.22 }; let (_, b, _) = s.go(x, 700. + 2600. * bright * (-t * 16.).exp(), 2.2); b * (-t * 9.).exp() * edge(d, t) })
}
fn keys(m: f32, d: f32) -> Vec<f32> { // an electric piano
    let f = hz(m);
    make(d, |t| { let w = 1. + 0.0012 * (TAU * 5. * t).sin(); (TAU * f * w * t + 1.5 * (-t * 4.).exp() * (TAU * f * t).sin() + 0.28 * (-t * 18.).exp() * (TAU * f * 14. * t).sin()).sin() * (-t * 1.5).exp() * edge(d, t) * (0.85 + 0.15 * (TAU * 5. * t).sin()) })
}
fn kick() -> Vec<f32> { make(0.34, |t| ((TAU * (47. * t + 5.2 * (1. - (-t * 34.).exp()))).sin() * (-t * 9.).exp() * 1.3 + (-t * 700.).exp() * 0.5).tanh() * edge(0.34, t)) }
fn snare() -> Vec<f32> { let (mut n, mut s) = (Noise(5), Svf::default()); make(0.24, |t| { let (_, b, h) = s.go(n.next(), 2100., 0.7); (0.55 * (TAU * 188. * t).sin() * (-t * 28.).exp() + (0.7 * b + 0.25 * h) * (-t * 19.).exp()) * edge(0.24, t) }) }
fn clap() -> Vec<f32> { let (mut n, mut s) = (Noise(9), Svf::default()); make(0.26, |t| { let e = [0., 0.011, 0.023].iter().map(|o| if t > *o { (-(t - o) * 130.).exp() } else { 0. }).sum::<f32>() + if t > 0.03 { (-(t - 0.03) * 20.).exp() * 0.8 } else { 0. }; s.go(n.next(), 1400., 1.4).1 * e * 0.8 }) }
fn hat(d: f32, seed: u32) -> Vec<f32> { let (mut n, mut s) = (Noise(seed), Svf::default()); make(d, |t| s.go(n.next(), 8200., 0.9).2 * (-t * 5. / d).exp()) }
fn whoosh(d: f32) -> Vec<f32> { let (mut n, mut s) = (Noise(31), Svf::default()); make(d, |t| { let x = t / d; let e = (std::f32::consts::PI * x).sin().powi(3); s.go(n.next(), 350. + 3800. * x * x, 1.1).1 * e }) }

pub fn compose(song: &Song, beats: f32, hits: &[(f32, Hit)], tail: f32) -> Vec<f32> {
    let beat = 60. / song.bpm; let n = ((beats * beat + tail) * RATE as f32) as usize;
    let new = || Mix { l: vec![0.; n], r: vec![0.; n] };
    let (mut drums, mut tune, mut fx) = (new(), new(), new());
    let drop = hits.iter().find(|h| h.1 == Hit::Drop).map_or(4., |h| h.0); let end = hits.iter().find(|h| h.1 == Hit::End).map_or(beats, |h| h.0);
    let (k, s, c) = (kick(), snare(), clap());
    let mut duck = vec![1f32; n];
    for i in 0..(beats * 4.) as usize {
        let (b, q) = (i as f32 / 4., i % 16);
        let t = (b + if i % 2 == 1 { song.swing / 4. } else { 0. }) * beat;
        let chord = song.chords[(i / 16) % 4];
        let (on, quiet) = (b >= drop && b < end, b >= end - 1. && b < end);
        let bar = i / 16;
        if on {
            if song.kick[q] > 0 && !quiet { drums.put(&k, t, 0.95, 0.); let a = (t * RATE as f32) as usize; for j in 0..(0.16 * RATE as f32) as usize { if a + j < n { duck[a + j] = duck[a + j].min(0.45 + 0.55 * j as f32 / (0.16 * RATE as f32)) } } }
            if q == 4 || q == 12 { drums.put(&s, t, 0.5, 0.); drums.put(&c, t, 0.3, 0.) }
            if (q == 7 || q == 9) && bar % 2 == 1 { drums.put(&s, t, 0.09, 0.) }
            if quiet && q % 2 == 1 { drums.put(&s, t, 0.22, 0.) }
            drums.put(&hat(if q == 14 { 0.22 } else { 0.045 }, 100 + i as u32), t, [0.2, 0.07, 0.15, 0.09][q % 4], 0.25);
            let step = song.bass[q];
            if step > -90 { let pop = step >= 12; let long = song.bass[(q + 1) % 16] <= -90; tune.put(&slap((song.root + chord[0] + step as i32) as f32, beat * if long { 0.42 } else { 0.2 }, pop, song.bright), t, if pop { 0.36 } else { 0.5 }, 0.) }
            if [3, 6, 10, 13].contains(&q) || (bar % 2 == 1 && q == 15) { for (j, x) in chord[1..].iter().enumerate() { tune.put(&clav((song.root + 24 + x) as f32, 0.16, song.bright), t, 0.12, [-0.5, 0.1, 0.5][j]) } }
        }
        if q == 0 && b < end { for (j, x) in chord.iter().enumerate() { let v = keys((song.root + 24 + x + if j == 0 { 0 } else { 0 }) as f32, beat * 3.6); tune.put(&v, t, 0.1, [-0.3, 0.3, -0.1, 0.2][j]) } }
        // Before the drop only a ticking and the chords.
        if b < drop && q % 4 == 2 { drums.put(&hat(0.05, 300 + i as u32), t, 0.12, -0.2) }
    }
    for &(b, h) in hits {
        let t = b * beat;
        match h {
            Hit::Turn => fx.put(&whoosh(0.55), t - 0.3, 0.32, 0.),
            Hit::Tap => fx.put(&make(0.07, |t| (TAU * (1500. - 5000. * t) * t).sin() * (-t * 70.).exp()), t, 0.17, 0.1),
            Hit::Drop => fx.put(&whoosh(beat * 2.), t - beat * 1.8, 0.4, 0.),
            Hit::End => { for (j, x) in song.chords[0].iter().enumerate() { fx.put(&keys((song.root + 24 + x) as f32, 3.4), t + j as f32 * 0.03, 0.2, 0.); fx.put(&keys((song.root + 36 + x) as f32, 3.), t + 0.12 + j as f32 * 0.07, 0.1, 0.4 - j as f32 * 0.25) } fx.put(&k, t, 0.9, 0.); fx.put(&slap((song.root + song.chords[0][0]) as f32, 1.4, false, 0.6), t, 0.5, 0.) }
        }
    }
    // A short room, and an echo of the tune.
    for q in [&mut tune.l, &mut tune.r] { let d = (beat * 0.75 * RATE as f32) as usize; for i in d..n { q[i] += q[i - d] * 0.17 } }
    let mut res = Vec::with_capacity(n * 2); let fade = (0.7 * RATE as f32) as usize;
    let (mut top, mut both) = (0f32, vec![[0f32; 2]; n]);
    for i in 0..n { let e = ((n - i) as f32 / fade as f32).min(1.); both[i] = [((drums.l[i] + tune.l[i] * duck[i] + fx.l[i]) * 1.15).tanh() * e, ((drums.r[i] + tune.r[i] * duck[i] + fx.r[i]) * 1.15).tanh() * e]; top = top.max(both[i][0].abs()).max(both[i][1].abs()) }
    for b in both { res.push(b[0] / top * 0.62); res.push(b[1] / top * 0.62) }
    res
}
pub fn wav(path: &std::path::Path, s: &[f32]) {
    let n = s.len() as u32 * 2; let mut b = Vec::with_capacity(44 + n as usize);
    b.extend(b"RIFF"); b.extend((36 + n).to_le_bytes()); b.extend(b"WAVEfmt "); b.extend(16u32.to_le_bytes()); b.extend(1u16.to_le_bytes()); b.extend(2u16.to_le_bytes()); b.extend((RATE as u32).to_le_bytes()); b.extend((RATE as u32 * 4).to_le_bytes()); b.extend(4u16.to_le_bytes()); b.extend(16u16.to_le_bytes()); b.extend(b"data"); b.extend(n.to_le_bytes());
    for v in s { b.extend(((v * 32767.) as i16).to_le_bytes()) }
    std::fs::write(path, b).unwrap()
}
