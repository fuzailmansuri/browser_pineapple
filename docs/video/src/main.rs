//! Product films, drawn frame by frame: `reel <film> [tall] [still <seconds>…]`
mod draw; mod films; mod sound;
use draw::*; use films::*; use sound::{Hit, compose, wav};
use std::{collections::HashMap, io::Write, path::PathBuf, process::{Command, Stdio}};

const FPS: f32 = 60.;

#[derive(Clone, Copy)] struct Pose { x: f32, y: f32, h: f32, ry: f32, rx: f32, rz: f32 }
fn between(a: Pose, b: Pose, t: f32) -> Pose { Pose { x: lerp(a.x, b.x, t), y: lerp(a.y, b.y, t), h: lerp(a.h, b.h, t), ry: lerp(a.ry, b.ry, t), rx: lerp(a.rx, b.rx, t), rz: lerp(a.rz, b.rz, t) } }

fn page(l: &Look, t: f32, pulse: f32) -> Page {
    let base = if l.dark { hex(0x08080b) } else { hex(0xffffff) };
    let d = if l.dark { 0.62 } else { 0.86 };
    let c = |i: usize| mix(base, hex(l.glow[i]), d);
    let p = 1. + pulse * 0.05;
    Page { base, lights: [
        (0.16 + 0.05 * (t * 0.5).sin(), 1.10 + 0.03 * (t * 0.7).cos(), 0.40 * p, c(0)),
        (0.50 + 0.07 * (t * 0.37 + 1.).sin(), 1.18, 0.44 * p, c(1)),
        (0.86 + 0.05 * (t * 0.43 + 2.).cos(), 1.08 + 0.04 * (t * 0.6).sin(), 0.42 * p, c(2)),
        (0.97 + 0.04 * (t * 0.3).sin(), -0.10, 0.20 * p, mix(base, hex(l.glow[1]), d * 0.45)),
        (0.02, -0.12, 0.16 * p, mix(base, hex(l.glow[2]), d * 0.35)),
    ] }
}

/// Words that come up one after the other and leave together.
fn write(f: &mut Font, s: &str, px: f32, x: f32, y: f32, center: bool, t: f32, left: f32, color: C, to: &mut Vec<(u16, u32, f32, f32, C, f32)>, track: f32) {
    let mut n = 0;
    for (i, l) in s.split('\n').enumerate() {
        let (g, w) = f.line(l, px, track);
        let x0 = if center { x - w / 2. } else { x };
        let words = l.split(' ').count();
        for (id, size, gx, gy, word) in g {
            let k = t - (n + word) as f32 * 0.055;
            let up = 1. - spring(k, 11., 0.86);
            let gone = smooth(0.26, 0., left);
            to.push((id, size, x0 + gx, y + i as f32 * px * 1.08 + gy + up * px * 0.55 - gone * px * 0.35, color, smooth(0., 0.22, k) * (1. - gone)));
        }
        n += words;
    }
}

fn main() {
    let a: Vec<String> = std::env::args().skip(1).collect();
    let film = film(&a[0]); let tall = a.iter().any(|x| x == "tall");
    let stills: Vec<f32> = a.iter().position(|x| x == "still").map(|i| a[i + 1..].iter().map(|x| x.parse().unwrap()).collect()).unwrap_or_default();
    let (w, h) = if tall { (1080usize, 1920usize) } else { (1920, 1080) };
    let dir = PathBuf::from("out"); std::fs::create_dir_all(&dir).unwrap();
    let name = format!("{}{}", film.name.to_lowercase(), if tall { "-tall" } else { "" });
    let beat = 60. / film.song.bpm;

    let mut imgs: HashMap<&str, Img> = HashMap::new();
    for s in &film.scenes { for &(_, p, _, _) in &s.shots { imgs.entry(p).or_insert_with(|| Img::png(&format!("art/{}/{p}.png", film.name.to_lowercase()))); } }
    let icon = if film.name == "Pineapple" { Img::png("art/pineapple.png") } else { Img::svg(&format!("art/{}.svg", film.name.to_lowercase()), 720) };
    let (mut title, mut text) = (Font::load("art/title.ttf"), Font::load("art/text.ttf"));

    // When each scene starts, in beats.
    let mut starts = vec![0.]; for s in &film.scenes { starts.push(starts.last().unwrap() + s.beats) }
    let total = *starts.last().unwrap(); let tail = 1.0; let seconds = total * beat + tail;
    let mut hits = vec![(starts[1], Hit::Drop), (starts[film.scenes.len() - 1], Hit::End)];
    for (i, s) in film.scenes.iter().enumerate() { if i > 1 { hits.push((starts[i], Hit::Turn)) } for (at, _, _, tap) in &s.shots { if tap.is_some() { hits.push((starts[i] + at, Hit::Tap)) } } }
    let sound = dir.join(format!("{name}.wav")); wav(&sound, &compose(&film.song, total, &hits, tail));

    let pose = |i: usize, t: f32| -> Pose {
        let s = &film.scenes[i]; let sway = (t * 0.8).sin();
        let (fw, fh) = (w as f32, h as f32);
        if tall { match s.place {
            Place::Wide => Pose { x: fw / 2., y: fh * 0.60, h: fw * 0.88 * 0.4618, ry: -0.10 + 0.05 * sway, rx: 0.06, rz: 0. },
            Place::Left => Pose { x: fw * 0.5, y: fh * 0.635, h: fh * 0.66, ry: 0.24 + 0.06 * sway, rx: 0.03, rz: -0.02 },
            _ => Pose { x: fw * 0.5, y: fh * 0.635, h: fh * 0.66, ry: -0.24 + 0.06 * sway, rx: 0.03, rz: 0.02 },
        } } else { match s.place {
            Place::Wide => Pose { x: fw / 2., y: fh * 0.625, h: 560., ry: 0.07 * sway, rx: 0.10, rz: 0. },
            Place::Left => Pose { x: fw * 0.27, y: fh * 0.505, h: fh * 0.885, ry: 0.36 + 0.07 * sway, rx: 0.02, rz: -0.02 },
            _ => Pose { x: fw * 0.73, y: fh * 0.505, h: fh * 0.885, ry: -0.36 + 0.07 * sway, rx: 0.02, rz: 0.02 },
        } }
    };
    // What a scene's phone shows at a moment.
    let shown = |i: usize, t: f32| -> Shown {
        let s = &film.scenes[i]; let b = t / beat;
        let k = s.shots.iter().rposition(|x| x.0 <= b).unwrap_or(0);
        let accent = hex(s.look.glow[0]);
        let next = s.shots.get(k + 1).and_then(|n| n.3.map(|p| (p.0, p.1, t - n.0 * beat)));
        let now = s.shots[k].3.map(|p| (p.0, p.1, t - s.shots[k].0 * beat)).filter(|x| x.2 < 0.7);
        let (tap, me) = (now.or(next.filter(|x| x.2 > -0.25)), &imgs[s.shots[k].1]);
        let age = (t - s.shots[k].0 * beat) / 0.62;
        if k > 0 && age < 1. { Shown { a: &imgs[s.shots[k - 1].1], b: Some((me, s.shots[k].2, age.max(0.))), tap, accent } } else { Shown { a: me, b: None, tap, accent } }
    };

    let frames = if stills.is_empty() { (0..(seconds * FPS) as u32).map(|n| n as f32 / FPS).collect() } else { stills.clone() };
    let mut ff = stills.is_empty().then(|| Command::new("ffmpeg").args(["-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", &format!("{w}x{h}"), "-r", "60", "-i", "-", "-i", sound.to_str().unwrap(), "-c:v", "libx264", "-preset", "medium", "-crf", "17", "-pix_fmt", "yuv420p", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-vf", "scale=out_color_matrix=bt709", "-c:a", "aac", "-b:a", "256k", "-movflags", "+faststart", "-shortest"]).arg(dir.join(format!("{name}.mp4"))).stdin(Stdio::piped()).spawn().unwrap());
    let began = std::time::Instant::now(); let mut buf = vec![0u8; w * h * 3];
    for (n, &t) in frames.iter().enumerate() {
        let b = (t / beat).min(total - 0.001); let i = starts.iter().rposition(|s| *s <= b).unwrap().min(film.scenes.len() - 1);
        let s = &film.scenes[i]; let local = t - starts[i] * beat; let left = if i + 1 == film.scenes.len() { 9. } else { starts[i + 1] * beat - t };
        let on = i > 0 && i + 1 < film.scenes.len();
        let pulse = if on { (-(t / beat).fract() * 4.).exp() } else { 0. };
        let mut words = vec![]; let mut cards = vec![];
        // A title waits until the phone has gone past its place.
        let same = on && i > 1 && matches!((film.scenes[i - 1].place, s.place), (Place::Left, Place::Right) | (Place::Right, Place::Left)); let say = local - if same && !tall { 0.2 } else { 0. };
        let ink = if s.look.dark { hex(0xf6f5f8) } else { hex(0x131316) }; let soft = if s.look.dark { hex(0xa9a7b3) } else { hex(0x5c5b66) };
        let (fw, fh) = (w as f32, h as f32);
        let phone = |p: Pose, wide: bool, show: Shown<'static>, alpha: f32| { let q = if wide { 822. / 1780. } else { show.a.h as f32 / show.a.w as f32 }; let _ = q; Card { x: p.x, y: p.y, w: p.h * show.a.w as f32 / show.a.h as f32, h: p.h, ry: p.ry, rx: p.rx, rz: p.rz, alpha, radius: p.h.min(p.h * show.a.w as f32 / show.a.h as f32) * 0.115, frame: p.h.min(p.h * show.a.w as f32 / show.a.h as f32) * 0.022, shadow: 1., dim: 0., show } };
        // Pictures live as long as the program.
        let fix = |x: Shown| -> Shown<'static> { unsafe { std::mem::transmute(x) } };
        match s.place {
            Place::Open | Place::Close => {
                let close = matches!(s.place, Place::Close);
                let size = if tall { 300. } else { 250. };
                let k = spring(local - 0.05, 9., 0.55); let away = if close { 0. } else { smooth(0.35, 0., left) };
                let y = fh * if tall { 0.38 } else { if close { 0.34 } else { 0.37 } };
                let z = size * k * (1. + 0.02 * pulse) * (1. - away * 0.4);
                cards.push(Card { x: fw / 2., y: y + (1. - k) * 160. - away * 60., w: z.max(1.), h: z.max(1.), ry: (1. - k) * 2.2 + 0.16 * (t * 1.3).sin(), rx: 0.06 * (t * 0.9).cos(), rz: (1. - k) * -0.5, alpha: smooth(0., 0.12, local) * (1. - away), radius: z * 0.27, frame: 0., shadow: 0.8, dim: 0., show: fix(Shown { a: &icon, b: None, tap: None, accent: [1.; 3] }) });
                let ty = y + size * 0.5 + if tall { 220. } else { 185. };
                write(&mut title, film.name, if tall { 168. } else { 164. }, fw / 2., ty, true, local - 0.22, left, ink, &mut words, -0.03);
                write(&mut text, if tall { s.tall } else { s.sub }, if tall { 52. } else { 46. }, fw / 2., ty + if tall { 110. } else { 96. }, true, local - 0.5, left, soft, &mut words, -0.012);
                if close { write(&mut title, film.link, if tall { 38. } else { 36. }, fw / 2., ty + if tall { 330. } else { 210. }, true, local - 1.0, left, ink, &mut words, -0.012) }
            }
            Place::Fan => {
                let n = s.shots.len();
                for j in 0..n {
                    let o = j as f32 - (n as f32 - 1.) / 2.;
                    let k = spring(local - 0.05 - j as f32 * 0.07, 8., 0.72); let away = smooth(0.32, 0., left).powi(2);
                    let ph = if tall { fh * 0.47 } else { fh * 0.70 };
                    let p = Pose { x: fw / 2. + o * if tall { fw * 0.27 } else { fw * 0.185 } * k, y: fh * if tall { 0.64 } else { 0.665 } + o.abs().powi(2) * 16. + (1. - k) * fh * 0.9 + 9. * (t * 1.5 + j as f32).sin() + away * fh * 0.5, h: ph, ry: -o * 0.17, rx: 0.02, rz: o * 0.035 };
                    let im = &imgs[s.shots[j].1];
                    cards.push(phone(p, false, fix(Shown { a: im, b: None, tap: None, accent: [1.; 3] }), smooth(0., 0.1, k)));
                }
                // The middle one goes on top.
                cards.sort_by(|a, b| (b.x - fw / 2.).abs().total_cmp(&(a.x - fw / 2.).abs()));
                write(&mut title, s.title, if tall { 104. } else { 104. }, fw / 2., if tall { 300. } else { 150. }, true, local - 0.08, left, ink, &mut words, -0.034);
                write(&mut text, if tall { s.tall } else { s.sub }, if tall { 46. } else { 40. }, fw / 2., if tall { 300. + 104. * 1.08 * s.title.matches('\n').count() as f32 + 86. } else { 220. }, true, local - 0.3, left, soft, &mut words, -0.012);
            }
            _ => {
                let wide = matches!(s.place, Place::Wide);
                let kind = |j: usize| -> u8 { match film.scenes[j].place { Place::Wide => 1, Place::Left | Place::Right => 0, _ => 2 } };
                let me = pose(i, t);
                let mut p = me; let mut alpha = 1.;
                if kind(i - 1) == kind(i) { p = between(pose(i - 1, t), me, spring(local + 0.12, 7.2, 0.8)) }
                else { let k = spring(local, 7., 0.76); p.y += (1. - k) * fh * 0.95; p.ry += (1. - k) * if me.x > fw / 2. { -1.1 } else { 1.1 }; alpha = smooth(0., 0.08, local) }
                if kind(i + 1) != kind(i) { let a = smooth(0.34, 0., left).powi(2); p.y += a * fh * 0.95; p.rz += a * 0.12 }
                p.h *= 1. + 0.03 * (local / (s.beats * beat)).min(1.) + pulse * 0.004;
                let mut show = shown(i, local);
                // The phone stays while the scene changes, so its picture has to turn into the new one.
                let last = film.scenes[i - 1].shots.last().map_or("", |x| x.1);
                if kind(i - 1) == kind(i) && local < 0.5 && last != s.shots[0].1 { show = Shown { a: &imgs[last], b: Some((&imgs[s.shots[0].1], Change::Push, local / 0.5)), tap: None, accent: show.accent } }
                cards.push(phone(p, wide, fix(show), alpha));
                let (px, sp) = if tall { (112., 47.) } else { (118., 42.) };
                let lines = s.title.matches('\n').count() as f32;
                if tall || wide {
                    let y = if tall { 235. } else { 150. }; let title_text = if wide && !tall { s.title.replace('\n', " ") } else { s.title.into() };
                    write(&mut title, &title_text, if wide && !tall { 100. } else { px }, fw / 2., y, true, say - 0.06, left, ink, &mut words, -0.036);
                    write(&mut text, if tall { s.tall } else { s.sub }, sp, fw / 2., if tall { y + lines * px * 1.08 + 84. } else { y + 76. }, true, say - 0.28, left, soft, &mut words, -0.012);
                } else {
                    let x = if matches!(s.place, Place::Left) { fw * 0.475 } else { 150. };
                    let under = s.sub.matches('\n').count() as f32 + 1.;
                    let y = fh * 0.5 - (lines * px * 1.08 + 70. + under * sp * 1.2) / 2. + px * 0.62;
                    write(&mut title, s.title, px, x, y, false, say - 0.06, left, ink, &mut words, -0.036);
                    write(&mut text, s.sub, sp, x + 4., y + lines * px * 1.08 + 80., false, say - 0.28, left, soft, &mut words, -0.012);
                }
            }
        }
        // The next page starts to rise just before its scene does.
        let pg = page(&s.look, t, pulse);
        let rising = 0.42;
        let (page_now, next) = if local < rising * 0.6 && i > 0 && film.scenes[i - 1].look != s.look { (page(&film.scenes[i - 1].look, t, pulse), Some((pg, (local + rising * 0.4) / rising))) }
            else if left < rising * 0.4 && i + 1 < film.scenes.len() && film.scenes[i + 1].look != s.look { (pg, Some((page(&film.scenes[i + 1].look, t, pulse), (rising * 0.4 - left) / rising))) } else { (pg, None) };
        let put = words.iter().map(|&(id, size, x, y, color, alpha)| (id, size, x, y, color, alpha));
        let mut texts = vec![];
        for (id, size, x, y, color, alpha) in put { let f = if title.has(id, size) { &title } else { &text }; texts.push(Put { g: f.glyph(id, size), x, y, color, alpha, scale: 1. }) }
        Frame { w, h, page: page_now, next, cards, text: texts, n: n as u32 }.draw(&mut buf);
        if let Some(f) = &mut ff { f.stdin.as_mut().unwrap().write_all(&buf).unwrap() }
        else { let f = std::fs::File::create(dir.join(format!("{name}-{t:05.2}.png"))).unwrap(); let mut e = png::Encoder::new(f, w as u32, h as u32); e.set_color(png::ColorType::Rgb); e.write_header().unwrap().write_image_data(&buf).unwrap() }
    }
    if let Some(mut f) = ff { drop(f.stdin.take()); assert!(f.wait().unwrap().success()) }
    println!("{name}: {seconds:.1} s of film, {} frames in {:.1} s", frames.len(), began.elapsed().as_secs_f32());
}
