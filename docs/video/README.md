# Product films

One Rust program draws the films of Pineapple, Coconut, Mango and Papaya: every frame at 60 a second, the movement and the music. The screens are the apps' own.

```
cd docs/video
cargo run --release -- pineapple          # out/pineapple.mp4, 1920x1080
cargo run --release -- pineapple tall     # out/pineapple-tall.mp4, 1080x1920 for Shorts and Reels
cargo run --release -- pineapple still 4 12   # single pictures at 4 and 12 seconds
```

Needs `ffmpeg` with x264. A film takes about two and a half minutes on four cores.

| Where | What |
|---|---|
| `src/films.rs` | the words, scenes, colors and screens of each film: change this to change a film |
| `src/sound.rs` | the music and the sounds, made by the program |
| `src/draw.rs` | phones, light and letters |
| `art/<app>/` | the screens; replace a picture with a newer one of the same name |
| `art/scene.py` | puts a drawn landscape where the test screens have an empty video |
| `spin.py` | the turning fruit of the icon, made in Blender (`pip install bpy pillow`) |

Letters: [Inter](https://github.com/rsms/inter), SIL Open Font License 1.1 (`art/OFL-inter.txt`). Crates: png, fontdue, rustybuzz, rayon, resvg.

Only say in a film what has been checked. No speed or memory figures until they were measured on phones.
