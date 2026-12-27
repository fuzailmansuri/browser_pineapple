//! What each film says and shows. Every claim here has to be true of the app as released.
use crate::{draw::Change::{self, *}, sound::Song};
#[derive(PartialEq, Clone, Copy)] pub struct Look { pub dark: bool, pub glow: [u32; 3] }
#[derive(Clone, Copy)] pub enum Place { Open, Left, Right, Wide, Fan, Close }
/// Beat, picture, how it comes, and where a finger tapped for it.
pub type Shot = (f32, &'static str, Change, Option<(f32, f32)>);
pub struct Scene { pub beats: f32, pub place: Place, pub look: Look, pub title: &'static str, pub sub: &'static str, pub tall: &'static str, pub shots: Vec<Shot> }
pub struct Film { pub name: &'static str, pub link: &'static str, pub song: Song, pub scenes: Vec<Scene> }

const fn day(a: u32, b: u32, c: u32) -> Look { Look { dark: false, glow: [a, b, c] } }
const fn night(a: u32, b: u32, c: u32) -> Look { Look { dark: true, glow: [a, b, c] } }
fn scene(beats: f32, place: Place, look: Look, title: &'static str, sub: &'static str, tall: &'static str, shots: Vec<Shot>) -> Scene { Scene { beats, place, look, title, sub, tall, shots } }
const N: i8 = -99;

pub fn film(name: &str) -> Film { match name { "pineapple-poster" => poster(pineapple(), day(0xffc93c, 0xffd977, 0xffb14a), "Pineapple", "The Android browser with uBlock Origin built in."), "mango-poster" => poster(mango(), day(0xffb45a, 0xffd08a, 0xff9a7a), "Mango", "The Android keyboard with no internet permission."), "pineapple" => pineapple(), "coconut" => coconut(), "mango" => mango(), "papaya" => papaya(), x => panic!("no film called {x}") } }

/// The picture at the top of a repository: `reel <app>-poster still 7`.
fn poster(mut f: Film, look: Look, title: &'static str, sub: &'static str) -> Film {
    let shots = if f.name == "Pineapple" { ["private", "overview", "start", "pilot-live", "overview-dark"] } else { ["theme1", "emoji2", "type5", "voice", "theme4"] };
    f.scenes = vec![scene(4., Place::Open, look, "", sub, sub, vec![]), scene(12., Place::Fan, look, title, sub, sub, shots.iter().map(|s| (0., *s, Fade, None)).collect()), scene(4., Place::Close, look, "", sub, sub, vec![])];
    f
}

fn pineapple() -> Film {
    let sun = day(0xffc93c, 0xffd977, 0xffb14a);
    Film { name: "Pineapple", link: "github.com/fuzailmansuri/browser_pineapple",
        song: Song { bpm: 112., root: 28, chords: [[0, 7, 10, 14], [5, 9, 15, 19], [0, 7, 10, 14], [3, 7, 10, 14]], bass: [0, N, N, 0, N, 12, N, 10, N, N, 0, N, 12, N, 7, 10], kick: [1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1], swing: 0.16, bright: 1. },
        scenes: vec![
            scene(4., Place::Open, sun, "", "A browser that is a pleasure to hold.", "A browser that is\na pleasure to hold.", vec![]),
            scene(6., Place::Right, sun, "Just the page.", "uBlock Origin is built in,\nso ads stay out.", "uBlock Origin is built in,\nso ads stay out.", vec![(0., "start", Fade, None), (2.5, "page", Rise, Some((0.4, 0.77)))]),
            scene(6., Place::Left, sun, "All of it near\nyour thumb.", "Swipe the bar up for\ntabs and spaces.", "Swipe the bar up for tabs and spaces.", vec![(0., "page", Fade, None), (2., "overview", Rise, Some((0.5, 0.955)))]),
            scene(10., Place::Wide, night(0x4b62ff, 0x7a4bd8, 0x2b7fd0), "A player for\nthe whole web.", "Quality, captions, speed and downloads. HDR when the video has it.", "Quality, captions, speed, downloads.\nHDR when the video has it.", vec![(0., "player", Fade, None), (3., "player-quality", Fade, Some((0.104, 0.932))), (5., "player", Fade, Some((0.3, 0.3))), (6.5, "player-download", Fade, Some((0.909, 0.063)))]),
            scene(6., Place::Right, night(0x5a3bd0, 0x7a49ff, 0x9a4bd8), "Private, and\nit means it.", "Every private tab has cookies\nof its own. Tor is one switch.", "Every private tab has cookies\nof its own. Tor is one switch.", vec![(0., "private", Fade, None)]),
            scene(6., Place::Left, day(0xff7a9c, 0xffa3b8, 0xffc25a), "Ask, and Pilot\ndoes it.", "It reads the page and taps for you,\nwith the AI you choose.", "It reads the page and taps for you,\nwith the AI you choose.", vec![(0., "pilot-live", Fade, None), (3., "pilot-asks", Rise, None)]),
            scene(6., Place::Fan, day(0x7aa2ff, 0xc79bff, 0x7be3c0), "Any color you like.", "Light, dark, glass, or your wallpaper.", "Light, dark, glass, or your wallpaper.", vec![(0., "settings-chosen", Fade, None), (0., "glass-start", Fade, None), (0., "start", Fade, None), (0., "wallpaper-overview", Fade, None), (0., "overview-dark", Fade, None)]),
            scene(6., Place::Close, sun, "", "Free and open source.", "Free and open source.", vec![]),
        ] }
}

fn coconut() -> Film {
    let palm = day(0x6fe0a8, 0xa5efc6, 0x5fd6b4); let deep = night(0x0e8a5a, 0x0b6f6a, 0x1a9a50);
    Film { name: "Coconut", link: "github.com/fruitzail/terminal_coconut",
        song: Song { bpm: 104., root: 33, chords: [[0, 7, 10, 15], [0, 7, 10, 14], [5, 8, 12, 15], [7, 10, 14, 17]], bass: [0, N, 0, N, N, N, 12, N, 0, N, N, 10, N, 7, N, 10], kick: [1, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 1, 0], swing: 0.24, bright: 0.8 },
        scenes: vec![
            scene(4., Place::Open, deep, "", "Real Linux, on the phone you have.", "Real Linux, on\nthe phone you have.", vec![]),
            scene(6., Place::Right, palm, "Kali, Ubuntu\nor Arch.", "No root needed. It runs straight\non the phone's processor.", "No root needed. It runs straight\non the phone's processor.", vec![(0., "start-light", Fade, None)]),
            scene(6., Place::Left, deep, "A failed command\nis a question.", "Tap Ask why. The answer comes\nwith the output in hand.", "Tap Ask why. The answer comes\nwith the output in hand.", vec![(0., "blocks", Fade, None)]),
            scene(8., Place::Right, palm, "Say what\nyou want.", "It shows the command first,\nand what could go wrong.", "It shows the command first,\nand what could go wrong.", vec![(0., "assistant-light", Fade, None), (4., "assistant-dark", Ripple(0.5, 0.95), None)]),
            scene(6., Place::Left, deep, "A desktop\nin there, too.", "XFCE, LXQt or i3,\ninside the same app.", "XFCE, LXQt or i3,\ninside the same app.", vec![(0., "start-desktops", Fade, None)]),
            scene(6., Place::Right, day(0x86a8ff, 0xb3c5ff, 0x9fb0ff), "Your coding\nagents.", "Claude Code, Codex, OpenCode\nand Antigravity.", "Claude Code, Codex, OpenCode\nand Antigravity.", vec![(0., "wallpaper", Fade, None)]),
            scene(6., Place::Fan, deep, "Fonts, themes, glow.", "Or bring your own font.", "Or bring your own font.", vec![(0., "start-desktops", Fade, None), (0., "appearance-dark", Fade, None), (0., "start-dark", Fade, None)]),
            scene(6., Place::Close, deep, "", "Free and open source.", "Free and open source.", vec![]),
        ] }
}

fn mango() -> Film {
    let sky = day(0xffa24a, 0xffc06a, 0xff8a5c);
    Film { name: "Mango", link: "Free and open source", song: Song { bpm: 118., root: 31, chords: [[0, 4, 11, 14], [-3, 7, 12, 16], [2, 5, 9, 12], [-5, 5, 9, 11]], bass: [0, N, N, 12, N, 0, N, N, 0, N, 12, N, 7, N, 9, 11], kick: [1, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 0], swing: 0.12, bright: 1.1 },
        scenes: vec![
            scene(4., Place::Open, sky, "", "The keyboard that keeps your words.", "The keyboard that\nkeeps your words.", vec![]),
            scene(8., Place::Right, sky, "It stays on\nyour phone.", "Mango never asks for the internet,\nso it can't send a thing.", "Mango never asks for the internet,\nso it can't send a thing.", vec![(0., "type1", Fade, None), (1., "type2", Fade, None), (2., "type3", Fade, None), (3., "type4", Fade, None), (4., "type5", Fade, None)]),
            scene(8., Place::Left, day(0xb18cff, 0x7be0a0, 0xff9ab8), "One tap,\nall new.", "Every theme colors the keys,\nthe light and the settings.", "Every theme colors the keys,\nthe light and the settings.", vec![(0., "type1", Fade, None), (2., "theme1", Ripple(0.5, 0.8), None), (4., "theme2", Ripple(0.5, 0.8), None), (6., "theme4", Ripple(0.5, 0.8), None)]),
            scene(6., Place::Right, sky, "The right emoji,\nby name.", "Search them in the keyboard,\nright where you type.", "Search them in the keyboard,\nright where you type.", vec![(0., "emoji1", Fade, None), (2.5, "emoji2", Fade, Some((0.5, 0.93)))]),
            scene(6., Place::Left, day(0xffb35c, 0xff9ab0, 0xffd27a), "Speak,\nand it types.", "Voice and text fixing run\non the phone itself.", "Voice and text fixing run\non the phone itself.", vec![(0., "voice", Fade, None)]),
            scene(6., Place::Close, sky, "", "Built on HeliBoard.", "Built on HeliBoard.", vec![]),
        ] }
}

fn papaya() -> Film {
    let coral = day(0xff8a6a, 0xffb08a, 0xff7a8c); let ember = night(0xa82a34, 0xc2452f, 0x7a1f4a);
    Film { name: "Papaya", link: "Free and open source", song: Song { bpm: 108., root: 29, chords: [[0, 3, 10, 14], [5, 9, 12, 15], [-2, 5, 8, 12], [3, 7, 10, 14]], bass: [0, N, 12, N, N, 0, N, 10, N, N, 7, N, 12, N, 10, N], kick: [1, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 0, 0, 1, 0], swing: 0.2, bright: 0.95 },
        scenes: vec![
            scene(4., Place::Open, coral, "", "Say it once. Your phone does the rest.", "Say it once.\nYour phone does the rest.", vec![]),
            scene(6., Place::Right, coral, "Say what\nyou want.", "Typed or spoken, in your\nown words.", "Typed or spoken, in your own words.", vec![(0., "home", Fade, None)]),
            scene(8., Place::Left, coral, "Watch it\nwork.", "It opens the app, taps, types\nand scrolls. You can stop it.", "It opens the app, taps, types\nand scrolls. You can stop it.", vec![(0., "run2", Fade, None), (3.5, "run3", Fade, Some((0.5, 0.33)))]),
            scene(8., Place::Right, ember, "It asks before\nit matters.", "Buying, sending and deleting\nwait for your tap.", "Buying, sending and deleting\nwait for your tap.", vec![(0., "run3", Fade, None), (2., "ask", Fade, None)]),
            scene(6., Place::Left, coral, "You choose\nwho thinks.", "Gemini, ChatGPT, Claude and more,\nor a model on your own computer.", "Gemini, ChatGPT, Claude and more,\nor a model on your own computer.", vec![(0., "who", Fade, None)]),
            scene(6., Place::Close, coral, "", "No root. No computer.", "No root. No computer.", vec![]),
        ] }
}
