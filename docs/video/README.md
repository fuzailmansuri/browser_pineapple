# Product video

31 seconds, drawn in a page and captured frame by frame, so every run gives the same video. The screens are the app's own, from `app/build/screens`.

1. `python spin.py bold spin 720 20 0 1` renders the turning fruit (90 frames). Needs `pip install bpy pillow`.
2. Copy `app/build/screens/*.png` to `s/`, then `python prep.py` cuts the player's controls out.
3. `python music.py` writes the music.
4. `node capture.js run 0 1` records the frames. Needs Playwright and ffmpeg.
5. Join: `ffmpeg -i part0.mp4 -i m.wav -c:v libx264 -crf 19 -c:a aac -t 31 video.mp4`
